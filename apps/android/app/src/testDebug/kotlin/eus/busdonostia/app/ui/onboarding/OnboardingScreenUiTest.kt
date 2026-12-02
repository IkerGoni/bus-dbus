package eus.busdonostia.app.ui.onboarding

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.ui.test.onAllNodesWithText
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
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs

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

        // 1. Marca canónica Badator! + aviso no oficial visible debajo (sin renombrar app_name), más todos los textos sin cortes en ES/EU/EN × 1.0/1.3.
        val onboardingTitle = context.getString(R.string.onboarding_title)
        assertEquals("Badator!", onboardingTitle)
        assertEquals("Bus Donostia", context.getString(R.string.app_name))
        assertTrue(
            "La bienvenida debe mostrar Badator! y no Bus Donostia",
            compose.onAllNodesWithText(context.getString(R.string.app_name), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
        )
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

        // 1b. Icono de marca oficial de la ficha (PNG 512×512 en drawable-nodpi), decorativo sin duplicar título en accesibilidad y renderizado real.
        val iconNode = compose.onNodeWithTag("onboarding-brand-icon", useUnmergedTree = true)
        if (compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            iconNode.performScrollTo()
        }
        iconNode.assertIsDisplayed()
        val iconSemantics = iconNode.fetchSemanticsNode()
        assertFalse(
            "El icono de marca es decorativo y no debe duplicar el título en accesibilidad",
            SemanticsProperties.ContentDescription in iconSemantics.config,
        )
        val iconBounds = iconNode.getBoundsInRoot()
        assertEquals(
            "El ancho del icono debe coincidir con DesignTokens.illustrationSize",
            DesignTokens.illustrationSize.value,
            iconBounds.right.value - iconBounds.left.value,
            1f,
        )
        assertEquals(
            "El alto del icono debe coincidir con DesignTokens.illustrationSize",
            DesignTokens.illustrationSize.value,
            iconBounds.bottom.value - iconBounds.top.value,
            1f,
        )
        assertBrandIconMatchesPlayStoreAsset(context, renderedView)
        maybeSaveDiagnosticScreenshot(renderedView)

        listOf(
            onboardingTitle,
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

    private fun assertBrandIconMatchesPlayStoreAsset(context: Context, view: View) {
        val decoded = BitmapFactory.decodeResource(context.resources, R.drawable.ic_brand_playstore)
        assertNotNull("ic_brand_playstore debe decodificarse como Bitmap", decoded)
        assertEquals("El PNG maestro en drawable-nodpi debe conservar ancho 512 px", 512, decoded.width)
        assertEquals("El PNG maestro en drawable-nodpi debe conservar alto 512 px", 512, decoded.height)

        val rendered = captureNodeBitmap("onboarding-brand-icon", view)
        val scaledRef = Bitmap.createScaledBitmap(decoded, rendered.width, rendered.height, true)
        try {
            val w = rendered.width
            val h = rendered.height
            assertTrue("El icono renderizado debe tener dimensiones válidas (${w}x$h)", w >= 64 && h >= 64)
            assertEquals("El icono renderizado debe mantener proporción 1:1", w, h)

            val cornerRadiusPx = (DesignTokens.cornerRadiusHero.value / DesignTokens.illustrationSize.value) * w
            val borderInsetPx = 3
            var comparedPixels = 0
            var totalAbsDiff = 0L
            var orangeBellPixels = 0
            var greenBusPixels = 0
            var navyBgPixels = 0

            for (y in borderInsetPx until h - borderInsetPx) {
                for (x in borderInsetPx until w - borderInsetPx) {
                    // Excluir las 4 esquinas recortadas por RoundedCornerShape(cornerRadiusHero)
                    val inCornerX = x < cornerRadiusPx || x >= w - cornerRadiusPx
                    val inCornerY = y < cornerRadiusPx || y >= h - cornerRadiusPx
                    if (inCornerX && inCornerY) {
                        val cx = if (x < w / 2) cornerRadiusPx else w - cornerRadiusPx
                        val cy = if (y < h / 2) cornerRadiusPx else h - cornerRadiusPx
                        val dx = x - cx
                        val dy = y - cy
                        if (dx * dx + dy * dy > (cornerRadiusPx - borderInsetPx) * (cornerRadiusPx - borderInsetPx)) {
                            continue
                        }
                    }

                    val actual = rendered.getPixel(x, y)
                    val expected = scaledRef.getPixel(x, y)
                    val ar = (actual shr 16) and 0xFF
                    val ag = (actual shr 8) and 0xFF
                    val ab = actual and 0xFF
                    val er = (expected shr 16) and 0xFF
                    val eg = (expected shr 8) and 0xFF
                    val eb = expected and 0xFF

                    totalAbsDiff += abs(ar - er) + abs(ag - eg) + abs(ab - eb)
                    comparedPixels++

                    if (x >= w / 2 && y < h / 2 && ar > 180 && ar > ab + 60) orangeBellPixels++
                    if (x < w / 2 && y >= h / 2 && ag > 130 && ag > ab + 40) greenBusPixels++
                    if (ab > ar + 20 && ab < 150) navyBgPixels++
                }
            }

            assertTrue("Debe compararse una muestra amplia de píxeles del icono ($comparedPixels)", comparedPixels > 3000)
            val meanChannelDiff = totalAbsDiff.toDouble() / (comparedPixels * 3.0)
            assertTrue(
                "El icono renderizado debe corresponder al PNG real ic_brand_playstore (meanChannelDiff=$meanChannelDiff)",
                meanChannelDiff < 18.0,
            )
            assertTrue("El icono renderizado debe contener la campana naranja superior derecha ($orangeBellPixels px)", orangeBellPixels > 25)
            assertTrue("El icono renderizado debe contener el verde Dbus inferior izquierdo ($greenBusPixels px)", greenBusPixels > 25)
            assertTrue("El icono renderizado debe contener el fondo marino del master ($navyBgPixels px)", navyBgPixels > 100)
        } finally {
            rendered.recycle()
            scaledRef.recycle()
            decoded.recycle()
        }
    }

    private fun maybeSaveDiagnosticScreenshot(view: View) {
        val outDir = System.getProperty("onboarding.screenshots.dir")?.takeIf { it.isNotBlank() } ?: return
        val dir = File(outDir).apply { mkdirs() }
        val bitmap = captureNodeBitmap("onboarding-viewport", view)
        try {
            val mode = if (dark) "dark" else "light"
            val scale = fontScale.toString().replace('.', '_')
            val outFile = File(dir, "onboarding_${language}_${mode}_${scale}.png")
            FileOutputStream(outFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun captureNodeBitmap(tag: String, view: View): Bitmap {
        val node = compose.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val bounds = node.boundsInRoot
        return compose.runOnIdle {
            val width = node.size.width
            val height = node.size.height
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(-bounds.left, -bounds.top)
            view.draw(canvas)
            bitmap
        }
    }

    private fun captureNodePixels(tag: String, view: View): IntArray {
        val bitmap = captureNodeBitmap(tag, view)
        return IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            bitmap.recycle()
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
