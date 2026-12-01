package eus.busdonostia.app.ui.onboarding

import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class OnboardingGeometryUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
    fun `Onboarding fuera del shell respeta safeDrawing en vertical con barra de 3 botones y recorte`() {
        var hostView: View? = null

        compose.setContent {
            hostView = LocalView.current
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.fillMaxSize().testTag("onboarding-root")) {
                        OnboardingContentView(onAllow = {}, onSkip = {})
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 32, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(12, 36, 12, 24))
                .build()
            ViewCompat.dispatchApplyWindowInsets(checkNotNull(hostView), insets)
        }
        compose.waitForIdle()

        val rootBounds = compose.onNodeWithTag("onboarding-root").getBoundsInRoot()
        val brandIconBounds = compose.onNodeWithTag("onboarding-brand-icon", useUnmergedTree = true).getBoundsInRoot()
        val titleBounds = compose.onNodeWithText(context.getString(R.string.onboarding_title)).getBoundsInRoot()
        val allowBounds = compose.onNodeWithText(context.getString(R.string.onboarding_allow)).getBoundsInRoot()
        val skipBounds = compose.onNodeWithText(context.getString(R.string.onboarding_skip)).getBoundsInRoot()

        assertTrue("El icono de marca debe empezar bajo el cutout superior (36 dp)", brandIconBounds.top >= 36.dp)
        assertTrue("El icono de marca debe quedar sobre el título", brandIconBounds.bottom <= titleBounds.top)
        assertEquals(
            "El icono de marca mantiene ancho DesignTokens.illustrationSize",
            DesignTokens.illustrationSize.value,
            brandIconBounds.right.value - brandIconBounds.left.value,
            1f,
        )
        assertEquals(
            "El icono de marca mantiene alto DesignTokens.illustrationSize",
            DesignTokens.illustrationSize.value,
            brandIconBounds.bottom.value - brandIconBounds.top.value,
            1f,
        )
        assertTrue("El contenido debe empezar bajo el cutout superior (36 dp)", titleBounds.top >= 36.dp)
        assertTrue("El CTA principal debe respetar cutout izquierdo (12 dp)", allowBounds.left >= 12.dp)
        assertTrue("El CTA principal debe respetar cutout derecho (12 dp)", allowBounds.right <= rootBounds.right - 12.dp)
        assertTrue(
            "El botón secundario debe despejar la barra inferior (48 dp) + spacingLg",
            skipBounds.bottom <= rootBounds.bottom - 48.dp - DesignTokens.spacingLg,
        )
        assertTrue("Los dos botones no deben solaparse", allowBounds.bottom <= skipBounds.top)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w640dp-h360dp-mdpi")
    fun `Onboarding en apaisado con recortes laterales mantiene CTAs visibles dentro de safeDrawing`() {
        var hostView: View? = null

        compose.setContent {
            hostView = LocalView.current
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.fillMaxSize().testTag("onboarding-landscape")) {
                        OnboardingContentView(onAllow = {}, onSkip = {})
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.runOnUiThread {
            val landscapeInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 24, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 48, 0))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(40, 0, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(checkNotNull(hostView), landscapeInsets)
        }
        compose.waitForIdle()

        val rootBounds = compose.onNodeWithTag("onboarding-landscape").getBoundsInRoot()
        val allowBounds = compose.onNodeWithText(context.getString(R.string.onboarding_allow)).getBoundsInRoot()
        val skipBounds = compose.onNodeWithText(context.getString(R.string.onboarding_skip)).getBoundsInRoot()

        assertTrue("En apaisado el CTA respeta cutout izquierdo (40 dp)", allowBounds.left >= 40.dp)
        assertTrue("En apaisado el CTA respeta barra lateral derecha (48 dp)", allowBounds.right <= rootBounds.right - 48.dp)
        assertTrue("El CTA secundario queda dentro de la altura visible", skipBounds.bottom <= rootBounds.bottom - DesignTokens.spacingLg)
        assertTrue("El CTA principal mantiene altura táctil mínima", allowBounds.bottom - allowBounds.top >= DesignTokens.touchTargetMin)
        assertTrue("El CTA secundario mantiene altura táctil mínima", skipBounds.bottom - skipBounds.top >= DesignTokens.touchTargetMin)
    }
}
