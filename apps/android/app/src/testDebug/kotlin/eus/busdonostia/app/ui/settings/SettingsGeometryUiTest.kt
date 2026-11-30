package eus.busdonostia.app.ui.settings

import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.data.settings.AppLanguage
import eus.busdonostia.app.data.settings.ThemeMode
import eus.busdonostia.app.ui.RootInsetsHost
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.LocalRootInsets
import eus.busdonostia.app.ui.components.RootInsets
import eus.busdonostia.app.ui.system.SystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class SettingsGeometryUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun scrollToBottom(tag: String) {
        repeat(10) {
            compose.onNodeWithTag(tag).performTouchInput {
                swipeUp(startY = bottom * 0.85f, endY = bottom * 0.15f)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `Ajustes respeta el recorte inferior desde bottomSystemChromeInsets sin duplicar con LocalRootInsets`() {
        var bottomInset by mutableStateOf(0.dp)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        bottomBar = bottomInset,
                        dockVisible = false,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("settings-root")) {
                        SettingsContentView(
                            theme = ThemeMode.SYSTEM,
                            appLanguage = AppLanguage.ES,
                            locale = Locale.forLanguageTag("es"),
                            status = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                            catalog = Result.failure(IllegalStateException("offline")),
                            lastFetchMs = null,
                            onBack = {},
                            onSelectTheme = {},
                            onSelectLanguage = {},
                            onOpenNotificationSettings = {},
                            onOpenBatterySettings = {},
                            onOpenPrivacyPolicy = {},
                            bottomChromeInsets = WindowInsets(bottom = bottomInset),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("settings-root").getBoundsInRoot().bottom
        val privacyLabel = context.getString(R.string.settings_privacy_policy)
        scrollToBottom("settings-root")
        val privacyNoInset = compose.onNodeWithText(privacyLabel).getBoundsInRoot()
        assertTrue("El botón final debe ser visible tras hacer scroll", privacyNoInset.bottom > privacyNoInset.top)

        bottomInset = 44.dp
        compose.waitForIdle()
        scrollToBottom("settings-root")

        val privacyWithCutout = compose.onNodeWithText(privacyLabel).getBoundsInRoot()
        assertTrue("El botón final debe seguir siendo visible", privacyWithCutout.bottom > privacyWithCutout.top)
        assertEquals(
            "El recorte inferior debe aplicarse una sola vez (44 dp, no 88 dp)",
            44f,
            privacyNoInset.bottom.value - privacyWithCutout.bottom.value,
            2f,
        )
        assertTrue(
            "El botón final debe quedar por encima del recorte inferior + spacingXl",
            privacyWithCutout.bottom <= rootHeight - 44.dp - DesignTokens.spacingXl,
        )
    }

    @Test
    fun `Ajustes por defecto respeta displayCutout inferior mayor que navigationBars`() {
        var hostView: View? = null

        compose.setContent {
            hostView = LocalView.current
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.fillMaxSize().testTag("settings-root")) {
                        SettingsContentView(
                            theme = ThemeMode.SYSTEM,
                            appLanguage = AppLanguage.ES,
                            locale = Locale.forLanguageTag("es"),
                            status = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                            catalog = Result.failure(IllegalStateException("offline")),
                            lastFetchMs = null,
                            onBack = {},
                            onSelectTheme = {},
                            onSelectLanguage = {},
                            onOpenNotificationSettings = {},
                            onOpenBatterySettings = {},
                            onOpenPrivacyPolicy = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("settings-root").getBoundsInRoot().bottom
        val view = checkNotNull(hostView)
        val privacyLabel = context.getString(R.string.settings_privacy_policy)

        compose.runOnUiThread {
            val onlyNav = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, onlyNav)
        }
        compose.waitForIdle()
        scrollToBottom("settings-root")
        val boundsWithNavOnly = compose.onNodeWithText(privacyLabel).getBoundsInRoot()
        assertTrue("El botón final debe ser visible tras hacer scroll", boundsWithNavOnly.bottom > boundsWithNavOnly.top)

        compose.runOnUiThread {
            val deeperCutout = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, 0, 0, 56))
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, deeperCutout)
        }
        compose.waitForIdle()
        scrollToBottom("settings-root")
        val boundsWithCutout = compose.onNodeWithText(privacyLabel).getBoundsInRoot()
        assertTrue("El botón final debe seguir siendo visible", boundsWithCutout.bottom > boundsWithCutout.top)

        assertEquals(
            "Un recorte inferior de 56 px frente a barra de 24 px debe desplazar el contenido final 32 px hacia arriba",
            32f,
            boundsWithNavOnly.bottom.value - boundsWithCutout.bottom.value,
            2f,
        )
        assertTrue(
            "El botón Política de privacidad debe despejar el recorte inferior de 56 px",
            boundsWithCutout.bottom <= rootHeight - 56.dp,
        )
    }

    @Test
    fun `Ajustes dentro de RootInsetsHost en ruta detalle despeja bottomChrome`() {
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.fillMaxSize().testTag("settings-shell")) {
                        RootInsetsHost(
                            routeShowsDock = false,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(left = 20.dp, right = 20.dp),
                            bottomChrome = WindowInsets(bottom = 48.dp),
                            imeInsets = WindowInsets(0.dp),
                            dock = { _ -> },
                        ) {
                            SettingsContentView(
                                theme = ThemeMode.SYSTEM,
                                appLanguage = AppLanguage.ES,
                                locale = Locale.forLanguageTag("es"),
                                status = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                                catalog = Result.failure(IllegalStateException("offline")),
                                lastFetchMs = null,
                                onBack = {},
                                onSelectTheme = {},
                                onSelectLanguage = {},
                                onOpenNotificationSettings = {},
                                onOpenBatterySettings = {},
                                onOpenPrivacyPolicy = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootBounds = compose.onNodeWithTag("settings-shell").getBoundsInRoot()
        scrollToBottom("settings-shell")

        val privacyBounds = compose.onNodeWithText(context.getString(R.string.settings_privacy_policy)).getBoundsInRoot()
        assertTrue("El botón final debe ser visible tras hacer scroll", privacyBounds.bottom > privacyBounds.top)
        assertTrue(
            "El botón final debe respetar el bottomChrome de 48 dp dentro de RootInsetsHost",
            privacyBounds.bottom <= rootBounds.bottom - 48.dp - DesignTokens.spacingXl,
        )
        assertTrue("El shell debe aplicar el margen lateral una sola vez", privacyBounds.left >= 20.dp)
        assertTrue("El shell debe aplicar el margen derecho una sola vez", privacyBounds.right <= rootBounds.right - 20.dp)
    }
}
