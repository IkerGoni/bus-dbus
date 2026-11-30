package eus.busdonostia.app.ui.stopdetail

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.CountdownCard
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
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
                            onRetry = {},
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
                        colorArgb = null,
                        stopName = "Boulevard 15",
                        starred = false,
                        onStar = {},
                        onBell = {},
                    )
                }
            }
        }

        compose.onNodeWithText("Ospitaleak").assertExists()
        compose.onNodeWithText("1281", substring = true).assertDoesNotExist()
    }

    @Test
    fun `NextBusHeroBoard formatea esperas de 60 minutos o mas en horas y minutos`() {
        val now = 1_700_000_000_000L
        val row65 = ArrivalRow(
            key = "hero-65",
            arrival = Arrival("28", "32", "Ospitaleak", 65, null, ArrivalSource.SCHEDULED, now, null),
            minutes = 65,
        )
        val row60 = ArrivalRow(
            key = "hero-60",
            arrival = Arrival("5", "5", "Benta Berri", 60, null, ArrivalSource.LIVE, now, null),
            minutes = 60,
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        NextBusHeroBoard(
                            row = row65,
                            colorArgb = null,
                            stopName = "Boulevard 15",
                            starred = false,
                            onStar = {},
                            onBell = {},
                        )
                        NextBusHeroBoard(
                            row = row60,
                            colorArgb = null,
                            stopName = "Boulevard 15",
                            starred = false,
                            onStar = {},
                            onBell = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(context.getString(R.string.hours_minutes_short, 1, 5)).assertExists()
        compose.onNodeWithText(context.getString(R.string.hours_short, 1)).assertExists()
    }

    @Test
    fun `NextBusHeroBoard muestra clockTime coherente y oculta desviados o invalidos`() {
        val fetchedAtMs = 1_700_000_000_000L
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        val zone = ZoneId.of("Europe/Madrid")
        val expectedValid = Instant.ofEpochMilli(fetchedAtMs + 8 * 60_000L).atZone(zone)
        val validClock = formatter.format(expectedValid)
        val expectedDrifted = Instant.ofEpochMilli(fetchedAtMs + 12 * 60_000L).atZone(zone)
        val driftedClock = formatter.format(expectedDrifted.plusHours(4))
        val invalidClock = "25:99"

        val validRow = ArrivalRow(
            key = "hero-valid",
            arrival = Arrival("28", "32", "Ospitaleak", 8, validClock, ArrivalSource.LIVE, fetchedAtMs, null),
            minutes = 8,
        )
        val driftedRow = ArrivalRow(
            key = "hero-drifted",
            arrival = Arrival("5", "5", "Benta Berri", 12, driftedClock, ArrivalSource.SCHEDULED, fetchedAtMs, null),
            minutes = 12,
        )
        val invalidRow = ArrivalRow(
            key = "hero-invalid",
            arrival = Arrival("13", "13", "Altza", 15, invalidClock, ArrivalSource.SCHEDULED, fetchedAtMs, null),
            minutes = 15,
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        NextBusHeroBoard(
                            row = validRow,
                            colorArgb = null,
                            stopName = "Boulevard 15",
                            starred = false,
                            onStar = {},
                            onBell = {},
                        )
                        NextBusHeroBoard(
                            row = driftedRow,
                            colorArgb = null,
                            stopName = "Boulevard 15",
                            starred = false,
                            onStar = {},
                            onBell = {},
                        )
                        NextBusHeroBoard(
                            row = invalidRow,
                            colorArgb = null,
                            stopName = "Boulevard 15",
                            starred = false,
                            onStar = {},
                            onBell = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(validClock).assertExists()
        compose.onNodeWithText(driftedClock).assertDoesNotExist()
        compose.onNodeWithText(invalidClock).assertDoesNotExist()
    }

    @Test
    fun `ArrivalRow muestra clockTime coherente y oculta desviados o invalidos`() {
        val fetchedAtMs = 1_700_000_000_000L
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        val zone = ZoneId.of("Europe/Madrid")
        val heroClock = formatter.format(Instant.ofEpochMilli(fetchedAtMs + 4 * 60_000L).atZone(zone))
        val validRowClock = formatter.format(Instant.ofEpochMilli(fetchedAtMs + 10 * 60_000L).atZone(zone))
        val driftedRowClock = formatter.format(Instant.ofEpochMilli(fetchedAtMs + 16 * 60_000L).atZone(zone).plusHours(4))
        val invalidClock = "25:99"

        val arrivals = listOf(
            Arrival("28", "32", "Hero Ospitaleak", 4, heroClock, ArrivalSource.LIVE, fetchedAtMs, null),
            Arrival("5", "5", "Destino coherente", 10, validRowClock, ArrivalSource.LIVE, fetchedAtMs, null),
            Arrival("13", "13", "Destino desviado", 16, driftedRowClock, ArrivalSource.SCHEDULED, fetchedAtMs, null),
            Arrival("26", "26", "Destino invalido", 20, invalidClock, ArrivalSource.SCHEDULED, fetchedAtMs, null),
        )
        val state = StopDetailUiState(
            stopId = "1281",
            name = "Boulevard 15",
            lineIds = listOf("5", "13", "26", "28"),
            view = ArrivalsView.Live(arrivals, notice = null, fetchedAtMs = fetchedAtMs),
            rows = arrivals.mapIndexed { idx, arrival -> ArrivalRow("row-$idx", arrival, arrival.minutesAtFetch) },
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onToggleFilteredLineStar = {},
                        onToggleArrivalStar = {},
                        onRefresh = {},
                        onCreateAlert = { _, _, _ -> },
                    )
                }
            }
        }
        compose.waitForIdle()

        val listNode = compose.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasText("Destino coherente"))
        compose.waitForIdle()
        compose.onNodeWithText(validRowClock).assertExists()

        listNode.performScrollToNode(hasText("Destino desviado"))
        compose.waitForIdle()
        compose.onNodeWithText("Destino desviado").assertExists()
        compose.onNodeWithText(driftedRowClock).assertDoesNotExist()

        listNode.performScrollToNode(hasText("Destino invalido"))
        compose.waitForIdle()
        compose.onNodeWithText("Destino invalido").assertExists()
        compose.onNodeWithText(invalidClock).assertDoesNotExist()
    }

    @Test
    fun `NextBusHeroBoard conserva estrella y campana completas con 95 min a 360dp y fontScale 1_3`() {
        val now = 1_700_000_000_000L
        val arrival = Arrival("28", "32", "Ospitaleak", 95, null, ArrivalSource.SCHEDULED, now, null)
        val row = ArrivalRow("hero-95", arrival, 95)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(density = 1f, fontScale = 1.3f),
                ) {
                    Box(Modifier.width(360.dp)) {
                        NextBusHeroBoard(
                            row = row,
                            colorArgb = null,
                            stopName = "Boulevard 15",
                            starred = false,
                            onStar = {},
                            onBell = {},
                            modifier = Modifier.padding(
                                horizontal = DesignTokens.spacingLg,
                                vertical = DesignTokens.spacingXs,
                            ),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val starBounds = compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_favorite_stop_line, "28", "Boulevard 15"),
        ).getBoundsInRoot()
        val bellBounds = compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_alert_for_arrival, "28", "Ospitaleak"),
        ).getBoundsInRoot()
        val expectedMinutesLabel = context.getString(R.string.hours_minutes_short, 1, 35)
        val minutesNode = compose.onNodeWithText(expectedMinutesLabel, useUnmergedTree = true)
        val minutesBounds = minutesNode.getBoundsInRoot()

        val starWidth = starBounds.right - starBounds.left
        val bellWidth = bellBounds.right - bellBounds.left
        assertTrue("La estrella debe conservar al menos 48 dp (width=$starWidth)", starWidth >= 47.dp)
        assertTrue("La campana debe conservar al menos 48 dp (width=$bellWidth)", bellWidth >= 47.dp)
        assertTrue("La campana no puede desbordar los 360 dp (right=${bellBounds.right})", bellBounds.right <= 360.dp + 1.dp)
        assertTrue(
            "La cuenta atrás no debe invadir la estrella (${minutesBounds.right} > ${starBounds.left})",
            minutesBounds.right <= starBounds.left + 1.dp,
        )
        assertTrue("La cuenta atrás debe tener altura positiva", minutesBounds.bottom > minutesBounds.top)

        val layouts = mutableListOf<TextLayoutResult>()
        minutesNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue("Debe existir TextLayoutResult para la cuenta atrás", layouts.isNotEmpty())
        val layout = layouts.single()
        assertEquals("El TextLayoutResult debe pertenecer al contador", expectedMinutesLabel, layout.layoutInput.text.text)
        assertEquals("Con >= 60 min el hero debe usar CountdownCard", CountdownCard.fontSize, layout.layoutInput.style.fontSize)
        assertTrue("La cuenta atrás del hero debe permitir softWrap", layout.layoutInput.softWrap)
        assertEquals("La cuenta atrás del hero debe permitir hasta 2 líneas", 2, layout.layoutInput.maxLines)
        assertFalse("La cuenta atrás no debe recortarse visualmente (hasVisualOverflow)", layout.hasVisualOverflow)
        assertTrue("La cuenta atrás debe caber en 2 líneas como máximo (lineCount=${layout.lineCount})", layout.lineCount <= 2)
    }
}
