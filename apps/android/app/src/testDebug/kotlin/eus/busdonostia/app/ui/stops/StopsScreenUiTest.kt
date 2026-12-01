package eus.busdonostia.app.ui.stops

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.GeoConfig
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.searchStops
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.SEGMENTED_LEADING_ICON_TAG_PREFIX
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StopsScreenUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun localizedContext(language: String, fontScale: Float = 1f): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        return base.createConfigurationContext(
            Configuration(base.resources.configuration).apply {
                setLocales(LocaleList(Locale.forLanguageTag(language)))
                this.fontScale = fontScale
            },
        )
    }

    private fun setStopsContent(
        stateHolder: androidx.compose.runtime.MutableState<StopsUiState>,
        localeHolder: androidx.compose.runtime.MutableState<String>,
        fontScaleHolder: androidx.compose.runtime.MutableState<Float>,
        onTabChange: (StopsTab) -> Unit = {},
        onToggleStar: (StopRow) -> Unit = {},
    ) {
        compose.setContent {
            val context = localizedContext(localeHolder.value, fontScaleHolder.value)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(
                        LocalBottomDockInset provides 0.dp,
                        LocalReducedMotion provides true,
                    ) {
                        Surface(
                            modifier = Modifier.requiredSize(360.dp, 640.dp),
                            color = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.onBackground,
                        ) {
                            StopsContentView(
                                state = stateHolder.value,
                                onQueryChange = {},
                                onTabChange = onTabChange,
                                onRefreshLocation = {},
                                onOpenStop = { _, _, _ -> },
                                onToggleStar = onToggleStar,
                                onAskLocation = {},
                                onRetryLocation = {},
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun estrellasEnElMismoEjeXEnTodasLasTarjetasYModosEnEsEuEnAFuente10Y13() {
        val sampleRows = listOf(
            StopRow("42", "Igeldo", listOf("16"), meters = null, walkMinutes = null, mainDestination = null, starred = false),
            StopRow("1", "Boulevard 15", listOf("5", "28", "13"), meters = 140, walkMinutes = 2, mainDestination = "Ospitaleak", starred = true),
            StopRow("586", "Campo futbol zelaia", listOf("26", "41"), meters = 1_200, walkMinutes = 20, mainDestination = "Gros", starred = false),
            StopRow(
                "572",
                "Arriola 32 - Igerilekuak / Piscinas",
                listOf("35"),
                meters = 2_000,
                walkMinutes = 33,
                mainDestination = "Antiguo",
                starred = true,
            ),
        )
        val favoriteLineRows = listOf(
            StopRow("42", "Igeldo", listOf("16"), favoriteLineId = "16", starred = true),
            StopRow("586", "Campo futbol zelaia", listOf("26", "41"), meters = 1_200, walkMinutes = 20, starred = true),
            StopRow("572", "Arriola 32 - Igerilekuak / Piscinas", listOf("35"), starred = true),
        )
        val modes = listOf(
            "NEARBY" to StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.32, -1.98),
                rows = sampleRows,
            ),
            "FAVORITES" to StopsUiState(
                catalogReady = true,
                tab = StopsTab.FAVORITES,
                location = LocationState.Located(43.32, -1.98),
                rows = favoriteLineRows,
            ),
            "RECENTS" to StopsUiState(
                catalogReady = true,
                tab = StopsTab.RECENTS,
                location = LocationState.NoPermission,
                rows = sampleRows.take(3),
            ),
            "SEARCH" to StopsUiState(
                catalogReady = true,
                query = "a",
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.32, -1.98),
                rows = sampleRows.take(3),
            ),
        )

        val stateHolder = mutableStateOf(modes.first().second)
        val localeHolder = mutableStateOf("es")
        val fontScaleHolder = mutableStateOf(1.0f)
        setStopsContent(stateHolder, localeHolder, fontScaleHolder)

        for (locale in listOf("es", "eu", "en")) {
            for (fontScale in listOf(1.0f, 1.3f)) {
                val context = localizedContext(locale, fontScale)
                for ((modeName, uiState) in modes) {
                    compose.runOnIdle {
                        localeHolder.value = locale
                        fontScaleHolder.value = fontScale
                        stateHolder.value = uiState
                    }
                    compose.waitForIdle()

                    val starRects = uiState.rows.map { row ->
                        val desc = if (row.favoriteLineId != null) {
                            context.getString(R.string.a11y_favorite_stop_line, row.favoriteLineId, row.name)
                        } else {
                            context.getString(R.string.a11y_favorite_stop, row.name)
                        }
                        val node = compose.onNodeWithContentDescription(desc)
                            .performScrollTo()
                            .assertIsDisplayed()
                            .fetchSemanticsNode()
                        val bounds = node.boundsInRoot
                        val tag = "$locale@${fontScale}x[$modeName:${row.name}]"
                        assertTrue("$tag: estrella >= 48dp (${bounds.width}×${bounds.height})", bounds.width >= 48f && bounds.height >= 48f)
                        bounds
                    }

                    val expectedLeft = starRects.first().left
                    val expectedRight = starRects.first().right
                    val cardRightEdge = 360f - DesignTokens.spacingLg.value
                    assertEquals("$locale@${fontScale}x[$modeName]: estrella en el borde final", cardRightEdge, expectedRight, 1f)
                    starRects.forEachIndexed { idx, rect ->
                        val tag = "$locale@${fontScale}x[$modeName:row#$idx]"
                        assertEquals("$tag: mismo eje X (left)", expectedLeft, rect.left, 0.5f)
                        assertEquals("$tag: mismo eje X (right)", expectedRight, rect.right, 0.5f)
                    }
                }
            }
        }
    }

    @Test
    fun nombreLargoRealDelCatalogoSinTruncadoPrematuroNiCorteDePalabras() {
        val app = ApplicationProvider.getApplicationContext<BusDonostiaApp>()
        val catalog = runBlocking { withTimeout(10_000) { app.container.catalog.filterNotNull().first().getOrThrow() } }
        val campo = catalog.stops.first { it.desc == "Campo futbol zelaia" }
        val longest = catalog.stops.first { it.desc == "Arriola 32 - Igerilekuak / Piscinas" }
        val aiete = catalog.stops.first { it.desc == "Aiete jauregia I / Palacio Aiete I" }
        val estaciones = catalog.stops.first { it.desc == "Estaciones- Renfe- Bus- Geltokiak" }
        val errondo = catalog.stops.first { it.desc == "Errondo-Mendeurrena/Centenario" }

        val rows = listOf(campo, longest, aiete, estaciones, errondo).map { stop ->
            StopRow(stop.cod, stop.desc, stop.lines, meters = 320, walkMinutes = 5, mainDestination = stop.destinations.firstOrNull(), starred = false)
        }
        val stateHolder = mutableStateOf(
            StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.32, -1.98),
                rows = rows,
            ),
        )
        val localeHolder = mutableStateOf("es")
        val fontScaleHolder = mutableStateOf(1.0f)
        setStopsContent(stateHolder, localeHolder, fontScaleHolder)

        for (fontScale in listOf(1.0f, 1.3f)) {
            compose.runOnIdle { fontScaleHolder.value = fontScale }
            compose.waitForIdle()

            for (row in rows) {
                val shown = displayDestination(row.name)
                val tag = "$shown@${fontScale}x"
                compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(shown))
                val textNode = compose.onNodeWithText(shown, useUnmergedTree = true)
                    .assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                textNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertTrue("$tag: sin TextLayoutResult", layouts.isNotEmpty())
                val layout = layouts.first()
                assertTrue("$tag: máximo 2 líneas (tuvo ${layout.lineCount})", layout.lineCount in 1..2)
                assertFalse("$tag: sin desbordamiento vertical", layout.didOverflowHeight)
                val lastLine = layout.lineCount - 1
                assertEquals("$tag: texto completo sin truncado", shown.length, layout.getLineEnd(lastLine))
                for (line in 0..lastLine) {
                    assertFalse("$tag: sin puntos suspensivos en línea $line", layout.isLineEllipsized(line))
                }
                if (row.name == campo.desc && fontScale == 1.0f) {
                    assertEquals("$tag: debe caber en 1 línea a 1.0x", 1, layout.lineCount)
                }
                if (layout.lineCount == 2) {
                    val splitIndex = layout.getLineEnd(0)
                    val charBefore = shown[splitIndex - 1]
                    val charAfter = shown[splitIndex]
                    assertFalse(
                        "$tag: no debe cortar palabras en medio ('$charBefore'|'$charAfter')",
                        charBefore.isLetterOrDigit() && charAfter.isLetterOrDigit(),
                    )
                }
            }
        }
    }

    @Test
    fun ningunNombreDelCatalogoSeTruncaNiParteUnaPalabraConElAnchoDeLaTarjeta() {
        val app = ApplicationProvider.getApplicationContext<BusDonostiaApp>()
        val catalog = runBlocking { withTimeout(10_000) { app.container.catalog.filterNotNull().first().getOrThrow() } }
        val names = catalog.stops.map { displayDestination(it.desc) }.distinct()
        val probe = names.first { it == "Campo futbol zelaia" }
        val fontScaleHolder = mutableStateOf(1.0f)
        var measurer: TextMeasurer? = null
        var style: TextStyle? = null
        compose.setContent {
            val context = localizedContext("es", fontScaleHolder.value)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme {
                    CompositionLocalProvider(LocalBottomDockInset provides 0.dp, LocalReducedMotion provides true) {
                        measurer = rememberTextMeasurer()
                        style = MaterialTheme.typography.titleMedium
                        Surface(modifier = Modifier.requiredSize(360.dp, 640.dp)) {
                            StopsContentView(
                                state = StopsUiState(
                                    catalogReady = true,
                                    tab = StopsTab.RECENTS,
                                    rows = listOf(StopRow("probe", probe, listOf("28"), starred = false)),
                                ),
                                onQueryChange = {},
                                onTabChange = {},
                                onRefreshLocation = {},
                                onOpenStop = { _, _, _ -> },
                                onToggleStar = {},
                                onAskLocation = {},
                                onRetryLocation = {},
                            )
                        }
                    }
                }
            }
        }

        for (fontScale in listOf(1.0f, 1.3f)) {
            compose.runOnIdle { fontScaleHolder.value = fontScale }
            compose.waitForIdle()
            val rendered = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(probe, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(rendered) }
            val maxWidth = rendered.first().layoutInput.constraints.maxWidth

            val failures = compose.runOnIdle {
                names.mapNotNull { name ->
                    val layout = checkNotNull(measurer).measure(
                        text = name,
                        style = checkNotNull(style),
                        overflow = TextOverflow.Ellipsis,
                        softWrap = true,
                        maxLines = 2,
                        constraints = Constraints(maxWidth = maxWidth),
                    )
                    val lastLine = layout.lineCount - 1
                    val truncated = layout.isLineEllipsized(lastLine) || layout.getLineEnd(lastLine) < name.length
                    val splitsWord = (0 until lastLine).any { line ->
                        val end = layout.getLineEnd(line)
                        name[end - 1].isLetterOrDigit() && name[end].isLetterOrDigit()
                    }
                    when {
                        truncated -> "truncado: $name"
                        splitsWord -> "palabra partida: $name"
                        else -> null
                    }
                }
            }
            assertEquals("${fontScale}x con $maxWidth px para el nombre (${names.size} nombres)", emptyList<String>(), failures)
        }
    }

    @Test
    fun nombresSuciosSeNormalizanSoloAlPintarEnTarjetaYAccesibilidad() {
        val app = ApplicationProvider.getApplicationContext<BusDonostiaApp>()
        val catalog = runBlocking { withTimeout(10_000) { app.container.catalog.filterNotNull().first().getOrThrow() } }
        val rawErrondo = "Errondo -J.M. Salaberria"
        val rawAskatasuna = "Askatasuna  21"
        val rawCorridor = "Estaciones- Renfe- Bus- Geltokiak"
        val errondo = catalog.stops.first { it.desc == rawErrondo }
        val askatasuna = catalog.stops.first { it.desc == rawAskatasuna }
        val rows = listOf(
            StopRow(errondo.cod, errondo.desc, errondo.lines, mainDestination = rawCorridor, starred = false),
            StopRow(askatasuna.cod, askatasuna.desc, listOf("28"), favoriteLineId = "28", starred = true),
        )
        var toggled: StopRow? = null
        val stateHolder = mutableStateOf(StopsUiState(catalogReady = true, tab = StopsTab.RECENTS, rows = rows))
        setStopsContent(stateHolder, mutableStateOf("es"), mutableStateOf(1.0f), onToggleStar = { toggled = it })

        val ctx = localizedContext("es")
        compose.onNodeWithText("Errondo - J.M. Salaberria", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Askatasuna 21", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Estaciones - Renfe - Bus - Geltokiak", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription(ctx.getString(R.string.a11y_favorite_stop_line, "28", "Askatasuna 21"))
            .assertIsDisplayed()
        val allTexts = collectAllSemanticsStrings(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        for (raw in listOf(rawErrondo, rawAskatasuna, rawCorridor)) {
            assertFalse("No debe verse ni leerse el texto crudo '$raw': $allTexts", allTexts.any { it.contains(raw) })
        }

        // El callback conserva la fila cruda y la búsqueda sigue operando sobre el catálogo sin normalizar.
        compose.onNodeWithContentDescription(ctx.getString(R.string.a11y_favorite_stop, "Errondo - J.M. Salaberria"))
            .performClick()
        compose.runOnIdle { assertEquals(rows.first(), toggled) }
        assertTrue(searchStops(catalog, rawErrondo).any { it.cod == errondo.cod })
        assertTrue(searchStops(catalog, rawAskatasuna).any { it.cod == askatasuna.cod })
    }

    @Test
    fun stopDistanceSoloCalculaConUbicacionYCoordenadas() {
        val here = LocationState.Located(43.32, -1.98)
        val stop = CatalogStop(cod = "1", desc = "Parada", lines = listOf("28"), destinations = emptyList(), lat = 43.32, lon = -1.98)
        assertEquals(0L to 1, stopDistance(stop, here, GeoConfig()))
        assertEquals(null to null, stopDistance(stop, null, GeoConfig()))
        assertEquals(null to null, stopDistance(stop.copy(lat = null), here, GeoConfig()))
        assertEquals(null to null, stopDistance(stop.copy(lon = null), here, GeoConfig()))
    }

    @Test
    fun limitesDe2KmY5KmEnDistanciasYMinutosAPie() {
        val stateHolder = mutableStateOf(
            StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.32, -1.98),
                rows = listOf(
                    StopRow("1", "Parada 2000m", listOf("28"), meters = 2_000, walkMinutes = 33, starred = false),
                    StopRow("2", "Parada 2001m", listOf("28"), meters = 2_001, walkMinutes = 33, starred = false),
                    StopRow("3", "Parada 5000m", listOf("28"), meters = 5_000, walkMinutes = null, starred = false),
                    StopRow("4", "Parada 5001m", listOf("28"), meters = 5_001, walkMinutes = null, starred = false),
                    StopRow("5", "Parada 12400m", listOf("28"), meters = 12_400, walkMinutes = null, starred = false),
                ),
            ),
        )
        val localeHolder = mutableStateOf("es")
        val fontScaleHolder = mutableStateOf(1.0f)
        setStopsContent(stateHolder, localeHolder, fontScaleHolder)

        val ctx = localizedContext("es")
        val km2 = ctx.getString(R.string.distance_km, 2.0)
        val km2WithWalk = ctx.getString(R.string.arrival_distance_walk, km2, 33)
        val km5 = ctx.getString(R.string.distance_km, 5.0)
        val km12 = ctx.getString(R.string.distance_km, 12.4)

        // 2000 m → distancia + ~33 min; 2001 m → solo distancia sin min.
        compose.onNodeWithText(km2WithWalk).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(km2).performScrollTo().assertIsDisplayed()
        // 5000 m, 5001 m y 12400 m → siempre se muestra la distancia (nunca desaparece > 5 km).
        compose.onAllNodes(androidx.compose.ui.test.hasText(km5)).assertCountEquals(2)
        compose.onNodeWithText(km12).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun avisoFueraDeRedSoloCuandoLaParadaMasCercanaSuperaElUmbralIndependiente() {
        val defaultGeo = GeoConfig()
        assertNull(outOfNetworkDistanceMeters(null, defaultGeo))
        assertNull(outOfNetworkDistanceMeters(5_000L, defaultGeo))
        assertEquals(5_001L, outOfNetworkDistanceMeters(5_001L, defaultGeo))

        val independentGeo = GeoConfig(maxWalkMeters = 2_000, outOfNetworkMeters = 3_000)
        assertNull(outOfNetworkDistanceMeters(3_000L, independentGeo))
        assertEquals(3_001L, outOfNetworkDistanceMeters(3_001L, independentGeo))

        val stateHolder = mutableStateOf(
            StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.32, -1.98),
                rows = listOf(
                    StopRow("1", "Cercana en borde", listOf("28"), meters = 5_000, walkMinutes = null, starred = false),
                    StopRow("2", "Más lejana", listOf("5"), meters = 6_200, walkMinutes = null, starred = false),
                ),
            ),
        )
        val localeHolder = mutableStateOf("es")
        val fontScaleHolder = mutableStateOf(1.0f)
        setStopsContent(stateHolder, localeHolder, fontScaleHolder)

        val ctx = localizedContext("es")
        val banner5km = ctx.getString(R.string.stops_out_of_network, ctx.getString(R.string.distance_km, 5.0))
        // 5000 m exactos → sin aviso fuera de red, aunque la segunda parada supere 5 km.
        compose.onNodeWithText(banner5km).assertDoesNotExist()
        compose.onNodeWithText(ctx.getString(R.string.distance_km, 5.0)).assertIsDisplayed()
        compose.onNodeWithText(ctx.getString(R.string.distance_km, 6.2)).assertIsDisplayed()

        // 5001 m → aviso visible y distancias visibles.
        compose.runOnIdle {
            stateHolder.value = stateHolder.value.copy(
                rows = listOf(
                    StopRow("1", "Justo fuera", listOf("28"), meters = 5_001, walkMinutes = null, starred = false),
                    StopRow("2", "Más lejana", listOf("5"), meters = 6_200, walkMinutes = null, starred = false),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText(banner5km).assertIsDisplayed()
        compose.onNodeWithText(ctx.getString(R.string.distance_km, 5.0)).assertIsDisplayed()

        // Umbral de config independiente (3 km): 3001 m muestra aviso.
        val banner3km = ctx.getString(R.string.stops_out_of_network, ctx.getString(R.string.distance_km, 3.0))
        compose.runOnIdle {
            stateHolder.value = stateHolder.value.copy(
                geoConfig = independentGeo,
                rows = listOf(StopRow("1", "A 3001 m", listOf("28"), meters = 3_001, walkMinutes = null, starred = false)),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText(banner3km).assertIsDisplayed()

        // En Favoritas no se muestra el aviso fuera de red aunque la favorita esté lejos.
        compose.runOnIdle {
            stateHolder.value = stateHolder.value.copy(
                tab = StopsTab.FAVORITES,
                geoConfig = defaultGeo,
                rows = listOf(StopRow("1", "Favorita lejana", listOf("28"), meters = 12_400, walkMinutes = null, starred = true)),
            )
        }
        compose.waitForIdle()
        val banner12km = ctx.getString(R.string.stops_out_of_network, ctx.getString(R.string.distance_km, 12.4))
        compose.onNodeWithText(banner12km).assertDoesNotExist()
        compose.onNodeWithText(ctx.getString(R.string.distance_km, 12.4)).assertIsDisplayed()
    }

    @Test
    fun segmentedAAnchoCompletoSinIconosSinCabeceraCercaDeTiYSinBotonGpsSinPermiso() {
        var clickedTab: StopsTab? = null
        val stateHolder = mutableStateOf(
            StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.NoPermission,
            ),
        )
        val localeHolder = mutableStateOf("es")
        val fontScaleHolder = mutableStateOf(1.0f)
        setStopsContent(stateHolder, localeHolder, fontScaleHolder, onTabChange = { clickedTab = it })

        // Sin permiso → no hay botón de GPS en la barra superior.
        val esCtx = localizedContext("es")
        compose.onNodeWithContentDescription(esCtx.getString(R.string.stops_refresh_location)).assertDoesNotExist()

        // Con permiso sin señal (Unavailable) → botón de GPS visible.
        compose.runOnIdle {
            stateHolder.value = StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Unavailable,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(esCtx.getString(R.string.stops_refresh_location)).assertIsDisplayed()

        // Con permiso (Located) → aparece el botón de GPS y NO existe «Cerca de ti · Por distancia».
        compose.runOnIdle {
            stateHolder.value = StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.32, -1.98),
                rows = listOf(StopRow("1", "Boulevard 15", listOf("28"), meters = 140, walkMinutes = 2, starred = false)),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(esCtx.getString(R.string.stops_refresh_location)).assertIsDisplayed()
        compose.onNodeWithText(esCtx.getString(R.string.stops_section_nearby)).assertDoesNotExist()
        compose.onNodeWithText(esCtx.getString(R.string.stops_by_distance)).assertDoesNotExist()

        // Segmented a ancho completo sin iconos en ES/EU/EN a 1.0x y 1.3x.
        val expectedWidth = 360f - 2f * DesignTokens.spacingLg.value
        for (locale in listOf("es", "eu", "en")) {
            for (fontScale in listOf(1.0f, 1.3f)) {
                compose.runOnIdle {
                    localeHolder.value = locale
                    fontScaleHolder.value = fontScale
                }
                compose.waitForIdle()

                val ctx = localizedContext(locale, fontScale)
                val segBounds = compose.onNodeWithTag(STOPS_SEGMENTED_TAG).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertEquals("$locale@${fontScale}x: segmented a ancho completo", expectedWidth, segBounds.width, 1f)

                for (i in 0..2) {
                    compose.onAllNodesWithTag("$SEGMENTED_LEADING_ICON_TAG_PREFIX$i", useUnmergedTree = true).assertCountEquals(0)
                }

                listOf(R.string.stops_tab_nearby, R.string.stops_tab_favorites, R.string.stops_tab_recents).forEach { res ->
                    val label = ctx.getString(res)
                    val text = compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                    val layouts = mutableListOf<TextLayoutResult>()
                    text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    assertEquals("$locale@${fontScale}x[$label]: 1 sola línea", 1, layouts.first().lineCount)
                    assertEquals("$locale@${fontScale}x[$label]: texto completo", label.length, layouts.first().getLineEnd(0))
                }
            }
        }

        // Al pulsar una pestaña se notifica el cambio.
        compose.onNodeWithText(localizedContext("en", 1.3f).getString(R.string.stops_tab_favorites)).performClick()
        compose.waitForIdle()
        assertEquals(StopsTab.FAVORITES, clickedTab)
    }

    @Test
    fun notaDeDistanciasSinOsmNiCoordenadasNiMetrosPorMinuto() {
        val stateHolder = mutableStateOf(
            StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.3212, -1.9845),
                rows = listOf(StopRow("1", "Boulevard 15", listOf("28"), meters = 140, walkMinutes = 2, mainDestination = "Ospitaleak", starred = false)),
            ),
        )
        val localeHolder = mutableStateOf("es")
        val fontScaleHolder = mutableStateOf(1.0f)
        setStopsContent(stateHolder, localeHolder, fontScaleHolder)

        val forbiddenSubstrings = listOf(
            "OpenStreetMap",
            "ODbL",
            "m/min",
            "43.32",
            "-1.98",
            "Coordenadas",
            "koordenatuak",
            "Stop coordinates",
        )

        for (locale in listOf("es", "eu", "en")) {
            compose.runOnIdle { localeHolder.value = locale }
            compose.waitForIdle()

            val ctx = localizedContext(locale)
            compose.onNodeWithText(ctx.getString(R.string.stops_walk_estimate_note)).performScrollTo().assertIsDisplayed()

            val allTexts = collectAllSemanticsStrings(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
            for (forbidden in forbiddenSubstrings) {
                assertFalse(
                    "$locale: Paradas no debe mostrar '$forbidden' (textos: $allTexts)",
                    allTexts.any { it.contains(forbidden, ignoreCase = true) },
                )
            }
        }
    }

    @Test
    fun jerarquiaDeTarjetaConDistanciaEnFila2YCorredorEnFila3SinChevron() {
        val stateHolder = mutableStateOf(
            StopsUiState(
                catalogReady = true,
                tab = StopsTab.NEARBY,
                location = LocationState.Located(43.32, -1.98),
                rows = listOf(
                    StopRow("1", "Boulevard 15", listOf("5", "28"), meters = 420, walkMinutes = 7, mainDestination = "Ospitaleak", starred = false),
                ),
            ),
        )
        val localeHolder = mutableStateOf("es")
        val fontScaleHolder = mutableStateOf(1.0f)
        setStopsContent(stateHolder, localeHolder, fontScaleHolder)

        val ctx = localizedContext("es")
        val distText = ctx.getString(R.string.arrival_distance_walk, ctx.getString(R.string.distance_m, 420), 7)
        val badgeBounds = compose.onNodeWithContentDescription(ctx.getString(R.string.a11y_line, "28"), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val distBounds = compose.onNodeWithText(distText, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val corridorBounds = compose.onNodeWithText("Ospitaleak", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        // Fila 2: badges a la izquierda, distancia a la derecha.
        assertTrue("Distancia a la derecha de los badges", distBounds.left >= badgeBounds.right)
        // Fila 3: corredor debajo de badges y distancia.
        assertTrue("Corredor debajo de los badges", corridorBounds.top >= badgeBounds.bottom)
        assertTrue("Corredor debajo de la distancia", corridorBounds.top >= distBounds.bottom)
        // Sin chevron: la píldora de distancia llega hasta el margen derecho de la fila (360 - 16 - 12 - 8 padding interno = ~324).
        val expectedMaxRight = 360f - DesignTokens.spacingLg.value - DesignTokens.spacingMd.value
        assertTrue(
            "La distancia queda pegada al borde derecho sin hueco de chevron (right=${distBounds.right}, esperado cerca de $expectedMaxRight)",
            expectedMaxRight - distBounds.right <= DesignTokens.spacingMd.value,
        )
    }

    @Test
    fun favoriteRowsCalculaDistanciaCuandoHayUbicacionYCoordenadas() {
        val app = ApplicationProvider.getApplicationContext<BusDonostiaApp>()
        val catalog = runBlocking { withTimeout(10_000) { app.container.catalog.filterNotNull().first().getOrThrow() } }
        val withCoords = catalog.stops.first { it.lat != null && it.lon != null }
        val withoutCoords = catalog.stops.first { it.lat == null || it.lon == null }
        val favorites = listOf(
            Favorite(type = FavoriteType.STOP, stopId = withCoords.cod, lineId = null, createdAtMs = 20L),
            Favorite(type = FavoriteType.STOP, stopId = withoutCoords.cod, lineId = null, createdAtMs = 10L),
        )
        // Desde la propia parada: 0 m y 1 min a pie.
        val nearRows = favoriteRows(
            catalog = catalog,
            favorites = favorites,
            location = LocationState.Located(withCoords.lat!!, withCoords.lon!!),
        )
        assertEquals(0L, nearRows[0].meters)
        assertEquals(1, nearRows[0].walkMinutes)
        assertNull(nearRows[1].meters)
        assertNull(nearRows[1].walkMinutes)

        // Desde > 5 km (aprox. +0.1° lat ≈ 11 km): mantiene distancia, suprime minutos a pie.
        val farRows = favoriteRows(
            catalog = catalog,
            favorites = favorites,
            location = LocationState.Located(withCoords.lat!! + 0.1, withCoords.lon!!),
        )
        assertTrue("Distancia > 5 km presente en favoritas", (farRows[0].meters ?: 0L) > 5_000L)
        assertNull("Sin minutos a pie por encima de 2 km", farRows[0].walkMinutes)
    }

    private fun collectAllSemanticsStrings(node: androidx.compose.ui.semantics.SemanticsNode): List<String> = buildList {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { add(it) }
        node.children.forEach { addAll(collectAllSemanticsStrings(it)) }
    }
}
