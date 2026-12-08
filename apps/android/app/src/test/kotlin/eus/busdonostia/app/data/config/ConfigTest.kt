package eus.busdonostia.app.data.config

import eus.busdonostia.app.TestData
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConfigTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer().apply { start() }

    @After
    fun tearDown() = server.shutdown()

    private val bundled = ApiConfig.parse(TestData.bundledConfigJson)!!

    /** La empaquetada con un campo cambiado, como JSON. */
    private fun variant(key: String, value: String): String {
        val root = Json.parseToJsonElement(TestData.bundledConfigJson).jsonObject
        return JsonObject(root + (key to JsonPrimitive(value))).toString()
    }

    private fun variantInt(key: String, value: Int): String {
        val root = Json.parseToJsonElement(TestData.bundledConfigJson).jsonObject
        return JsonObject(root + (key to JsonPrimitive(value))).toString()
    }

    private var now = 1_700_000_000_000L
    private val cacheFile get() = tmp.root.resolve("api-config.json")

    /** Avisos que el repositorio manda a logcat (en JVM no hay `android.util.Log`). */
    private val warnings = mutableListOf<String>()

    private fun repo(http: OkHttpClient = OkHttpClient()) =
        ConfigRepository(bundled, { cacheFile }, server.url("/config.json"), http, nowMs = { now }, warn = { msg, _ -> warnings += msg })

    // ── Validación ──

    @Test
    fun laEmpaquetadaEsValida() {
        assertEquals(emptyList<String>(), bundled.validate())
        assertEquals(2, bundled.schemaVersion)
        assertEquals("http://app.dbus.eus/SSIIMovilWSv2/ws/cons", bundled.apiBaseUrl)
        assertEquals("/tiemposParada", bundled.endpoints.tiemposParada)
        assertEquals(30, bundled.pollIntervalSec)
        assertEquals(30, bundled.polling.uiTickerSec)
        assertEquals(30, bundled.polling.foregroundVisibleSec)
        assertEquals(30, bundled.polling.baseBackgroundSec)
        assertEquals(2, bundled.polling.noServiceOrErrorMultiplier)
        assertEquals(4, bundled.polling.adaptiveTiers.size)
        assertEquals(45, bundled.freshness.freshMaxSec)
        assertEquals(90, bundled.freshness.staleMaxSec)
        assertEquals(3, bundled.freshness.liveFeedHistorySize)
        assertEquals(5, bundled.freshness.clockDriftMaxMinutes)
        assertEquals("Europe/Madrid", bundled.freshness.clockTimeZoneId)
        assertEquals(10, bundled.connectTimeoutSec)
        assertEquals(8, bundled.callTimeoutSec)
        assertEquals(0, bundled.alerts.triggerBufferSec)
        assertEquals(7, bundled.alerts.expirationDays)
        assertEquals(1, bundled.alerts.minMinutesAhead)
        assertEquals(60, bundled.alerts.maxMinutesAhead)
        assertEquals(9, bundled.alerts.maxBadgeCount)
        assertEquals(3, bundled.alerts.maxWatchHours)
        assertEquals(60, bundled.alerts.alarmTimeoutSec)
        assertEquals(listOf(5, 10, 15), bundled.alerts.quickPresetMinutes)
        assertEquals(5, bundled.alerts.defaultActionableMinutesAhead)
        assertEquals(10, bundled.alerts.defaultDistantMinutesAhead)
        assertEquals(2, bundled.alerts.initialAdvanceMarginMinutes)
        assertEquals(1, bundled.alerts.batteryLateTriggerMinMinutes)
        assertEquals(1, bundled.arrivalDisplay.arrivingMaxMin)
        assertEquals(5, bundled.arrivalDisplay.actionableMin)
        assertEquals(60, bundled.polling.noServiceStopMin)
        assertEquals(5, bundled.polling.fetchSlackSec)
        assertEquals(120, bundled.geo.lastKnownMaxAgeSec)
        assertEquals(10, bundled.geo.locationTimeoutSec)
        assertEquals(10, bundled.uiLimits.recentStopsLimit)
        assertEquals(4.8, bundled.geo.walkingSpeedKmh, 0.001)
        assertEquals(1.3, bundled.geo.routeFactor, 0.001)
        assertEquals(2_000, bundled.geo.maxWalkMeters)
        assertEquals(15, bundled.alerts.sliderFineMaxMinutes)
        assertEquals(20, bundled.alerts.sliderCoarseStartMinutes)
        assertEquals(5, bundled.alerts.sliderCoarseStepMinutes)
        assertEquals(5_000, bundled.geo.outOfNetworkMeters)
        assertEquals(40, bundled.geo.maxWalkMinutes)
        assertEquals(3, bundled.uiLimits.homeFavoriteMaxArrivals)
        assertEquals(3, bundled.uiLimits.homeExpandedFavoritesMax)
        assertTrue(bundled.inAppMessaging.whatsNew.enabled)
        assertNull(bundled.inAppMessaging.announcement)
        assertFalse(bundled.inAppMessaging.review.enabled)
        assertEquals(3, bundled.inAppMessaging.review.minDistinctDays)
        assertEquals(120, bundled.inAppMessaging.review.cooldownDays)
        assertFalse(bundled.seasonal.enabled)
        assertEquals("snow", bundled.seasonal.effectId)
        assertEquals("2026-12-25", bundled.seasonal.startDate)
        assertEquals("2026-12-26", bundled.seasonal.endDate)
        assertEquals("Europe/Madrid", bundled.seasonal.timeZoneId)
    }

    @Test
    fun apiBaseUrlHttpFueraDeDbusSeRechaza() {
        assertNull(ApiConfig.parse(variant("apiBaseUrl", "http://evil.example/ws")))
        assertNull(ApiConfig.parse(variant("apiBaseUrl", "http://otro.dbus.eus/ws")))
        assertNotNull(ApiConfig.parse(variant("apiBaseUrl", "https://app.dbus.eus/ws")))
        assertNull(ApiConfig.parse(variant("apiBaseUrl", "no es una url")))
    }

    @Test
    fun apiBaseUrlSoloHaciaHostsPermitidos() {
        // HTTPS no basta (H21): quien controle el hosting de la config no puede redirigir las consultas.
        assertNull(ApiConfig.parse(variant("apiBaseUrl", "https://evil.example/ws")))
        assertNull(ApiConfig.parse(variant("apiBaseUrl", "https://nuevo.dbus.eus/ws")))
        assertNull(ApiConfig.parse(variant("apiBaseUrl", "https://app.dbus.eus.evil.example/ws")))
        assertNotNull(ApiConfig.parse(variant("apiBaseUrl", "http://APP.dbus.eus/SSIIMovilWSv3/ws/cons")))
        // La lista es parámetro de validate(): por defecto solo app.dbus.eus.
        val otherHost = bundled.copy(apiBaseUrl = "https://nuevo.dbus.eus/ws")
        assertEquals(emptyList<String>(), otherHost.validate(allowedHosts = setOf("app.dbus.eus", "nuevo.dbus.eus")))
    }

    @Test
    fun cabecerasSoloDeLaListaBlanca() {
        assertNotNull(bundled.copy(headers = mapOf("User-Agent" to "x", "accept-language" to "eu")).takeIf { it.validate().isEmpty() })
        for (name in listOf("Authorization", "Cookie", "Host", "Proxy-Authorization", "X-Forwarded-For", "X-Api-Key")) {
            assertTrue(name, bundled.copy(headers = mapOf(name to "x")).validate().isNotEmpty())
        }
        // Un valor con salto de línea no puede colar otra cabecera.
        assertTrue(bundled.copy(headers = mapOf("User-Agent" to "x\r\nCookie: y")).validate().isNotEmpty())
    }

    @Test
    fun rangosYEsquema() {
        assertNull(ApiConfig.parse(variantInt("pollIntervalSec", 19)))
        assertNotNull(ApiConfig.parse(variantInt("pollIntervalSec", 20)))
        assertNull(ApiConfig.parse(variantInt("schemaVersion", 3)))
        assertNull(ApiConfig.parse("{\"schemaVersion\":2}"))
        assertNull(ApiConfig.parse("no json"))
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(freshMaxSec = 9, staleMaxSec = 90)).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(freshMaxSec = 10, staleMaxSec = 11)).validate().isEmpty())
        // Compatibilidad v2: sin topes superiores arbitrarios mientras se cumpla freshMaxSec >= 10 y staleMaxSec > freshMaxSec.
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(freshMaxSec = 45, staleMaxSec = 900)).validate().isEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(freshMaxSec = 350, staleMaxSec = 700)).validate().isEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(freshMaxSec = 90, staleMaxSec = 90)).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(liveFeedHistorySize = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(clockDriftMaxMinutes = -1)).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(clockDriftMaxMinutes = 61)).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(clockDriftMaxMinutes = 0)).validate().isEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(clockDriftMaxMinutes = 60)).validate().isEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(clockTimeZoneId = "")).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(clockTimeZoneId = "Mars/Olympus")).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(clockTimeZoneId = "UTC")).validate().isEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(liveFeedHistorySize = 21)).validate().isNotEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(liveFeedHistorySize = 1)).validate().isEmpty())
        assertTrue(bundled.copy(freshness = bundled.freshness.copy(liveFeedHistorySize = 20)).validate().isEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(minMinutesAhead = 35, maxMinutesAhead = 30)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(walkingSpeedKmh = 0.0)).validate().isNotEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeFavoriteMaxArrivals = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(polling = bundled.polling.copy(noServiceStopMin = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(polling = bundled.polling.copy(fetchSlackSec = 31)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(maxWatchHours = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(maxWatchHours = 25)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(alarmTimeoutSec = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(alarmTimeoutSec = 301)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(alarmTimeoutSec = 10)).validate().isEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(alarmTimeoutSec = 300)).validate().isEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(quickPresetMinutes = emptyList())).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(quickPresetMinutes = listOf(10, 5))).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(quickPresetMinutes = listOf(5, 5))).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(quickPresetMinutes = listOf(5, 61))).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(quickPresetMinutes = listOf(5, 10, 15))).validate().isEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(defaultActionableMinutesAhead = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(defaultDistantMinutesAhead = 61)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(initialAdvanceMarginMinutes = -1)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(initialAdvanceMarginMinutes = 16)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(batteryLateTriggerMinMinutes = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(batteryLateTriggerMinMinutes = 31)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(batteryLateTriggerMinMinutes = 1)).validate().isEmpty())
        assertTrue(bundled.copy(arrivalDisplay = bundled.arrivalDisplay.copy(arrivingMaxMin = -1)).validate().isNotEmpty())
        assertTrue(bundled.copy(arrivalDisplay = bundled.arrivalDisplay.copy(arrivingMaxMin = 5, actionableMin = 5)).validate().isNotEmpty())
        assertTrue(bundled.copy(arrivalDisplay = bundled.arrivalDisplay.copy(arrivingMaxMin = 1, actionableMin = 31)).validate().isNotEmpty())
        assertTrue(bundled.copy(arrivalDisplay = bundled.arrivalDisplay.copy(arrivingMaxMin = 2, actionableMin = 6)).validate().isEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(lastKnownMaxAgeSec = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(locationTimeoutSec = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(routeFactor = 0.5)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(routeFactor = 3.5)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(routeFactor = Double.NaN)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(routeFactor = 1.0)).validate().isEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(routeFactor = 3.0, maxWalkMinutes = 75)).validate().isEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(routeFactor = 3.0, maxWalkMinutes = 74)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(sliderCoarseStepMinutes = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(alerts = bundled.alerts.copy(sliderCoarseStartMinutes = 15)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMeters = 100)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMeters = 10_001)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMeters = 200)).validate().isEmpty())
        assertTrue(
            bundled.copy(
                geo = bundled.geo.copy(maxWalkMeters = 10_000, walkingSpeedKmh = 6.5, routeFactor = 1.0, maxWalkMinutes = 100),
            ).validate().isEmpty(),
        )
        // outOfNetworkMeters es un umbral independiente de maxWalkMeters (1 km..50 km).
        assertTrue(bundled.copy(geo = bundled.geo.copy(outOfNetworkMeters = 999)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMeters = 2_000, outOfNetworkMeters = 1_000)).validate().isEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(outOfNetworkMeters = 50_001)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(outOfNetworkMeters = 5_000)).validate().isEmpty())
        // maxWalkMinutes debe cubrir al menos el recorrido de maxWalkMeters (33 min a 2 km con 4,8 km/h y factor 1,3).
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMinutes = 30)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMinutes = 32)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMinutes = 33)).validate().isEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMeters = 200, maxWalkMinutes = 4)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMinutes = 121)).validate().isNotEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMeters = 200, maxWalkMinutes = 5)).validate().isEmpty())
        assertTrue(bundled.copy(geo = bundled.geo.copy(maxWalkMinutes = 120)).validate().isEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(recentStopsLimit = 0)).validate().isNotEmpty())
    }

    @Test
    fun escalonesAdaptativosEstrictamenteDescendentesYEnRango() {
        val tiers = bundled.polling.adaptiveTiers
        assertTrue(bundled.copy(polling = bundled.polling.copy(adaptiveTiers = tiers.reversed())).validate().isNotEmpty())
        assertTrue(bundled.copy(polling = bundled.polling.copy(adaptiveTiers = tiers + tiers.last())).validate().isNotEmpty())
        assertTrue(bundled.copy(polling = bundled.polling.copy(adaptiveTiers = emptyList())).validate().isNotEmpty())
        val tooFast = tiers.map { it.copy(delaySec = 5) }
        assertTrue(bundled.copy(polling = bundled.polling.copy(adaptiveTiers = tooFast)).validate().isNotEmpty())
    }

    @Test
    fun limitesDeUiEnRango() {
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeExpandedFavoritesMax = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeExpandedFavoritesMax = 21)).validate().isNotEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeExpandedFavoritesMax = 1)).validate().isEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeSearchLimit = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(searchStopsLimit = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(nearbyStopsLimit = 1_000)).validate().isNotEmpty())
    }

    @Test
    fun limiteDeCercanasDeInicioEntreUnoYDos() {
        // Contrato «1–2 paradas más cercanas»: 3 o más se rechaza, y la empaquetada debe ser válida.
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeNearbyStopsLimit = 1)).validate().isEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeNearbyStopsLimit = 2)).validate().isEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeNearbyStopsLimit = 0)).validate().isNotEmpty())
        assertTrue(bundled.copy(uiLimits = bundled.uiLimits.copy(homeNearbyStopsLimit = 3)).validate().isNotEmpty())
        assertEquals(1, bundled.uiLimits.homeNearbyStopsLimit)
        // Clave independiente de la que topea la pestaña Cercanas.
        assertEquals(10, bundled.uiLimits.nearbyStopsLimit)
    }

    @Test
    fun configRemotaConRangosInvalidosSeRechazaYSeQuedaLaEmpaquetada() = runTest {
        val root = Json.parseToJsonElement(TestData.bundledConfigJson).jsonObject
        val freshness = root.getValue("freshness").jsonObject
        val inverted = JsonObject(freshness + ("freshMaxSec" to JsonPrimitive(120)) + ("staleMaxSec" to JsonPrimitive(60)))
        server.enqueue(MockResponse().setBody(JsonObject(root + ("freshness" to inverted)).toString()))
        val r = repo()
        assertFalse(r.refreshIfDue())
        assertEquals(bundled, r.config.value)
        assertEquals(bundled.freshness, r.freshnessConfig.value)
    }

    @Test
    fun laUrlRemotaSoloPuedeSerHttps() {
        assertNull(ConfigRepository.remoteConfigUrl(""))
        assertNull(ConfigRepository.remoteConfigUrl("http://example.org/config.json"))
        assertNotNull(ConfigRepository.remoteConfigUrl("https://example.org/config.json"))
    }

    // ── Carga remota opcional ──

    @Test
    fun sinUrlRemotaUsaLaEmpaquetadaYNoLlama() = runTest {
        val r = ConfigRepository(bundled, { cacheFile }, null, OkHttpClient(), nowMs = { now })
        assertFalse(r.refreshIfDue())
        assertEquals(bundled, r.config.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun descargaValidaSeAplicaYPersiste() = runTest {
        server.enqueue(MockResponse().setBody(variantInt("pollIntervalSec", 45)))
        val r = repo()
        assertEquals(bundled, r.config.value) // arranca con la empaquetada, sin esperar
        assertTrue(r.refreshIfDue())
        assertEquals(45, r.config.value.pollIntervalSec)
        // Un arranque posterior carga la última válida desde disco en IO, sin red.
        val nextRepo = repo()
        nextRepo.initializeFromDisk()
        assertEquals(45, nextRepo.config.value.pollIntervalSec)
    }

    @Test
    fun configRotaSeIgnora() = runTest {
        server.enqueue(MockResponse().setBody("{\"schemaVersion\":1,\"apiBaseUrl\":"))
        val r = repo()
        assertFalse(r.refreshIfDue())
        assertEquals(bundled, r.config.value)
    }

    @Test
    fun apiBaseUrlHttpRemotoSeRechazaYSeQuedaLaAnterior() = runTest {
        server.enqueue(MockResponse().setBody(variantInt("pollIntervalSec", 45)))
        val r = repo()
        assertTrue(r.refreshIfDue())
        now += bundled.remoteConfigCacheHours * 3_600_000L
        server.enqueue(MockResponse().setBody(variant("apiBaseUrl", "http://evil.example/ws")))
        assertFalse(r.refreshIfDue())
        assertEquals(45, r.config.value.pollIntervalSec) // última válida, no la empaquetada
        assertEquals(bundled.apiBaseUrl, r.config.value.apiBaseUrl)
    }

    @Test
    fun timeoutDe5sNoBloqueaYSeQuedaLaEmpaquetada() = runTest {
        server.enqueue(MockResponse().setBody(variantInt("pollIntervalSec", 45)).setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val r = repo()
        val started = System.nanoTime()
        assertFalse(r.refreshIfDue())
        val elapsedSec = (System.nanoTime() - started) / 1e9
        assertTrue("timeout tardó $elapsedSec s", elapsedSec in 4.5..8.0)
        assertEquals(bundled, r.config.value)
        assertEquals(1, warnings.size) // el timeout no es mudo (H5)
    }

    @Test
    fun comoMuchoCada12hContandoIntentosFallidos() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        val r = repo()
        assertFalse(r.refreshIfDue())
        now += bundled.remoteConfigCacheHours * 3_600_000L - 1
        assertFalse(r.refreshIfDue()) // no vuelve a pedir antes de 12 h
        assertEquals(1, server.requestCount)
        now += 1
        server.enqueue(MockResponse().setBody(variantInt("pollIntervalSec", 60)))
        assertTrue(r.refreshIfDue())
        assertEquals(2, server.requestCount)
        assertEquals(60, r.config.value.pollIntervalSec)
    }

    @Test
    fun cacheCorruptaEnDiscoSeIgnora() = runTest {
        cacheFile.writeText("basura")
        val r = repo()
        r.initializeFromDisk()
        assertEquals(bundled, r.config.value)
        assertEquals(1, warnings.size) // corrupta: se avisa (H5); ausente es lo normal y no
    }

    // ── A5-16: el origen de la config es visible (un fallback silencioso a defaults se nota) ──

    @Test
    fun schemaVersionEsObligatorio() {
        val root = Json.parseToJsonElement(TestData.bundledConfigJson).jsonObject
        assertNull(ApiConfig.parse(JsonObject(root.filterKeys { it != "schemaVersion" }).toString()))
    }

    @Test
    fun origenDeLaConfigVisible() = runTest {
        val r = repo()
        assertEquals(ConfigSource.DEFAULTS, r.configSource.value)
        r.initializeFromDisk()
        assertEquals(ConfigSource.BUNDLED, r.configSource.value)
        server.enqueue(MockResponse().setBody(variantInt("pollIntervalSec", 45)))
        assertTrue(r.refreshIfDue())
        assertEquals(ConfigSource.REMOTE, r.configSource.value)
        // Un arranque posterior con la caché en disco: REMOTE_CACHE, no DEFAULTS.
        val next = repo()
        next.initializeFromDisk()
        assertEquals(ConfigSource.REMOTE_CACHE, next.configSource.value)
    }

    @Test
    fun falloDeLecturaDelAssetQuedaEnDefaultsYAvisa() = runTest {
        val r = repo()
        r.initializeFromDisk { error("parseo roto (p. ej. por R8)") }
        assertEquals(ConfigSource.DEFAULTS, r.configSource.value)
        assertEquals(1, warnings.size)
        assertEquals(bundled, r.config.value)
    }

    @Test
    fun assetConFrescuraInvalidaCaeADefaultsYAvisa() = runTest {
        val r = repo()
        val invalid = bundled.copy(freshness = bundled.freshness.copy(freshMaxSec = 90, staleMaxSec = 90))
        r.initializeFromDisk { invalid }
        assertEquals(ConfigSource.DEFAULTS, r.configSource.value)
        assertEquals(1, warnings.size)
        assertEquals(bundled.freshness, r.freshnessConfig.value)
    }

    @Test
    fun cacheConFrescuraInvalidaSeIgnoraYAvisa() = runTest {
        val root = Json.parseToJsonElement(TestData.bundledConfigJson).jsonObject
        val freshness = root.getValue("freshness").jsonObject
        val invalidCfg = JsonObject(root + ("freshness" to JsonObject(freshness + ("freshMaxSec" to JsonPrimitive(90)) + ("staleMaxSec" to JsonPrimitive(60)))))
        cacheFile.writeText(JsonObject(mapOf("lastAttemptMs" to JsonPrimitive(now), "config" to invalidCfg)).toString())
        val r = repo()
        r.initializeFromDisk()
        assertEquals(ConfigSource.BUNDLED, r.configSource.value)
        assertEquals(bundled.freshness, r.freshnessConfig.value)
        assertEquals(1, warnings.size)
    }

    @Test
    fun configRemotaV2ConStaleMayorDe600SeAplicaYCacheaSinBloquear() = runTest {
        val root = Json.parseToJsonElement(TestData.bundledConfigJson).jsonObject
        val freshness = root.getValue("freshness").jsonObject
        val extended = JsonObject(freshness + ("freshMaxSec" to JsonPrimitive(45)) + ("staleMaxSec" to JsonPrimitive(900)))
        server.enqueue(MockResponse().setBody(JsonObject(root + ("freshness" to extended)).toString()))
        val r = repo()
        assertTrue(r.refreshIfDue())
        assertEquals(900, r.freshnessConfig.value.staleMaxSec)
        assertEquals(ConfigSource.REMOTE, r.configSource.value)
        // Arranque posterior carga la caché válida sin aviso.
        val next = repo()
        next.initializeFromDisk()
        assertEquals(ConfigSource.REMOTE_CACHE, next.configSource.value)
        assertEquals(900, next.freshnessConfig.value.staleMaxSec)
        assertEquals(0, warnings.size)
    }

    @Test
    fun configV2AnteriorSinCamposNuevosDeAvisosYDisplaySigueSiendoValida() {
        val legacyV2Json = """
            {
              "schemaVersion": 2,
              "apiBaseUrl": "http://app.dbus.eus/SSIIMovilWSv2/ws/cons",
              "endpoints": { "tiemposParada": "/tiemposParada" },
              "params": { "stopCode": "codParada", "language": "idioma" },
              "alerts": {
                "triggerBufferSec": 0,
                "expirationDays": 7,
                "minMinutesAhead": 1,
                "maxMinutesAhead": 30,
                "maxBadgeCount": 9,
                "maxWatchHours": 3,
                "alarmTimeoutSec": 60
              },
              "geo": {
                "walkingSpeedKmh": 4.8,
                "routeFactor": 1.3,
                "maxWalkMeters": 2000,
                "walkMinutesDisplayMaxMeters": 1200,
                "maxWalkMinutes": 40,
                "lastKnownMaxAgeSec": 120,
                "locationTimeoutSec": 10
              }
            }
        """.trimIndent()
        val parsed = ApiConfig.parse(legacyV2Json)
        assertNotNull(parsed)
        assertEquals(30, parsed!!.alerts.maxMinutesAhead)
        assertEquals(listOf(5, 10, 15), parsed.alerts.quickPresetMinutes)
        assertEquals(1, parsed.alerts.batteryLateTriggerMinMinutes)
        assertEquals(1, parsed.arrivalDisplay.arrivingMaxMin)
        assertEquals(5, parsed.arrivalDisplay.actionableMin)
        assertEquals(5_000, parsed.geo.outOfNetworkMeters)
        assertEquals(40, parsed.geo.maxWalkMinutes)

        // Una config con maxWalkMinutes=30 y maxWalkMeters=2000 se rechaza porque recorta antes de 2 km.
        assertNull(ApiConfig.parse(legacyV2Json.replace("\"maxWalkMinutes\": 40", "\"maxWalkMinutes\": 30")))
    }
}
