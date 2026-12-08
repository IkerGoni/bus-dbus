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
    /** Bloquea la selección automática de diálogo cuando la interfaz o foco no son aptos. */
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

    /**
     * Suprime cualquier presentación automática ya abierta ante navegación externa, cambio de ruta
     * fuera de Inicio o apertura de un bloqueador incompatible. No depende de foco/pausa para no
     * cerrar el propio AlertDialog ni destruir diálogos al rotar o cambiar tema/idioma.
     */
    fun suppressesActiveAutomaticInApp(): Boolean =
        onboardingCompleted != true ||
            permissionDialogActive ||
            alertEditorOpen ||
            homeSearchActive ||
            modalSheetOpen ||
            pendingExternalEntry ||
            route != HOME_ROUTE

    /**
     * Descarta definitivamente una presentación automática solo ante bloqueadores o rutas externas
     * reales, tolerando el instante transitorio (`route == null` / `onboardingCompleted == null`)
     * de montaje inicial del `NavHost` durante una rotación en Inicio.
     */
    fun shouldDiscardActiveAutomaticInApp(): Boolean =
        onboardingCompleted == false ||
            permissionDialogActive ||
            alertEditorOpen ||
            homeSearchActive ||
            modalSheetOpen ||
            pendingExternalEntry ||
            (route != null && route != HOME_ROUTE)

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
    val pendingReviewAttemptMs: Long? = null,
)

/** Presentación activa que renderiza el host único en `AppShell`. */
sealed interface InAppPresentation {
    val isManual: Boolean

    data class Announcement(val config: AnnouncementConfig) : InAppPresentation {
        override val isManual: Boolean get() = false
    }

    data class WhatsNew(val versionCode: Int, val manual: Boolean) : InAppPresentation {
        override val isManual: Boolean get() = manual
    }

    data object RecommendPrompt : InAppPresentation {
        override val isManual: Boolean get() = true
    }
}

/** Envoltorio con identidad única por apertura para proteger callbacks frente a reaperturas. */
data class InAppShowing(
    val id: Long,
    val presentation: InAppPresentation,
)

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
