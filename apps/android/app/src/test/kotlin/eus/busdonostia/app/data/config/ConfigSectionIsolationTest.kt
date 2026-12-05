package eus.busdonostia.app.data.config

import eus.busdonostia.app.TestData
import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.LocalizedInAppCopy
import eus.busdonostia.app.domain.SeasonalConfig
import eus.busdonostia.app.domain.WhatsNewConfig
import eus.busdonostia.app.domain.inapp.isAnnouncementActive
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConfigSectionIsolationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer().apply { start() }

    @After
    fun tearDown() = server.shutdown()

    private val bundled = ApiConfig.parse(TestData.bundledConfigJson)!!
    private val cacheFile get() = tmp.root.resolve("api-config.json")
    private var now = 1_700_000_000_000L
    private val warnings = mutableListOf<String>()

    private fun repo() = ConfigRepository(
        bundled = bundled,
        cacheFileProvider = { cacheFile },
        remoteUrl = server.url("/config.json"),
        http = OkHttpClient(),
        nowMs = { now },
        warn = { msg, _ -> warnings += msg },
    )

    private fun rootObject(): JsonObject = Json.parseToJsonElement(TestData.bundledConfigJson).jsonObject

    @Test
    fun tiposYRangosInvalidosEnInAppYSeasonalConservanTransporteEnBundledRemotoYCache() = runTest {
        val badInAppWrongType = JsonPrimitive("not-an-object")
        val badSeasonalRange = Json.parseToJsonElement(
            """
            {
              "enabled": true,
              "effectId": "snow",
              "startDate": "2026-12-26",
              "endDate": "2026-12-25",
              "timeZoneId": "Europe/Madrid"
            }
            """.trimIndent(),
        )
        val badInAppParity = Json.parseToJsonElement(
            """
            {
              "whatsNew": { "enabled": true },
              "announcement": {
                "id": "aviso-1",
                "revision": 1,
                "enabled": true,
                "minVersionCode": 1,
                "startEpochMs": 1000,
                "endEpochMs": 2000,
                "localizedCopy": {
                  "es": { "title": "Hola", "body": "Cuerpo" },
                  "eu": { "title": "Kaixo", "body": "Gorputza" },
                  "en": { "title": "", "body": "Body" }
                }
              }
            }
            """.trimIndent(),
        )

        // 1. Camino bundled (parseSectionAware)
        val bundledCandidate = JsonObject(
            rootObject() +
                ("pollIntervalSec" to JsonPrimitive(50)) +
                ("inAppMessaging" to badInAppWrongType) +
                ("seasonal" to badSeasonalRange),
        )
        val bundledWarnings = mutableListOf<String>()
        val parsedBundled = ApiConfig.parseSectionAware(
            text = bundledCandidate.toString(),
            fallback = bundled,
            onSectionWarning = { msg, _ -> bundledWarnings += msg },
        )
        assertNotNull(parsedBundled)
        assertEquals(50, parsedBundled!!.pollIntervalSec)
        assertEquals(bundled.inAppMessaging, parsedBundled.inAppMessaging)
        assertEquals(bundled.seasonal, parsedBundled.seasonal)
        assertEquals(2, bundledWarnings.size)

        // 2. Camino remoto HTTP: inAppMessaging inválido (paridad ES-EU-EN rota) + seasonal válido -> conserva transporte y seasonal
        val validRemoteSeasonal = Json.parseToJsonElement(
            """
            {
              "enabled": true,
              "effectId": "snow",
              "startDate": "2026-12-25",
              "endDate": "2026-12-26",
              "timeZoneId": "Europe/Madrid"
            }
            """.trimIndent(),
        )
        val remoteBody = JsonObject(
            rootObject() +
                ("pollIntervalSec" to JsonPrimitive(45)) +
                ("inAppMessaging" to badInAppParity) +
                ("seasonal" to validRemoteSeasonal),
        )
        server.enqueue(MockResponse().setBody(remoteBody.toString()))
        val r = repo()
        assertTrue(r.refreshIfDue())
        assertEquals(45, r.config.value.pollIntervalSec)
        assertEquals(bundled.inAppMessaging, r.inAppMessagingConfig.value)
        assertTrue(r.seasonalConfig.value.enabled)
        assertEquals(1, warnings.size)

        // 3. Camino caché en disco: seasonal con tipo JSON erróneo -> conserva transporte válido y cae solo seasonal
        warnings.clear()
        val cachedPayload = JsonObject(
            mapOf(
                "lastAttemptMs" to JsonPrimitive(now),
                "config" to JsonObject(
                    rootObject() +
                        ("pollIntervalSec" to JsonPrimitive(55)) +
                        ("seasonal" to JsonArray(listOf(JsonPrimitive(1)))),
                ),
            ),
        )
        cacheFile.writeText(cachedPayload.toString())
        val cachedRepo = repo()
        cachedRepo.initializeFromDisk()
        assertEquals(ConfigSource.REMOTE_CACHE, cachedRepo.configSource.value)
        assertEquals(55, cachedRepo.config.value.pollIntervalSec)
        assertEquals(bundled.seasonal, cachedRepo.seasonalConfig.value)
        assertEquals(1, warnings.size)
    }

    @Test
    fun cacheLegacySinSeccionesOpcionalesCargaConDefaultsSinAvisos() {
        val legacyConfig = JsonObject(
            rootObject().filterKeys { it != "inAppMessaging" && it != "seasonal" } +
                ("pollIntervalSec" to JsonPrimitive(40)),
        )
        cacheFile.writeText(
            JsonObject(mapOf("lastAttemptMs" to JsonPrimitive(now), "config" to legacyConfig)).toString(),
        )
        val r = repo()
        r.initializeFromDisk()
        assertEquals(ConfigSource.REMOTE_CACHE, r.configSource.value)
        assertEquals(40, r.config.value.pollIntervalSec)
        assertEquals(bundled.inAppMessaging, r.inAppMessagingConfig.value)
        assertEquals(bundled.seasonal, r.seasonalConfig.value)
        assertEquals(0, warnings.size)
    }

    @Test
    fun enabledFalseRemotoPrevaleceSobreEnabledTrueLocal() = runTest {
        val localWithEnabled = bundled.copy(
            inAppMessaging = InAppMessagingConfig(whatsNew = WhatsNewConfig(enabled = true)),
            seasonal = SeasonalConfig(enabled = true),
        )
        val remoteDisabled = JsonObject(
            rootObject() +
                (
                    "inAppMessaging" to Json.parseToJsonElement(
                        """{"whatsNew":{"enabled":false},"announcement":null,"review":{"enabled":false,"minDistinctDays":3,"cooldownDays":120}}""",
                    )
                    ) +
                (
                    "seasonal" to Json.parseToJsonElement(
                        """{"enabled":false,"effectId":"snow","startDate":"2026-12-25","endDate":"2026-12-26","timeZoneId":"Europe/Madrid"}""",
                    )
                    ),
        )
        server.enqueue(MockResponse().setBody(remoteDisabled.toString()))
        val r = ConfigRepository(
            bundled = localWithEnabled,
            cacheFileProvider = { cacheFile },
            remoteUrl = server.url("/config.json"),
            http = OkHttpClient(),
            nowMs = { now },
        )
        assertTrue(r.refreshIfDue())
        assertFalse(r.inAppMessagingConfig.value.whatsNew.enabled)
        assertFalse(r.seasonalConfig.value.enabled)
    }

    @Test
    fun transporteInvalidoSigueRechazandoseAunqueSeccionesOpcionalesSeanValidas() = runTest {
        val badTransport = JsonObject(
            rootObject() +
                ("apiBaseUrl" to JsonPrimitive("http://malicious.example/ws")),
        )
        assertNull(ApiConfig.parseSectionAware(badTransport.toString(), fallback = bundled))
        server.enqueue(MockResponse().setBody(badTransport.toString()))
        val r = repo()
        assertFalse(r.refreshIfDue())
        assertEquals(bundled, r.config.value)
    }

    @Test
    fun caducidadPorRelojSeEvaluaOfflineConLaCacheCargada() {
        val campaign = AnnouncementConfig(
            id = "maintenance",
            revision = 1,
            enabled = true,
            minVersionCode = 1,
            startEpochMs = 1_700_000_000_000L,
            endEpochMs = 1_700_000_060_000L,
            localizedCopy = LocalizedInAppCopy(
                es = LocalizedCopyEntry("Aviso", "Detalle"),
                eu = LocalizedCopyEntry("Oharra", "Xehetasuna"),
                en = LocalizedCopyEntry("Notice", "Details"),
            ),
            actionDestination = InAppActionDestination.HOME,
        )
        val cfgWithCampaign = bundled.copy(
            inAppMessaging = InAppMessagingConfig(announcement = campaign),
        )
        assertTrue(isAnnouncementActive(campaign, currentVersionCode = 5, nowMs = 1_700_000_030_000L))
        // Aunque el dispositivo siga offline y con la misma caché, el reloj vencido caduca la campaña.
        assertFalse(isAnnouncementActive(campaign, currentVersionCode = 5, nowMs = 1_700_000_060_000L))
        assertEquals(emptyList<String>(), cfgWithCampaign.validate())
    }

    @Test
    fun seasonalConAnioExtremoOTimezoneDistintaDeMadridCaeADefaultSinCrashYConservaTransporte() {
        val extremeEndYear = Json.parseToJsonElement(
            """
            {
              "enabled": true,
              "effectId": "snow",
              "startDate": "2026-12-25",
              "endDate": "+999999999-12-31",
              "timeZoneId": "Europe/Madrid"
            }
            """.trimIndent(),
        )
        val utcTimezone = Json.parseToJsonElement(
            """
            {
              "enabled": true,
              "effectId": "snow",
              "startDate": "2026-12-25",
              "endDate": "2026-12-26",
              "timeZoneId": "UTC"
            }
            """.trimIndent(),
        )

        listOf(extremeEndYear, utcTimezone).forEach { invalidSeasonal ->
            val candidate = JsonObject(
                rootObject() +
                    ("pollIntervalSec" to JsonPrimitive(48)) +
                    ("seasonal" to invalidSeasonal),
            )
            val sectionWarnings = mutableListOf<String>()
            val parsed = ApiConfig.parseSectionAware(
                text = candidate.toString(),
                fallback = bundled,
                onSectionWarning = { msg, _ -> sectionWarnings += msg },
            )
            assertNotNull(parsed)
            assertEquals(48, parsed!!.pollIntervalSec)
            assertEquals(bundled.seasonal, parsed.seasonal)
            assertEquals(1, sectionWarnings.size)
        }
    }
}
