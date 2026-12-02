package eus.busdonostia.app.ui.alerts

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertModeUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `hoja muestra ayuda estable en notificacion y alarma con alarmTimeoutSec, actualiza CTA y nunca expone stopId`() {
        var mode by mutableStateOf(AlertMode.NOTIFICATION)
        val observed = mutableListOf<AlertMode>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertEditorSheetContent(
                        state = AlertEditUiState(
                            loading = false,
                            draft = AlertDraft(
                                stopId = "340",
                                stopName = "Pío Baroja 10",
                                lineId = "28",
                                destination = "Amara",
                                minutesAhead = 5,
                                mode = mode,
                            ),
                            stopName = "Pío Baroja 10",
                            stopLines = listOf("28"),
                            destinations = listOf("Amara"),
                            alarmTimeoutSec = 90,
                        ),
                        onSetMode = {
                            observed += it
                            mode = it
                        },
                    )
                }
            }
        }

        val notifLabel = context.getString(R.string.alert_mode_notification)
        val alarmLabel = context.getString(R.string.alert_mode_alarm)
        val notifHint = context.getString(R.string.alert_mode_notification_hint)
        val alarmHint90 = context.getString(R.string.alert_sheet_alarm_hint, 90)
        val saveAlert = context.getString(R.string.alert_save)
        val saveAlarm = context.getString(R.string.alert_save_alarm)

        // Sin título ni etiquetas retiradas ni vista previa
        compose.onNodeWithText(context.getString(R.string.alert_new_title)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.alert_step_stop)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.alert_step_minutes)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.alert_step_mode)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.alert_preview)).assertDoesNotExist()

        // En modo Notificación: ayuda visible en el hueco estable, CTA «Guardar aviso» + «Avisa una vez»
        compose.onNodeWithText(notifLabel).assertExists()
        compose.onNodeWithText(alarmLabel).assertExists()
        compose.onNodeWithText(notifHint).assertIsDisplayed()
        compose.onNodeWithText(alarmHint90).assertDoesNotExist()
        compose.onNodeWithText(saveAlert).assertExists()
        compose.onNodeWithText(context.getString(R.string.alert_sheet_once_caption)).assertExists()

        val slotBoundsNotif = compose.onNodeWithTag("alert-mode-helper-slot").getBoundsInRoot()
        val ctaBoundsNotif = compose.onNodeWithText(saveAlert).getBoundsInRoot()

        // Al cambiar a Alarma: misma posición/altura del hueco estable y del CTA, y texto con alarmTimeoutSec
        compose.onNodeWithText(alarmLabel).performClick()
        compose.waitForIdle()

        assertEquals(listOf(AlertMode.ALARM), observed)
        compose.onNodeWithText(alarmHint90).assertIsDisplayed()
        compose.onNodeWithText(notifHint).assertDoesNotExist()
        compose.onNodeWithText(saveAlarm).assertExists()
        val slotBoundsAlarm = compose.onNodeWithTag("alert-mode-helper-slot").getBoundsInRoot()
        val ctaBoundsAlarm = compose.onNodeWithText(saveAlarm).getBoundsInRoot()
        assertEquals("El hueco de ayuda debe mantener altura estable entre modos", slotBoundsNotif, slotBoundsAlarm)
        assertEquals("El CTA no debe saltar verticalmente al alternar modo", ctaBoundsNotif.top, ctaBoundsAlarm.top)
        compose.onNodeWithText("340", substring = true).assertDoesNotExist()
    }

    @Test
    fun `hueco de ayuda de modo se mantiene estable y legible con fuente grande y movimiento reducido`() {
        var mode by mutableStateOf(AlertMode.NOTIFICATION)
        val largeConfig = Configuration(context.resources.configuration).apply { fontScale = 1.5f }
        val largeContext = context.createConfigurationContext(largeConfig)

        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides largeContext,
                LocalConfiguration provides largeConfig,
                LocalDensity provides Density(LocalDensity.current.density, 1.5f),
                LocalReducedMotion provides true,
            ) {
                BusDonostiaTheme {
                    Box(Modifier.requiredWidth(320.dp)) {
                        AlertEditorSheetContent(
                            state = AlertEditUiState(
                                loading = false,
                                draft = AlertDraft(
                                    stopId = "340",
                                    stopName = "Pío Baroja 10",
                                    lineId = "28",
                                    destination = "Amara",
                                    minutesAhead = 5,
                                    mode = mode,
                                ),
                                stopName = "Pío Baroja 10",
                                stopLines = listOf("28"),
                                destinations = listOf("Amara"),
                                alarmTimeoutSec = 120,
                            ),
                            onSetMode = { mode = it },
                        )
                    }
                }
            }
        }

        val notifHint = largeContext.getString(R.string.alert_mode_notification_hint)
        val alarmHint = largeContext.getString(R.string.alert_sheet_alarm_hint, 120)
        compose.onNodeWithText(notifHint).assertIsDisplayed()
        val slotNotif = compose.onNodeWithTag("alert-mode-helper-slot").getBoundsInRoot()

        compose.onNodeWithText(largeContext.getString(R.string.alert_mode_alarm)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(alarmHint).assertIsDisplayed()
        val slotAlarm = compose.onNodeWithTag("alert-mode-helper-slot").getBoundsInRoot()
        assertEquals("El hueco de ayuda no debe cambiar de tamaño a 1.5x", slotNotif, slotAlarm)
    }
}
