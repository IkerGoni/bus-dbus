package eus.busdonostia.app.ui

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class AppShellImeFocusUiTest(private val touchMode: Boolean) {
    init {
        // La Activity recoge el modo de entrada del sistema al crear la ventana.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(touchMode)
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var hostView: View
    private lateinit var navController: NavHostController
    private val dockTag = "app-shell-bottom-dock"
    private val dock get() = compose.onNodeWithTag(dockTag)
    private val search get() = compose.onNode(hasSetTextAction())

    @Before
    fun montarAppShell() {
        compose.setContent {
            hostView = LocalView.current
            navController = rememberNavController()
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AppShell(navController)
                }
            }
        }
        dispatchIme(visible = false)
        compose.runOnIdle { assertEquals(touchMode, hostView.isInTouchMode) }
        assertRoot(Destination.HOME)
    }

    @Test
    fun cerrarImeEnInicioYCambiarALineas() {
        cerrarImeYCambiarA(Destination.LINES)
    }

    @Test
    fun cerrarImeEnLineasYCambiarAInicio() {
        tab(Destination.LINES).performClick()
        assertRoot(Destination.LINES)
        cerrarImeYCambiarA(Destination.HOME)
    }

    @Test
    fun cerrarImeEnParadasYCambiarALineas() {
        tab(Destination.STOPS).performClick()
        assertRoot(Destination.STOPS)
        cerrarImeYCambiarA(Destination.LINES)
    }

    @Test
    fun sinTecladoEnPantallaSePuedeMantenerElFocoHastaCambiarDePestana() {
        focusSearch()
        dispatchIme(visible = false)
        search.assertIsFocused()
        tab(Destination.LINES).performClick()
        assertRoot(Destination.LINES)
    }

    @Test
    fun elDetalleDeLineaOcultaLaBarraConElImeCerrado() {
        tab(Destination.LINES).performClick()
        assertRoot(Destination.LINES)
        compose.runOnIdle { navController.navigate(DetailRoutes.line("28")) }
        dock.assertDoesNotExist()
        compose.runOnIdle { assertEquals(DetailRoutes.LINE, navController.currentDestination?.route) }
    }

    private fun cerrarImeYCambiarA(destination: Destination) {
        focusSearch()
        dispatchIme(visible = true)
        dock.assertDoesNotExist()
        search.assertIsFocused()

        // Atrás oculta el IME desde el sistema sin enviar un clic al contenido.
        dispatchIme(visible = false)
        dock.assertIsDisplayed()
        assertNoFocusedTextField()
        tab(destination).performClick()
        assertRoot(destination)
    }

    private fun focusSearch() {
        search.performTouchInput { click() }
        search.assertIsFocused()
    }

    private fun tab(destination: Destination) = compose.onNode(
        hasText(compose.activity.getString(destination.label)) and hasAnyAncestor(hasTestTag(dockTag)),
    )

    private fun assertRoot(destination: Destination) {
        dock.assertIsDisplayed()
        tab(destination).assertIsSelected()
        compose.runOnIdle { assertEquals(destination.route, navController.currentDestination?.route) }
        search.assertIsDisplayed()
        assertNoFocusedTextField()
    }

    private fun assertNoFocusedTextField() {
        compose.onAllNodes(hasSetTextAction() and isFocused()).assertCountEquals(0)
    }

    private fun dispatchIme(visible: Boolean) {
        compose.runOnIdle {
            val ime = WindowInsetsCompat.Type.ime()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(ime, if (visible) Insets.of(0, 0, 0, 280) else Insets.NONE)
                .setVisible(ime, visible)
                .build()
            ViewCompat.dispatchApplyWindowInsets(hostView, insets)
        }
    }

    companion object {
        @JvmStatic
        @Parameters(name = "touchMode={0}")
        fun inputModes() = listOf(arrayOf(true), arrayOf(false))
    }
}
