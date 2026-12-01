package eus.busdonostia.app.ui.home

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import eus.busdonostia.app.ui.home.rememberClosestStop
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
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
}
