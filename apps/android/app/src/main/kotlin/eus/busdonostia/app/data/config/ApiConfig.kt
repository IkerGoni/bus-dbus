package eus.busdonostia.app.data.config

import eus.busdonostia.app.data.Warn
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.GeoConfig
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.PollingConfig
import eus.busdonostia.app.domain.SeasonalConfig
import eus.busdonostia.app.domain.UiLimitsConfig
import eus.busdonostia.app.domain.walkMinutes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.LocalDate
import java.time.ZoneId

/**
 * Configuración operativa y de la API de Dbus (ADR 009 § Configuración remota, `schemaVersion` 2).
 * La copia por defecto va en `assets/config.json`.
 */
@Serializable
data class ApiConfig(
    val schemaVersion: Int,
    val apiBaseUrl: String,
    val endpoints: Endpoints,
    val params: Params,
    val headers: Map<String, String> = emptyMap(),
    val pollIntervalSec: Int = 30,
    val connectTimeoutSec: Int = 10,
    val callTimeoutSec: Int = 15,
    val remoteConfigCacheHours: Int = 12,
    val remoteConfigTimeoutSec: Int = 5,
    val polling: PollingConfig = PollingConfig(),
    val freshness: FreshnessConfig = FreshnessConfig(),
    val alerts: AlertsConfig = AlertsConfig(),
    val arrivalDisplay: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    val geo: GeoConfig = GeoConfig(),
    val uiLimits: UiLimitsConfig = UiLimitsConfig(),
    val inAppMessaging: InAppMessagingConfig = InAppMessagingConfig(),
    val seasonal: SeasonalConfig = SeasonalConfig(),
    val minAppVersion: Int = 1,
    val notice: Notice? = null,
) {
    @Serializable
    data class Endpoints(val tiemposParada: String)

    @Serializable
    data class Params(
        val stopCode: String,
        val language: String,
    )

    /** Aviso de incidencia opcional, en los dos idiomas de la app. */
    @Serializable
    data class Notice(val es: String, val eu: String)

    companion object {
        const val SCHEMA_VERSION = 2
        const val MIN_POLL_INTERVAL_SEC = 20
        const val MAX_POLL_INTERVAL_SEC = 300
        private const val MAX_ANNOUNCEMENT_ID_LENGTH = 64
        private const val MAX_ANNOUNCEMENT_TITLE_LENGTH = 120
        private const val MAX_ANNOUNCEMENT_BODY_LENGTH = 600

        /** Único host al que se permite HTTP (también en `network_security_config.xml`). */
        const val CLEARTEXT_HOST = "app.dbus.eus"

        val ALLOWED_API_HOSTS = setOf(CLEARTEXT_HOST)

        val ALLOWED_HEADERS = setOf("accept", "accept-language", "user-agent", "referer", "origin", "x-requested-with")

        val ALLOWED_ANNOUNCEMENT_TEMPLATES = setOf("service_notice", "general_notice")

        val ALLOWED_SEASONAL_EFFECTS = setOf("snow")

        private val json = Json { ignoreUnknownKeys = true }

        /** Config base en memoria para arrancar sin I/O en el Main Thread antes de leer `assets/config.json`. */
        fun default(): ApiConfig = ApiConfig(
            schemaVersion = SCHEMA_VERSION,
            apiBaseUrl = "http://$CLEARTEXT_HOST/SSIIMovilWSv2/ws/cons",
            endpoints = Endpoints("/tiemposParada"),
            params = Params(stopCode = "codParada", language = "idioma"),
        )

        /** Parsea y valida con aislamiento por sección opcional (`inAppMessaging`, `seasonal`). */
        fun parse(text: String): ApiConfig? = parseSectionAware(text, fallback = default())

        /**
         * Parsea texto JSON validando el núcleo de transporte de forma estricta y aislando las
         * secciones opcionales `inAppMessaging` y `seasonal` frente a [fallback].
         */
        fun parseSectionAware(
            text: String,
            fallback: ApiConfig = default(),
            allowedHosts: Set<String> = ALLOWED_API_HOSTS,
            onSectionWarning: Warn = { _, _ -> },
        ): ApiConfig? {
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            return parseSectionAware(
                root = root,
                fallback = fallback,
                allowedHosts = allowedHosts,
                onSectionWarning = onSectionWarning,
            )
        }

        /**
         * Parsea un [JsonObject] validando el núcleo de transporte de forma estricta y aislando las
         * secciones opcionales `inAppMessaging` y `seasonal` frente a [fallback].
         */
        fun parseSectionAware(
            root: JsonObject,
            fallback: ApiConfig = default(),
            allowedHosts: Set<String> = ALLOWED_API_HOSTS,
            onSectionWarning: Warn = { _, _ -> },
        ): ApiConfig? {
            val coreJson = JsonObject(root.filterKeys { it != "inAppMessaging" && it != "seasonal" })
            val core = runCatching { json.decodeFromJsonElement(serializer(), coreJson) }.getOrNull()
                ?.takeIf { it.validateCore(allowedHosts).isEmpty() }
                ?: return null

            val resolvedInApp = decodeOptionalSection(
                root = root,
                key = "inAppMessaging",
                fallback = fallback.inAppMessaging,
                decode = { element -> json.decodeFromJsonElement(InAppMessagingConfig.serializer(), element) },
                validate = ::validateInAppMessaging,
                onSectionWarning = onSectionWarning,
            )
            val resolvedSeasonal = decodeOptionalSection(
                root = root,
                key = "seasonal",
                fallback = fallback.seasonal,
                decode = { element -> json.decodeFromJsonElement(SeasonalConfig.serializer(), element) },
                validate = ::validateSeasonal,
                onSectionWarning = onSectionWarning,
            )
            return core.copy(inAppMessaging = resolvedInApp, seasonal = resolvedSeasonal)
        }

        private inline fun <T> decodeOptionalSection(
            root: JsonObject,
            key: String,
            fallback: T,
            decode: (JsonElement) -> T,
            validate: (T) -> List<String>,
            onSectionWarning: Warn,
        ): T {
            val element = root[key] ?: return fallback
            val decoded = try {
                decode(element)
            } catch (e: Exception) {
                onSectionWarning("sección $key inválida; se usan defaults", e)
                return fallback
            }
            val errors = validate(decoded)
            if (errors.isNotEmpty()) {
                onSectionWarning(
                    "sección $key fuera de rango; se usan defaults",
                    IllegalArgumentException(errors.joinToString()),
                )
                return fallback
            }
            return decoded
        }

        fun validateInAppMessaging(cfg: InAppMessagingConfig): List<String> = buildList {
            if (cfg.review.minDistinctDays !in 1..30) add("inAppMessaging.review.minDistinctDays fuera de rango")
            if (cfg.review.cooldownDays !in 1..365) add("inAppMessaging.review.cooldownDays fuera de rango")
            cfg.allAnnouncements().forEach { addAll(validateAnnouncement(it)) }
        }

        private fun validateAnnouncement(announcement: AnnouncementConfig): List<String> = buildList {
            if (announcement.id.isBlank() || announcement.id.length > MAX_ANNOUNCEMENT_ID_LENGTH) {
                add("inAppMessaging.announcement.id inválido")
            }
            if (announcement.revision < 1) add("inAppMessaging.announcement.revision < 1")
            if (announcement.minVersionCode < 1) add("inAppMessaging.announcement.minVersionCode < 1")
            if (announcement.maxVersionCode != null && announcement.maxVersionCode < announcement.minVersionCode) {
                add("inAppMessaging.announcement.maxVersionCode < minVersionCode")
            }
            if (announcement.startEpochMs < 0L || announcement.endEpochMs <= announcement.startEpochMs) {
                add("inAppMessaging.announcement ventana temporal inválida")
            }
            if (announcement.templateId != null && announcement.templateId !in ALLOWED_ANNOUNCEMENT_TEMPLATES) {
                add("inAppMessaging.announcement.templateId no permitido")
            }
            if (announcement.localizedCopy == null && announcement.templateId == null) {
                add("inAppMessaging.announcement sin contenido localizado ni plantilla")
            }
            announcement.localizedCopy?.let { copy ->
                addAll(validateCopyEntry("es", copy.es))
                addAll(validateCopyEntry("eu", copy.eu))
                addAll(validateCopyEntry("en", copy.en))
            }
        }

        private fun validateCopyEntry(locale: String, entry: LocalizedCopyEntry): List<String> = buildList {
            val title = entry.title.trim()
            val body = entry.body.trim()
            if (title.isEmpty() || title.length > MAX_ANNOUNCEMENT_TITLE_LENGTH) {
                add("inAppMessaging.announcement.localizedCopy.$locale.title inválido")
            }
            if (body.isEmpty() || body.length > MAX_ANNOUNCEMENT_BODY_LENGTH) {
                add("inAppMessaging.announcement.localizedCopy.$locale.body inválido")
            }
            if (entry.title.any { it.isISOControl() }) {
                add("inAppMessaging.announcement.localizedCopy.$locale.title contiene caracteres de control")
            }
            if (entry.body.any { it.isISOControl() && it != '\n' }) {
                add("inAppMessaging.announcement.localizedCopy.$locale.body contiene caracteres de control")
            }
        }

        fun validateSeasonal(cfg: SeasonalConfig): List<String> = buildList {
            if (cfg.effectId !in ALLOWED_SEASONAL_EFFECTS) add("seasonal.effectId no permitido")
            if (cfg.timeZoneId.isBlank() || runCatching { ZoneId.of(cfg.timeZoneId) }.isFailure) {
                add("seasonal.timeZoneId inválido")
            }
            val start = runCatching { LocalDate.parse(cfg.startDate) }.getOrNull()
            val end = runCatching { LocalDate.parse(cfg.endDate) }.getOrNull()
            if (start == null || end == null || !end.isAfter(start)) {
                add("seasonal rango de fechas inválido")
            }
        }
    }

    /** Errores de esquema y rangos del núcleo (transporte, frescura, avisos, geo, límites UI). */
    fun validateCore(allowedHosts: Set<String> = ALLOWED_API_HOSTS): List<String> = buildList {
        if (schemaVersion != SCHEMA_VERSION) add("schemaVersion $schemaVersion no soportado")
        val base = apiBaseUrl.toHttpUrlOrNull()
        when {
            base == null -> add("apiBaseUrl inválida")
            base.host !in allowedHosts -> add("apiBaseUrl: host ${base.host} no permitido")
            !base.isHttps && base.host != CLEARTEXT_HOST -> add("apiBaseUrl HTTP solo para $CLEARTEXT_HOST")
        }
        if (!endpoints.tiemposParada.startsWith("/")) add("endpoints.tiemposParada debe empezar por /")
        if (params.stopCode.isBlank() || params.language.isBlank()) add("params vacíos")
        if (headers.keys.any { it.isBlank() }) add("cabecera sin nombre")
        headers.keys.filter { it.isNotBlank() && it.lowercase() !in ALLOWED_HEADERS }.forEach { add("cabecera $it no permitida") }
        if (headers.values.any { v -> v.any { it == '\r' || it == '\n' } }) add("cabecera con salto de línea")
        if (pollIntervalSec !in MIN_POLL_INTERVAL_SEC..MAX_POLL_INTERVAL_SEC) add("pollIntervalSec fuera de rango")
        if (connectTimeoutSec !in 1..60) add("connectTimeoutSec fuera de rango")
        if (callTimeoutSec !in 1..60) add("callTimeoutSec fuera de rango")
        if (remoteConfigCacheHours !in 1..168) add("remoteConfigCacheHours fuera de rango")
        if (remoteConfigTimeoutSec !in 1..30) add("remoteConfigTimeoutSec fuera de rango")

        if (polling.uiTickerSec !in 5..120) add("polling.uiTickerSec fuera de rango")
        if (polling.foregroundVisibleSec !in 15..120) add("polling.foregroundVisibleSec fuera de rango")
        if (polling.baseBackgroundSec !in 15..120) add("polling.baseBackgroundSec fuera de rango")
        if (polling.noServiceOrErrorMultiplier !in 1..10) add("polling.noServiceOrErrorMultiplier fuera de rango")
        if (polling.noServiceStopMin !in 5..360) add("polling.noServiceStopMin fuera de rango")
        if (polling.fetchSlackSec !in 0..30) add("polling.fetchSlackSec fuera de rango")
        if (polling.adaptiveTiers.isEmpty()) {
            add("polling.adaptiveTiers vacío")
        } else {
            if (polling.adaptiveTiers.any { it.delaySec < 15 || it.minGapMin < 0 }) {
                add("polling.adaptiveTiers con valores fuera de rango")
            }
            val strictlyDescending = polling.adaptiveTiers
                .zipWithNext()
                .all { (prev, next) -> prev.minGapMin > next.minGapMin }
            if (!strictlyDescending) {
                add("polling.adaptiveTiers debe estar ordenado descendentemente por minGapMin")
            }
        }

        if (freshness.freshMaxSec < 10 || freshness.staleMaxSec <= freshness.freshMaxSec) {
            add("freshness umbrales inválidos")
        }
        if (freshness.liveFeedHistorySize !in 1..20) add("freshness.liveFeedHistorySize fuera de rango")
        if (freshness.clockDriftMaxMinutes !in 0..60) add("freshness.clockDriftMaxMinutes fuera de rango")
        if (freshness.clockTimeZoneId.isBlank() || runCatching { ZoneId.of(freshness.clockTimeZoneId) }.isFailure) {
            add("freshness.clockTimeZoneId inválido")
        }

        if (alerts.triggerBufferSec !in 0..120) add("alerts.triggerBufferSec fuera de rango")
        if (alerts.expirationDays !in 1..30) add("alerts.expirationDays fuera de rango")
        if (alerts.minMinutesAhead < 1 || alerts.minMinutesAhead >= alerts.maxMinutesAhead || alerts.maxMinutesAhead > 120) {
            add("alerts rango minutesAhead inválido")
        }
        if (alerts.maxBadgeCount !in 1..99) add("alerts.maxBadgeCount fuera de rango")
        if (alerts.maxWatchHours !in 1..24) add("alerts.maxWatchHours fuera de rango")
        if (alerts.alarmTimeoutSec !in 10..300) add("alerts.alarmTimeoutSec fuera de rango")
        if (alerts.sliderFineMaxMinutes !in 1..60 ||
            alerts.sliderCoarseStartMinutes !in (alerts.sliderFineMaxMinutes + 1)..60 ||
            alerts.sliderCoarseStepMinutes !in 1..60
        ) add("alerts.slider fuera de rango")
        if (alerts.quickPresetMinutes.isEmpty() || alerts.quickPresetMinutes.size > 6) {
            add("alerts.quickPresetMinutes tamaño inválido")
        } else {
            val presetsInRange = alerts.quickPresetMinutes.all { it in alerts.minMinutesAhead..alerts.maxMinutesAhead }
            val strictlyAscending = alerts.quickPresetMinutes.zipWithNext().all { (prev, next) -> prev < next }
            if (!presetsInRange || !strictlyAscending) {
                add("alerts.quickPresetMinutes inválidos")
            }
        }
        if (alerts.defaultActionableMinutesAhead !in alerts.minMinutesAhead..alerts.maxMinutesAhead) {
            add("alerts.defaultActionableMinutesAhead fuera de rango")
        }
        if (alerts.defaultDistantMinutesAhead !in alerts.minMinutesAhead..alerts.maxMinutesAhead) {
            add("alerts.defaultDistantMinutesAhead fuera de rango")
        }
        if (alerts.initialAdvanceMarginMinutes !in 0..15) {
            add("alerts.initialAdvanceMarginMinutes fuera de rango")
        }
        if (alerts.batteryLateTriggerMinMinutes !in 1..30) {
            add("alerts.batteryLateTriggerMinMinutes fuera de rango")
        }

        if (arrivalDisplay.arrivingMaxMin !in 0..10) {
            add("arrivalDisplay.arrivingMaxMin fuera de rango")
        }
        if (arrivalDisplay.actionableMin !in (arrivalDisplay.arrivingMaxMin + 1)..30) {
            add("arrivalDisplay.actionableMin fuera de rango")
        }

        val validWalkInputs = geo.walkingSpeedKmh in 1.0..15.0 &&
            geo.routeFactor.isFinite() && geo.routeFactor in 1.0..3.0 &&
            geo.maxWalkMeters in 200..10_000
        if (geo.walkingSpeedKmh !in 1.0..15.0) add("geo.walkingSpeedKmh fuera de rango")
        if (!geo.routeFactor.isFinite() || geo.routeFactor !in 1.0..3.0) add("geo.routeFactor fuera de rango")
        if (geo.maxWalkMeters !in 200..10_000) add("geo.maxWalkMeters fuera de rango")
        if (geo.outOfNetworkMeters !in 1_000..50_000) add("geo.outOfNetworkMeters fuera de rango")
        if (geo.maxWalkMinutes !in 5..120 ||
            (validWalkInputs && geo.maxWalkMinutes < walkMinutes(geo.maxWalkMeters.toLong(), geo))
        ) {
            add("geo.maxWalkMinutes fuera de rango")
        }
        if (geo.lastKnownMaxAgeSec !in 10..600) add("geo.lastKnownMaxAgeSec fuera de rango")
        if (geo.locationTimeoutSec !in 1..60) add("geo.locationTimeoutSec fuera de rango")
        if (uiLimits.homeFavoriteMaxArrivals !in 1..20) add("uiLimits.homeFavoriteMaxArrivals fuera de rango")
        if (uiLimits.homeExpandedFavoritesMax !in 1..20) add("uiLimits.homeExpandedFavoritesMax fuera de rango")
        if (uiLimits.homeSearchLimit !in 1..50) add("uiLimits.homeSearchLimit fuera de rango")
        if (uiLimits.searchStopsLimit !in 1..200) add("uiLimits.searchStopsLimit fuera de rango")
        if (uiLimits.nearbyStopsLimit !in 1..50) add("uiLimits.nearbyStopsLimit fuera de rango")
        if (uiLimits.homeNearbyStopsLimit !in 1..2) add("uiLimits.homeNearbyStopsLimit fuera de rango")
        if (uiLimits.recentStopsLimit !in 1..50) add("uiLimits.recentStopsLimit fuera de rango")

        if (minAppVersion < 1) add("minAppVersion < 1")
        if (notice != null && (notice.es.isBlank() || notice.eu.isBlank())) add("notice incompleto")
    }

    /** Errores de esquema y rangos (núcleo + secciones opcionales); vacío = válida. */
    fun validate(allowedHosts: Set<String> = ALLOWED_API_HOSTS): List<String> =
        validateCore(allowedHosts) + validateInAppMessaging(inAppMessaging) + validateSeasonal(seasonal)
}
