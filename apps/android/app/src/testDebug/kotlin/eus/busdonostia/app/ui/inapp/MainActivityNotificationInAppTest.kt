package eus.busdonostia.app.ui.inapp

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.MainActivity
import eus.busdonostia.app.R
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.config.ConfigSource
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.Firing
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.LocalizedInAppCopy
import eus.busdonostia.app.domain.WhatsNewConfig
import eus.busdonostia.app.domain.inapp.InAppPresentation
import eus.busdonostia.app.engine.createNotificationChannels
import eus.busdonostia.app.engine.notifyArrival
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class MainActivityNotificationInAppTest {
    init {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var app: BusDonostiaApp

    @Before
    fun prepareContainer() = runBlocking<Unit> {
        app = ApplicationProvider.getApplicationContext()
        withTimeout(10_000) {
            app.container.settings.ready.first { it }
            app.container.settings.setOnboardingDone()
            app.container.settings.onboardingDone.first { it }
            app.container.catalog.first { it != null }
            app.container.configRepository.configSource.first { it != ConfigSource.DEFAULTS }
        }
        app.container.inAppCoordinator.dismissActive()
        app.container.configRepository.initializeFromDisk { ApiConfig.default() }
    }

    @After
    fun resetContainer() {
        app.container.inAppCoordinator.dismissActive()
        app.container.configRepository.initializeFromDisk { ApiConfig.default() }
    }

    private fun testAnnouncementConfig(id: String): ApiConfig = ApiConfig.default().copy(
        inAppMessaging = InAppMessagingConfig(
            whatsNew = WhatsNewConfig(enabled = false),
            announcement = AnnouncementConfig(
                id = id,
                revision = 1,
                enabled = true,
                minVersionCode = 1,
                startEpochMs = 1_000L,
                endEpochMs = 4_000_000_000_000L,
                localizedCopy = LocalizedInAppCopy(
                    es = LocalizedCopyEntry("Aviso prueba", "Detalle prueba"),
                    eu = LocalizedCopyEntry("Proba oharra", "Proba xehetasuna"),
                    en = LocalizedCopyEntry("Test notice", "Test detail"),
                ),
                actionDestination = InAppActionDestination.SETTINGS,
            ),
        ),
    )

    private fun buildRealArrivalNotificationIntent(stopId: String = "1", lineId: String = "28"): Intent {
        createNotificationChannels(app)
        val rule = AlertRule(
            id = "audit-notif-$stopId-$lineId",
            stopId = stopId,
            stopName = "Boulevard 9",
            lineId = lineId,
            destination = "Ospitaleak",
            minutesAhead = 5,
            createdAtMs = 1_000L,
            mode = AlertMode.NOTIFICATION,
        )
        val arrival = Arrival(
            lineId = lineId,
            internalLineId = "32",
            destination = "Ospitaleak",
            minutesAtFetch = 4,
            clockTime = "10:15",
            source = ArrivalSource.LIVE,
            fetchedAtMs = 50_000L,
            colorArgb = null,
        )
        notifyArrival(app, Firing(rule, arrival), nowMs = 50_000L)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = shadowOf(nm).getNotification(rule.id, 3)
        return Intent(shadowOf(posted.contentIntent).savedIntent)
    }

    private fun focusWindowAndAwaitAnnouncement() {
        compose.waitUntil(timeoutMillis = 5_000) {
            app.container.inAppCoordinator.activeShowing.value?.presentation is InAppPresentation.Announcement
        }
        compose.onNodeWithTag("inapp-announcement-dialog").assertIsDisplayed()
    }

    private fun ActivityController<MainActivity>.grantWindowFocus() {
        get().window.decorView.dispatchWindowFocusChanged(true)
        compose.waitForIdle()
    }

    private inline fun <T> withMainActivity(
        intent: Intent,
        block: (ActivityController<MainActivity>) -> T,
    ): T {
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        controller.grantWindowFocus()
        return try {
            block(controller)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun notificacionEnFrioDesdeNotifyArrivalAbreParadaYSinDialogoAutomatico() {
        val campaignId = "cold-notif-${System.nanoTime()}"
        app.container.configRepository.initializeFromDisk { testAnnouncementConfig(campaignId) }
        val realIntent = buildRealArrivalNotificationIntent(stopId = "1", lineId = "28")

        withMainActivity(realIntent) {
            assertNull(app.container.inAppCoordinator.activeShowing.value)
            compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
            compose.onNodeWithText("Boulevard 9").assertIsDisplayed()
        }
    }

    @Test
    fun notificacionEnCalientePorRecreacionClearTaskDescartaDialogoAbiertoSobreInicio() {
        val campaignId = "warm-cleartask-${System.nanoTime()}"
        app.container.configRepository.initializeFromDisk { testAnnouncementConfig(campaignId) }
        app.container.inAppCoordinator.onNewForegroundSession()

        withMainActivity(Intent(app, MainActivity::class.java)) {
            focusWindowAndAwaitAnnouncement()
        }

        // El diálogo automático permanecía activo en el estado de proceso antes de la recreación por notificación.
        assertTrue(app.container.inAppCoordinator.activeShowing.value?.presentation is InAppPresentation.Announcement)

        // Simula pulsar una notificación caliente con FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK.
        val realIntent = buildRealArrivalNotificationIntent(stopId = "1", lineId = "28")
        withMainActivity(realIntent) {
            assertNull(app.container.inAppCoordinator.activeShowing.value)
            compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
            compose.onNodeWithText("Boulevard 9").assertIsDisplayed()
        }
    }

    @Test
    fun notificacionEnCalientePorOnNewIntentCierraDialogoAbiertoYSinReabrirSobreParada() {
        val campaignId = "warm-newintent-${System.nanoTime()}"
        app.container.configRepository.initializeFromDisk { testAnnouncementConfig(campaignId) }
        app.container.inAppCoordinator.onNewForegroundSession()
        val realIntent = buildRealArrivalNotificationIntent(stopId = "1", lineId = "28")

        withMainActivity(Intent(app, MainActivity::class.java)) { controller ->
            focusWindowAndAwaitAnnouncement()

            controller.newIntent(realIntent)
            compose.waitForIdle()

            assertNull(app.container.inAppCoordinator.activeShowing.value)
            compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)
            compose.onNodeWithText("Boulevard 9").assertIsDisplayed()
        }
    }

    @Test
    fun rotacionEnHomeConAnuncioAbiertoConservaDialogoYPresentacionesManualesEnAjustes() {
        val campaignId = "rotate-home-${System.nanoTime()}"
        app.container.configRepository.initializeFromDisk { testAnnouncementConfig(campaignId) }
        app.container.inAppCoordinator.onNewForegroundSession()

        withMainActivity(Intent(app, MainActivity::class.java)) { controller ->
            focusWindowAndAwaitAnnouncement()

            controller.recreate()
            controller.grantWindowFocus()

            assertTrue(app.container.inAppCoordinator.activeShowing.value?.presentation is InAppPresentation.Announcement)
            compose.onNodeWithTag("inapp-announcement-dialog").assertIsDisplayed()

            // Cerrar y abrir Ajustes -> Novedades manual permanece visible sobre ruta SETTINGS
            compose.onNodeWithText(app.getString(R.string.inapp_close)).performClick()
            compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

            compose.onNode(
                hasContentDescription(app.getString(R.string.settings_open)) or
                    hasContentDescription(app.getString(R.string.settings_attention_badge)),
            ).performClick()
            compose.waitForIdle()
            compose.onNodeWithText(app.getString(R.string.settings_whats_new))
                .performScrollTo()
                .performClick()
            compose.onNodeWithTag("inapp-whats-new-dialog").assertIsDisplayed()
        }
    }

    @Test
    fun busquedaConQueryNoVaciaEImeOcultoSuprimeAnuncioEnMainActivityYSoloDesbloqueaAlLimpiar() {
        val campaignId = "main-search-ime-hidden-${System.nanoTime()}"
        app.container.inAppCoordinator.onNewForegroundSession()

        withMainActivity(Intent(app, MainActivity::class.java)) { controller ->
            controller.get().runOnUiThread {
                val root = controller.get().window.decorView
                val ime = WindowInsetsCompat.Type.ime()
                val visibleInsets = WindowInsetsCompat.Builder()
                    .setInsets(ime, Insets.of(0, 0, 0, 280))
                    .setVisible(ime, true)
                    .build()
                ViewCompat.dispatchApplyWindowInsets(root, visibleInsets)
            }
            compose.onNode(hasSetTextAction()).performTextInput("28")
            controller.get().runOnUiThread {
                val root = controller.get().window.decorView
                val ime = WindowInsetsCompat.Type.ime()
                val hiddenInsets = WindowInsetsCompat.Builder()
                    .setInsets(ime, Insets.NONE)
                    .setVisible(ime, false)
                    .build()
                ViewCompat.dispatchApplyWindowInsets(root, hiddenInsets)
            }
            compose.waitForIdle()
            compose.onNodeWithTag("app-shell-bottom-dock").assertIsDisplayed()

            // Activar anuncio mientras la búsqueda no vacía sigue visible sin teclado ni foco -> suprimido.
            app.container.configRepository.initializeFromDisk { testAnnouncementConfig(campaignId) }
            controller.grantWindowFocus()
            compose.waitForIdle()
            assertNull(app.container.inAppCoordinator.activeShowing.value)
            compose.onAllNodesWithTag("inapp-announcement-dialog").assertCountEquals(0)

            // Al limpiar la búsqueda se desbloquea el anuncio automático.
            compose.onNodeWithContentDescription(app.getString(R.string.search_clear)).performClick()
            compose.waitForIdle()
            focusWindowAndAwaitAnnouncement()
        }
    }
}
