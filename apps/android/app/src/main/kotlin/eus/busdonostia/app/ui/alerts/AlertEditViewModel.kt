package eus.busdonostia.app.ui.alerts

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.db.toDomain
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DraftError
import eus.busdonostia.app.domain.SavePlan
import eus.busdonostia.app.domain.lineDestinationsAtStop
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.domain.planSave
import eus.busdonostia.app.domain.searchStops
import eus.busdonostia.app.domain.stopByCode
import eus.busdonostia.app.domain.stopLineIds
import eus.busdonostia.app.domain.validateDraft
import eus.busdonostia.app.domain.withMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class AlertEditUiState(
    /** Catálogo aún cargando. */
    val loading: Boolean = true,
    val catalogError: Boolean = false,
    val draft: AlertDraft = AlertDraft(),
    /** Nombre real de la parada (catálogo o API); null si no hay parada elegida. */
    val stopName: String? = null,
    /** Líneas reales de la parada (catálogo + vistas en vivo), en código público. */
    val stopLines: List<String> = emptyList(),
    /** Destinos reales de la línea elegida en esa parada. */
    val destinations: List<String> = emptyList(),
    val errors: List<DraftError> = emptyList(),
    /** Los errores se enseñan tras intentar guardar, no mientras se rellena. */
    val showErrors: Boolean = false,
    /** Otro aviso con la misma (parada, línea): diálogo para actualizarlo. */
    val conflict: ConflictInfo? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val saveFailed: Boolean = false,
    /** Buscador de parada abierto («Cambiar» / «Elegir parada»). */
    val pickingStop: Boolean = false,
    val stopQuery: String = "",
    val stopResults: List<CatalogStop> = emptyList(),
    /** Rango de antelación permitido (`alerts.minMinutesAhead..maxMinutesAhead` de la config). */
    val minutesRange: IntRange = AlertsConfig().let { it.minMinutesAhead..it.maxMinutesAhead },
    /** Caducidad del aviso (`alerts.expirationDays`), para el texto de A06 (A5-10). */
    val expirationDays: Int = AlertsConfig().expirationDays,
    /** Límite de tiempo sonando como alarma (`alerts.alarmTimeoutSec`), para textos de A06. */
    val alarmTimeoutSec: Int = AlertsConfig().alarmTimeoutSec,
) {
    val canSave: Boolean
        get() = !loading && !saving && draft.minutesAhead in minutesRange &&
            hasAlertSelection(draft, stopName, stopLines)
}

internal fun isAdvancePresetSelected(minutesAhead: Int, preset: Int): Boolean = minutesAhead == preset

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

private data class FormState(
    val draft: AlertDraft,
    val showErrors: Boolean,
    val conflict: ConflictInfo?,
    val saving: Boolean,
    val saved: Boolean,
    val saveFailed: Boolean,
    val pickingStop: Boolean,
    val stopQuery: String,
)

/** Borrador y persistencia compartidos por el editor completo y la hoja de llegadas. */
class AlertEditViewModel(
    private val container: AppContainer,
    stopId: String?,
    lineId: String?,
    destination: String?,
    initialMinutesAhead: Int = AlertDraft().minutesAhead,
    private val earliestArrivalAtMs: Long? = null,
) : ViewModel() {
    private val form = MutableStateFlow(
        FormState(
            draft = AlertDraft(
                stopId = stopId?.takeIf { it.isNotBlank() },
                lineId = lineId?.takeIf { it.isNotBlank() }?.let(::normalizeLine),
                destination = destination?.takeIf { it.isNotBlank() },
                minutesAhead = initialMinutesAhead.coerceIn(
                    container.configRepository.alertsConfig.value.let { it.minMinutesAhead..it.maxMinutesAhead },
                ),
            ),
            showErrors = false,
            conflict = null,
            saving = false,
            saved = false,
            saveFailed = false,
            pickingStop = false,
            stopQuery = "",
        ),
    )

    val state: StateFlow<AlertEditUiState> = combine(
        form,
        container.catalog,
        container.live.feeds,
        container.configRepository.config,
    ) { f, catalogResult, feeds, cfg ->
        val catalog = catalogResult?.getOrNull()
        val draft = f.draft
        if (catalogResult == null) return@combine AlertEditUiState()
        if (catalog == null) return@combine AlertEditUiState(loading = false, catalogError = true)
        val stop = draft.stopId
        val arrivals = stop?.let { feeds[it]?.lastValid?.arrivals }.orEmpty()
        val resolved = withStopName(draft, catalog, stop?.let { feeds[it]?.lastValid?.stopName })
        AlertEditUiState(
            loading = false,
            draft = draft,
            stopName = resolved.stopName,
            stopLines = stop?.let { stopLineIds(catalog, it, arrivals) }.orEmpty(),
            destinations = if (stop != null && draft.lineId != null) {
                lineDestinationsAtStop(catalog, stop, checkNotNull(draft.lineId), arrivals)
            } else {
                emptyList()
            },
            errors = validateDraft(resolved, cfg.alerts),
            showErrors = f.showErrors,
            conflict = f.conflict,
            saving = f.saving,
            saved = f.saved,
            saveFailed = f.saveFailed,
            pickingStop = f.pickingStop,
            stopQuery = f.stopQuery,
            stopResults = if (f.pickingStop) searchStops(catalog, f.stopQuery, limit = cfg.uiLimits.searchStopsLimit) else emptyList(),
            minutesRange = cfg.alerts.minMinutesAhead..cfg.alerts.maxMinutesAhead,
            expirationDays = cfg.alerts.expirationDays,
            alarmTimeoutSec = cfg.alerts.alarmTimeoutSec,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), AlertEditUiState())

    init {
        stopId?.takeIf { it.isNotBlank() }?.let(::ensureLive)
    }

    /** Nombre real de la parada: el del catálogo; si no está, el de la API; si no, el guardado. */
    private fun withStopName(draft: AlertDraft, catalog: Catalog?, liveName: String?): AlertDraft {
        val stop = draft.stopId ?: return draft
        val name = catalog?.stopByCode(stop)?.desc ?: liveName ?: draft.stopName
        return draft.copy(stopName = name)
    }

    private fun validDraft(): AlertDraft? {
        val draft = form.value.draft
        val stopId = draft.stopId ?: return null
        val catalog = container.catalog.value?.getOrNull() ?: return null
        val feed = container.live.feeds.value[stopId]?.lastValid
        val resolved = withStopName(draft, catalog, feed?.stopName)
        val stopLines = stopLineIds(catalog, stopId, feed?.arrivals.orEmpty())
        val cfg = container.configRepository.alertsConfig.value
        return resolved.takeIf {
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

    fun closeStopPicker() = form.update { it.copy(pickingStop = false) }

    fun onStopQuery(query: String) = form.update { it.copy(stopQuery = query) }

    fun selectStop(stop: CatalogStop) {
        val catalog = container.catalog.value?.getOrNull()
        edit { d ->
            val keepLine = d.lineId?.takeIf { line ->
                catalog != null && stopLineIds(catalog, stop.cod, emptyList()).any { normalizeLine(it) == line }
            }
            d.copy(stopId = stop.cod, stopName = stop.desc, lineId = keepLine, destination = null)
        }
        form.update { it.copy(pickingStop = false) }
        ensureLive(stop.cod)
    }

    fun selectLine(lineId: String) = edit { it.copy(lineId = normalizeLine(lineId), destination = null) }

    fun selectDestination(destination: String?) = edit { it.copy(destination = destination) }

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
        if (form.value.saving || form.value.saved) return
        form.update { it.copy(saving = true, conflict = null, saveFailed = false) }
        viewModelScope.launch {
            try {
                val db = container.database
                val dao = db.alerts()
                val plan = db.withTransaction {
                    val conflict = dao.findByStopAndLine(
                        checkNotNull(draft.stopId),
                        normalizeLine(checkNotNull(draft.lineId)),
                    )?.toDomain()
                    val result = planSave(draft, null, conflict, confirmed, UUID.randomUUID().toString(), System.currentTimeMillis(), alertsCfg)
                    if (result is SavePlan.Write) {
                        val entity = result.rule.copy(earliestArrivalAtMs = earliestArrivalAtMs).toEntity()
                        if (result.insert) dao.insert(entity) else dao.update(entity)
                    }
                    result
                }
                when (plan) {
                    is SavePlan.NeedsConfirmation ->
                        form.update { it.copy(conflict = ConflictInfo(plan.existing.lineId, plan.existing.stopName)) }
                    is SavePlan.Write -> form.update { it.copy(saved = true) }
                }
            } catch (_: SQLiteException) {
                form.update { it.copy(saveFailed = true) }
            } finally {
                form.update { it.copy(saving = false) }
            }
        }
    }
}
