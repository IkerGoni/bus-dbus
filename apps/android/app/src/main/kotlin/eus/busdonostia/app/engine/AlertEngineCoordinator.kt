package eus.busdonostia.app.engine

import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.EngineAction
import eus.busdonostia.app.domain.Firing
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.UnnotifiedAlert
import eus.busdonostia.app.domain.UnnotifiedReason
import eus.busdonostia.app.domain.evaluateTick
import eus.busdonostia.app.domain.hasWatchExpiryCandidate
import eus.busdonostia.app.domain.isFeedFetchDue
import eus.busdonostia.app.domain.monitorableRules
import eus.busdonostia.app.domain.nextPollDelayMs
import eus.busdonostia.app.domain.pruneUnnotifiedAlerts
import eus.busdonostia.app.domain.reconcileRulesAfterFetch
import eus.busdonostia.app.domain.stopsToPoll
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * Registro en memoria (por proceso) de avisos agotados que no pudieron notificarse ni borrarse
 * (canal bloqueado o fallo al publicar). Evita reactivarlos en bucle desde [ensureMonitoring],
 * [AlertMonitorService] o vueltas sucesivas, liberándolos automáticamente si la regla cambia o
 * (en bloqueos de canal) si el canal vuelve a estar disponible.
 */
internal class UnnotifiedAlertRegistry {
    private val lock = Any()
    private var entries: Map<String, UnnotifiedAlert> = emptyMap()

    fun snapshot(): Map<String, UnnotifiedAlert> = synchronized(lock) { entries }

    fun prune(
        currentRules: List<AlertRule>,
        canNotifyAlert: (AlertMode) -> Boolean,
        canNotifyWatchExpired: () -> Boolean,
    ): Map<String, UnnotifiedAlert> = synchronized(lock) {
        entries = pruneUnnotifiedAlerts(entries, currentRules, canNotifyAlert, canNotifyWatchExpired)
        entries
    }

    fun record(alerts: List<UnnotifiedAlert>) = synchronized(lock) {
        if (alerts.isEmpty()) return@synchronized
        entries = entries + alerts.associateBy { it.rule.id }
    }

    fun clear() = synchronized(lock) {
        entries = emptyMap()
    }
}

internal enum class ConsumeOutcome {
    /** Regla intacta, canal disponible, notificación publicada y borrado confirmado en transacción. */
    CONSUMED,
    /** Regla editada, pausada o borrada concurrentemente: no se notificó ni se borró. */
    MUTATED,
    /** Canal bloqueado al entrar en la transacción: conservada en BD sin notificar. */
    CHANNEL_BLOCKED,
    /** Falló la publicación (p. ej. `SecurityException`): conservada en BD sin confirmar borrado. */
    PUBLISH_FAILED,
}

internal data class TickOutcome(
    val troubleSinceMs: Long?,
    val action: EngineAction,
    val delayMs: Long,
    val immediateNextTick: Boolean = false,
)

/**
 * Comprueba que [stopId] fue consultada en esta misma vuelta ([stopsDue]) y actualizó su feed con
 * una respuesta real no errónea (`latest != null && latest.status != API_ERROR`).
 */
internal fun isFreshValidFeedInTick(
    stopId: String,
    stopsDue: Set<String>,
    beforeFeeds: Map<String, StopFeeds>,
    afterFeeds: Map<String, StopFeeds>,
): Boolean {
    if (stopId !in stopsDue) return false
    val afterLatest = afterFeeds[stopId]?.latest ?: return false
    if (afterLatest.status == StopFeedStatus.API_ERROR) return false
    val beforeLatest = beforeFeeds[stopId]?.latest
    if (beforeLatest != null && afterLatest === beforeLatest) return false
    if (beforeLatest != null && afterLatest.fetchedAtMs < beforeLatest.fetchedAtMs) return false
    return true
}

/**
 * Ejecuta una vuelta atómica y resiliente del motor de avisos:
 * 1. Filtra las reglas vigilables con canal disponible (excluyendo avisos agotados sin notificar).
 * 2. Consulta paradas vencidas ([isFeedFetchDue]) y paradas con candidatos a `watchExpired`
 *    (respetando `fetchSlackSec` ante `API_ERROR`).
 * 3. Observa emisiones intermedias de reglas durante `fetchStops` (p. ej. borrar + Deshacer) y
 *    reconcilia tras el fetch ([reconcileRulesAfterFetch]) para no disparar ni borrar reglas mutadas.
 * 4. Solo permite `watchExpired` sobre paradas con respuesta real no errónea obtenida en esa vuelta.
 * 5. Verifica estado en BD y canal, publica la notificación y solo entonces confirma el borrado
 *    dentro de la transacción ([consumeIfUnchanged]).
 */
internal class AlertTickRunner(
    private val readRules: suspend () -> List<AlertRule>,
    private val consumeIfUnchanged: suspend (
        expected: AlertRule,
        canNotifyNow: () -> Boolean,
        publish: () -> Unit,
    ) -> ConsumeOutcome,
    private val readFeeds: () -> Map<String, StopFeeds>,
    private val fetchStops: suspend (Set<String>) -> Unit,
    private val alertsConfig: () -> AlertsConfig,
    private val pollingConfig: () -> PollingConfig,
    private val freshnessConfig: () -> FreshnessConfig,
    private val nowMs: () -> Long,
    private val canNotifyAlert: (AlertMode) -> Boolean,
    private val canNotifyWatchExpired: () -> Boolean,
    private val onNotifyArrival: (Firing, Long, AlertsConfig) -> Unit,
    private val onNotifyWatchExpired: (AlertRule, Int) -> Unit,
    private val onUpdateMonitoring: (List<AlertRule>, Int) -> Unit,
    private val unnotified: UnnotifiedAlertRegistry,
    private val observeRuleSnapshots: () -> Flow<List<AlertRule>> = { emptyFlow() },
) {
    suspend fun executeTick(baseMs: Long, troubleSinceMs: Long?): TickOutcome {
        val alertsCfg = alertsConfig()
        val pollingCfg = pollingConfig()
        val freshnessCfg = freshnessConfig()

        val startMs = nowMs()
        val rawBeforeFetch = readRules()
        val suppressedBefore = unnotified.prune(rawBeforeFetch, canNotifyAlert, canNotifyWatchExpired)
        val eligibleBefore = monitorableRules(rawBeforeFetch, startMs, canNotifyAlert, suppressedBefore, alertsCfg)

        val known = readFeeds()
        val stopsDue = stopsToPoll(eligibleBefore, startMs, alertsCfg).filterTo(sortedSetOf()) { stopId ->
            val knownLatest = known[stopId]?.latest
            if (isFeedFetchDue(knownLatest, startMs, baseMs, pollingCfg, freshnessCfg)) {
                true
            } else {
                // Candidatos a watchExpired exigen consulta nueva antes de borrar, respetando fetchSlackSec ante API_ERROR.
                knownLatest?.status != StopFeedStatus.API_ERROR &&
                    hasWatchExpiryCandidate(
                        rules = eligibleBefore,
                        stopId = stopId,
                        view = feedView(known, stopId, startMs, freshnessCfg),
                        nowMs = startMs,
                        alertsConfig = alertsCfg,
                    )
            }
        }

        val mutatedIdsDuringFetch = mutableSetOf<String>()
        if (stopsDue.isNotEmpty()) {
            val beforeById = eligibleBefore.associateBy { it.id }
            val mutationLock = Any()
            coroutineScope {
                val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                    observeRuleSnapshots().collect { snapshot ->
                        val snapById = snapshot.associateBy { it.id }
                        synchronized(mutationLock) {
                            for ((id, original) in beforeById) {
                                if (snapById[id] != original) {
                                    mutatedIdsDuringFetch += id
                                }
                            }
                        }
                    }
                }
                try {
                    fetchStops(stopsDue)
                } finally {
                    watcher.cancel()
                }
            }
        }

        val now = nowMs()
        val rawAfterFetch = if (stopsDue.isNotEmpty()) readRules() else rawBeforeFetch
        val suppressedAfter = unnotified.prune(rawAfterFetch, canNotifyAlert, canNotifyWatchExpired)
        val eligibleAfter = monitorableRules(rawAfterFetch, now, canNotifyAlert, suppressedAfter, alertsCfg)
        val reconciled = reconcileRulesAfterFetch(eligibleBefore, eligibleAfter, mutatedIdsDuringFetch)

        val feeds = readFeeds()
        val unchangedStops = stopsToPoll(reconciled.unchanged, now, alertsCfg)
        val views = unchangedStops.associateWith { feedView(feeds, it, now, freshnessCfg) }
        val watchExpiryEligibleStops = unchangedStops.filterTo(HashSet()) { stopId ->
            isFreshValidFeedInTick(stopId, stopsDue, known, feeds)
        }
        val tick = evaluateTick(
            rules = reconciled.unchanged,
            views = views,
            nowMs = now,
            troubleSinceMs = troubleSinceMs,
            alertsConfig = alertsCfg,
            pollingConfig = pollingCfg,
            watchExpiryEligibleStops = watchExpiryEligibleStops,
        )

        val newlyUnnotified = mutableListOf<UnnotifiedAlert>()
        var mutatedDuringCommit = false

        for (firing in tick.firings) {
            when (
                consumeIfUnchanged(
                    firing.rule,
                    { canNotifyAlert(firing.rule.mode) },
                    { onNotifyArrival(firing, now, alertsCfg) },
                )
            ) {
                ConsumeOutcome.CONSUMED -> Unit
                ConsumeOutcome.MUTATED -> mutatedDuringCommit = true
                ConsumeOutcome.CHANNEL_BLOCKED -> newlyUnnotified += UnnotifiedAlert(firing.rule, UnnotifiedReason.FIRING)
                ConsumeOutcome.PUBLISH_FAILED -> newlyUnnotified += UnnotifiedAlert(firing.rule, UnnotifiedReason.PUBLISH_FAILED)
            }
        }

        for (expired in tick.watchExpired) {
            when (
                consumeIfUnchanged(
                    expired,
                    canNotifyWatchExpired,
                    { onNotifyWatchExpired(expired, alertsCfg.maxWatchHours) },
                )
            ) {
                ConsumeOutcome.CONSUMED -> Unit
                ConsumeOutcome.MUTATED -> mutatedDuringCommit = true
                ConsumeOutcome.CHANNEL_BLOCKED -> newlyUnnotified += UnnotifiedAlert(expired, UnnotifiedReason.WATCH_EXPIRED)
                ConsumeOutcome.PUBLISH_FAILED -> newlyUnnotified += UnnotifiedAlert(expired, UnnotifiedReason.PUBLISH_FAILED)
            }
        }

        if (newlyUnnotified.isNotEmpty()) {
            unnotified.record(newlyUnnotified)
        }

        val hasPendingMutations = reconciled.changedOrAdded.isNotEmpty() || mutatedDuringCommit
        val watching = tick.watching + reconciled.changedOrAdded
        val action = when {
            reconciled.changedOrAdded.isNotEmpty() -> EngineAction.CONTINUE
            mutatedDuringCommit && tick.action == EngineAction.STOP_NO_SERVICE -> EngineAction.CONTINUE
            else -> tick.action
        }
        val delayMs = nextPollDelayMs(tick.watching, views, now, baseMs, pollingCfg)
        val immediateNextTick = action == EngineAction.CONTINUE && hasPendingMutations
        if (action == EngineAction.CONTINUE && !immediateNextTick) {
            onUpdateMonitoring(watching, (delayMs / 1_000L).toInt().coerceAtLeast(1))
        }
        return TickOutcome(
            troubleSinceMs = tick.troubleSinceMs,
            action = action,
            delayMs = delayMs,
            immediateNextTick = immediateNextTick,
        )
    }
}
