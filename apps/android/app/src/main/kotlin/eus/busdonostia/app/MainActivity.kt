package eus.busdonostia.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.data.settings.ThemeMode
import eus.busdonostia.app.ui.AppShell
import eus.busdonostia.app.ui.onboarding.OnboardingScreen
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.LocalLineColorRegistry
import eus.busdonostia.app.ui.theme.enableBusDonostiaEdgeToEdge

/** AppCompat: idioma por app (es/eu) y apariencia de A07 también en Android < 13. */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableBusDonostiaEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as BusDonostiaApp).container
        val settings = container.settings
        setContent {
            val themeMode by settings.theme.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            BusDonostiaTheme(darkTheme = darkTheme) {
                val colors = MaterialTheme.colorScheme
                SideEffect { window.decorView.setBackgroundColor(colors.background.toArgb()) }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background,
                    contentColor = colors.onBackground,
                ) {
                    // Los ajustes se leen de disco en IO (A5-13): hasta entonces, nada de decidir
                    // onboarding vs Inicio con un valor neutro (evita el flash de A08 en returning users).
                    val ready by settings.ready.collectAsStateWithLifecycle()
                    if (ready) {
                        val onboardingDone by settings.onboardingDone.collectAsStateWithLifecycle()
                        if (onboardingDone) {
                            // La paleta de líneas se prepara con el catálogo, fuera del Main Thread.
                            val catalog by container.catalog.collectAsStateWithLifecycle()
                            if (catalog != null) {
                                CompositionLocalProvider(
                                    LocalLineColorRegistry provides (container.lineColorRegistry ?: LocalLineColorRegistry.current),
                                ) { AppShell() }
                            }
                        } else {
                            // A08 solo en la primera apertura; después, directamente Inicio.
                            OnboardingScreen(onFinished = settings::setOnboardingDone)
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // App visible: arranque permitido. Retoma la vigilancia si hay avisos pendientes.
        (application as BusDonostiaApp).container.monitoring.onActivityStarted()
    }

    override fun onStop() {
        (application as BusDonostiaApp).container.monitoring.onActivityStopped()
        super.onStop()
    }
}
