package eus.busdonostia.app.ui.settings

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.data.settings.AppLanguage
import eus.busdonostia.app.data.settings.ThemeMode
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.domain.ClockDriftDiagnostic
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi", application = Application::class)
class SettingsScreenUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun recomendarBadatorYNovedadesYFeedbackYPlaySoloInvocanSusAccionesAlPulsar() {
        var whatsNew = 0
        var recommend = 0
        var ratePlay = 0
        var feedback = 0
        compose.setContent {
            BusDonostiaTheme {
                SettingsContent(
                    state = SettingsUiState(),
                    onWhatsNew = { whatsNew++ },
                    onRecommend = { recommend++ },
                    onRateOnPlay = { ratePlay++ },
                    onFeedback = { feedback++ },
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.settings_feedback_public_hint))
            .performScrollTo()
            .assertIsDisplayed()

        listOf(
            R.string.settings_whats_new to { whatsNew },
            R.string.settings_recommend_app to { recommend },
            R.string.settings_rate_play to { ratePlay },
            R.string.settings_feedback to { feedback },
        ).forEachIndexed { idx, (resId, counter) ->
            val node = compose.onNodeWithText(context.getString(resId))
            node.performScrollTo().assertIsDisplayed()
            compose.runOnIdle { assertEquals(0, counter()) }
            node.performClick()
            compose.runOnIdle { assertEquals(1, counter()) }
        }
    }

    @Test
    fun notificacionesYBateriaReflejanEstadosYConservanDiagnosticosDeC() {
        val uiState = mutableStateOf(
            SettingsUiState(
                status = SystemStatus(
                    notificationsEnabled = true,
                    batteryUnrestricted = true,
                    arrivalsChannelEnabled = true,
                    alarmChannelEnabled = true,
                ),
                catalog = Result.success(SettingsMatrixUiTest.sampleCatalog()),
            ),
        )
        var batteryClicks = 0

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    SettingsContent(
                        state = uiState.value,
                        onBatteryGuide = { batteryClicks++ },
                    )
                }
            }
        }

        // Todo activo y sin restricciones: sin avisos de error, sin punto de batería y fila de batería no clicable.
        compose.onNodeWithTag("settings-notifications-item").performScrollTo().assertHasClickAction()
        compose.onNodeWithText(context.getString(R.string.settings_notifications_on), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.settings_notifications_off_hint), useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("settings-notifications-dot", useUnmergedTree = true).assertDoesNotExist()

        compose.onNodeWithTag("settings-battery-item").performScrollTo().assertHasNoClickAction()
        compose.onNodeWithText(context.getString(R.string.settings_battery_ok), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("settings-battery-dot", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.settings_battery_late_trigger_hint), useUnmergedTree = true).assertDoesNotExist()

        // Canal bloqueado y batería restringida (sin retraso aún): aparece punto de atención y acción clicable.
        compose.runOnIdle {
            uiState.value = uiState.value.copy(
                status = SystemStatus(
                    notificationsEnabled = true,
                    batteryUnrestricted = false,
                    arrivalsChannelEnabled = false,
                    alarmChannelEnabled = true,
                ),
                batteryLateTrigger = false,
            )
        }
        compose.onNodeWithText(context.getString(R.string.settings_notifications_channels_blocked), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.settings_notifications_channels_blocked_hint), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("settings-notifications-dot", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("settings-battery-dot", useUnmergedTree = true).assertExists()
        compose.onNodeWithText(context.getString(R.string.settings_battery_late_trigger_hint), useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("settings-battery-item").performScrollTo().performClick()
        assertEquals(1, batteryClicks)

        // Disparo tardío detectado + deriva de reloj (integración de C): ambos presentes.
        compose.runOnIdle {
            uiState.value = uiState.value.copy(
                batteryLateTrigger = true,
                clockDrift = ClockDriftDiagnostic(driftMinutes = 35, thresholdMinutes = 5, observedAtMs = 1_732_998_300_000L),
            )
        }
        compose.onNodeWithTag("settings-battery-item").performScrollTo()
        compose.onNodeWithText(context.getString(R.string.settings_battery_late_trigger_hint), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("settings-battery-dot", useUnmergedTree = true).assertExists()

        val driftBanner = compose.onNodeWithText(
            context.getString(R.string.settings_clock_drift_banner, context.getString(R.string.minutes_short, 35)),
            useUnmergedTree = true,
        )
        driftBanner.performScrollTo().assertIsDisplayed()

        // Desfase genuino mayor de una hora: se presenta compacto en horas/minutos localizados.
        compose.runOnIdle {
            uiState.value = uiState.value.copy(
                clockDrift = ClockDriftDiagnostic(driftMinutes = 95, thresholdMinutes = 5, observedAtMs = 1_732_998_300_000L),
            )
        }
        compose.onNodeWithText(
            context.getString(R.string.settings_clock_drift_banner, context.getString(R.string.hours_minutes_short, 1, 35)),
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()

        compose.runOnIdle {
            uiState.value = uiState.value.copy(
                clockDrift = ClockDriftDiagnostic(driftMinutes = 360, thresholdMinutes = 5, observedAtMs = 1_732_998_300_000L),
            )
        }
        compose.onNodeWithText(
            context.getString(R.string.settings_clock_drift_banner, context.getString(R.string.hours_short, 6)),
            useUnmergedTree = true,
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun accionesDeAjustesInvocanTodosSusCallbacksSinEstadoGlobal() {
        var backClicks = 0
        var chosenTheme: ThemeMode? = null
        var chosenLanguage: AppLanguage? = null
        var notificationClicks = 0
        var licensesClicks = 0
        var privacyClicks = 0

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    SettingsContent(
                        state = SettingsUiState(
                            theme = ThemeMode.SYSTEM,
                            language = AppLanguage.ES,
                            catalog = Result.success(SettingsMatrixUiTest.sampleCatalog()),
                        ),
                        onBack = { backClicks++ },
                        onThemeChange = { chosenTheme = it },
                        onLanguageChange = { chosenLanguage = it },
                        onNotificationSettings = { notificationClicks++ },
                        onLicenses = { licensesClicks++ },
                        onPrivacy = { privacyClicks++ },
                    )
                }
            }
        }

        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        assertEquals(1, backClicks)

        compose.onNodeWithText(context.getString(R.string.settings_theme_dark)).performClick()
        assertEquals(ThemeMode.DARK, chosenTheme)

        compose.onNodeWithText(context.getString(R.string.settings_language_eu)).performClick()
        assertEquals(AppLanguage.EU, chosenLanguage)

        compose.onNodeWithTag("settings-notifications-item").performScrollTo().performClick()
        assertEquals(1, notificationClicks)

        compose.onNodeWithText(context.getString(R.string.settings_licenses)).performScrollTo().performClick()
        assertEquals(1, licensesClicks)

        compose.onNodeWithText(context.getString(R.string.settings_privacy_policy)).performScrollTo().performClick()
        assertEquals(1, privacyClicks)
    }

    @Test
    fun elCreditoDeOpenStreetMapNoDependeDeQueElCatalogoHayaCargado() {
        val uiState = mutableStateOf(SettingsUiState(catalog = null))

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    SettingsContent(state = uiState.value)
                }
            }
        }

        val osmCredit = context.getString(R.string.settings_credit_osm)
        compose.onNodeWithText(osmCredit).performScrollTo().assertIsDisplayed()

        compose.runOnIdle {
            uiState.value = SettingsUiState(catalog = Result.failure(IllegalStateException("catálogo ilegible")))
        }
        compose.onNodeWithText(context.getString(R.string.catalog_error_title)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(osmCredit).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hojaDeLicenciasMuestraCreditosSinDuplicarOpenStreetMap() {
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    LicenciasSheet(onDismiss = {})
                }
            }
        }

        compose.onNodeWithText(context.getString(R.string.settings_licenses)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.settings_credit_times)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.settings_credit_stops)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.settings_credit_fonts)).assertIsDisplayed()
        assertTrue(
            "La atribución de OpenStreetMap no debe duplicarse en la hoja de licencias",
            compose.onAllNodesWithText("OpenStreetMap", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }
}
