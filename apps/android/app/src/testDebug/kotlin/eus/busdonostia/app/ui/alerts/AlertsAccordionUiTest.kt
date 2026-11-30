package eus.busdonostia.app.ui.alerts

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.engine.MonitoringStatus
import eus.busdonostia.app.engine.MonitoringStopReason
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.system.SystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertsAccordionUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun soloUnaTarjetaEditaYElInterruptorPliega() {
        val first = activeAlert("alert-one", "Miramon")
        val second = activeAlert("alert-two", "Altza")
        val advanceWrites = mutableListOf<Pair<String, Int>>()
        val modeWrites = mutableListOf<Pair<String, AlertMode>>()
        val activeWrites = mutableListOf<Pair<String, Boolean>>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertsContentView(
                        state = AlertsUiState(loading = false, active = listOf(first, second)),
                        system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                        snackbar = remember { SnackbarHostState() },
                        onNewAlert = {},
                        onChooseStop = {},
                        onOpenSettings = {},
                        onOpenNotificationSettings = {},
                        onOpenChannelSettings = {},
                        onRefresh = {},
                        onSetActive = { rule, active -> activeWrites += rule.id to active },
                        onSetAdvance = { rule, minutes -> advanceWrites += rule.id to minutes },
                        onSetMode = { rule, mode -> modeWrites += rule.id to mode },
                        onDelete = {},
                    )
                }
            }
        }

        val delete = context.getString(R.string.alert_delete)
        compose.onNodeWithText(delete).assertDoesNotExist()
        compose.onNodeWithText("Miramon").performClick()
        compose.onNodeWithText(context.getString(R.string.alert_minutes_chip, 8)).performClick()
        assertEquals(listOf(first.rule.id to 8), advanceWrites)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Altza"))
        compose.onNodeWithText("Altza").performClick()
        compose.onNodeWithText(context.getString(R.string.alert_mode_alarm)).performClick()
        assertEquals(listOf(second.rule.id to AlertMode.ALARM), modeWrites)
        assertEquals(1, compose.onAllNodesWithText(delete).fetchSemanticsNodes().size)
        val switchLabel = context.getString(R.string.alert_active_switch_for, "Boulevard 15", "28", "Altza")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Altza"))
        compose.onNodeWithContentDescription(switchLabel).performClick()
        assertEquals(listOf(second.rule.id to false), activeWrites)
        compose.onNodeWithText(delete).assertDoesNotExist()
    }

    @Test
    fun unAvisoInterrumpidoIndicaSuEstadoYPermiteReanudarEnUnToque() {
        val state = mutableStateOf(
            AlertsUiState(
                loading = false,
                active = listOf(activeAlert("alert-one", "Miramon")),
                monitoring = MonitoringStatus.Interrupted(MonitoringStopReason.TIME_LIMIT),
            ),
        )
        var resumes = 0
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertsContentView(
                        state = state.value,
                        system = SystemStatus(notificationsEnabled = false, batteryUnrestricted = false),
                        snackbar = remember { SnackbarHostState() },
                        onNewAlert = {},
                        onChooseStop = {},
                        onOpenSettings = {},
                        onOpenNotificationSettings = {},
                        onOpenChannelSettings = {},
                        onRefresh = {},
                        onSetActive = { _, _ -> },
                        onSetAdvance = { _, _ -> },
                        onSetMode = { _, _ -> },
                        onDelete = {},
                        onResumeMonitoring = {
                            resumes++
                            state.value = state.value.copy(monitoring = MonitoringStatus.Watching)
                        },
                    )
                }
            }
        }

        compose.onNodeWithText(context.getString(R.string.alerts_notifications_off)).assertExists()
        compose.onNodeWithText(context.getString(R.string.alerts_monitoring_time_limit)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.alerts_battery_restricted)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.alert_not_monitored)).assertExists()
        compose.onNodeWithText(context.getString(R.string.alert_resume)).performClick()
        compose.runOnIdle { assertEquals(1, resumes) }
        compose.onNodeWithText(context.getString(R.string.alert_not_monitored)).assertDoesNotExist()
    }

    private fun activeAlert(id: String, destination: String): AlertItem = AlertItem(
        rule = AlertRule(id, "1281", "Boulevard 15", "28", destination, 5, true, 1_700_000_000_000L),
        status = ComputedAlertStatus.ACTIVE,
        detail = AlertDetail.NONE,
        nextArrival = null,
        remainingMin = null,
    )
}
