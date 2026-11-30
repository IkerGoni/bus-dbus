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
import eus.busdonostia.app.domain.UnnotifiedAlert
import eus.busdonostia.app.domain.UnnotifiedReason
import eus.busdonostia.app.domain.evaluateTick
import eus.busdonostia.app.domain.isFeedFetchDue
import eus.busdonostia.app.domain.monitorableRules
import eus.busdonostia.app.domain.nextPollDelayMs
import eus.busdonostia.app.domain.pruneUnnotifiedAlerts
import eus.busdonostia.app.domain.reconcileRulesAfterFetch
import eus.busdonostia.app.domain.stopsToPoll

/**
 * Registro en memoria (por proceso) de avisos agotados que no pudieron notificarse ni borrarse
 * porque su canal estaba bloqueado. Evita reactivarlos en bucle desde [ensureMonitoring],
 * [AlertMonitorService] o vueltas sucesivas, liberándolos automáticamente si la regla cambia o
 * si el canal vuelve a estar disponible.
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

internal data class TickOutcome(
    val troubleSinceMs: Long?,
    val action: EngineAction,
    val delayMs: Long,
    val immediateNextTick: Boolean = false,
)

/**
 * Ejecuta una vuelta atómica y resiliente del motor de avisos:
 * 1. Filtra las reglas vigilables con canal disponible (excluyendo avisos agotados sin canal).
 * 2. Consulta solo las paradas vencidas ([isFeedFetchDue], sin reutilizar `API_ERROR` ni feeds caducados).
 * 3. Relee y reconcilia reglas tras el fetch ([reconcileRulesAfterFetch]) para que ninguna regla
 *    editada, pausada o borrada durante la petición se dispare ni borre la nueva versión.
 * 4. Consume cada disparo / expiración atómicamente ([deleteIfUnchanged]) antes de notificar.
 */
internal class AlertTickRunner(
    private val readRules: suspend () -> List<AlertRule>,
    private val deleteIfUnchanged: suspend (AlertRule) -> Boolean,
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
            isFeedFetchDue(known[stopId]?.latest, startMs, baseMs, pollingCfg, freshnessCfg)
        }
        if (stopsDue.isNotEmpty()) {
            fetchStops(stopsDue)
        }

        val now = nowMs()
        val rawAfterFetch = if (stopsDue.isNotEmpty()) readRules() else rawBeforeFetch
        val suppressedAfter = unnotified.prune(rawAfterFetch, canNotifyAlert, canNotifyWatchExpired)
        val eligibleAfter = monitorableRules(rawAfterFetch, now, canNotifyAlert, suppressedAfter, alertsCfg)
        val reconciled = reconcileRulesAfterFetch(eligibleBefore, eligibleAfter)

        val feeds = readFeeds()
        val views = stopsToPoll(reconciled.unchanged, now, alertsCfg)
            .associateWith { feedView(feeds, it, now, freshnessCfg) }
        val tick = evaluateTick(reconciled.unchanged, views, now, troubleSinceMs, alertsCfg, pollingCfg)

        val newlyUnnotified = mutableListOf<UnnotifiedAlert>()
        var mutatedDuringCommit = false

        for (firing in tick.firings) {
            if (canNotifyAlert(firing.rule.mode)) {
                if (deleteIfUnchanged(firing.rule)) {
                    onNotifyArrival(firing, now, alertsCfg)
                } else {
                    mutatedDuringCommit = true
                }
            } else {
                newlyUnnotified += UnnotifiedAlert(firing.rule, UnnotifiedReason.FIRING)
            }
        }

        for (expired in tick.watchExpired) {
            if (canNotifyWatchExpired()) {
                if (deleteIfUnchanged(expired)) {
                    onNotifyWatchExpired(expired, alertsCfg.maxWatchHours)
                } else {
                    mutatedDuringCommit = true
                }
            } else {
                newlyUnnotified += UnnotifiedAlert(expired, UnnotifiedReason.WATCH_EXPIRED)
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
