package eus.busdonostia.app.ui.onboarding

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.LocaleList
import android.view.View
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingScreenUiTest(
    private val dark: Boolean,
    private val language: String,
    private val fontScale: Float,
) {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val failures = ErrorCollector()

    @Test
    fun onboardingMantieneAvisoNoOficialUnUnicoCtaPrimarioYBotonSecundarioDeTexto() {
        val baseApp = ApplicationProvider.getApplicationContext<Context>()
        val context = localizedContext(baseApp)
        var allowClicks = 0
        var skipClicks = 0
        lateinit var renderedView: View
        var primaryColor = Color.Unspecified
        var backgroundColor = Color.Unspecified

        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme(darkTheme = dark) {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        val scheme = MaterialTheme.colorScheme
                        val view = LocalView.current
                        SideEffect {
                            renderedView = view
                            primaryColor = scheme.primary
                            backgroundColor = scheme.background
                        }
                        Surface(
                            modifier = Modifier.requiredSize(360.dp, 640.dp).testTag("onboarding-viewport"),
                            color = scheme.background,
                            contentColor = scheme.onBackground,
                        ) {
                            OnboardingContentView(
                                onAllow = { allowClicks++ },
                                onSkip = { skipClicks++ },
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        // 1. Nombre intacto + aviso no oficial visible debajo, más todos los textos sin cortes en ES/EU/EN × 1.0/1.3.
        assertEquals("Bus Donostia", context.getString(R.string.app_name))
        val disclaimer = context.getString(R.string.settings_disclaimer)
        val expectedUnofficial = when (language) {
            "eu" -> "ez-ofiziala"
            "en" -> "Unofficial"
            else -> "no oficial"
        }
        assertTrue("El onboarding debe mostrar el aviso no oficial: $disclaimer", disclaimer.contains(expectedUnofficial, ignoreCase = true))

        if (language == "en") {
            assertEquals("Live Dbus arrivals and nearby stops", context.getString(R.string.onboarding_bullet_live))
            assertEquals("Choose how many minutes before arrival to get an alert", context.getString(R.string.onboarding_bullet_alerts))
            assertEquals("Available in Spanish, Basque, and English, with no ads", context.getString(R.string.onboarding_bullet_free))
            assertEquals(
                "No account and no server of our own: your favorites and alerts stay on this phone.",
                context.getString(R.string.onboarding_privacy),
            )
            assertEquals("Allow notifications and get started", context.getString(R.string.onboarding_allow))
            assertEquals("Continue without notifications", context.getString(R.string.onboarding_skip))
        }

        listOf(
            context.getString(R.string.app_name),
            disclaimer,
            context.getString(R.string.onboarding_bullet_live),
            context.getString(R.string.onboarding_bullet_alerts),
            context.getString(R.string.onboarding_bullet_free),
            context.getString(R.string.onboarding_privacy),
        ).forEach { label -> checkUi { assertTextFits(label, scrollable = true) } }

        checkUi { assertTextFits(context.getString(R.string.onboarding_allow), scrollable = false) }
        checkUi { assertTextFits(context.getString(R.string.onboarding_skip), scrollable = false) }

        val allowNode = compose.onNodeWithTag("onboarding-allow")
        val skipNode = compose.onNodeWithTag("onboarding-skip")
        val allowBounds = allowNode.getBoundsInRoot()
        val skipBounds = skipNode.getBoundsInRoot()
        assertTrue("Los dos botones no deben solaparse", allowBounds.bottom <= skipBounds.top)
        assertTrue("El CTA primario debe medir >= 48 dp de alto", allowBounds.bottom - allowBounds.top >= 48.dp)
        assertTrue("El botón secundario debe medir >= 48 dp de alto", skipBounds.bottom - skipBounds.top >= 48.dp)

        // 2. Verificación por píxeles: un único CTA con relleno primario y botón secundario como botón de texto (sin relleno ni borde).
        val allowPixels = captureNodePixels("onboarding-allow", renderedView)
        val skipPixels = captureNodePixels("onboarding-skip", renderedView)
        val primaryArgb = primaryColor.toArgb()
        val backgroundArgb = backgroundColor.toArgb()

        val allowPrimaryRatio = allowPixels.count { it == primaryArgb }.toDouble() / allowPixels.size
        val skipPrimaryRatio = skipPixels.count { it == primaryArgb }.toDouble() / skipPixels.size
        val skipBackgroundRatio = skipPixels.count { it == backgroundArgb }.toDouble() / skipPixels.size

        assertTrue(
            "El CTA primario debe tener relleno primario saturado (ratio=$allowPrimaryRatio)",
            allowPrimaryRatio > 0.50,
        )
        assertTrue(
            "«Empezar sin notificaciones» debe ser botón de texto sin relleno primario (ratio primario=$skipPrimaryRatio)",
            skipPrimaryRatio < 0.15,
        )
        assertTrue(
            "«Empezar sin notificaciones» debe mantener fondo transparente sin contenedor ni borde relleno (ratio fondo=$skipBackgroundRatio)",
            skipBackgroundRatio > 0.80,
        )

        // Solo dos nodos clicables en toda la vista (CTA primario + botón de texto secundario).
        val clickables = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals("Solo deben existir los 2 CTAs interactivos en onboarding", 2, clickables.size)

        allowNode.performClick()
        skipNode.performClick()
        assertEquals(1, allowClicks)
        assertEquals(1, skipClicks)
    }

    private fun captureNodePixels(tag: String, view: View): IntArray {
        val node = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
        val bounds = node.boundsInRoot
        return compose.runOnIdle {
            val width = node.size.width
            val height = node.size.height
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-bounds.left, -bounds.top)
            view.draw(canvas)
            IntArray(width * height).also {
                bitmap.getPixels(it, 0, width, 0, 0, width, height)
                bitmap.recycle()
            }
        }
    }

    private fun assertTextFits(label: String, scrollable: Boolean) {
        val text = compose.onNodeWithText(label, useUnmergedTree = true)
        if (scrollable && compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            text.performScrollTo()
        }
        text.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("$label sin TextLayoutResult", layouts.isNotEmpty())
        layouts.forEach { layout ->
            val input = layout.layoutInput
            assertFalse("$label desborda en vertical", layout.didOverflowHeight)
            val lastLine = layout.lineCount - 1
            assertEquals("$label se corta", input.text.length, layout.getLineEnd(lastLine))
            for (line in 0..lastLine) {
                assertFalse("$label termina en puntos suspensivos", layout.isLineEllipsized(line))
                assertTrue(
                    "$label sale del ancho dibujado",
                    layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f,
                )
            }
            val measured = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                .measure(
                    text = input.text,
                    style = input.style,
                    overflow = input.overflow,
                    softWrap = input.softWrap,
                    maxLines = input.maxLines,
                    placeholders = input.placeholders,
                    constraints = Constraints(maxWidth = layout.size.width, maxHeight = layout.size.height),
                )
            assertFalse("$label desborda ${layout.size}", measured.hasVisualOverflow)
        }
    }

    private fun checkUi(assertion: () -> Unit) {
        try {
            assertion()
        } catch (error: AssertionError) {
            failures.addError(error)
        }
    }

    private fun localizedContext(app: Context): Context = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply {
            setLocales(LocaleList(Locale.forLanguageTag(language)))
            fontScale = this@OnboardingScreenUiTest.fontScale
        },
    )

    companion object {
        @JvmStatic
        @Parameters(name = "dark={0} locale={1} fontScale={2}")
        fun configurations(): List<Array<Any>> = buildList {
            for (dark in listOf(false, true)) {
                for (language in listOf("es", "eu", "en")) {
                    for (fontScale in listOf(1f, 1.3f)) {
                        add(arrayOf(dark, language, fontScale))
                    }
                }
            }
        }
    }
}
