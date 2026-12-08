package eus.busdonostia.app.ui.inapp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.LocaleList
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import eus.busdonostia.app.BuildConfig
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.config.ConfigSource
import eus.busdonostia.app.data.inapp.InAppReviewGateway
import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogCoordinatesMeta
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.favoriteId
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.LocalizedInAppCopy
import eus.busdonostia.app.domain.ReviewPromptConfig
import eus.busdonostia.app.domain.UiLimitsConfig
import eus.busdonostia.app.domain.WhatsNewConfig
import eus.busdonostia.app.domain.inapp.ConsumedAnnouncementMarker
import eus.busdonostia.app.domain.inapp.EntrySource
import eus.busdonostia.app.domain.inapp.HostUiContext
import eus.busdonostia.app.domain.inapp.InAppMessageCoordinator
import eus.busdonostia.app.domain.inapp.InAppMessageStore
import eus.busdonostia.app.domain.inapp.InAppPersistedState
import eus.busdonostia.app.domain.inapp.InAppPresentation
import eus.busdonostia.app.domain.inapp.InAppTelemetryEvent
import eus.busdonostia.app.domain.inapp.InAppUserSignal
import eus.busdonostia.app.domain.inapp.InstallMetadataReader
import eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot
import eus.busdonostia.app.domain.inapp.ManualInAppRequest
import eus.busdonostia.app.domain.inapp.ReviewLaunchResult
import eus.busdonostia.app.domain.inapp.liveAvailableFetchedAtMs
import eus.busdonostia.app.engine.EXTRA_FROM_NOTIFICATION
import eus.busdonostia.app.resolveEntrySource
import eus.busdonostia.app.ui.AppShell
import eus.busdonostia.app.ui.Destination
import eus.busdonostia.app.ui.DetailRoutes
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.SharedOrigins
import eus.busdonostia.app.ui.home.FavoriteStopCard
import eus.busdonostia.app.ui.home.HomeContent
import eus.busdonostia.app.ui.home.HomeScreen
import eus.busdonostia.app.ui.home.HomeUiState
import eus.busdonostia.app.ui.home.homeUiState
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.settings.SettingsContent
import eus.busdonostia.app.ui.settings.SettingsUiState
import eus.busdonostia.app.ui.system.FEEDBACK_ISSUE_URL
import eus.busdonostia.app.ui.system.feedbackIntent
import eus.busdonostia.app.ui.system.playStoreIntent
import eus.busdonostia.app.ui.system.playStoreUrl
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class InAppHostUiTest {
    init {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val t0 = 1_760_000_000_000L

    private class FakeStore(
        initial: InAppPersistedState = InAppPersistedState(),
    ) : InAppMessageStore {
        var state = initial

        override suspend fun read(): InAppPersistedState = state

        override suspend fun recordInstallMetadata(
            lastSeenVersionCode: Int,
            lastWhatsNewVersionCode: Int?,
            pendingWhatsNewVersionCode: Int?,
        ): Boolean {
            state = state.copy(
                lastSeenVersionCode = lastSeenVersionCode,
                lastWhatsNewVersionCode = lastWhatsNewVersionCode,
                pendingWhatsNewVersionCode = pendingWhatsNewVersionCode,
            )
            return true
        }

        override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker): Boolean {
            val existing = state.consumedAnnouncements
            val updated = if (existing.any { it.id == marker.id && it.revision == marker.revision }) {
                existing
            } else {
                existing + marker
            }
            state = state.copy(consumedAnnouncements = updated)
            return true
        }

        override suspend fun reserveWhatsNew(versionCode: Int): Boolean {
            state = state.copy(
                lastSeenVersionCode = state.lastSeenVersionCode ?: versionCode,
                lastWhatsNewVersionCode = versionCode,
                pendingWhatsNewVersionCode = null,
            )
            return true
        }

        override suspend fun recordArrivalDay(localDateKey: String): Boolean {
            state = state.copy(activeArrivalDayKeys = state.activeArrivalDayKeys + localDateKey)
            return true
        }

        override suspend fun reserveReviewAttempt(attemptEpochMs: Long): Boolean {
            state = state.copy(pendingReviewAttemptMs = attemptEpochMs)
            return true
        }

        override suspend fun commitReviewAttempt(attemptEpochMs: Long): Boolean {
            state = state.copy(
                lastReviewAttemptMs = attemptEpochMs,
                pendingReviewAttemptMs = null,
            )
            return true
        }

        override suspend fun clearPendingReviewAttempt(): Boolean {
            state = state.copy(pendingReviewAttemptMs = null)
            return true
        }
    }

    private class FakeInAppReviewGateway(
        var available: Boolean = false,
        var result: ReviewLaunchResult = ReviewLaunchResult.Launched,
    ) : InAppReviewGateway {
        var launchCalls = 0
        var lastActivity: Activity? = null

        override fun isAvailable(): Boolean = available

        override suspend fun requestAndLaunch(activity: Activity): ReviewLaunchResult {
            launchCalls++
            lastActivity = activity
            return result
        }
    }

    private fun announcementConfig(
        id: String = "aviso-ui",
        dest: InAppActionDestination = InAppActionDestination.ALERTS,
    ): InAppMessagingConfig = InAppMessagingConfig(
        whatsNew = WhatsNewConfig(enabled = false),
        announcement = AnnouncementConfig(
            id = id,
            revision = 1,
            enabled = true,
            minVersionCode = 1,
            startEpochMs = t0 - 1_000L,
            endEpochMs = t0 + 86_400_000L,
            localizedCopy = LocalizedInAppCopy(
                es = LocalizedCopyEntry("Aviso ES", "Cuerpo ES"),
                eu = LocalizedCopyEntry("Oharra EU", "Gorputza EU"),
                en = LocalizedCopyEntry("Notice EN", "Body EN"),
            ),
            actionDestination = dest,
        ),
        review = ReviewPromptConfig(enabled = false),
    )

    private fun normalHostUi(route: String = HostUiContext.HOME_ROUTE) = HostUiContext(
        route = route,
        onboardingCompleted = true,
        isWindowFocused = true,
        isActivityResumed = true,
        permissionDialogActive = false,
        alertEditorOpen = false,
        homeSearchActive = false,
        modalSheetOpen = false,
        pendingExternalEntry = false,
    )

    @Test
    fun bloqueadoresDeHostUiSuprimenYDesbloqueanAnuncioAutomatico() {
        val store = FakeStore()
        val events = mutableListOf<InAppTelemetryEvent>()
        var config by mutableStateOf(announcementConfig())
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, t0, t0) },
            currentVersionCodeProvider = { 5 },
            configProvider = { config },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )
        val blocker = HostUiBlockerController()
        var route by mutableStateOf<String?>(HostUiContext.HOME_ROUTE)
        var onboardingCompleted by mutableStateOf<Boolean?>(null)
        var windowFocused by mutableStateOf(false)
        var resumed by mutableStateOf(true)
        var alertEditorOpen by mutableStateOf(false)
        var pendingExternal by mutableStateOf(false)
        val navigated = mutableListOf<InAppActionDestination>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val hostUi = HostUiContext(
                        route = route,
                        onboardingCompleted = onboardingCompleted,
                        isWindowFocused = windowFocused,
                        isActivityResumed = resumed,
                        permissionDialogActive = blocker.permissionDialogActive,
                        alertEditorOpen = alertEditorOpen,
                        homeSearchActive = blocker.homeSearchActive,
                        modalSheetOpen = blocker.modalSheetOpen,
                        pendingExternalEntry = pendingExternal,
                    )
                    InAppMessageHost(
                        coordinator = coordinator,
                        sessionId = 1L,
                        hostUi = hostUi,
                        inAppConfig = config,
                        onNavigate = navigated::add,
                    )
                }
            }
        }

        // onboarding null, unfocused
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        assertTrue(events.isEmpty())

        // Cada bloqueador individual impide el disparo automático
        windowFocused = true
        onboardingCompleted = false
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

        onboardingCompleted = true
        blocker.setPermissionActive("permission:stops", true)
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        blocker.setPermissionActive("permission:stops", false)

        blocker.setPermissionActive("permission:test", true)
        alertEditorOpen = true
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        alertEditorOpen = false

        blocker.setSearchActive("search:home", true)
        blocker.setPermissionActive("permission:test", false)
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        blocker.setSearchActive("search:home", false)

        // Reactivamos un único bloqueador: hoja modal
        blocker.setModalSheetActive("sheet:alerts_menu", true)
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

        blocker.setModalSheetActive("sheet:alerts_menu", false)
        pendingExternal = true
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        pendingExternal = false

        resumed = false
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        resumed = true

        route = DetailRoutes.SETTINGS
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

        // Al volver a HOME con la interfaz libre se muestra el comunicado y registra impresión
        route = HostUiContext.HOME_ROUTE
        compose.onNodeWithTag("inapp-announcement-dialog").assertIsDisplayed()
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events)

        compose.onNodeWithText(compose.activity.getString(R.string.inapp_action_alerts)).performClick()
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        assertEquals(listOf(InAppActionDestination.ALERTS), navigated)
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN, InAppTelemetryEvent.IN_APP_DISMISSED), events)
    }

    @Test
    fun ventanaSinFocoNoConfirmaImpresionDePresentacionActivaHastaRecuperarFoco() {
        val store = FakeStore()
        val events = mutableListOf<InAppTelemetryEvent>()
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, t0, t0) },
            currentVersionCodeProvider = { 5 },
            configProvider = { announcementConfig().copy(announcement = null) },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )
        var focused by mutableStateOf(false)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    InAppMessageHost(
                        coordinator = coordinator,
                        sessionId = 1L,
                        hostUi = normalHostUi(DetailRoutes.SETTINGS).copy(isWindowFocused = focused),
                        inAppConfig = InAppMessagingConfig(),
                        onNavigate = {},
                    )
                }
            }
        }

        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        compose.onNodeWithTag("inapp-whats-new-dialog").assertIsDisplayed()
        assertTrue(events.isEmpty())

        focused = true
        compose.waitForIdle()
        assertEquals(listOf(InAppTelemetryEvent.IN_APP_SHOWN), events)
    }

    @Test
    fun appShellConImeVisibleYQueryVaciaBloqueaBuscadorYSenalizaSupresionEstacional() {
        val blocker = HostUiBlockerController()
        lateinit var hostView: View
        var seasonalSuppressedObserved = true

        compose.setContent {
            hostView = LocalView.current
            val navController = rememberNavController()
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalHostUiBlocker provides blocker,
                ) {
                    AppShell(navController = navController, entrySource = EntrySource.NORMAL, onboardingCompleted = true)
                    seasonalSuppressedObserved = LocalSeasonalSuppressed.current
                }
            }
        }

        compose.runOnIdle {
            val ime = WindowInsetsCompat.Type.ime()
            val hiddenInitial = WindowInsetsCompat.Builder()
                .setInsets(ime, Insets.NONE)
                .setVisible(ime, false)
                .build()
            ViewCompat.dispatchApplyWindowInsets(hostView, hiddenInitial)
        }
        compose.runOnIdle {
            // El IME visible con query en blanco suprime animaciones/host aunque el buscador no tenga foco aún.
            val ime = WindowInsetsCompat.Type.ime()
            val visibleInsets = WindowInsetsCompat.Builder()
                .setInsets(ime, Insets.of(0, 0, 0, 280))
                .setVisible(ime, true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(hostView, visibleInsets)
        }
        compose.onNodeWithTag("app-shell-bottom-dock").assertDoesNotExist()
        assertEquals(false, blocker.homeSearchActive)

        compose.runOnIdle {
            val ime = WindowInsetsCompat.Type.ime()
            val hiddenInsets = WindowInsetsCompat.Builder()
                .setInsets(ime, Insets.NONE)
                .setVisible(ime, false)
                .build()
            ViewCompat.dispatchApplyWindowInsets(hostView, hiddenInsets)
        }
        compose.onNodeWithTag("app-shell-bottom-dock").assertIsDisplayed()

        // Enfocar el buscador con query en blanco también activa blocker.homeSearchActive
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle {
            assertTrue(blocker.homeSearchActive)
            // Valor base fuera del wrapper interno de AppShell
            assertEquals(false, seasonalSuppressedObserved)
        }
    }

    @Test
    fun busquedaConQueryNoVaciaEImeOcultoActivaBloqueadorYSoloDesbloqueaAlLimpiar() {
        val blocker = HostUiBlockerController()
        lateinit var hostView: View

        compose.setContent {
            hostView = LocalView.current
            val navController = rememberNavController()
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalHostUiBlocker provides blocker,
                ) {
                    AppShell(
                        navController = navController,
                        entrySource = EntrySource.NORMAL,
                        onboardingCompleted = true,
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.runOnIdle {
            val ime = WindowInsetsCompat.Type.ime()
            val visibleInsets = WindowInsetsCompat.Builder()
                .setInsets(ime, Insets.of(0, 0, 0, 280))
                .setVisible(ime, true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(hostView, visibleInsets)
        }
        compose.onNode(hasSetTextAction()).performTextInput("28")
        compose.runOnIdle {
            val ime = WindowInsetsCompat.Type.ime()
            val hiddenInsets = WindowInsetsCompat.Builder()
                .setInsets(ime, Insets.NONE)
                .setVisible(ime, false)
                .build()
            ViewCompat.dispatchApplyWindowInsets(hostView, hiddenInsets)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("app-shell-bottom-dock").assertIsDisplayed()
        assertTrue(blocker.homeSearchActive)

        // Al vaciar la query pulsando el botón de limpiar (sin re-enfocar el campo), cesa el bloqueo.
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.search_clear)).performClick()
        compose.waitForIdle()
        assertFalse(blocker.homeSearchActive)
    }

    @Test
    fun appShellConHostUiLibreMuestraComunicadoYSuEntradaExternaLoBloqueaHastaReset() {
        val app = ApplicationProvider.getApplicationContext<BusDonostiaApp>()
        val container = app.container
        val uniqueId = "app-shell-test-${System.nanoTime()}"
        val testConfig = ApiConfig.default().copy(
            inAppMessaging = announcementConfig(id = uniqueId, dest = InAppActionDestination.SETTINGS).copy(
                announcement = announcementConfig(id = uniqueId).announcement!!.copy(
                    startEpochMs = 1_000L,
                    endEpochMs = 4_000_000_000_000L,
                ),
            ),
        )
        runBlocking<Unit> {
            container.configRepository.configSource.first { it != ConfigSource.DEFAULTS }
        }
        container.configRepository.initializeFromDisk { testConfig }
        var entrySource by mutableStateOf(EntrySource.NOTIFICATION)

        try {
            compose.setContent {
                val navController = rememberNavController()
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        AppShell(
                            navController = navController,
                            entrySource = entrySource,
                            onboardingCompleted = true,
                        )
                    }
                }
            }
            compose.runOnUiThread {
                compose.activity.window.callback?.onWindowFocusChanged(true)
            }
            compose.waitForIdle()
            // Entrada por notificación o deep link bloquea el comunicado mientras siga pendiente
            compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

            entrySource = EntrySource.DEEP_LINK
            compose.waitForIdle()
            compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

            entrySource = EntrySource.NORMAL
            compose.waitForIdle()
            // Limpiamos si se llegó a abrir tras recuperar foco en Robolectric
            container.inAppCoordinator.dismissActive()
        } finally {
            container.inAppCoordinator.dismissActive()
            container.configRepository.initializeFromDisk { ApiConfig.default() }
        }
    }

    @Test
    fun resolveEntrySourceClasificaEntradaNormalNotificacionYDeepLink() {
        assertEquals(EntrySource.NORMAL, resolveEntrySource(null))
        assertEquals(EntrySource.NORMAL, resolveEntrySource(Intent(Intent.ACTION_MAIN)))
        assertEquals(
            EntrySource.NOTIFICATION,
            resolveEntrySource(Intent().putExtra(EXTRA_FROM_NOTIFICATION, true)),
        )
        assertEquals(
            EntrySource.DEEP_LINK,
            resolveEntrySource(
                Intent(Intent.ACTION_VIEW, Uri.parse("dbus://stop/1281?highlightLine=28")),
            ),
        )
    }

    @Test
    fun ajustesManualesNovedadesYRecomendarSharesheetCondicionalYBack() {
        val store = FakeStore()
        val events = mutableListOf<InAppTelemetryEvent>()
        var config = announcementConfig()
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, t0, t0) },
            currentVersionCodeProvider = { 5 },
            configProvider = { config },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )
        var route by mutableStateOf(DetailRoutes.SETTINGS)
        var shareResult by mutableStateOf(true)
        val launchedIntents = mutableListOf<Intent>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    InAppMessageHost(
                        coordinator = coordinator,
                        sessionId = 1L,
                        hostUi = normalHostUi(route = route),
                        inAppConfig = config,
                        onNavigate = {},
                        openExternalIntent = { intent ->
                            launchedIntents += intent
                            shareResult
                        },
                    )
                }
            }
        }

        // 1. Novedades manual desde Ajustes: no gasta cuota automática ni toca Review
        coordinator.requestManual(ManualInAppRequest.WhatsNew)
        compose.onNodeWithTag("inapp-whats-new-dialog").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.inapp_close)).performClick()
        compose.onAllNodesWithTag("inapp-whats-new-dialog").assertCountEquals(0)
        assertNull(store.state.lastReviewAttemptMs)

        // 2. Pre-prompt «Ahora no»: cierra sin Sharesheet ni telemetría de compartir
        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        compose.onNodeWithTag("inapp-recommend-dialog").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.inapp_recommend_not_now)).performClick()
        compose.onAllNodesWithTag("inapp-recommend-dialog").assertCountEquals(0)
        assertTrue(launchedIntents.isEmpty())
        assertTrue(InAppTelemetryEvent.SHARE_SHEET_OPENED !in events)

        // 3. Cierre con Back (`onDismissRequest`): no lanza Sharesheet
        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        compose.onNodeWithTag("inapp-recommend-dialog").assertIsDisplayed()
        compose.runOnUiThread {
            @Suppress("DEPRECATION")
            ShadowDialog.getLatestDialog()?.onBackPressed()
        }
        compose.onAllNodesWithTag("inapp-recommend-dialog").assertCountEquals(0)
        assertTrue(launchedIntents.isEmpty())

        // 4. Compartir cuando falla el selector (devuelve false): NO registra SHARE_SHEET_OPENED
        shareResult = false
        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        compose.onNodeWithText(compose.activity.getString(R.string.inapp_recommend_share)).performClick()
        assertEquals(1, launchedIntents.size)
        assertTrue(InAppTelemetryEvent.SHARE_SHEET_OPENED !in events)

        // 5. Compartir con éxito (devuelve true): lanza chooser con copy localizado + URL Play y registra evento
        shareResult = true
        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        compose.onNodeWithText(compose.activity.getString(R.string.inapp_recommend_share)).performClick()
        assertEquals(2, launchedIntents.size)
        assertEquals(1, events.count { it == InAppTelemetryEvent.SHARE_SHEET_OPENED })

        val chooser = launchedIntents.last()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val inner = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, inner.action)
        assertEquals("text/plain", inner.type)
        val expectedUrl = playStoreUrl(BuildConfig.APPLICATION_ID)
        assertTrue(inner.getStringExtra(Intent.EXTRA_TEXT)!!.contains(expectedUrl))

        // 6. La presentación manual no agotó el cupo automático al volver a HOME
        route = HostUiContext.HOME_ROUTE
        compose.onNodeWithTag("inapp-announcement-dialog").assertIsDisplayed()
        assertNull(store.state.lastReviewAttemptMs)
    }

    @Test
    fun copyDeCompartirLocalizadaEnEsEuEnYIntentsDeFeedbackYPlayLimpios() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val url = playStoreUrl(BuildConfig.APPLICATION_ID)
        listOf("es", "eu", "en").forEach { tag ->
            val cfg = Configuration(base.resources.configuration).apply {
                setLocales(LocaleList(Locale.forLanguageTag(tag)))
            }
            val localized = base.createConfigurationContext(cfg)
            val msg = localized.getString(R.string.settings_share_app_message, url)
            assertTrue("El mensaje en $tag debe incluir la URL de Google Play", msg.contains(url))
            assertTrue("El mensaje en $tag debe tener contenido previo a la URL", msg.substringBefore(url).isNotBlank())
        }

        val feedback = feedbackIntent()
        assertEquals(Intent.ACTION_VIEW, feedback.action)
        assertEquals(FEEDBACK_ISSUE_URL, feedback.data.toString())
        assertEquals(setOf("template"), feedback.data?.queryParameterNames)
        assertEquals("feedback.yml", feedback.data?.getQueryParameter("template"))

        val play = playStoreIntent(BuildConfig.APPLICATION_ID)
        assertEquals(Intent.ACTION_VIEW, play.action)
        assertEquals(url, play.data.toString())

        var feedbackClicks = 0
        var playClicks = 0
        compose.setContent {
            BusDonostiaTheme {
                SettingsContent(
                    state = SettingsUiState(),
                    onRateOnPlay = { playClicks++ },
                    onFeedback = { feedbackClicks++ },
                )
            }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.settings_feedback_public_hint))
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.settings_feedback))
            .performScrollTo()
            .performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.settings_rate_play))
            .performScrollTo()
            .performClick()
        assertEquals(1, feedbackClicks)
        assertEquals(1, playClicks)
    }

    @Test
    fun fakeReviewGatewaySeLanzaTrasTresDiasDistintosYPersisteCooldown() = runBlocking {
        val store = FakeStore()
        val events = mutableListOf<InAppTelemetryEvent>()
        val reviewGateway = FakeInAppReviewGateway(available = true, result = ReviewLaunchResult.Launched)
        val config = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, t0 - 10_000L, t0 - 10_000L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { config },
            nowMs = { t0 },
            isReviewAvailable = { reviewGateway.isAvailable() },
            onEvent = events::add,
        )

        coordinator.onSignal(InAppUserSignal.ArrivalsVisible("2026-12-01"))
        coordinator.onSignal(InAppUserSignal.ArrivalsVisible("2026-12-02"))
        coordinator.onSignal(InAppUserSignal.ArrivalsVisible("2026-12-03"))

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    InAppMessageHost(
                        coordinator = coordinator,
                        sessionId = 1L,
                        hostUi = normalHostUi(),
                        inAppConfig = config,
                        onNavigate = {},
                        reviewGateway = reviewGateway,
                    )
                }
            }
        }

        compose.waitForIdle()
        assertEquals(1, reviewGateway.launchCalls)
        assertSame(compose.activity, reviewGateway.lastActivity)
        assertEquals(t0, store.state.lastReviewAttemptMs)
        assertTrue(InAppTelemetryEvent.REVIEW_ATTEMPTED in events)
    }

    @Test
    fun liveAvailableFetchedAtMsSoloEmiteConLiveYFilasVisibles() {
        val arrival = Arrival("28", "32", "Ospitaleak", 3, "10:15", ArrivalSource.LIVE, 1000L, null)
        assertEquals(
            1234L,
            liveAvailableFetchedAtMs(
                ArrivalsView.Live(listOf(arrival), null, 1234L),
                hasVisibleRows = true,
            ),
        )
        assertNull(
            liveAvailableFetchedAtMs(
                ArrivalsView.Live(listOf(arrival), null, 1234L),
                hasVisibleRows = false,
            ),
        )
        assertNull(liveAvailableFetchedAtMs(ArrivalsView.Loading, hasVisibleRows = true))
        assertNull(liveAvailableFetchedAtMs(ArrivalsView.Empty(null), hasVisibleRows = false))
        assertNull(liveAvailableFetchedAtMs(ArrivalsView.Error, hasVisibleRows = false))
        assertNull(
            liveAvailableFetchedAtMs(
                ArrivalsView.Degraded(DegradedReason.NO_SERVICE, emptyList(), null, 1234L),
                hasVisibleRows = false,
            ),
        )
        assertNull(
            liveAvailableFetchedAtMs(
                ArrivalsView.Degraded(DegradedReason.STALE, listOf(arrival), null, 1234L),
                hasVisibleRows = true,
            ),
        )
    }

    @Test
    fun homeUiStateYHomeScreenRespetanHomeExpandedFavoritesMax() {
        val catalog = Catalog(
            schemaVersion = 1,
            generatedAt = "2026-12-01T00:00:00Z",
            source = "dbus",
            attribution = "dbus",
            coordinates = CatalogCoordinatesMeta("2026-12-01T00:00:00Z", "osm", "© OpenStreetMap contributors"),
            lines = listOf(
                CatalogLine("32", "28", listOf("Ospitaleak"), listOf("1")),
                CatalogLine("5", "5", listOf("Benta Berri"), listOf("2")),
            ),
            itineraries = emptyList(),
            stops = listOf(
                CatalogStop("1", "Boulevard 9", listOf("28"), listOf("Ospitaleak"), 43.32, -1.98),
                CatalogStop("2", "Askatasuna 21", listOf("5"), listOf("Benta Berri"), 43.31, -1.98),
            ),
        )
        val favorites = listOf(
            Favorite(FavoriteType.STOP, "1", null, 100L),
            Favorite(FavoriteType.STOP, "2", null, 200L),
        )
        val uiState = homeUiState(
            catalogResult = Result.success(catalog),
            favorites = favorites,
            alerts = emptyList(),
            feeds = emptyMap(),
            nowMs = t0,
            uiLimitsConfig = UiLimitsConfig(homeExpandedFavoritesMax = 1),
        )
        assertEquals(1, uiState.homeExpandedFavoritesMax)
        assertEquals(2, uiState.favorites.size)

        val app = ApplicationProvider.getApplicationContext<BusDonostiaApp>()
        val container = app.container
        runBlocking<Unit> {
            withTimeout(10_000) {
                container.catalog.first { it != null }
                container.configRepository.configSource.first { it != ConfigSource.DEFAULTS }
                container.database.favorites().delete(favoriteId(FavoriteType.STOP, "1", null))
                container.database.favorites().delete(favoriteId(FavoriteType.STOP, "2", null))
                container.toggleFavorite(FavoriteType.STOP, "1", null, 100L)
                container.toggleFavorite(FavoriteType.STOP, "2", null, 200L)
            }
        }
        container.configRepository.initializeFromDisk {
            ApiConfig.default().copy(uiLimits = UiLimitsConfig(homeExpandedFavoritesMax = 1))
        }

        try {
            compose.setContent {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        HomeScreen(
                            onNavigate = { _: Destination -> },
                            onOpenStop = { _, _, _ -> },
                            onOpenLine = {},
                            onOpenSettings = {},
                            onOpenAlertEditor = {},
                        )
                    }
                }
            }
            compose.waitForIdle()
            // Con 2 favoritas y tope homeExpandedFavoritesMax=1, ninguna se auto-expande
            compose.onAllNodesWithText(compose.activity.getString(R.string.home_open_stop)).assertCountEquals(0)
        } finally {
            runBlocking<Unit> {
                container.database.favorites().delete(favoriteId(FavoriteType.STOP, "1", null))
                container.database.favorites().delete(favoriteId(FavoriteType.STOP, "2", null))
            }
            container.configRepository.initializeFromDisk { ApiConfig.default() }
        }
    }

    @Test
    fun anuncioAbiertoCaducadoSeCierraAlExpirarRelojYBloqueaAccionSiCaducoAntesDelToque() {
        val store = FakeStore()
        var clock = t0
        var config by mutableStateOf(
            InAppMessagingConfig(
                whatsNew = WhatsNewConfig(enabled = false),
                announcement = announcementConfig("expiring-1").announcement!!.copy(
                    startEpochMs = t0 - 1_000L,
                    endEpochMs = t0 + 10_000L,
                ),
            ),
        )
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, t0, t0) },
            currentVersionCodeProvider = { 5 },
            configProvider = { config },
            nowMs = { clock },
            isReviewAvailable = { false },
        )
        var expiryGate = CompletableDeferred<Unit>()
        val navigated = mutableListOf<InAppActionDestination>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    InAppMessageHost(
                        coordinator = coordinator,
                        sessionId = 1L,
                        hostUi = normalHostUi(),
                        inAppConfig = config,
                        onNavigate = navigated::add,
                        nowMs = { clock },
                        waitUntilExpiry = { expiryGate.await() },
                    )
                }
            }
        }

        // Caso A: al alcanzar endEpochMs mientras el diálogo sigue abierto, se cierra automáticamente.
        compose.onNodeWithTag("inapp-announcement-dialog").assertIsDisplayed()
        clock = t0 + 10_000L
        expiryGate.complete(Unit)
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

        // Caso B: el reloj supera endEpochMs justo antes de pulsar el CTA; cierra sin navegar.
        clock = t0
        expiryGate = CompletableDeferred()
        config = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            announcement = announcementConfig("expiring-2", dest = InAppActionDestination.ALERTS).announcement!!.copy(
                startEpochMs = t0 - 1_000L,
                endEpochMs = t0 + 10_000L,
            ),
        )
        coordinator.onNewForegroundSession()
        compose.onNodeWithTag("inapp-announcement-dialog").assertIsDisplayed()

        clock = t0 + 10_000L
        compose.onNodeWithText(compose.activity.getString(R.string.inapp_action_alerts)).performClick()
        compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
        assertTrue(navigated.isEmpty())
    }

    @Test
    fun hostConReviewUnavailableAlLanzarNoPersisteCooldownNiEmiteTelemetry() = runBlocking {
        val store = FakeStore()
        val events = mutableListOf<InAppTelemetryEvent>()
        val reviewGateway = FakeInAppReviewGateway(available = true, result = ReviewLaunchResult.Unavailable)
        val config = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            review = ReviewPromptConfig(enabled = true, minDistinctDays = 3, cooldownDays = 120),
        )
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, t0 - 10_000L, t0 - 10_000L) },
            currentVersionCodeProvider = { 5 },
            configProvider = { config },
            nowMs = { t0 },
            isReviewAvailable = { reviewGateway.isAvailable() },
            onEvent = events::add,
        )
        coordinator.onSignal(InAppUserSignal.ArrivalsVisible("2026-12-01"))
        coordinator.onSignal(InAppUserSignal.ArrivalsVisible("2026-12-02"))
        coordinator.onSignal(InAppUserSignal.ArrivalsVisible("2026-12-03"))

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    InAppMessageHost(
                        coordinator = coordinator,
                        sessionId = 1L,
                        hostUi = normalHostUi(),
                        inAppConfig = config,
                        onNavigate = {},
                        reviewGateway = reviewGateway,
                    )
                }
            }
        }

        compose.waitForIdle()
        assertEquals(1, reviewGateway.launchCalls)
        assertNull(store.state.lastReviewAttemptMs)
        assertNull(store.state.pendingReviewAttemptMs)
        assertFalse(InAppTelemetryEvent.REVIEW_ATTEMPTED in events)
    }

    @Test
    fun homeSoloAcreditaLlegadasEnViewportYNoCuandoFavoritoExpandidoQuedaFueraDePantalla() {
        val cards = (0 until 12).map { idx ->
            FavoriteStopCard(
                row = StopRow(
                    stopId = "stop-$idx",
                    name = "Parada $idx",
                    lineIds = listOf("28"),
                    starred = true,
                ),
                view = ArrivalsView.Empty(null),
                arrivals = emptyList(),
                rows = emptyList(),
            )
        }
        val firstCardKey = cards.first().key
        var uiState by mutableStateOf(
            HomeUiState(
                catalogReady = true,
                alertsLoaded = true,
                favorites = cards,
            ),
        )
        val listState = LazyListState()
        val recorded = mutableListOf<Long>()
        lateinit var scope: CoroutineScope

        compose.setContent {
            scope = rememberCoroutineScope()
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    HomeContent(
                        state = uiState,
                        onNavigate = {},
                        onOpenStop = { _, _, _ -> },
                        onOpenLine = {},
                        onOpenSettings = {},
                        onQueryChange = {},
                        expandedKey = firstCardKey,
                        onToggleFavorite = {},
                        onRefresh = {},
                        onOpenAlertEditor = {},
                        listState = listState,
                        onVisibleLiveArrivals = recorded::add,
                    )
                }
            }
        }
        compose.waitForIdle()
        assertTrue(recorded.isEmpty())

        // Desplazamos la lista hasta abajo: la tarjeta favorita expandida queda fuera del viewport
        compose.runOnUiThread {
            scope.launch { listState.scrollToItem(12) }
        }
        compose.waitForIdle()
        assertTrue(listState.layoutInfo.visibleItemsInfo.none { it.key == firstCardKey })

        // Respuesta nueva (p. ej. tras medianoche) mientras el favorito expandido está fuera de pantalla: NO acredita
        val arrivalAfterMidnight = Arrival("28", "32", "Ospitaleak", 3, "00:05", ArrivalSource.LIVE, 999_001L, null)
        uiState = uiState.copy(
            favorites = cards.mapIndexed { idx, card ->
                if (idx != 0) {
                    card
                } else {
                    card.copy(
                        view = ArrivalsView.Live(listOf(arrivalAfterMidnight), null, 999_001L),
                        arrivals = listOf(arrivalAfterMidnight),
                        rows = listOf(ArrivalRow("row-0", arrivalAfterMidnight, 3)),
                    )
                }
            },
        )
        compose.waitForIdle()
        assertTrue(recorded.isEmpty())

        // Al volver al viewport siendo visible y en RESUMED, ahora sí acredita la llegada real
        compose.runOnUiThread {
            scope.launch { listState.scrollToItem(0) }
        }
        compose.waitForIdle()
        assertTrue(listState.layoutInfo.visibleItemsInfo.any { it.key == firstCardKey })
        assertEquals(listOf(999_001L), recorded)
    }

    @Test
    fun reaperturaDeRecommendPromptMantieneDialogoNuevoAnteCallbackObsoleto() {
        val store = FakeStore()
        val events = mutableListOf<InAppTelemetryEvent>()
        val launchedIntents = mutableListOf<Intent>()
        val coordinator = InAppMessageCoordinator(
            store = store,
            installMetadataReader = InstallMetadataReader { InstallMetadataSnapshot(5, t0, t0) },
            currentVersionCodeProvider = { 5 },
            configProvider = { InAppMessagingConfig() },
            nowMs = { t0 },
            isReviewAvailable = { false },
            onEvent = events::add,
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    InAppMessageHost(
                        coordinator = coordinator,
                        sessionId = 1L,
                        hostUi = normalHostUi(DetailRoutes.SETTINGS),
                        inAppConfig = InAppMessagingConfig(),
                        onNavigate = {},
                        openExternalIntent = { intent ->
                            launchedIntents += intent
                            true
                        },
                    )
                }
            }
        }

        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        val showing1 = coordinator.activeShowing.value!!
        compose.onNodeWithTag("inapp-recommend-dialog").assertIsDisplayed()
        assertTrue(coordinator.dismiss(showing1))
        compose.onAllNodesWithTag("inapp-recommend-dialog").assertCountEquals(0)

        coordinator.requestManual(ManualInAppRequest.RecommendPrompt)
        val showing2 = coordinator.activeShowing.value!!
        assertNotEquals(showing1.id, showing2.id)
        compose.onNodeWithTag("inapp-recommend-dialog").assertIsDisplayed()

        // Callbacks obsoletos de apertura #1 no cierran ni consumen apertura #2
        assertFalse(coordinator.dismiss(showing1))
        assertFalse(coordinator.tryConfirmAction(showing1))
        compose.onNodeWithTag("inapp-recommend-dialog").assertIsDisplayed()
        assertEquals(showing2, coordinator.activeShowing.value)

        // Acción de compartir sobre #2 funciona una sola vez y cierra #2
        compose.onNodeWithText(compose.activity.getString(R.string.inapp_recommend_share)).performClick()
        compose.onAllNodesWithTag("inapp-recommend-dialog").assertCountEquals(0)
        assertEquals(1, launchedIntents.size)
        assertEquals(1, events.count { it == InAppTelemetryEvent.SHARE_SHEET_OPENED })
        assertNull(coordinator.activeShowing.value)
    }
}
