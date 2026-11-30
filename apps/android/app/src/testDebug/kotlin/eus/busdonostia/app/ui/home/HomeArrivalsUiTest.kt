package eus.busdonostia.app.ui.home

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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.stops.StopRow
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class HomeArrivalsUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `varias llegadas en FavoriteArrivals se apilan verticalmente sin solaparse`() {
        val now = 1_700_000_000_000L
        val arrivals = listOf(
            Arrival("28", "32", "Ospitaleak", 2, "10:12", ArrivalSource.LIVE, now, null),
            Arrival("5", "5", "Benta Berri", 6, "10:16", ArrivalSource.LIVE, now, null),
            Arrival("13", "13", "Altza", 11, "10:21", ArrivalSource.SCHEDULED, now, null),
        )
        val card = FavoriteStopCard(
            row = StopRow("1281", "Boulevard 15", listOf("28", "5", "13"), starred = true),
            view = ArrivalsView.Degraded(DegradedReason.STALE, arrivals, null, now - 60_000L),
            arrivals = arrivals,
            rows = arrivals.mapIndexed { idx, a -> ArrivalRow("k-$idx", a, a.minutesAtFetch) },
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    FavoriteArrivals(
                        card = card,
                        lineColors = emptyMap(),
                        onRetry = {},
                    )
                }
            }
        }

        val first = compose.onNodeWithText("Ospitaleak").getBoundsInRoot()
        val second = compose.onNodeWithText("Benta Berri").getBoundsInRoot()
        val third = compose.onNodeWithText("Altza").getBoundsInRoot()

        assertTrue("La segunda fila debe quedar debajo de la primera", second.top >= first.bottom)
        assertTrue("La tercera fila debe quedar debajo de la segunda", third.top >= second.bottom)
    }

    @Test
    fun `FavoriteArrivals formatea esperas de 60 minutos o mas en horas y minutos`() {
        val now = 1_700_000_000_000L
        val arrivals = listOf(
            Arrival("28", "32", "Ospitaleak", 65, null, ArrivalSource.SCHEDULED, now, null),
            Arrival("5", "5", "Benta Berri", 60, null, ArrivalSource.LIVE, now, null),
        )
        val card = FavoriteStopCard(
            row = StopRow("1281", "Boulevard 15", listOf("28", "5"), starred = true),
            view = ArrivalsView.Live(arrivals, notice = null, fetchedAtMs = now),
            arrivals = arrivals,
            rows = arrivals.mapIndexed { idx, a -> ArrivalRow("k-hr-$idx", a, a.minutesAtFetch) },
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    FavoriteArrivals(
                        card = card,
                        lineColors = emptyMap(),
                        onRetry = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText(context.getString(R.string.hours_minutes_short, 1, 5)).assertExists()
        compose.onNodeWithText(context.getString(R.string.hours_short, 1)).assertExists()
    }

    @Test
    fun `NextAlertCard formatea esperas de 60 minutos o mas en horas y minutos`() {
        val now = 1_700_000_000_000L
        val rule65 = AlertRule("a65", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now, AlertMode.NOTIFICATION)
        val rule60 = AlertRule("a60", "1281", "Boulevard 15", "5", "Benta Berri", 5, true, now, AlertMode.NOTIFICATION)
        val arrival65 = Arrival("28", "32", "Ospitaleak", 65, null, ArrivalSource.SCHEDULED, now, null)
        val arrival60 = Arrival("5", "5", "Benta Berri", 60, null, ArrivalSource.LIVE, now, null)
        val item65 = AlertItem(rule65, ComputedAlertStatus.ACTIVE, AlertDetail.NONE, arrival65, 65)
        val item60 = AlertItem(rule60, ComputedAlertStatus.ACTIVE, AlertDetail.NONE, arrival60, 60)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        NextAlertCard(
                            item = item65,
                            view = ArrivalsView.Live(listOf(arrival65), notice = null, fetchedAtMs = now),
                            colorArgb = null,
                            onOpen = {},
                            onPause = {},
                        )
                        NextAlertCard(
                            item = item60,
                            view = ArrivalsView.Live(listOf(arrival60), notice = null, fetchedAtMs = now),
                            colorArgb = null,
                            onOpen = {},
                            onPause = {},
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
    fun `NextAlertCard no recorta espera de 95 min a 360dp con fontScale 1_3`() {
        val now = 1_700_000_000_000L
        val rule = AlertRule("a95", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now, AlertMode.NOTIFICATION)
        val arrival = Arrival("28", "32", "Ospitaleak", 95, null, ArrivalSource.LIVE, now, null)
        val item = AlertItem(rule, ComputedAlertStatus.ACTIVE, AlertDetail.NONE, arrival, 95)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(density = 1f, fontScale = 1.3f),
                ) {
                    Box(Modifier.width(360.dp).padding(horizontal = DesignTokens.spacingLg)) {
                        NextAlertCard(
                            item = item,
                            view = ArrivalsView.Live(listOf(arrival), notice = null, fetchedAtMs = now),
                            colorArgb = null,
                            onOpen = {},
                            onPause = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val label = context.getString(R.string.hours_minutes_short, 1, 35)
        // NextAlertCard usa Card(onClick), que fusiona semántica de hijos; useUnmergedTree apunta al Text exacto.
        val node = compose.onNodeWithText(label, useUnmergedTree = true)
        val bounds = node.getBoundsInRoot()
        assertTrue("El texto de espera debe tener altura positiva", bounds.bottom > bounds.top)
        assertTrue(
            "La cuenta atrás no debe desbordar la tarjeta (${bounds.right} > ${360.dp - DesignTokens.spacingLg})",
            bounds.right <= 360.dp - DesignTokens.spacingLg + 1.dp,
        )

        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue("Debe existir TextLayoutResult para la cuenta atrás", layouts.isNotEmpty())
        val layout = layouts.single()
        assertEquals("El TextLayoutResult debe pertenecer al contador", label, layout.layoutInput.text.text)
        assertEquals("Con >= 60 min NextAlertCard debe usar CountdownCard", CountdownCard.fontSize, layout.layoutInput.style.fontSize)
        assertTrue("La cuenta atrás de NextAlertCard debe permitir softWrap", layout.layoutInput.softWrap)
        assertEquals("La cuenta atrás de NextAlertCard debe permitir hasta 2 líneas", 2, layout.layoutInput.maxLines)
        assertFalse(
            "La cuenta atrás no debe recortarse visualmente (lineCount=${layout.lineCount}, " +
                "overflowW=${layout.didOverflowWidth}, overflowH=${layout.didOverflowHeight}, " +
                "size=${layout.size}, constraints=${layout.layoutInput.constraints})",
            layout.hasVisualOverflow,
        )
        assertTrue("La cuenta atrás debe caber en 2 líneas como máximo (lineCount=${layout.lineCount})", layout.lineCount <= 2)
    }
}
