package eus.busdonostia.app.ui.home

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import eus.busdonostia.app.ui.home.rememberClosestStop
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogCoordinatesMeta
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.ONCE_TTL_MS
import eus.busdonostia.app.domain.StopFeed
import eus.busdonostia.app.domain.StopFeedStatus
import eus.busdonostia.app.domain.UNKNOWN_DESTINATION
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeArrivalsUiTest {
    @get:Rule
    val compose = createComposeRule()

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
    fun sinFavoritasLaParadaCercanaAbreSuDetalleSinExponerElCodigo() {
        var opened: String? = null
        compose.setContent {
            BusDonostiaTheme {
                HomeContent(
                    state = HomeUiState(catalogReady = true, alertsLoaded = true),
                    closest = CatalogStop("1281", "SanRoque", emptyList(), emptyList()),
                    onOpenStop = { stop, _, _ -> opened = stop }, onNavigate = {}, onOpenLine = {},
                    onOpenSettings = {}, onQueryChange = {}, expandedKey = null,
                    onToggleFavorite = {}, onRefresh = {}, onOpenAlertEditor = {},
                )
            }
        }
        compose.onNodeWithText("1281").assertDoesNotExist()
        compose.onNodeWithText("San Roque").performClick()
        assertEquals("1281", opened)
    }

    @Test
    fun estadoVacioDeInicioTieneUnSoloCtaPrincipalYLineasComoTexto() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            BusDonostiaTheme {
                HomeContent(
                    state = HomeUiState(catalogReady = true, alertsLoaded = true),
                    onNavigate = {}, onOpenLine = {}, onOpenSettings = {}, onQueryChange = {},
                    onOpenStop = { _, _, _ -> }, expandedKey = null, onToggleFavorite = {}, onRefresh = {},
                    onOpenAlertEditor = {},
                )
            }
        }
        // Un solo CTA principal («Cercanas») y «Líneas» como acción de texto: ambos visibles y clicables.
        compose.onNodeWithText(context.getString(R.string.home_cta_nearby)).assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText(context.getString(R.string.home_cta_lines)).assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun alReanudarLaParadaCercanaPreviaSigueVisibleMientrasSeReResuelve() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val first = CatalogStop("1281", "Boulevard 15", listOf("28"), listOf("Ospitaleak"))
        val second = CatalogStop("1282", "SanRoque", emptyList(), emptyList())
        var calls = 0
        var release: (() -> Unit)? = null
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalReducedMotion provides true) {
                    val closest = rememberClosestStop(enabled = true, resolve = {
                        if (++calls == 1) first else CompletableDeferred<CatalogStop?>().also { release = { it.complete(second) } }.await()
                    })
                    Text(closest?.desc ?: stringResource(R.string.home_cta_lines))
                }
            }
        }
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        compose.waitForIdle()
        compose.onNodeWithText("Boulevard 15").assertExists()

        // Segundo plano y vuelta: la resolución nueva se queda colgada (proveedor lento, hasta ~10 s).
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        compose.waitForIdle()
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        compose.waitForIdle()
        assertEquals(2, calls)
        // Regresión: antes de la corrección aquí se vaciaba y se veía el estado vacío.
        compose.onNodeWithText("Boulevard 15").assertExists()
        compose.onNodeWithText(ApplicationProvider.getApplicationContext<Context>().getString(R.string.home_cta_lines)).assertDoesNotExist()

        release!!.invoke()
        compose.waitForIdle()
        compose.onNodeWithText("SanRoque").assertExists()
    }

    @Test
    fun campanaEligeElPrimerBusAccionableDelSentido() {
        val now = 1_700_000_000_000L
        val arrivals = listOf(2, 4, 8).map {
            Arrival("28", "32", "Ospitaleak", it, null, ArrivalSource.LIVE, now, null)
        }
        val card = FavoriteStopCard(
            row = StopRow("1281", "Boulevard 15", listOf("28"), starred = true),
            view = ArrivalsView.Live(arrivals, null, now),
            arrivals = arrivals,
            rows = arrivals.mapIndexed { idx, a -> ArrivalRow("k-$idx", a, a.minutesAtFetch) },
        )
        val requests = mutableListOf<AlertEditorRequest>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    FavoriteArrivals(card = card, onRetry = {}, onOpenAlertEditor = { requests += it })
                }
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val bell = context.getString(R.string.a11y_alert_for_arrival, "28", "Ospitaleak")
        compose.onNodeWithContentDescription(bell).performClick()

        val req = requests.single() as AlertEditorRequest.New
        assertEquals("1281", req.stopId)
        assertEquals(8, req.target?.minutes)
        assertTrue(req.target?.earliestArrivalAtMs != null)
    }

    @Test
    fun destinoSucioSeVeNormalizadoYElAvisoConservaElTextoCrudo() {
        val now = 1_700_000_000_000L
        val raw = "BIdebieta"
        val arrivals = listOf(4, 9).map { Arrival("14", "10", raw, it, null, ArrivalSource.LIVE, now, null) }
        val card = FavoriteStopCard(
            row = StopRow("2001", "Serapio Mujika 29", listOf("14"), starred = true),
            view = ArrivalsView.Live(arrivals, null, now),
            arrivals = arrivals,
            rows = arrivals.mapIndexed { idx, a -> ArrivalRow("k-$idx", a, a.minutesAtFetch) },
        )
        val requests = mutableListOf<AlertEditorRequest>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    FavoriteArrivals(card = card, onRetry = {}, onOpenAlertEditor = { requests += it })
                }
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.onNodeWithText("Bidebieta").assertExists()
        compose.onNodeWithText(raw).assertDoesNotExist()
        // La accesibilidad de la campana lee lo mismo que se ve.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "14", "Bidebieta")).performClick()

        val req = requests.single() as AlertEditorRequest.New
        assertEquals("El aviso se crea con el destino crudo de Dbus", raw, req.destination)
        assertEquals(raw, req.target?.arrival?.destination)
    }

    @Test
    fun campanaDeInicioSoloActivaElDestinoCoincidenteYLaOtraDireccionAbreCrear() {
        val now = 1_700_000_000_000L
        val ospitaleak = Arrival("28", "32", "Ospitaleak", 7, null, ArrivalSource.LIVE, now, null)
        val boulevard = Arrival("28", "32", "Boulevard", 11, null, ArrivalSource.SCHEDULED, now, null)
        val buenavistaAltza = Arrival("13", "13", "Buenavista-Altza", 9, null, ArrivalSource.LIVE, now, null)
        val bentaBerri = Arrival("5", "5", "Benta Berri - Berio", 8, null, ArrivalSource.LIVE, now, null)
        val arrivals = listOf(ospitaleak, boulevard, buenavistaAltza, bentaBerri)
        val card = FavoriteStopCard(
            row = StopRow("1281", "Boulevard 15", listOf("28", "13", "5"), starred = true),
            view = ArrivalsView.Live(arrivals, null, now),
            arrivals = arrivals,
            rows = arrivals.mapIndexed { idx, a -> ArrivalRow("k-$idx", a, a.minutesAtFetch) },
        )
        val rule28 = AlertRule("rule-28-hosp", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now)
        val rule13 = AlertRule("rule-13-altza", "1281", "Boulevard 15", "13", "Altza", 5, true, now)
        val rule5 = AlertRule("rule-5-benta", "1281", "Boulevard 15", "5", "Benta Berri-Berio", 5, true, now)
        val state = HomeUiState(
            catalogReady = true,
            alertsLoaded = true,
            activeAlertsByStopAndLine = mapOf(
                ("1281" to "28") to rule28,
                ("1281" to "13") to rule13,
                ("1281" to "5") to rule5,
            ),
            favorites = listOf(card),
        )
        val requests = mutableListOf<AlertEditorRequest>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    HomeContent(
                        state = state,
                        onNavigate = {},
                        onOpenStop = { _, _, _ -> },
                        onOpenLine = {},
                        onOpenSettings = {},
                        onQueryChange = {},
                        expandedKey = card.key,
                        onToggleFavorite = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()

        // Línea 28 -> Ospitaleak: campana activa y acción Edit.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "28", "Ospitaleak"))
            .assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, "28", "Ospitaleak"))
            .assertIsEnabled()
            .performClick()
        assertEquals(AlertEditorRequest.Edit("rule-28-hosp"), requests.last())

        // Línea 28 -> Boulevard (otro sentido, horario no verificado): campana outline y acción Create específica de fila.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, "28", "Boulevard"))
            .assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_line, "28"))
            .assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "28", "Boulevard"))
            .assertIsEnabled()
            .performClick()
        val createBoulevard = requests.last() as AlertEditorRequest.New
        assertEquals("1281", createBoulevard.stopId)
        assertEquals("28", createBoulevard.lineId)
        assertEquals("Boulevard", createBoulevard.destination)
        assertEquals(boulevard, createBoulevard.target?.arrival)
        assertEquals(11, createBoulevard.target?.minutes)

        // Línea 13 -> Buenavista-Altza frente a regla «Altza»: igualdad normalizada exacta (sin contención) -> Create.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, "13", "Altza"))
            .assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "13", "Buenavista-Altza"))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        val createAltza = requests.last() as AlertEditorRequest.New
        assertEquals("13", createAltza.lineId)
        assertEquals("Buenavista-Altza", createAltza.destination)

        // Línea 5 -> «Benta Berri - Berio» frente a regla «Benta Berri-Berio»: igualdad normalizada exacta -> Edit.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, "5", "Benta Berri-Berio"))
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(AlertEditorRequest.Edit("rule-5-benta"), requests.last())
    }

    @Test
    fun campanaDeInicioActivaTodosLosDestinosConCualquierDestinoYComodinLegado() {
        val now = 1_700_000_000_000L
        val ospitaleak = Arrival("28", "32", "Ospitaleak", 7, null, ArrivalSource.LIVE, now, null)
        val boulevard = Arrival("28", "32", "Boulevard", 12, null, ArrivalSource.SCHEDULED, now, null)
        val arrivals = listOf(ospitaleak, boulevard)
        val card = FavoriteStopCard(
            row = StopRow("1281", "Boulevard 15", listOf("28"), starred = true),
            view = ArrivalsView.Live(arrivals, null, now),
            arrivals = arrivals,
            rows = arrivals.mapIndexed { idx, a -> ArrivalRow("k-$idx", a, a.minutesAtFetch) },
        )
        val anyRule = AlertRule("rule-28-any", "1281", "Boulevard 15", "28", null, 5, true, now)
        val legacyWildcardRule = AlertRule(
            "rule-28-legacy",
            "1281",
            "Boulevard 15",
            "28",
            UNKNOWN_DESTINATION,
            5,
            true,
            now,
        )
        var currentRule by mutableStateOf(anyRule)
        val requests = mutableListOf<AlertEditorRequest>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    HomeContent(
                        state = HomeUiState(
                            catalogReady = true,
                            alertsLoaded = true,
                            activeAlertsByStopAndLine = mapOf(("1281" to "28") to currentRule),
                            favorites = listOf(card),
                        ),
                        onNavigate = {},
                        onOpenStop = { _, _, _ -> },
                        onOpenLine = {},
                        onOpenSettings = {},
                        onQueryChange = {},
                        expandedKey = card.key,
                        onToggleFavorite = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val editLineDesc = context.getString(R.string.a11y_edit_alert_for_line, "28")

        // Cualquier destino (destination = null): ambas direcciones activas con etiqueta de línea y acción Edit.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "28", "Ospitaleak"))
            .assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "28", "Boulevard"))
            .assertDoesNotExist()
        val anyButtons = compose.onAllNodesWithContentDescription(editLineDesc)
        assertEquals(2, anyButtons.fetchSemanticsNodes().size)
        anyButtons[0].performClick()
        assertEquals(AlertEditorRequest.Edit("rule-28-any"), requests.last())
        anyButtons[1].performClick()
        assertEquals(AlertEditorRequest.Edit("rule-28-any"), requests.last())

        // Comodín legado guardado («Servicio programado»): también activa ambas direcciones con Edit.
        currentRule = legacyWildcardRule
        compose.waitForIdle()
        val legacyButtons = compose.onAllNodesWithContentDescription(editLineDesc)
        assertEquals(2, legacyButtons.fetchSemanticsNodes().size)
        legacyButtons[0].performClick()
        assertEquals(AlertEditorRequest.Edit("rule-28-legacy"), requests.last())
        legacyButtons[1].performClick()
        assertEquals(AlertEditorRequest.Edit("rule-28-legacy"), requests.last())
    }

    @Test
    fun campanaDeInicioNoActivaAvisosPausadosCaducadosDeOtraParadaOConIdInterno() {
        val now = 1_700_000_000_000L
        val catalog = Catalog(
            schemaVersion = 1,
            generatedAt = "2026-12-01T00:00:00Z",
            source = "test",
            attribution = "test",
            coordinates = CatalogCoordinatesMeta("2026-12-01T00:00:00Z", "test", "test"),
            lines = listOf(
                CatalogLine(id = "32", cod = "28", destinations = listOf("Ospitaleak"), stops = listOf("1281")),
                CatalogLine(id = "5", cod = "5", destinations = listOf("Benta Berri"), stops = listOf("1281")),
                CatalogLine(id = "13", cod = "13", destinations = listOf("Altza"), stops = listOf("1281", "9999")),
            ),
            itineraries = emptyList(),
            stops = listOf(
                CatalogStop("1281", "Boulevard 15", listOf("28", "5", "13"), listOf("Ospitaleak", "Benta Berri", "Altza")),
                CatalogStop("9999", "Otra Parada", listOf("13"), listOf("Altza")),
            ),
        )
        val a28 = Arrival("28", "32", "Ospitaleak", 8, null, ArrivalSource.LIVE, now, null)
        val a5 = Arrival("5", "5", "Benta Berri", 9, null, ArrivalSource.LIVE, now, null)
        val a13 = Arrival("13", "13", "Altza", 10, null, ArrivalSource.SCHEDULED, now, null)
        val pausedRule = AlertRule("rule-paused", "1281", "Boulevard 15", "28", "Ospitaleak", 5, false, now)
        val expiredRule = AlertRule(
            "rule-expired",
            "1281",
            "Boulevard 15",
            "5",
            "Benta Berri",
            5,
            true,
            now - ONCE_TTL_MS - 1_000L,
        )
        val wrongStopRule = AlertRule("rule-other-stop", "9999", "Otra Parada", "13", "Altza", 5, true, now)
        val feeds = mapOf(
            "1281" to StopFeeds(
                latest = StopFeed(StopFeedStatus.OK, listOf(a28, a5, a13), null, now, "Boulevard 15"),
                lastValid = StopFeed(StopFeedStatus.OK, listOf(a28, a5, a13), null, now, "Boulevard 15"),
            ),
        )
        val state = homeUiState(
            catalogResult = Result.success(catalog),
            favorites = listOf(Favorite(FavoriteType.STOP, "1281", null, now)),
            alerts = listOf(pausedRule, expiredRule, wrongStopRule),
            feeds = feeds,
            nowMs = now,
        )
        val requests = mutableListOf<AlertEditorRequest>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    HomeContent(
                        state = state,
                        onNavigate = {},
                        onOpenStop = { _, _, _ -> },
                        onOpenLine = {},
                        onOpenSettings = {},
                        onQueryChange = {},
                        expandedKey = state.favorites.single().key,
                        onToggleFavorite = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()

        // El aviso activo de la otra parada ocupa «Tu próximo aviso» arriba; desplazamos hasta la tarjeta favorita.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(
            hasContentDescription(context.getString(R.string.a11y_alert_for_arrival, "28", "Ospitaleak")),
        )

        // Ninguna de las tres reglas (pausada, caducada u otra parada) activa la campana en Inicio.
        listOf(
            Triple("28", "Ospitaleak", a28),
            Triple("5", "Benta Berri", a5),
            Triple("13", "Altza", a13),
        ).forEach { (line, dest, arrival) ->
            val createDesc = context.getString(R.string.a11y_alert_for_arrival, line, dest)
            compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, line, dest))
                .assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_line, line))
                .assertDoesNotExist()
            compose.onNodeWithContentDescription(createDesc)
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            val req = requests.last() as AlertEditorRequest.New
            assertEquals("1281", req.stopId)
            assertEquals(line, req.lineId)
            assertEquals(dest, req.destination)
            assertEquals(arrival, req.target?.arrival)
        }

        // Guardas directas del helper: inactiva, parada distinta, ID interno («32» vs pública «28») y destino vacío.
        assertNull(activeAlertForDepartureGroup(mapOf(("1281" to "28") to pausedRule), "1281", a28))
        assertNull(activeAlertForDepartureGroup(mapOf(("1281" to "13") to wrongStopRule), "1281", a13))
        val internalLineRule = AlertRule("rule-internal", "1281", "Boulevard 15", "32", "Ospitaleak", 5, true, now)
        assertNull(activeAlertForDepartureGroup(mapOf(("1281" to "32") to internalLineRule), "1281", a28))
        assertNull(activeAlertForDepartureGroup(mapOf(("1281" to "28") to internalLineRule), "1281", a28))
        val blankDestArrival = Arrival("28", "32", "", 9, null, ArrivalSource.SCHEDULED, now, null)
        val specificRule = AlertRule("rule-28-hosp", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now)
        assertNull(activeAlertForDepartureGroup(mapOf(("1281" to "28") to specificRule), "1281", blankDestArrival))
        val anyRule = specificRule.copy(id = "rule-28-any", destination = null)
        assertEquals(anyRule, activeAlertForDepartureGroup(mapOf(("1281" to "28") to anyRule), "1281", blankDestArrival))
    }

    @Test
    fun campanaInminenteDeOtroDestinoPermaneceDeshabilitadaMientrasLaCoincidenteEdita() {
        val now = 1_700_000_000_000L
        val ospitaleakSoon = Arrival("28", "32", "Ospitaleak", 2, null, ArrivalSource.LIVE, now, null)
        val boulevardSoon = Arrival("28", "32", "Boulevard", 2, null, ArrivalSource.LIVE, now, null)
        val arrivals = listOf(ospitaleakSoon, boulevardSoon)
        val card = FavoriteStopCard(
            row = StopRow("1281", "Boulevard 15", listOf("28"), starred = true),
            view = ArrivalsView.Live(arrivals, null, now),
            arrivals = arrivals,
            rows = arrivals.mapIndexed { idx, a -> ArrivalRow("k-$idx", a, a.minutesAtFetch) },
        )
        val rule28 = AlertRule("rule-28-hosp", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now)
        val requests = mutableListOf<AlertEditorRequest>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    HomeContent(
                        state = HomeUiState(
                            catalogReady = true,
                            alertsLoaded = true,
                            activeAlertsByStopAndLine = mapOf(("1281" to "28") to rule28),
                            favorites = listOf(card),
                        ),
                        onNavigate = {},
                        onOpenStop = { _, _, _ -> },
                        onOpenLine = {},
                        onOpenSettings = {},
                        onQueryChange = {},
                        expandedKey = card.key,
                        onToggleFavorite = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()

        // Dirección coincidente aunque inminente (< actionableMin): habilitada para editar.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, "28", "Ospitaleak"))
            .assertIsEnabled()
            .performClick()
        assertEquals(AlertEditorRequest.Edit("rule-28-hosp"), requests.single())

        // Otra dirección de la misma línea sin bus accionable: no se vuelve Edit y permanece deshabilitada.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, "28", "Boulevard"))
            .assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "28", "Boulevard"))
            .assertIsNotEnabled()
    }
}
