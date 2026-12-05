package eus.busdonostia.app.data.diagnostics

import eus.busdonostia.app.domain.inapp.InAppTelemetryEvent

/** Hitos de diagnóstico QA locales sin identificadores ni texto libre. */
enum class QaMilestone {
    ARRIVALS_LOADED,
    FAVORITE_SAVED,
    ALERT_SAVED,
    IN_APP_SHOWN,
    IN_APP_DISMISSED,
    REVIEW_ATTEMPTED,
    SHARE_SHEET_OPENED,
}

fun InAppTelemetryEvent.toQaMilestone(): QaMilestone = when (this) {
    InAppTelemetryEvent.ARRIVALS_LOADED -> QaMilestone.ARRIVALS_LOADED
    InAppTelemetryEvent.FAVORITE_SAVED -> QaMilestone.FAVORITE_SAVED
    InAppTelemetryEvent.ALERT_SAVED -> QaMilestone.ALERT_SAVED
    InAppTelemetryEvent.IN_APP_SHOWN -> QaMilestone.IN_APP_SHOWN
    InAppTelemetryEvent.IN_APP_DISMISSED -> QaMilestone.IN_APP_DISMISSED
    InAppTelemetryEvent.REVIEW_ATTEMPTED -> QaMilestone.REVIEW_ATTEMPTED
    InAppTelemetryEvent.SHARE_SHEET_OPENED -> QaMilestone.SHARE_SHEET_OPENED
}

/** Acumulador de hitos QA separado entre `debug` (activo en memoria) y `release` (no-op). */
interface QaDiagnosticsTracker {
    fun record(milestone: QaMilestone)
    fun snapshot(): Map<QaMilestone, Int>
    fun reset()
}
