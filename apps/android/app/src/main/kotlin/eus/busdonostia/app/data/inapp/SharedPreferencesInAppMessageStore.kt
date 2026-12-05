package eus.busdonostia.app.data.inapp

import android.content.SharedPreferences
import eus.busdonostia.app.domain.inapp.ConsumedAnnouncementMarker
import eus.busdonostia.app.domain.inapp.InAppMessageStore
import eus.busdonostia.app.domain.inapp.InAppPersistedState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Almacén durable respaldado por `SharedPreferences` privadas con acceso estricto en [ioDispatcher].
 * Usa `commit()` síncrono dentro de `Dispatchers.IO` para garantizar persistencia antes de mostrar UI.
 */
class SharedPreferencesInAppMessageStore(
    prefsProvider: () -> SharedPreferences,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : InAppMessageStore {
    private val prefs: SharedPreferences by lazy(prefsProvider)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun read(): InAppPersistedState? = withContext(ioDispatcher) {
        readCurrentState()
    }

    override suspend fun recordInstallMetadata(
        lastSeenVersionCode: Int,
        lastWhatsNewVersionCode: Int?,
        pendingWhatsNewVersionCode: Int?,
    ): Boolean = updateState { current ->
        current.copy(
            lastSeenVersionCode = lastSeenVersionCode,
            lastWhatsNewVersionCode = lastWhatsNewVersionCode,
            pendingWhatsNewVersionCode = pendingWhatsNewVersionCode,
        )
    }

    override suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker): Boolean =
        updateState { current ->
            val existing = current.consumedAnnouncements
            val updated = if (existing.any { it.id == marker.id && it.revision == marker.revision }) {
                existing
            } else {
                existing + marker
            }
            current.copy(consumedAnnouncements = updated)
        }

    override suspend fun reserveWhatsNew(versionCode: Int): Boolean = updateState { current ->
        current.copy(
            lastSeenVersionCode = current.lastSeenVersionCode ?: versionCode,
            lastWhatsNewVersionCode = versionCode,
            pendingWhatsNewVersionCode = null,
        )
    }

    override suspend fun recordArrivalDay(localDateKey: String): Boolean = withContext(ioDispatcher) {
        val current = readCurrentState() ?: return@withContext false
        if (localDateKey in current.activeArrivalDayKeys) return@withContext true
        writeState(current.copy(activeArrivalDayKeys = current.activeArrivalDayKeys + localDateKey))
    }

    override suspend fun reserveReviewAttempt(attemptEpochMs: Long): Boolean = updateState { current ->
        current.copy(pendingReviewAttemptMs = attemptEpochMs)
    }

    override suspend fun commitReviewAttempt(attemptEpochMs: Long): Boolean = updateState { current ->
        current.copy(
            lastReviewAttemptMs = attemptEpochMs,
            pendingReviewAttemptMs = null,
        )
    }

    override suspend fun clearPendingReviewAttempt(): Boolean = withContext(ioDispatcher) {
        val current = readCurrentState() ?: return@withContext false
        if (current.pendingReviewAttemptMs == null) return@withContext true
        writeState(current.copy(pendingReviewAttemptMs = null))
    }

    private suspend fun updateState(transform: (InAppPersistedState) -> InAppPersistedState): Boolean =
        withContext(ioDispatcher) {
            val current = readCurrentState() ?: return@withContext false
            writeState(transform(current))
        }

    private fun readCurrentState(): InAppPersistedState? = try {
        val raw = prefs.getString(KEY_STATE_JSON, null) ?: return InAppPersistedState()
        json.decodeFromString(InAppPersistedState.serializer(), raw)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun writeState(next: InAppPersistedState): Boolean = try {
        val encoded = json.encodeToString(InAppPersistedState.serializer(), next)
        prefs.edit().putString(KEY_STATE_JSON, encoded).commit()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private companion object {
        const val KEY_STATE_JSON = "in_app_state_json"
    }
}
