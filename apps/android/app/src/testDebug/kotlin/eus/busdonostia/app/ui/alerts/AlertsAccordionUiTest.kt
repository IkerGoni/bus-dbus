package eus.busdonostia.app.ui.alerts

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.engine.MonitoringStatus
import eus.busdonostia.app.engine.MonitoringStopReason
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas de Mis avisos tras la retirada del acordeón (P1-1 / P1-7):
 * - Tocar una tarjeta abre la hoja única en `Edit(id)` sin desplegar acordeón inline.
 * - El interruptor pausa/reactiva directamente.
 * - Cabecera «Activos» solo se muestra cuando también hay pausados.
 * - Banner de batería compacto descartable + indicador de Ajustes.
 * - Aviso interrumpido muestra estado y permite «Reanudar» en un toque.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertsAccordionUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun tocarTarjetaAbreEdicionSinAcordeonYSwitchActivaOPausa() {
        val first = activeAlert("alert-one", "Miramon")
        val second = activeAlert("alert-two", "Altza")
        val editedIds = mutableListOf<String>()
        val activeWrites = mutableListOf<Pair<String, Boolean>>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertsContentView(
                        state = AlertsUiState(loading = false, active = listOf(first, second)),
                        system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                        snackbar = remember { SnackbarHostState() },
                        onNewAlert = {},
                        onEditAlert = { editedIds += it },
                        onChooseStop = {},
                        onOpenSettings = {},
                        onOpenNotificationSettings = {},
                        onOpenChannelSettings = {},
                        onRefresh = {},
                        onSetActive = { rule, active -> activeWrites += rule.id to active },
                    )
                }
            }
        }

        // Sin pausados: la cabecera «Activos» NO se muestra (P1-7).
        compose.onNodeWithText(context.getString(R.string.alerts_section_active).uppercase()).assertDoesNotExist()
        // Sin acordeón ni botón Eliminar inline.
        compose.onNodeWithText(context.getString(R.string.alert_delete)).assertDoesNotExist()

        compose.onNodeWithText("Miramon").performClick()
        compose.onNodeWithText("Altza").performClick()
        assertEquals(listOf("alert-one", "alert-two"), editedIds)
        compose.onNodeWithText(context.getString(R.string.alert_delete)).assertDoesNotExist()

        val switchLabel = context.getString(R.string.alert_active_switch_for, "Boulevard 15", "28", "Altza")
        compose.onNodeWithContentDescription(switchLabel).performClick()
        assertEquals(listOf("alert-two" to false), activeWrites)
    }

    @Test
    fun cabeceraActivosApareceSoloCuandoTambienHayPausadosYBannerDeBateriaEsDescartable() {
        val active = activeAlert("alert-one", "Miramon")
        val paused = AlertItem(
            rule = AlertRule("alert-paused", "340", "Pío Baroja 10", "5", "Benta Berri", 8, false, 1_700_000_000_000L),
            status = ComputedAlertStatus.INACTIVE,
            detail = AlertDetail.PAUSED,
            nextArrival = null,
            remainingMin = null,
        )
        val state = mutableStateOf(
            AlertsUiState(
                loading = false,
                active = listOf(active),
                silenced = listOf(paused),
                batteryBannerDismissed = false,
            ),
        )
        var dismissClicks = 0

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertsContentView(
                        state = state.value,
                        system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = false),
                        snackbar = remember { SnackbarHostState() },
                        onNewAlert = {},
                        onEditAlert = {},
                        onChooseStop = {},
                        onOpenSettings = {},
                        onOpenNotificationSettings = {},
                        onOpenChannelSettings = {},
                        onRefresh = {},
                        onSetActive = { _, _ -> },
                        onDismissBatteryBanner = {
                            dismissClicks++
                            state.value = state.value.copy(batteryBannerDismissed = true)
                        },
                    )
                }
            }
        }

        // Con activos y pausados: aparecen ambas cabeceras.
        compose.onNodeWithText(context.getString(R.string.alerts_section_active).uppercase()).assertExists()
        compose.onNodeWithText(context.getString(R.string.alerts_section_paused).uppercase()).assertExists()

        // Banner de batería visible y punto de atención en Ajustes.
        compose.onNodeWithText(context.getString(R.string.alerts_battery_restricted)).assertExists()
        compose.onNodeWithTag("settings-attention-dot", useUnmergedTree = true).assertExists()

        // Descartar banner lo oculta pero mantiene el indicador en Ajustes.
        compose.onNodeWithContentDescription(context.getString(R.string.alerts_battery_dismiss)).performClick()
        compose.waitForIdle()
        assertEquals(1, dismissClicks)
        compose.onNodeWithText(context.getString(R.string.alerts_battery_restricted)).assertDoesNotExist()
        compose.onNodeWithTag("settings-attention-dot", useUnmergedTree = true).assertExists()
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
                        onEditAlert = {},
                        onChooseStop = {},
                        onOpenSettings = {},
                        onOpenNotificationSettings = {},
                        onOpenChannelSettings = {},
                        onRefresh = {},
                        onSetActive = { _, _ -> },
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
