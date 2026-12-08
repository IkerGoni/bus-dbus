package eus.busdonostia.app.domain

import kotlinx.serialization.Serializable

@Serializable
data class AdaptivePollTier(
    val minGapMin: Int,
    val delaySec: Int,
)

@Serializable
data class PollingConfig(
    val uiTickerSec: Int = 30,
    val foregroundVisibleSec: Int = 30,
    val baseBackgroundSec: Int = 30,
    val noServiceOrErrorMultiplier: Int = 2,
    /** Tras estos minutos seguidos sin servicio o con errores en todas las paradas, el motor se para y lo notifica. */
    val noServiceStopMin: Int = 60,
    /** Margen para no repetir una consulta que la UI acaba de hacer (sondeo de 30 s con algo de retraso). */
    val fetchSlackSec: Int = 5,
    val adaptiveTiers: List<AdaptivePollTier> = listOf(
        AdaptivePollTier(minGapMin = 31, delaySec = 600),
        AdaptivePollTier(minGapMin = 15, delaySec = 240),
        AdaptivePollTier(minGapMin = 8, delaySec = 60),
        AdaptivePollTier(minGapMin = 0, delaySec = 30),
    ),
)

@Serializable
data class FreshnessConfig(
    val freshMaxSec: Int = 45,
    val staleMaxSec: Int = 90,
    val liveFeedHistorySize: Int = 3,
    /** Tolerancia máxima (en minutos) entre `hora` de Dbus y `fetchedAtMs + minutesAtFetch`. */
    val clockDriftMaxMinutes: Int = 5,
    /** Zona horaria IANA de las horas `HH:mm` emitidas por Dbus. */
    val clockTimeZoneId: String = "Europe/Madrid",
)

@Serializable
data class AlertsConfig(
    val triggerBufferSec: Int = 0,
    val expirationDays: Int = 7,
    val minMinutesAhead: Int = 1,
    val maxMinutesAhead: Int = 60,
    val maxBadgeCount: Int = 9,
    /**
     * Tope de vigilancia continua (A5-09): pasado este tiempo desde que se guardó el aviso
     * sin un bus que coincida, el motor deja de vigilarlo, lo notifica y lo elimina.
     * Evita sondear hasta 7 días una línea que no aparece (p. ej. de noche).
     */
    val maxWatchHours: Int = 3,
    /** Tiempo máximo que suena un aviso en modo alarma; pasado, se silencia solo. */
    val alarmTimeoutSec: Int = 60,
    /** Presets rápidos tonales en la hoja de aviso. */
    val quickPresetMinutes: List<Int> = listOf(5, 10, 15),
    val sliderFineMaxMinutes: Int = 15,
    val sliderCoarseStartMinutes: Int = 20,
    val sliderCoarseStepMinutes: Int = 5,
    /** Antelación inicial propuesta para llegadas accionables (< 60 min). */
    val defaultActionableMinutesAhead: Int = 5,
    /** Antelación inicial propuesta para llegadas lejanas (>= 60 min). */
    val defaultDistantMinutesAhead: Int = 10,
    /** Margen mínimo respecto a la ETA al calcular la antelación inicial propuesta. */
    val initialAdvanceMarginMinutes: Int = 2,
    /**
     * Minutos mínimos de retraso en un disparo real respecto a `minutesAhead` para reactivar
     * el banner de optimización de batería (excluyendo disparos inmediatos previstos al guardar).
     */
    val batteryLateTriggerMinMinutes: Int = 1,
)

@Serializable
data class ArrivalDisplayConfig(
    /** Llegadas con <= estos minutos se presentan como «Llegando». */
    val arrivingMaxMin: Int = 1,
    /** Umbral mínimo en minutos para considerar una llegada accionable (aviso / horizonte). */
    val actionableMin: Int = 5,
)

@Serializable
data class GeoConfig(
    val walkingSpeedKmh: Double = 4.8,
    /** Factor de recorrido urbano sobre distancia en línea recta. */
    val routeFactor: Double = 1.3,
    /** Distancia máxima en metros para calcular y mostrar minutos a pie estimados. */
    val maxWalkMeters: Int = 2_000,
    /** Distancia independiente a partir de la cual se muestra el aviso de fuera de red Dbus. */
    val outOfNetworkMeters: Int = 5_000,
    /** Tope máximo de minutos a pie para mostrar estimación (debe cubrir `maxWalkMeters`). */
    val maxWalkMinutes: Int = 40,
    /** Antigüedad máxima de la última posición del sistema para usarla como atajo. */
    val lastKnownMaxAgeSec: Int = 120,
    /** Espera máxima por proveedor antes de probar el siguiente. */
    val locationTimeoutSec: Int = 10,
)

@Serializable
data class UiLimitsConfig(
    val homeFavoriteMaxArrivals: Int = 3,
    val homeExpandedFavoritesMax: Int = 3,
    val homeSearchLimit: Int = 6,
    val searchStopsLimit: Int = 50,
    val nearbyStopsLimit: Int = 10,
    /**
     * Paradas cercanas que sugiere Inicio con ubicación y sin favoritas. Rango válido 1–2
     * (contrato «1–2 paradas más cercanas»); distinto de [nearbyStopsLimit], que topea la pestaña Cercanas.
     */
    val homeNearbyStopsLimit: Int = 1,
    /** Paradas recientes que se conservan (A02 · Recientes). */
    val recentStopsLimit: Int = 10,
)

@Serializable
enum class InAppActionDestination {
    NONE,
    HOME,
    ALERTS,
    SETTINGS,
}

@Serializable
data class LocalizedCopyEntry(
    val title: String,
    val body: String,
)

@Serializable
data class LocalizedInAppCopy(
    val es: LocalizedCopyEntry,
    val eu: LocalizedCopyEntry,
    val en: LocalizedCopyEntry,
)

@Serializable
data class WhatsNewConfig(
    val enabled: Boolean = true,
)

@Serializable
data class AnnouncementConfig(
    val id: String,
    val revision: Int = 1,
    val enabled: Boolean = false,
    val minVersionCode: Int = 1,
    val maxVersionCode: Int? = null,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val templateId: String? = null,
    val localizedCopy: LocalizedInAppCopy? = null,
    val actionDestination: InAppActionDestination = InAppActionDestination.NONE,
)

@Serializable
data class ReviewPromptConfig(
    val enabled: Boolean = false,
    val minDistinctDays: Int = 3,
    val cooldownDays: Int = 120,
)

@Serializable
data class InAppMessagingConfig(
    val whatsNew: WhatsNewConfig = WhatsNewConfig(),
    val announcement: AnnouncementConfig? = null,
    val announcements: List<AnnouncementConfig> = emptyList(),
    val review: ReviewPromptConfig = ReviewPromptConfig(),
) {
    /** Lista unificada de comunicados (campaña única heredada + lista extensible por datos). */
    fun allAnnouncements(): List<AnnouncementConfig> = buildList {
        announcement?.let(::add)
        addAll(announcements)
    }
}

@Serializable
data class SeasonalConfig(
    val enabled: Boolean = false,
    val effectId: String = "snow",
    val startDate: String = "2026-12-25",
    val endDate: String = "2026-12-26",
    val timeZoneId: String = "Europe/Madrid",
)
