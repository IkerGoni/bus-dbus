package eus.busdonostia.app.data.settings

import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.isLateBatteryTrigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Apariencia elegida en A07. */
enum class ThemeMode(val nightMode: Int) {
    SYSTEM(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    LIGHT(AppCompatDelegate.MODE_NIGHT_NO),
    DARK(AppCompatDelegate.MODE_NIGHT_YES),
}

/**
 * Preferencias locales (A07, A08). Nada de ubicación ni datos personales.
 * El idioma no se guarda aquí: lo guarda AppCompat (`autoStoreLocales`).
 *
 * Cero I/O en Main Thread (A5-13): [prefsProvider] solo se evalúa en
 * [Dispatchers.IO] dentro de [init]; hasta entonces los valores son los neutros
 * y [ready] es false. La UI espera a [ready] antes de decidir qué pintar.
 */
class SettingsStore(
    prefsProvider: () -> SharedPreferences,
    private val scope: CoroutineScope,
) {
    private val prefs: SharedPreferences by lazy(prefsProvider)
    private val immediateLock = Any()
    private var expectedImmediateAlertIds: MutableSet<String> = mutableSetOf()

    private val _theme = MutableStateFlow(ThemeMode.SYSTEM)
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _onboardingDone = MutableStateFlow(false)
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    private val _lastLiveFetchMs = MutableStateFlow<Long?>(null)

    /** Hora de la última respuesta real de Dbus (no `API_ERROR`); null si nunca hubo. */
    val lastLiveFetchMs: StateFlow<Long?> = _lastLiveFetchMs.asStateFlow()

    private val _batteryBannerDismissed = MutableStateFlow(false)

    /** true si el usuario descartó el banner de batería; se reactiva tras un disparo real tardío. */
    val batteryBannerDismissed: StateFlow<Boolean> = _batteryBannerDismissed.asStateFlow()

    private val _batteryLateTriggerDetected = MutableStateFlow(false)

    /** true si un aviso no inmediato disparó con retraso >= umbral configurado con batería restringida. */
    val batteryLateTriggerDetected: StateFlow<Boolean> = _batteryLateTriggerDetected.asStateFlow()

    private val _ready = MutableStateFlow(false)

    /** true cuando las preferencias ya se leyeron de disco (en IO). */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val p = prefs
            _theme.value = readTheme(p)
            _onboardingDone.value = p.getBoolean(KEY_ONBOARDING, false)
            _lastLiveFetchMs.value = p.getLong(KEY_LAST_FETCH, 0L).takeIf { it > 0 }
            _batteryBannerDismissed.value = p.getBoolean(KEY_BATTERY_BANNER_DISMISSED, false)
            _batteryLateTriggerDetected.value = p.getBoolean(KEY_BATTERY_LATE_TRIGGER, false)
            val savedImmediate = p.getStringSet(KEY_EXPECTED_IMMEDIATE_ALERTS, null).orEmpty()
            synchronized(immediateLock) {
                expectedImmediateAlertIds.addAll(savedImmediate)
            }
            _ready.value = true
        }
    }

    private fun readTheme(p: SharedPreferences): ThemeMode =
        p.getString(KEY_THEME, null)?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM

    /** Persiste y aplica la apariencia (AppCompat recrea la actividad). */
    fun setTheme(mode: ThemeMode) {
        _theme.value = mode
        scope.launch(Dispatchers.IO) { prefs.edit { putString(KEY_THEME, mode.name) } }
        AppCompatDelegate.setDefaultNightMode(mode.nightMode)
    }

    fun setOnboardingDone() {
        _onboardingDone.value = true
        scope.launch(Dispatchers.IO) { prefs.edit { putBoolean(KEY_ONBOARDING, true) } }
    }

    fun recordLiveFetch(atMs: Long) {
        if (atMs <= (_lastLiveFetchMs.value ?: 0L)) return
        _lastLiveFetchMs.value = atMs
        scope.launch(Dispatchers.IO) { prefs.edit { putLong(KEY_LAST_FETCH, atMs) } }
    }

    /** Descarta el banner compacto de batería en Mis avisos hasta que un disparo real llegue tarde. */
    fun dismissBatteryBanner() {
        _batteryBannerDismissed.value = true
        _batteryLateTriggerDetected.value = false
        scope.launch(Dispatchers.IO) {
            prefs.edit {
                putBoolean(KEY_BATTERY_BANNER_DISMISSED, true)
                putBoolean(KEY_BATTERY_LATE_TRIGGER, false)
            }
        }
    }

    /** Marca un aviso guardado como disparo inmediato previsto («Sonará al guardar»). */
    fun setExpectedImmediateAlert(alertId: String, expectedImmediate: Boolean): Boolean {
        val previous = synchronized(immediateLock) {
            val wasMarked = alertId in expectedImmediateAlertIds
            if (expectedImmediate) expectedImmediateAlertIds.add(alertId)
            else expectedImmediateAlertIds.remove(alertId)
            wasMarked
        }
        scope.launch(Dispatchers.IO) {
            ready.first { it }
            synchronized(immediateLock) {
                prefs.edit { putStringSet(KEY_EXPECTED_IMMEDIATE_ALERTS, expectedImmediateAlertIds.toSet()) }
            }
        }
        return previous
    }

    /** Elimina la marca de disparo inmediato cuando un aviso se borra o se sustituye. */
    fun clearExpectedImmediateAlert(alertId: String) = setExpectedImmediateAlert(alertId, expectedImmediate = false)

    /**
     * Observa un disparo real consumido por el motor. Si la batería está restringida y el disparo
     * llegó tarde (>= `alertsConfig.batteryLateTriggerMinMinutes` por debajo de `minutesAhead`,
     * excluyendo disparos inmediatos previstos al guardar), reactiva el banner de batería.
     *
     * @return true si el disparo reactivó el banner/señal de batería.
     */
    suspend fun recordAlertFired(
        alertId: String,
        minutesAhead: Int,
        remainingAtTriggerMinutes: Int,
        alertsConfig: AlertsConfig = AlertsConfig(),
        batteryUnrestricted: Boolean,
    ): Boolean {
        ready.first { it }
        val wasExpectedImmediate = synchronized(immediateLock) {
            expectedImmediateAlertIds.remove(alertId)
        }
        val late = !batteryUnrestricted && isLateBatteryTrigger(
            minutesAhead = minutesAhead,
            remainingAtTriggerMinutes = remainingAtTriggerMinutes,
            expectedImmediateOnSave = wasExpectedImmediate,
            config = alertsConfig,
        )
        if (late) {
            _batteryBannerDismissed.value = false
            _batteryLateTriggerDetected.value = true
        }
        scope.launch(Dispatchers.IO) {
            synchronized(immediateLock) {
                prefs.edit {
                    putStringSet(KEY_EXPECTED_IMMEDIATE_ALERTS, expectedImmediateAlertIds.toSet())
                    if (late) {
                        putBoolean(KEY_BATTERY_BANNER_DISMISSED, _batteryBannerDismissed.value)
                        putBoolean(KEY_BATTERY_LATE_TRIGGER, _batteryLateTriggerDetected.value)
                    }
                }
            }
        }
        return late
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_ONBOARDING = "onboarding_done"
        const val KEY_LAST_FETCH = "last_live_fetch_ms"
        const val KEY_BATTERY_BANNER_DISMISSED = "battery_banner_dismissed"
        const val KEY_BATTERY_LATE_TRIGGER = "battery_late_trigger_detected"
        const val KEY_EXPECTED_IMMEDIATE_ALERTS = "expected_immediate_alerts"
    }
}

/** Idiomas de la app (ADR 009): es por defecto, eu, en. */
enum class AppLanguage(val tag: String) { ES("es"), EU("eu"), EN("en") }

/** Idioma efectivo: el elegido en A07 o, si no hay, el que resolvió el sistema (es si no es eu ni en). */
fun currentAppLanguage(resolvedLanguage: String): AppLanguage {
    val chosen = AppCompatDelegate.getApplicationLocales().get(0)?.language ?: resolvedLanguage
    return when (chosen) {
        AppLanguage.EU.tag -> AppLanguage.EU
        AppLanguage.EN.tag -> AppLanguage.EN
        else -> AppLanguage.ES
    }
}

/** Cambia el idioma de la app: `LocaleManager` en Android 13+, AppCompat lo guarda y aplica antes. */
fun setAppLanguage(language: AppLanguage) {
    AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(language.tag))
}
