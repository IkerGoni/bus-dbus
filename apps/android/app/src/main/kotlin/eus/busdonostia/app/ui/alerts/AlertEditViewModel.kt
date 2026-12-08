package eus.busdonostia.app.ui.alerts

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.db.toDomain
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertTriggerPreview
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DraftError
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.FreshnessLevel
import eus.busdonostia.app.domain.SavePlan
import eus.busdonostia.app.domain.alertSliderSteps
import eus.busdonostia.app.domain.computeAlertTriggerPreview
import eus.busdonostia.app.domain.computeFreshness
import eus.busdonostia.app.domain.destinationChoices
import eus.busdonostia.app.domain.destinationsMatch
import eus.busdonostia.app.domain.estimatedArrivalAtMs
import eus.busdonostia.app.domain.lineDestinationsAtStop
import eus.busdonostia.app.domain.nextArrivalFor
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.domain.planSave
import eus.busdonostia.app.domain.remainingMinutes
import eus.busdonostia.app.domain.searchStops
import eus.busdonostia.app.domain.stopByCode
import eus.busdonostia.app.domain.stopLineIds
import eus.busdonostia.app.domain.toDraft
import eus.busdonostia.app.domain.toPublicLineId
import eus.busdonostia.app.domain.usableArrivals
import eus.busdonostia.app.domain.usableNamedDestination
import eus.busdonostia.app.domain.validateDraft
import eus.busdonostia.app.domain.withMode
import eus.busdonostia.app.domain.inapp.InAppUserSignal
import eus.busdonostia.app.ui.components.ArrivalDisplayFormatter
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.UUID

/** Contexto real de llegada al abrir la hoja desde la campana de una fila. */
@Serializable
data class AlertArrivalTarget(
    val arrival: Arrival,
    val minutes: Int,
    val earliestArrivalAtMs: Long? = null,
)

/** Petición única para abrir la hoja de aviso (P1-1). */
@Serializable
sealed interface AlertEditorRequest {
    @Serializable
    data class New(
        val stopId: String? = null,
        val lineId: String? = null,
        val destination: String? = null,
        val target: AlertArrivalTarget? = null,
    ) : AlertEditorRequest

    @Serializable
    data class Edit(
        val alertId: String,
    ) : AlertEditorRequest
}

data class AlertEditUiState(
    /** Catálogo o regla en edición aún cargando. */
    val loading: Boolean = true,
    val catalogError: Boolean = false,
    /** En edición, el aviso ya no existe (p. ej. acaba de disparar y borrarse). */
    val notFound: Boolean = false,
    val isEditing: Boolean = false,
    val draft: AlertDraft = AlertDraft(),
    /** Nombre real de la parada (catálogo o API); null si no hay parada elegida. */
    val stopName: String? = null,
    /** Líneas reales de la parada (catálogo + vistas en vivo), en código público. */
    val stopLines: List<String> = emptyList(),
    /** Mostrar selector de líneas (cuando la hoja se abrió sin línea fija o falta línea). */
    val showLineSelector: Boolean = false,
    /** Destinos reales de la línea elegida en esa parada. */
    val destinations: List<String> = emptyList(),
    /** ETA viva real (minutos) si existe una llegada utilizable; null si no hay datos o están caducados. */
    val liveEtaMinutes: Int? = null,
    /** true si el feed de la parada está en `Error` (incluido vencido): nunca mostrar ETA vencida. */
    val feedError: Boolean = false,
    /** Previsión temporal relativa calculada desde el reloj del móvil. */
    val triggerPreview: AlertTriggerPreview = AlertTriggerPreview.NoEta,
    val errors: List<DraftError> = emptyList(),
    /** Los errores se enseñan tras intentar guardar, no mientras se rellena. */
    val showErrors: Boolean = false,
    /** Otro aviso con la misma (parada, línea): diálogo para actualizarlo. */
    val conflict: ConflictInfo? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    /** Regla recién eliminada en edición (para mostrar Snackbar con Deshacer y cerrar la hoja). */
    val deletedRule: AlertRule? = null,
    val saveFailed: Boolean = false,
    /** Buscador de parada a pantalla completa dentro de la misma hoja (FAB o cambiar parada). */
    val pickingStop: Boolean = false,
    /** true si se abrió sin parada fija y el usuario puede cambiar de parada. */
    val canChangeStop: Boolean = false,
    val stopQuery: String = "",
    val stopResults: List<CatalogStop> = emptyList(),
    /** Rango de antelación permitido (`alerts.minMinutesAhead..maxMinutesAhead` de la config). */
    val minutesRange: IntRange = AlertsConfig().let { it.minMinutesAhead..it.maxMinutesAhead },
    /** Presets tonales configurados (`alerts.quickPresetMinutes`). */
    val quickPresetMinutes: List<Int> = AlertsConfig().quickPresetMinutes,
    val sliderSteps: List<Int> = alertSliderSteps(),
    /** Caducidad del aviso (`alerts.expirationDays`). */
    val expirationDays: Int = AlertsConfig().expirationDays,
    /** Límite de tiempo sonando como alarma (`alerts.alarmTimeoutSec`). */
    val alarmTimeoutSec: Int = AlertsConfig().alarmTimeoutSec,
    /** true si el destino del borrador está autorizado (coherente con la guarda de `validDraft`). */
    val destinationAllowed: Boolean = true,
) {
    val canSave: Boolean
        get() = !loading && !notFound && !saving && !saved && deletedRule == null &&
            destinationAllowed &&
            draft.minutesAhead in minutesRange &&
            hasAlertSelection(draft, stopName, stopLines)
}

internal fun isAdvancePresetSelected(minutesAhead: Int, preset: Int): Boolean = minutesAhead == preset

internal fun isAdvancePresetEnabled(
    preset: Int,
    range: IntRange,
    etaMinutes: Int?,
): Boolean = preset in range && (etaMinutes == null || preset < etaMinutes)

private fun hasAlertSelection(
    draft: AlertDraft,
    stopName: String?,
    stopLines: List<String>,
): Boolean {
    val lineId = draft.lineId?.takeIf { it.isNotBlank() } ?: return false
    return !draft.stopId.isNullOrBlank() && !stopName.isNullOrBlank() &&
        stopLines.any { normalizeLine(it) == lineId }
}

data class ConflictInfo(val lineId: String, val stopName: String)

private data class ScopedDestination(
    val stopId: String,
    val lineId: String,
    val destination: String,
)

private data class FormState(
    val editingId: String? = null,
    val editLoaded: Boolean = true,
    val notFound: Boolean = false,
    val draft: AlertDraft = AlertDraft(),
    /** Destino verificado en esta sesión para `(stopId, lineId)` (protege carreras de sondeo). */
    val verifiedDestination: ScopedDestination? = null,
    /** Destino guardado originalmente al abrir en modo Edición (se conserva intacto salvo cambio explícito). */
    val preservedEditDestination: String? = null,
    val earliestArrivalAtMs: Long? = null,
    val showLineSelector: Boolean = false,
    val canChangeStop: Boolean = false,
    val showErrors: Boolean = false,
    val conflict: ConflictInfo? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val deletedRule: AlertRule? = null,
    val saveFailed: Boolean = false,
    val pickingStop: Boolean = false,
    val stopQuery: String = "",
)

private fun resolvePublicLine(catalog: Catalog?, stopId: String, lineId: String): String =
    catalog?.let { normalizeLine(it.toPublicLineId(lineId, stopId)) } ?: normalizeLine(lineId)

/**
 * Comprueba si `request.target` es una llegada real, fresca y de la misma línea pública para `(stopId, lineId)`.
 */
internal fun isVerifiedNewTarget(
    request: AlertEditorRequest.New,
    catalog: Catalog?,
    entry: StopFeeds?,
    nowMs: Long,
    freshnessConfig: FreshnessConfig,
): Boolean {
    val stopId = request.stopId?.takeIf { it.isNotBlank() } ?: return false
    val rawLine = request.lineId?.takeIf { it.isNotBlank() } ?: return false
    val target = request.target ?: return false
    if (feedView(entry, nowMs, freshnessConfig) == ArrivalsView.Error) return false
    val arrival = target.arrival
    val publicLine = resolvePublicLine(catalog, stopId, rawLine)
    val targetLine = resolvePublicLine(catalog, stopId, arrival.lineId)
    if (targetLine != publicLine) return false
    if (computeFreshness(arrival.fetchedAtMs, nowMs, freshnessConfig) == FreshnessLevel.EXPIRED) return false
    val requestedDest = usableNamedDestination(request.destination)
    if (requestedDest != null) {
        val targetDest = usableNamedDestination(arrival.destination) ?: return false
        if (!destinationsMatch(targetDest, requestedDest)) return false
    }
    return true
}

/**
 * Resuelve el destino precargado en `AlertEditorRequest.New` solo si está respaldado por una fila
 * real y utilizable (target fresco del punto de entrada o llegada utilizable ya presente en el feed).
 * Rechaza cadenas del catálogo, blancos, marcador heredado (`Servicio programado`), feeds caducados
 * o destinos que no pertenecen a la línea/parada seleccionada.
 */
internal fun resolveVerifiedNewPreseed(
    request: AlertEditorRequest.New,
    catalog: Catalog?,
    entry: StopFeeds?,
    nowMs: Long,
    freshnessConfig: FreshnessConfig,
): String? {
    val stopId = request.stopId?.takeIf { it.isNotBlank() } ?: return null
    val rawLine = request.lineId?.takeIf { it.isNotBlank() } ?: return null
    val preseed = usableNamedDestination(request.destination) ?: return null
    val publicLine = resolvePublicLine(catalog, stopId, rawLine)
    val view = feedView(entry, nowMs, freshnessConfig)
    if (view == ArrivalsView.Error) return null

    val target = request.target
    if (target != null) {
        return if (isVerifiedNewTarget(request, catalog, entry, nowMs, freshnessConfig)) {
            usableNamedDestination(target.arrival.destination)
        } else {
            null
        }
    }

    val usable = usableArrivals(view)
    if (usable.isEmpty()) return null
    val observed = if (catalog != null) {
        lineDestinationsAtStop(catalog, stopId, publicLine, usable)
    } else {
        usable
            .filter { normalizeLine(it.lineId) == publicLine }
            .mapNotNull { usableNamedDestination(it.destination) }
    }
    return observed.firstOrNull { destinationsMatch(it, preseed) }
}

/**
 * Valida una selección de destino del editor y devuelve `(permitido, valorEfectivo)`.
 * En edición conserva la grafía guardada cuando equivale por `destinationsMatch` y no reescribe
 * una regla heredada sin filtro si el usuario pulsa el chip ya seleccionado de «Cualquier destino».
 */
internal fun resolveAllowedDestination(
    requested: String?,
    currentDraftDestination: String?,
    observedLiveDestinations: List<String>,
    verifiedSelection: String?,
    preservedEditDestination: String?,
    isEditing: Boolean,
): Pair<Boolean, String?> {
    if (requested == null) {
        if (
            isEditing &&
            usableNamedDestination(currentDraftDestination) == null &&
            currentDraftDestination == preservedEditDestination
        ) {
            return true to currentDraftDestination
        }
        return true to null
    }
    val candidate = usableNamedDestination(requested) ?: return false to currentDraftDestination
    if (
        isEditing &&
        preservedEditDestination != null &&
        usableNamedDestination(preservedEditDestination) != null &&
        destinationsMatch(preservedEditDestination, candidate)
    ) {
        return true to preservedEditDestination
    }
    val liveMatch = observedLiveDestinations.firstOrNull { destinationsMatch(it, candidate) }
    if (liveMatch != null) return true to liveMatch
    if (verifiedSelection != null && destinationsMatch(verifiedSelection, candidate)) {
        return true to verifiedSelection
    }
    return false to currentDraftDestination
}

/** Comprueba antes de guardar que el destino del borrador siga estando autorizado. */
internal fun isDraftDestinationAllowedForSave(
    draftDestination: String?,
    observedLiveDestinations: List<String>,
    verifiedSelection: String?,
    preservedEditDestination: String?,
    isEditing: Boolean,
): Boolean {
    if (draftDestination == null) return true
    if (isEditing && draftDestination == preservedEditDestination) return true
    val named = usableNamedDestination(draftDestination) ?: return false
    if (observedLiveDestinations.any { destinationsMatch(it, named) }) return true
    if (verifiedSelection != null && destinationsMatch(verifiedSelection, named)) return true
    return false
}

/**
 * Resuelve la llegada real aplicable al borrador actual sin fabricar nunca una ETA
 * y rechazando feeds caducados (`ArrivalsView.Error`).
 */
internal fun resolveAlertTargetArrival(
    draft: AlertDraft,
    entry: StopFeeds?,
    requestTarget: AlertArrivalTarget?,
    requestStopId: String?,
    earliestArrivalAtMs: Long?,
    nowMs: Long,
    freshnessConfig: FreshnessConfig,
): Pair<Arrival?, Boolean> {
    val stopId = draft.stopId ?: return null to false
    val lineId = draft.lineId?.takeIf { it.isNotBlank() } ?: return null to false
    val view = feedView(entry, nowMs, freshnessConfig)
    if (view == ArrivalsView.Error) return null to true
    val usable = usableArrivals(view)
    if (usable.isNotEmpty()) {
        val filtered = if (earliestArrivalAtMs != null) {
            usable.filter { estimatedArrivalAtMs(it) >= earliestArrivalAtMs }
        } else {
            usable
        }
        return nextArrivalFor(filtered, lineId, draft.destination, nowMs) to false
    }
    if (view == ArrivalsView.Loading && requestTarget != null && requestStopId == stopId) {
        val targetArrival = requestTarget.arrival
        val sameLine = normalizeLine(targetArrival.lineId) == normalizeLine(lineId)
        val filterDest = usableNamedDestination(draft.destination)
        val sameDest = filterDest == null || destinationsMatch(targetArrival.destination, filterDest)
        val freshEnough = computeFreshness(targetArrival.fetchedAtMs, nowMs, freshnessConfig) != FreshnessLevel.EXPIRED
        if (sameLine && sameDest && freshEnough) {
            return targetArrival to false
        }
    }
    return null to false
}

/** ViewModel único de la hoja de aviso (`New` y `Edit`). */
class AlertEditViewModel(
    private val container: AppContainer,
    private val request: AlertEditorRequest,
) : ViewModel() {
    private val initialAlertsConfig = container.configRepository.alertsConfig.value
    private val requestTarget: AlertArrivalTarget? = (request as? AlertEditorRequest.New)?.target
    private val requestStopId: String? = (request as? AlertEditorRequest.New)?.stopId?.takeIf { it.isNotBlank() }

    private val form: MutableStateFlow<FormState> = MutableStateFlow(initialFormState())

    private fun initialFormState(): FormState {
        val range = initialAlertsConfig.minMinutesAhead..initialAlertsConfig.maxMinutesAhead
        val freshnessCfg = container.configRepository.freshnessConfig.value
        val nowMs = container.ticker.currentTimeMs()
        val catalog = container.catalog.value?.getOrNull()
        return when (request) {
            is AlertEditorRequest.New -> {
                val stop = request.stopId?.takeIf { it.isNotBlank() }
                val rawLine = request.lineId?.takeIf { it.isNotBlank() }?.let { line ->
                    if (stop != null) resolvePublicLine(catalog, stop, line) else normalizeLine(line)
                }
                val entry = stop?.let { container.live.feeds.value[it] }
                val verifiedPreseed = resolveVerifiedNewPreseed(request, catalog, entry, nowMs, freshnessCfg)
                val validTarget = isVerifiedNewTarget(request, catalog, entry, nowMs, freshnessCfg)
                val initialMinutes = request.target
                    ?.takeIf { validTarget }
                    ?.let { ArrivalDisplayFormatter.initialAlertAdvance(it.minutes, initialAlertsConfig) }
                    ?: initialAlertsConfig.defaultActionableMinutesAhead.coerceIn(range)
                FormState(
                    editingId = null,
                    editLoaded = true,
                    draft = AlertDraft(
                        stopId = stop,
                        lineId = rawLine,
                        destination = verifiedPreseed,
                        minutesAhead = initialMinutes,
                    ),
                    verifiedDestination = if (stop != null && rawLine != null && verifiedPreseed != null) {
                        ScopedDestination(stop, rawLine, verifiedPreseed)
                    } else {
                        null
                    },
                    earliestArrivalAtMs = request.target?.earliestArrivalAtMs?.takeIf { validTarget },
                    showLineSelector = rawLine == null,
                    canChangeStop = stop == null,
                    pickingStop = stop == null,
                )
            }
            is AlertEditorRequest.Edit -> {
                val existing = container.alerts.value?.firstOrNull { it.id == request.alertId }
                if (existing != null) {
                    FormState(
                        editingId = existing.id,
                        editLoaded = true,
                        draft = existing.toDraft(),
                        preservedEditDestination = existing.destination,
                        earliestArrivalAtMs = existing.earliestArrivalAtMs,
                        showLineSelector = false,
                        canChangeStop = false,
                        pickingStop = false,
                    )
                } else {
                    FormState(
                        editingId = request.alertId,
                        editLoaded = false,
                    )
                }
            }
        }
    }

    private val timeAndConfig = combine(
        container.live.feeds,
        container.ticker.now,
        container.configRepository.config,
    ) { feeds, nowMs, cfg -> Triple(feeds, maxOf(nowMs, container.ticker.currentTimeMs()), cfg) }

    val state: StateFlow<AlertEditUiState> = combine(
        form,
        container.catalog,
        timeAndConfig,
    ) { f, catalogResult, (feeds, nowMs, cfg) ->
        if (catalogResult == null || !f.editLoaded) return@combine AlertEditUiState(isEditing = f.editingId != null)
        val catalog = catalogResult.getOrNull()
            ?: return@combine AlertEditUiState(loading = false, catalogError = true, isEditing = f.editingId != null)
        if (f.notFound) {
            return@combine AlertEditUiState(
                loading = false,
                notFound = true,
                isEditing = f.editingId != null,
            )
        }
        val stop = f.draft.stopId
        val entry = stop?.let { feeds[it] }
        val view = stop?.let { feedView(entry, nowMs, cfg.freshness) }
        val usable = view?.let(::usableArrivals).orEmpty()
        val stopLines = stop?.let { stopLineIds(catalog, it, usable) }.orEmpty()
        val rawEffectiveDraft = if (stop != null && f.draft.lineId == null && stopLines.size == 1) {
            f.draft.copy(lineId = stopLines.single())
        } else {
            f.draft
        }
        val effectiveDraft = if (stop != null && rawEffectiveDraft.lineId != null) {
            rawEffectiveDraft.copy(lineId = resolvePublicLine(catalog, stop, rawEffectiveDraft.lineId))
        } else {
            rawEffectiveDraft
        }
        val resolved = withStopName(effectiveDraft, catalog, entry?.lastValid?.stopName)
        val observedDestinations = if (stop != null && resolved.lineId != null) {
            lineDestinationsAtStop(catalog, stop, checkNotNull(resolved.lineId), usable)
        } else {
            emptyList()
        }
        val destinations = if (f.editingId != null && usableNamedDestination(f.preservedEditDestination) != null) {
            destinationChoices(observedDestinations, f.preservedEditDestination)
        } else {
            observedDestinations
        }
        val verified = if (stop != null && resolved.lineId != null) {
            f.verifiedDestination?.takeIf {
                it.stopId == stop && resolvePublicLine(catalog, stop, it.lineId) == resolved.lineId
            }?.destination
        } else {
            null
        }
        val destinationAllowed = isDraftDestinationAllowedForSave(
            draftDestination = resolved.destination,
            observedLiveDestinations = observedDestinations,
            verifiedSelection = verified,
            preservedEditDestination = f.preservedEditDestination,
            isEditing = f.editingId != null,
        )
        val (matchedArrival, feedError) = resolveAlertTargetArrival(
            draft = resolved,
            entry = entry,
            requestTarget = requestTarget,
            requestStopId = requestStopId,
            earliestArrivalAtMs = f.earliestArrivalAtMs,
            nowMs = nowMs,
            freshnessConfig = cfg.freshness,
        )
        val liveEtaMinutes = matchedArrival?.let { remainingMinutes(it, nowMs) }
        val triggerPreview = computeAlertTriggerPreview(
            arrival = matchedArrival,
            minutesAhead = resolved.minutesAhead,
            nowMs = nowMs,
            config = cfg.alerts,
        )
        AlertEditUiState(
            loading = false,
            isEditing = f.editingId != null,
            draft = effectiveDraft,
            stopName = resolved.stopName,
            stopLines = stopLines,
            showLineSelector = f.showLineSelector && stopLines.size > 1,
            destinations = destinations,
            liveEtaMinutes = liveEtaMinutes,
            feedError = feedError,
            triggerPreview = triggerPreview,
            errors = validateDraft(resolved, cfg.alerts),
            showErrors = f.showErrors,
            conflict = f.conflict,
            saving = f.saving,
            saved = f.saved,
            deletedRule = f.deletedRule,
            saveFailed = f.saveFailed,
            pickingStop = f.pickingStop,
            canChangeStop = f.canChangeStop,
            stopQuery = f.stopQuery,
            stopResults = if (f.pickingStop) {
                searchStops(catalog, f.stopQuery, limit = cfg.uiLimits.searchStopsLimit)
            } else {
                emptyList()
            },
            minutesRange = cfg.alerts.minMinutesAhead..cfg.alerts.maxMinutesAhead,
            quickPresetMinutes = cfg.alerts.quickPresetMinutes,
            sliderSteps = alertSliderSteps(cfg.alerts.minMinutesAhead..cfg.alerts.maxMinutesAhead, cfg.alerts),
            expirationDays = cfg.alerts.expirationDays,
            alarmTimeoutSec = cfg.alerts.alarmTimeoutSec,
            destinationAllowed = destinationAllowed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), AlertEditUiState(isEditing = request is AlertEditorRequest.Edit))

    init {
        when (request) {
            is AlertEditorRequest.New -> {
                requestStopId?.let(::ensureLive)
            }
            is AlertEditorRequest.Edit -> {
                if (form.value.editLoaded) {
                    form.value.draft.stopId?.let(::ensureLive)
                } else {
                    viewModelScope.launch {
                        val rules = container.alerts.filterNotNull().first()
                        val existing = rules.firstOrNull { it.id == request.alertId }
                        if (existing != null) {
                            form.update {
                                it.copy(
                                    editingId = existing.id,
                                    editLoaded = true,
                                    notFound = false,
                                    draft = existing.toDraft(),
                                    preservedEditDestination = existing.destination,
                                    earliestArrivalAtMs = existing.earliestArrivalAtMs,
                                )
                            }
                            ensureLive(existing.stopId)
                        } else {
                            form.update { it.copy(editLoaded = true, notFound = true) }
                        }
                    }
                }
            }
        }
    }

    /** Nombre real de la parada: el del catálogo; si no está, el de la API; si no, el guardado. */
    private fun withStopName(draft: AlertDraft, catalog: Catalog?, liveName: String?): AlertDraft {
        val stop = draft.stopId ?: return draft
        val name = catalog?.stopByCode(stop)?.desc ?: liveName ?: draft.stopName
        return draft.copy(stopName = name)
    }

    private fun currentEffectiveDraft(f: FormState = form.value): AlertDraft {
        val stop = f.draft.stopId ?: return f.draft
        val catalog = container.catalog.value?.getOrNull() ?: return f.draft
        val line = f.draft.lineId
        if (line != null) return f.draft.copy(lineId = resolvePublicLine(catalog, stop, line))
        val nowMs = container.ticker.currentTimeMs()
        val usable = usableArrivals(feedView(container.live.feeds.value[stop], nowMs, container.configRepository.freshnessConfig.value))
        val lines = stopLineIds(catalog, stop, usable)
        return if (lines.size == 1) f.draft.copy(lineId = lines.single()) else f.draft
    }

    private fun validDraft(): AlertDraft? {
        val f = form.value
        val draft = currentEffectiveDraft(f)
        val stopId = draft.stopId ?: return null
        val catalog = container.catalog.value?.getOrNull() ?: return null
        val nowMs = container.ticker.currentTimeMs()
        val entry = container.live.feeds.value[stopId]
        val usable = usableArrivals(feedView(entry, nowMs, container.configRepository.freshnessConfig.value))
        val resolved = withStopName(draft, catalog, entry?.lastValid?.stopName)
        val stopLines = stopLineIds(catalog, stopId, usable)
        val cfg = container.configRepository.alertsConfig.value
        val publicLine = resolved.lineId?.let { resolvePublicLine(catalog, stopId, it) } ?: return null
        val observed = lineDestinationsAtStop(catalog, stopId, publicLine, usable)
        val verified = f.verifiedDestination?.takeIf {
            it.stopId == stopId && resolvePublicLine(catalog, stopId, it.lineId) == publicLine
        }?.destination
        val destinationAllowed = isDraftDestinationAllowedForSave(
            draftDestination = resolved.destination,
            observedLiveDestinations = observed,
            verifiedSelection = verified,
            preservedEditDestination = f.preservedEditDestination,
            isEditing = f.editingId != null,
        )
        return resolved.takeIf {
            destinationAllowed &&
                hasAlertSelection(it, it.stopName, stopLines) &&
                validateDraft(it, cfg).isEmpty()
        }
    }

    /** Si la parada no se ha consultado en esta sesión, una consulta para conocer sus líneas y destinos en vivo. */
    private fun ensureLive(stopId: String) {
        if (container.live.feeds.value[stopId] != null) return
        viewModelScope.launch { container.live.fetchStop(stopId) }
    }

    private fun edit(change: (AlertDraft) -> AlertDraft) =
        form.update { f -> f.copy(draft = change(f.draft)) }

    fun openStopPicker() = form.update { it.copy(pickingStop = true, stopQuery = "") }

    fun closeStopPicker() = form.update { f ->
        if (f.draft.stopId != null) f.copy(pickingStop = false) else f
    }

    fun onStopQuery(query: String) = form.update { it.copy(stopQuery = query) }

    fun selectStop(stop: CatalogStop) {
        val catalog = container.catalog.value?.getOrNull()
        val lines = catalog?.let { stopLineIds(it, stop.cod, emptyList()) }.orEmpty()
        form.update { f ->
            val keepLine = f.draft.lineId?.takeIf { line ->
                lines.any { normalizeLine(it) == line }
            } ?: lines.singleOrNull()
            f.copy(
                draft = f.draft.copy(stopId = stop.cod, stopName = stop.desc, lineId = keepLine, destination = null),
                verifiedDestination = null,
                earliestArrivalAtMs = null,
                showLineSelector = lines.size != 1,
                pickingStop = false,
                stopQuery = "",
            )
        }
        ensureLive(stop.cod)
    }

    fun selectLine(lineId: String) = form.update { f ->
        val catalog = container.catalog.value?.getOrNull()
        val stop = f.draft.stopId
        val normalized = if (stop != null) resolvePublicLine(catalog, stop, lineId) else normalizeLine(lineId)
        val currentNormalized = f.draft.lineId?.let {
            if (stop != null) resolvePublicLine(catalog, stop, it) else normalizeLine(it)
        }
        val changed = currentNormalized != normalized
        f.copy(
            draft = f.draft.copy(lineId = normalized, destination = if (changed) null else f.draft.destination),
            verifiedDestination = if (changed) null else f.verifiedDestination,
            earliestArrivalAtMs = if (changed) null else f.earliestArrivalAtMs,
        )
    }

    fun selectDestination(destination: String?) = form.update { f ->
        val catalog = container.catalog.value?.getOrNull()
        val nowMs = container.ticker.currentTimeMs()
        val freshnessCfg = container.configRepository.freshnessConfig.value
        val effectiveDraft = currentEffectiveDraft(f)
        val stop = effectiveDraft.stopId
        val line = effectiveDraft.lineId
        val entry = stop?.let { container.live.feeds.value[it] }
        val usable = stop?.let { usableArrivals(feedView(entry, nowMs, freshnessCfg)) }.orEmpty()
        val observed = if (catalog != null && stop != null && line != null) {
            lineDestinationsAtStop(catalog, stop, line, usable)
        } else {
            emptyList()
        }
        val verified = if (stop != null && line != null) {
            f.verifiedDestination?.takeIf {
                it.stopId == stop && resolvePublicLine(catalog, stop, it.lineId) == resolvePublicLine(catalog, stop, line)
            }?.destination
        } else {
            null
        }
        val (allowed, resolvedDest) = resolveAllowedDestination(
            requested = destination,
            currentDraftDestination = f.draft.destination,
            observedLiveDestinations = observed,
            verifiedSelection = verified,
            preservedEditDestination = f.preservedEditDestination,
            isEditing = f.editingId != null,
        )
        if (!allowed) return@update f
        val changed = f.draft.destination != resolvedDest
        val nextVerified = if (
            stop != null &&
            line != null &&
            resolvedDest != null &&
            usableNamedDestination(resolvedDest) != null
        ) {
            ScopedDestination(stop, resolvePublicLine(catalog, stop, line), resolvedDest)
        } else {
            null
        }
        f.copy(
            draft = f.draft.copy(destination = resolvedDest),
            verifiedDestination = nextVerified,
            earliestArrivalAtMs = if (changed) null else f.earliestArrivalAtMs,
        )
    }

    fun setMinutes(minutes: Int) {
        val alertsCfg = container.configRepository.alertsConfig.value
        edit { it.copy(minutesAhead = minutes.coerceIn(alertsCfg.minMinutesAhead..alertsCfg.maxMinutesAhead)) }
    }

    fun setMode(mode: AlertMode) = edit { it.withMode(mode) }

    /** Marca los errores visibles y dice si se puede guardar (antes de pedir permisos). */
    fun validateForSave(): Boolean {
        form.update { it.copy(showErrors = true) }
        return validDraft() != null
    }

    fun dismissConflict() = form.update { it.copy(conflict = null) }

    /** Guarda con dedup `(stopId, lineId)`; con [confirmed] actualiza el aviso que ya existía. */
    fun save(confirmed: Boolean = false) {
        val draft = validDraft() ?: return
        val alertsCfg = container.configRepository.alertsConfig.value
        val freshnessCfg = container.configRepository.freshnessConfig.value
        val snapshot = form.value
        if (snapshot.saving || snapshot.saved || snapshot.deletedRule != null) return
        form.update { it.copy(saving = true, conflict = null, saveFailed = false) }
        viewModelScope.launch {
            var rollbackMarker: (() -> Unit)? = null
            try {
                container.settings.ready.first { it }
                val nowMs = container.ticker.currentTimeMs()
                val db = container.database
                val dao = db.alerts()
                withContext(NonCancellable) {
                    val plan = db.withTransaction {
                        val conflict = dao.findByStopAndLine(
                            checkNotNull(draft.stopId),
                            normalizeLine(checkNotNull(draft.lineId)),
                        )?.toDomain()
                        val result = planSave(
                            draft = draft,
                            editingId = snapshot.editingId,
                            conflict = conflict,
                            confirmed = confirmed,
                            newId = UUID.randomUUID().toString(),
                            nowMs = nowMs,
                            config = alertsCfg,
                        )
                        if (result is SavePlan.Write) {
                            val (matchedArrival, _) = resolveAlertTargetArrival(
                                draft = draft,
                                entry = draft.stopId?.let { container.live.feeds.value[it] },
                                requestTarget = requestTarget,
                                requestStopId = requestStopId,
                                earliestArrivalAtMs = snapshot.earliestArrivalAtMs,
                                nowMs = nowMs,
                                freshnessConfig = freshnessCfg,
                            )
                            val previewAtSave = computeAlertTriggerPreview(
                                arrival = matchedArrival,
                                minutesAhead = result.rule.minutesAhead,
                                nowMs = nowMs,
                                config = alertsCfg,
                            )
                            // El motor puede consumir la regla en cuanto Room publique el commit.
                            val previous = container.settings.setExpectedImmediateAlert(
                                alertId = result.rule.id,
                                expectedImmediate = previewAtSave is AlertTriggerPreview.ImmediateOnSave,
                            )
                            rollbackMarker = {
                                container.settings.setExpectedImmediateAlert(result.rule.id, previous)
                            }
                            result.deleteId?.let { dao.delete(it) }
                            val entity = result.rule.copy(earliestArrivalAtMs = snapshot.earliestArrivalAtMs).toEntity()
                            if (result.insert) dao.insert(entity) else dao.update(entity)
                        }
                        result
                    }
                    rollbackMarker = null
                    when (plan) {
                        is SavePlan.NeedsConfirmation ->
                            form.update { it.copy(conflict = ConflictInfo(plan.existing.lineId, plan.existing.stopName)) }
                        is SavePlan.Write -> {
                            plan.deleteId?.let(container.settings::clearExpectedImmediateAlert)
                            container.inAppCoordinator.onSignal(InAppUserSignal.AlertSaved)
                            form.update { it.copy(saved = true) }
                        }
                    }
                }
            } catch (_: SQLiteException) {
                form.update { it.copy(saveFailed = true) }
            } finally {
                rollbackMarker?.invoke()
                form.update { it.copy(saving = false) }
            }
        }
    }

    /** Elimina el aviso en edición; la hoja cierra y ofrece «Deshacer» en el Snackbar. */
    fun delete() {
        val editingId = form.value.editingId ?: return
        if (form.value.saving || form.value.saved || form.value.deletedRule != null) return
        form.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                val deleted = container.database.withTransaction {
                    val dao = container.database.alerts()
                    val existing = dao.findById(editingId)?.toDomain() ?: return@withTransaction null
                    dao.delete(editingId)
                    existing
                }
                if (deleted != null) {
                    container.settings.clearExpectedImmediateAlert(deleted.id)
                    form.update { it.copy(deletedRule = deleted) }
                } else {
                    form.update { it.copy(notFound = true) }
                }
            } catch (_: SQLiteException) {
                form.update { it.copy(saveFailed = true) }
            } finally {
                form.update { it.copy(saving = false) }
            }
        }
    }
}
