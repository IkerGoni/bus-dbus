package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.AnnouncementConfig
import kotlinx.serialization.Serializable

/** Origen de la instalación/versión actual respecto al histórico persistido. */
enum class InstallOrigin {
    UPGRADE,
    SAME,
    DOWNGRADE,
    CLEAN_OR_AMBIGUOUS,
}

/** Origen de entrada de la Activity al abrir o reactivarse. */
enum class EntrySource {
    NORMAL,
    DEEP_LINK,
    NOTIFICATION,
}

/** Estado observable de la interfaz anfitriona para exclusión mutua y animación estacional. */
data class HostUiContext(
    val route: String?,
    val onboardingCompleted: Boolean?,
    val isWindowFocused: Boolean,
    val isActivityResumed: Boolean,
    val permissionDialogActive: Boolean,
    val alertEditorOpen: Boolean,
    val homeSearchActive: Boolean,
    val modalSheetOpen: Boolean,
    val pendingExternalEntry: Boolean,
) {
    /** Solo permite mensajes automáticos en Inicio activo y libre de flujos críticos. */
    fun blocksAutomaticInApp(): Boolean =
        onboardingCompleted != true ||
            !isWindowFocused ||
            !isActivityResumed ||
            permissionDialogActive ||
            alertEditorOpen ||
            homeSearchActive ||
            modalSheetOpen ||
            pendingExternalEntry ||
            route != HOME_ROUTE

    /** Cancela o impide la ráfaga estacional fuera de Inicio o con overlays activos. */
    fun blocksSeasonalAnimation(): Boolean =
        onboardingCompleted != true ||
            !isWindowFocused ||
            !isActivityResumed ||
            permissionDialogActive ||
            alertEditorOpen ||
            homeSearchActive ||
            modalSheetOpen ||
            pendingExternalEntry ||
            route != HOME_ROUTE

    companion object {
        const val HOME_ROUTE = "home"
    }
}

/** Marcador durable de comunicado consumido por clave `(id, revision)` y fecha límite. */
@Serializable
data class ConsumedAnnouncementMarker(
    val id: String,
    val revision: Int,
    val endEpochMs: Long,
)

/** Estado durable de mensajería in-app en almacenamiento privado del dispositivo. */
@Serializable
data class InAppPersistedState(
    val lastSeenVersionCode: Int? = null,
    val lastWhatsNewVersionCode: Int? = null,
    val pendingWhatsNewVersionCode: Int? = null,
    val consumedAnnouncements: List<ConsumedAnnouncementMarker> = emptyList(),
    val activeArrivalDayKeys: Set<String> = emptySet(),
    val lastReviewAttemptMs: Long? = null,
)

/** Presentación activa que renderiza el host único en `AppShell`. */
sealed interface InAppPresentation {
    data class Announcement(val config: AnnouncementConfig) : InAppPresentation
    data class WhatsNew(val versionCode: Int, val manual: Boolean) : InAppPresentation
    data object RecommendPrompt : InAppPresentation
}

/** Candidato automático elegible dentro de una sesión de primer plano. */
sealed interface AutomaticCandidate {
    data class Announcement(val config: AnnouncementConfig) : AutomaticCandidate
    data class WhatsNew(val versionCode: Int) : AutomaticCandidate
    data object Review : AutomaticCandidate
}

/** Peticiones manuales disparadas desde Ajustes (no sujetas a cupo ni ruta `home`). */
sealed interface ManualInAppRequest {
    data object WhatsNew : ManualInAppRequest
    data object RecommendPrompt : ManualInAppRequest
}

/** Señales tipadas emitidas por pantallas/acciones del usuario sin abrir diálogos directamente. */
sealed interface InAppUserSignal {
    data class ArrivalsVisible(val localDateKey: String) : InAppUserSignal
    data object FavoriteSaved : InAppUserSignal
    data object AlertSaved : InAppUserSignal
}

/** Eventos de telemetría local (QA) emitidos por el coordinador sin IDs ni PII. */
enum class InAppTelemetryEvent {
    ARRIVALS_LOADED,
    FAVORITE_SAVED,
    ALERT_SAVED,
    IN_APP_SHOWN,
    IN_APP_DISMISSED,
    REVIEW_ATTEMPTED,
    SHARE_SHEET_OPENED,
}

/** Resultado tipado de un intento de flujo de valoración in-app. */
sealed interface ReviewLaunchResult {
    data object Launched : ReviewLaunchResult
    data object QuotaSkipped : ReviewLaunchResult
    data object Unavailable : ReviewLaunchResult
    data class Failed(val reason: String? = null) : ReviewLaunchResult
}
