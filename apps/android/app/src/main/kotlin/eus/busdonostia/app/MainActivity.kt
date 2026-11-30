package eus.busdonostia.app

import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.ui.AppShell
import eus.busdonostia.app.ui.onboarding.OnboardingScreen
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.LocalLineColorRegistry

/** AppCompat: idioma por app (es/eu) y apariencia de A07 también en Android < 13. */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)
        val container = (application as BusDonostiaApp).container
        val settings = container.settings
        setContent {
            BusDonostiaTheme {
                val colors = MaterialTheme.colorScheme
                SideEffect { window.decorView.setBackgroundColor(colors.background.toArgb()) }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background,
                    contentColor = colors.onBackground,
                ) {
                    val ready by settings.ready.collectAsStateWithLifecycle()
                    if (ready) {
                        val onboardingDone by settings.onboardingDone.collectAsStateWithLifecycle()
                        if (onboardingDone) {
                            val catalog by container.catalog.collectAsStateWithLifecycle()
                            if (catalog != null) {
                                CompositionLocalProvider(
                                    LocalLineColorRegistry provides (container.lineColorRegistry ?: LocalLineColorRegistry.current),
                                ) { AppShell() }
                            }
                        } else {
                            OnboardingScreen(onFinished = settings::setOnboardingDone)
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as BusDonostiaApp).container.monitoring.onActivityStarted()
    }

    override fun onStop() {
        (application as BusDonostiaApp).container.monitoring.onActivityStopped()
        super.onStop()
    }
}
