package eus.busdonostia.app.data.inapp

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Rastreador ligero de sesiones reales de primer plano sin `lifecycle-process`.
 * Rotación, cambio de tema o cambio de idioma (`isChangingConfigurations == true`) mantienen la sesión;
 * volver desde segundo plano real incrementa [sessionId] y notifica [onNewSession].
 */
class ForegroundSessionTracker(
    private val onNewSession: () -> Unit = {},
) : Application.ActivityLifecycleCallbacks {
    private var startedActivities = 0
    private var hadRealBackground = false

    private val _sessionId = MutableStateFlow(1L)
    val sessionId: StateFlow<Long> = _sessionId.asStateFlow()

    override fun onActivityStarted(activity: Activity) {
        if (startedActivities == 0 && hadRealBackground) {
            hadRealBackground = false
            _sessionId.update { it + 1L }
            onNewSession()
        }
        startedActivities++
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && !activity.isChangingConfigurations) {
            hadRealBackground = true
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
