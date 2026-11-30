package eus.busdonostia.app.ui.stops

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.home.FavoriteCard
import eus.busdonostia.app.ui.home.FavoriteStopCard
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class StopsCardGeometryUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `StopCard ancla FavoriteStar al borde derecho con nombres cortos y largos`() {
        val shortName = "Boulevard 15"
        val longName = "Avenida de la Libertad — Marquesina Norte Sentido Centro"
        val shortRow = StopRow(
            stopId = "1281",
            name = shortName,
            lineIds = listOf("5", "28"),
            starred = false,
        )
        val longRow = StopRow(
            stopId = "1282",
            name = longName,
            lineIds = listOf("5", "28", "13"),
            starred = false,
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Column(Modifier.width(360.dp)) {
                        StopCard(
                            row = shortRow,
                            lineColors = emptyMap(),
                            origin = "test-short",
                            onClick = {},
                            onStar = {},
                        )
                        StopCard(
                            row = longRow,
                            lineColors = emptyMap(),
                            origin = "test-long",
                            onClick = {},
                            onStar = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val shortStar = compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_favorite_stop, shortName),
        ).getBoundsInRoot()
        val longStar = compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_favorite_stop, longName),
        ).getBoundsInRoot()

        assertTrue(
            "Las estrellas de StopCard deben alinearse al mismo borde derecho (short=${shortStar.right}, long=${longStar.right})",
            abs(shortStar.right.value - longStar.right.value) <= 1f,
        )

        val shortText = compose.onNodeWithText(shortName, useUnmergedTree = true).getBoundsInRoot()
        val longText = compose.onNodeWithText(longName, useUnmergedTree = true).getBoundsInRoot()

        assertTrue(
            "El nombre corto debe quedar estrictamente a la izquierda de su estrella (text=${shortText.right}, star=${shortStar.left})",
            shortText.right <= shortStar.left + 1.dp,
        )
        assertTrue(
            "El nombre largo debe quedar estrictamente a la izquierda de su estrella (text=${longText.right}, star=${longStar.left})",
            longText.right <= longStar.left + 1.dp,
        )
    }

    @Test
    fun `FavoriteCard ancla FavoriteStar al borde derecho con y sin linea favorita`() {
        val shortName = "Boulevard 15"
        val longName = "Avenida de la Libertad — Marquesina Norte Sentido Centro"
        val plainCard = FavoriteStopCard(
            row = StopRow(
                stopId = "1281",
                name = shortName,
                lineIds = listOf("5", "28"),
                favoriteLineId = null,
                starred = true,
            ),
            view = ArrivalsView.Empty(notice = null),
            arrivals = emptyList(),
            rows = emptyList(),
        )
        val lineCard = FavoriteStopCard(
            row = StopRow(
                stopId = "1282",
                name = longName,
                lineIds = listOf("28"),
                favoriteLineId = "28",
                starred = true,
            ),
            view = ArrivalsView.Empty(notice = null),
            arrivals = emptyList(),
            rows = emptyList(),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Column(Modifier.width(360.dp)) {
                        FavoriteCard(
                            card = plainCard,
                            lineColors = emptyMap(),
                            origin = "fav-plain",
                            onOpen = {},
                            onUnstar = {},
                            onRetry = {},
                        )
                        FavoriteCard(
                            card = lineCard,
                            lineColors = emptyMap(),
                            origin = "fav-line",
                            onOpen = {},
                            onUnstar = {},
                            onRetry = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val plainStar = compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_favorite_stop, shortName),
        ).getBoundsInRoot()
        val lineStar = compose.onNodeWithContentDescription(
            context.getString(R.string.a11y_favorite_stop_line, "28", longName),
        ).getBoundsInRoot()

        assertTrue(
            "Las estrellas de FavoriteCard deben alinearse al mismo borde derecho (plain=${plainStar.right}, line=${lineStar.right})",
            abs(plainStar.right.value - lineStar.right.value) <= 1f,
        )

        val plainText = compose.onNodeWithText(shortName, useUnmergedTree = true).getBoundsInRoot()
        val lineText = compose.onNodeWithText(longName, useUnmergedTree = true).getBoundsInRoot()

        assertTrue(
            "El nombre de parada favorita debe quedar a la izquierda de su estrella",
            plainText.right <= plainStar.left + 1.dp,
        )
        assertTrue(
            "El nombre largo con línea favorita debe quedar a la izquierda de su estrella",
            lineText.right <= lineStar.left + 1.dp,
        )
    }

    @Test
    fun `StopCard muestra solo distancia cuando walkMinutes es null`() {
        val farRow = StopRow(
            stopId = "2001",
            name = "Ospitaleak",
            lineIds = listOf("28"),
            meters = 2500L,
            walkMinutes = null,
            starred = false,
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Column(Modifier.width(360.dp)) {
                        StopCard(
                            row = farRow,
                            lineColors = emptyMap(),
                            origin = "test-far",
                            onClick = {},
                            onStar = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val expectedDistance = context.getString(R.string.distance_km, 2.5)
        compose.onNodeWithText(expectedDistance, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("min", substring = true, ignoreCase = true, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("min", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `StopCard muestra distancia y minutos a pie cuando walkMinutes esta informado`() {
        val nearRow = StopRow(
            stopId = "1281",
            name = "Boulevard 15",
            lineIds = listOf("5"),
            meters = 160L,
            walkMinutes = 3,
            starred = false,
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Column(Modifier.width(360.dp)) {
                        StopCard(
                            row = nearRow,
                            lineColors = emptyMap(),
                            origin = "test-near",
                            onClick = {},
                            onStar = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val expectedMeters = context.getString(R.string.distance_m, 160L)
        val expectedWalk = context.getString(R.string.stops_distance_walk, expectedMeters, 3)
        compose.onNodeWithText(expectedWalk, useUnmergedTree = true).assertExists()
    }
}
