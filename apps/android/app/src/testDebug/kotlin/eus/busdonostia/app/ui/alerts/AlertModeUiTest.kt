package eus.busdonostia.app.ui.alerts

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    fun `hoja sin titulo muestra ayuda solo en alarma con alarmTimeoutSec, actualiza CTA y nunca expone stopId`() {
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

        // En modo Notificación: sin ayuda de notificación, CTA «Guardar aviso» + «Avisa una vez»
        compose.onNodeWithText(notifLabel).assertExists()
        compose.onNodeWithText(alarmLabel).assertExists()
        compose.onNodeWithText(notifHint).assertDoesNotExist()
        compose.onNodeWithText(alarmHint90).assertDoesNotExist()
        compose.onNodeWithText(saveAlert).assertExists()
        compose.onNodeWithText(context.getString(R.string.alert_sheet_once_caption)).assertExists()

        // Al cambiar a Alarma: aparece la línea con alarmTimeoutSec y el CTA pasa a «Guardar alarma»
        compose.onNodeWithText(alarmLabel).performClick()
        compose.waitForIdle()

        assertEquals(listOf(AlertMode.ALARM), observed)
        compose.onNodeWithText(alarmHint90).assertExists()
        compose.onNodeWithText(saveAlarm).assertExists()
        compose.onNodeWithText("340", substring = true).assertDoesNotExist()
    }
}
