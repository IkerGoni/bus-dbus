package eus.busdonostia.app.engine

import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MonitoringStopReason { TIME_LIMIT, SERVICE_LOST, NO_SERVICE }

sealed interface MonitoringStatus {
    data object Loading : MonitoringStatus
    data object Idle : MonitoringStatus
    data class Starting(val previousStop: MonitoringStopReason?) : MonitoringStatus
    data object Watching : MonitoringStatus
    data class Interrupted(val reason: MonitoringStopReason) : MonitoringStatus
}

/** Conserva en disco si el proceso murió con un servicio que debía estar vigilando. */
class MonitoringStore(
    preferences: () -> SharedPreferences,
    scope: CoroutineScope,
) {
    private data class Write(val value: String?, val done: CompletableDeferred<Unit> = CompletableDeferred())

    private val writes = Channel<Write>(Channel.UNLIMITED)
    private val current = MutableStateFlow<MonitoringStatus>(MonitoringStatus.Loading)
    val status = current.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val prefs = preferences()
            val saved = prefs.getString(KEY, null)
            val restored = when (saved) {
                RUNNING -> MonitoringStatus.Interrupted(MonitoringStopReason.SERVICE_LOST)
                else -> MonitoringStopReason.entries.firstOrNull { it.name == saved }
                    ?.let(MonitoringStatus::Interrupted) ?: MonitoringStatus.Idle
            }
            synchronized(this@MonitoringStore) {
                if (current.value == MonitoringStatus.Loading) current.value = restored
            }
            for (write in writes) {
                val editor = prefs.edit()
                if (write.value == null) editor.remove(KEY) else editor.putString(KEY, write.value)
                if (!editor.commit()) Log.w(TAG, "No se pudo persistir el estado de vigilancia")
                write.done.complete(Unit)
            }
        }
    }

    /** El arranque normal no borra una interrupción. Solo lo permite la acción explícita. */
    @Synchronized
    fun beginStart(explicit: Boolean): Boolean {
        val previousStop = when (val state = current.value) {
            MonitoringStatus.Idle -> if (explicit) return false else null
            is MonitoringStatus.Interrupted -> if (explicit) state.reason else return false
            else -> return false
        }
        current.value = MonitoringStatus.Starting(previousStop)
        return true
    }

    @Synchronized
    fun startRejected() {
        val starting = current.value as? MonitoringStatus.Starting ?: return
        interrupted(starting.previousStop ?: MonitoringStopReason.SERVICE_LOST)
    }

    /** El marcador queda en disco antes de que se empiece el sondeo en segundo plano. */
    suspend fun foregroundReady() {
        val (starting, write) = synchronized(this) {
            val state = current.value as? MonitoringStatus.Starting ?: return
            state to persist(RUNNING)
        }
        write.await()
        synchronized(this) {
            if (current.value === starting) current.value = MonitoringStatus.Watching
        }
    }

    /** Permite que un alta concurrente lance otro startId durante la última lectura de Room. */
    @Synchronized
    fun checkingForNewRules() {
        if (current.value == MonitoringStatus.Watching) current.value = MonitoringStatus.Idle
    }

    @Synchronized
    fun continueWatching() {
        if (current.value == MonitoringStatus.Idle) current.value = MonitoringStatus.Watching
    }

    /** Un startId adicional se entregó cuando el sondeo anterior seguía vivo. */
    @Synchronized
    fun foregroundAlreadyWatching() {
        val state = current.value
        if (state is MonitoringStatus.Starting && state.previousStop == null) {
            current.value = MonitoringStatus.Watching
        }
    }

    @Synchronized
    fun idle() {
        if (current.value == MonitoringStatus.Idle) persist(null)
    }

    @Synchronized
    fun interrupted(reason: MonitoringStopReason): Deferred<Unit> {
        current.value = MonitoringStatus.Interrupted(reason)
        return persist(reason.name)
    }

    private fun persist(value: String?) = Write(value).also { writes.trySend(it) }.done

    private companion object {
        const val TAG = "MonitoringStore"
        const val KEY = "monitoring_status"
        const val RUNNING = "running"
    }
}
