package eus.busdonostia.app.ui.stopdetail

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.ui.components.ArrivalEtaCell
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StopDetailArrivalsUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `aviso de Dbus y estado vacio en ArrivalsStatus no se solapan`() {
        val notice = "Desvío por obras en Boulevard"
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        ArrivalsStatus(
                            view = ArrivalsView.Empty(notice = notice),
                        )
                    }
                }
            }
        }

        val banner = compose.onNodeWithText(context.getString(R.string.stop_notice, notice)).getBoundsInRoot()
        val emptyTitle = compose.onNodeWithText(context.getString(R.string.stop_empty_title)).getBoundsInRoot()

        assertTrue("El mensaje vacío debe quedar debajo del banner de aviso", emptyTitle.top >= banner.bottom)
    }

    @Test
    fun `llegadas de 83 y 113 minutos muestran hora del movil en vez de minutos crudos`() {
        val fetched = 1_700_000_000_000L
        val first = Arrival("28", "32", "Ospitaleak", 83, "12:59", ArrivalSource.SCHEDULED, fetched, null)
        val second = first.copy(minutesAtFetch = 113, clockTime = "13:29")
        compose.setContent {
            BusDonostiaTheme {
                Column {
                    ArrivalEtaCell(ArrivalRow("first", first, 83), next = null)
                    ArrivalEtaCell(ArrivalRow("second", second, 113), next = null)
                }
            }
        }

        // Con reloj del móvil (P2-1), un clockTime de Dbus desfasado se ignora y se calcula desde fetchedAt + minutos.
        compose.onNodeWithText(clockOf(fetched + 83 * 60_000L)).assertExists()
        compose.onNodeWithText(clockOf(fetched + 113 * 60_000L)).assertExists()
        compose.onNodeWithText(context.getString(R.string.arrival_scheduled_relative, 1, 23)).assertExists()
        compose.onNodeWithText(context.getString(R.string.arrival_scheduled_relative, 1, 53)).assertExists()
        compose.onNodeWithText(context.getString(R.string.minutes_short, 83)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.minutes_short, 113)).assertDoesNotExist()
    }

    @Test
    fun `cambiar a datos antiguos conserva la posicion de la llegada y permite reintentar`() {
        val fetched = 1_700_000_000_000L
        val arrival = Arrival("28", "32", "Ospitaleak", 3, "10:15", ArrivalSource.LIVE, fetched, null)
        val live = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard",
            view = ArrivalsView.Live(listOf(arrival), null, fetched),
            rows = listOf(ArrivalRow("first", arrival, 3)),
        )
        val state = mutableStateOf(live)
        var retries = 0
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state.value,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onRefresh = { retries++ },
                        onOpenAlertEditor = {},
                    )
                }
            }
        }

        val destination = compose.onNodeWithText(arrival.destination)
        val initialTop = destination.getBoundsInRoot().top
        compose.runOnIdle {
            state.value = live.copy(
                view = ArrivalsView.Degraded(DegradedReason.STALE, listOf(arrival), null, fetched),
            )
        }
        assertEquals(initialTop, destination.getBoundsInRoot().top)
        val retry = compose.onNodeWithText(context.getString(R.string.retry))
        val retryBounds = retry.getBoundsInRoot()
        assertTrue(retryBounds.bottom - retryBounds.top >= 48.dp)
        retry.performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun `NextBusHeroBoard no expone stopId`() {
        val row = ArrivalRow(
            key = "hero-1",
            arrival = Arrival("28", "32", "Ospitaleak", 3, "10:15", ArrivalSource.LIVE, 1_700_000_000_000L, null),
            minutes = 3,
        )
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    NextBusHeroBoard(
                        row = row,
                        onBell = {},
                    )
                }
            }
        }

        compose.onNodeWithText("Ospitaleak").assertExists()
        compose.onNodeWithText("1281", substring = true).assertDoesNotExist()
    }
}
