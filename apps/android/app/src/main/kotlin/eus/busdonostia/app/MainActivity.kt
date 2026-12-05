package eus.busdonostia.app

import android.content.Intent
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.data.settings.ThemeMode
import eus.busdonostia.app.domain.inapp.EntrySource
import eus.busdonostia.app.engine.EXTRA_FROM_NOTIFICATION
import eus.busdonostia.app.ui.AppShell
import eus.busdonostia.app.ui.inapp.HostUiBlockerController
import eus.busdonostia.app.ui.inapp.LocalHostUiBlocker
import eus.busdonostia.app.ui.onboarding.OnboardingScreen
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.LocalLineColorRegistry
import eus.busdonostia.app.ui.theme.enableBusDonostiaEdgeToEdge

/** Clasifica el origen de entrada del Intent antes de componer la UI principal. */
internal fun resolveEntrySource(intent: Intent?): EntrySource {
    if (intent == null) return EntrySource.NORMAL
    if (intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)) return EntrySource.NOTIFICATION
    if (intent.action == Intent.ACTION_VIEW && intent.data != null) return EntrySource.DEEP_LINK
    return EntrySource.NORMAL
}

/** AppCompat: idioma por app (es/eu) y apariencia de A07 también en Android < 13. */
class MainActivity : AppCompatActivity() {
    private var externalEntrySource by mutableStateOf(EntrySource.NORMAL)
    private var externalIntentEvent by mutableStateOf<Pair<Long, Intent>?>(null)
    private var nextExternalIntentSeq = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableBusDonostiaEdgeToEdge()
        super.onCreate(savedInstanceState)
        externalEntrySource = savedInstanceState
            ?.getString(STATE_EXTERNAL_ENTRY_SOURCE)
            ?.let { savedName -> EntrySource.entries.firstOrNull { it.name == savedName } }
            ?: resolveEntrySource(intent)
        val container = (application as BusDonostiaApp).container
        if (externalEntrySource != EntrySource.NORMAL) {
            container.inAppCoordinator.dismissAutomaticIfExternalEntry()
        }
        val settings = container.settings
        setContent {
            val themeMode by settings.theme.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val hostUiBlocker = remember { HostUiBlockerController() }
            BusDonostiaTheme(darkTheme = darkTheme) {
                val colors = MaterialTheme.colorScheme
                SideEffect { window.decorView.setBackgroundColor(colors.background.toArgb()) }
                CompositionLocalProvider(LocalHostUiBlocker provides hostUiBlocker) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = colors.background,
                        contentColor = colors.onBackground,
                    ) {
                        // Los ajustes se leen de disco en IO (A5-13): hasta entonces, nada de decidir
                        // onboarding vs Inicio con un valor neutro (evita el flash de A08 en returning users).
                        val ready by settings.ready.collectAsStateWithLifecycle()
                        val onboardingDone by settings.onboardingDone.collectAsStateWithLifecycle()
                        val onboardingCompleted: Boolean? = if (ready) onboardingDone else null
                        if (ready) {
                            if (onboardingDone) {
                                // La paleta de líneas se prepara con el catálogo, fuera del Main Thread.
                                val catalog by container.catalog.collectAsStateWithLifecycle()
                                if (catalog != null) {
                                    CompositionLocalProvider(
                                        LocalLineColorRegistry provides (container.lineColorRegistry ?: LocalLineColorRegistry.current),
                                    ) {
                                        AppShell(
                                            entrySource = externalEntrySource,
                                            externalIntentEvent = externalIntentEvent,
                                            onboardingCompleted = onboardingCompleted,
                                        )
                                    }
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val source = resolveEntrySource(intent)
        externalEntrySource = source
        if (source != EntrySource.NORMAL) {
            (application as BusDonostiaApp).container.inAppCoordinator.dismissAutomaticIfExternalEntry()
            externalIntentEvent = (++nextExternalIntentSeq) to Intent(intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_EXTERNAL_ENTRY_SOURCE, externalEntrySource.name)
    }

    override fun onStart() {
        super.onStart()
        // App visible: arranque permitido. Retoma la vigilancia si hay avisos pendientes.
        (application as BusDonostiaApp).container.monitoring.onActivityStarted()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            externalEntrySource = EntrySource.NORMAL
        }
        (application as BusDonostiaApp).container.monitoring.onActivityStopped()
        super.onStop()
    }

    private companion object {
        const val STATE_EXTERNAL_ENTRY_SOURCE = "eus.busdonostia.app.state.EXTERNAL_ENTRY_SOURCE"
    }
}
