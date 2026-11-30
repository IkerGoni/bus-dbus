package eus.busdonostia.app.ui.theme

import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
class EdgeToEdgeThemeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(sdk = [26])
    fun `API 26 conserva scrims claro y oscuro en barra de navegacion y contraste de iconos`() {
        var dark by mutableStateOf(false)
        compose.setContent {
            BusDonostiaTheme(darkTheme = dark) {}
        }
        compose.waitForIdle()

        val window = compose.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        @Suppress("DEPRECATION")
        assertEquals(AndroidColor.TRANSPARENT, window.statusBarColor)
        @Suppress("DEPRECATION")
        assertEquals(LightNavBarScrim, window.navigationBarColor)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)

        dark = true
        compose.waitForIdle()

        @Suppress("DEPRECATION")
        assertEquals(AndroidColor.TRANSPARENT, window.statusBarColor)
        @Suppress("DEPRECATION")
        assertEquals(DarkNavBarScrim, window.navigationBarColor)
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
    }

    @Test
    @Config(sdk = [29])
    fun `API 29 mantiene contraste automatico en barra de navegacion de 3 botones`() {
        var dark by mutableStateOf(false)
        compose.setContent {
            BusDonostiaTheme(darkTheme = dark) {}
        }
        compose.waitForIdle()

        val window = compose.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        @Suppress("DEPRECATION")
        assertFalse(window.isStatusBarContrastEnforced)
        assertTrue(
            "No debe desactivarse isNavigationBarContrastEnforced para no perder legibilidad en 3 botones",
            window.isNavigationBarContrastEnforced,
        )
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)

        dark = true
        compose.waitForIdle()

        assertTrue(window.isNavigationBarContrastEnforced)
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
    }

    @Test
    @Config(sdk = [35])
    fun `API 35 usa cutout ALWAYS contraste de navegacion activo y cambia claro a oscuro`() {
        var dark by mutableStateOf(false)
        compose.setContent {
            BusDonostiaTheme(darkTheme = dark) {}
        }
        compose.waitForIdle()

        val window = compose.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals(
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,
            window.attributes.layoutInDisplayCutoutMode,
        )
        assertTrue(window.isNavigationBarContrastEnforced)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)

        dark = true
        compose.waitForIdle()

        assertTrue(window.isNavigationBarContrastEnforced)
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
        assertTrue(Build.VERSION.SDK_INT >= 35)
    }

    @Test
    @Config(sdk = [35])
    fun `themes xml no declara opt-outs 35 36 ni atributos de barra obsoletos`() {
        val resDir = File("src/main/res")
        assertTrue("Debe existir src/main/res", resDir.exists())
        val themeFiles = resDir.walkTopDown()
            .filter { it.isFile && it.name == "themes.xml" }
            .toList()
        assertTrue("Deben existir archivos themes.xml", themeFiles.size >= 2)

        val forbidden = listOf(
            "windowOptOutEdgeToEdgeEnforcement",
            "android:statusBarColor",
            "android:navigationBarColor",
            "android:navigationBarDividerColor",
            "shortEdges",
        )
        for (file in themeFiles) {
            val content = file.readText()
            for (attr in forbidden) {
                assertFalse("${file.path} no debe contener atributo obsoleto/opt-out '$attr'", content.contains(attr))
            }
        }

        val dayTheme = File("src/main/res/values/themes.xml").readText()
        val nightTheme = File("src/main/res/values-night/themes.xml").readText()
        assertTrue(dayTheme.contains("""<item name="android:windowLightStatusBar">true</item>"""))
        assertTrue(nightTheme.contains("""<item name="android:windowLightStatusBar">false</item>"""))
    }
}
