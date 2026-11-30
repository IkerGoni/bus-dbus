package eus.busdonostia.app.engine

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MonitoringStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `un timeout sobrevive al proceso y solo el usuario puede reanudar`() = runBlocking {
        val timeout = MonitoringStatus.Interrupted(MonitoringStopReason.TIME_LIMIT)
        withStore("timeout") { store ->
            assertEquals(MonitoringStatus.Idle, store.status.value)
            assertTrue(store.beginStart(explicit = false))
            store.foregroundReady()
            assertEquals(MonitoringStatus.Watching, store.status.value)
            val saved = store.interrupted(timeout.reason)
            assertEquals(timeout, store.status.value)
            saved.await()
        }
        withStore("timeout") { restored ->
            assertEquals(timeout, restored.status.value)
            assertFalse(restored.beginStart(explicit = false))
            assertTrue(restored.beginStart(explicit = true))
            restored.startRejected()
            assertEquals(timeout, restored.status.value)
            assertTrue(restored.beginStart(explicit = true))
            restored.foregroundReady()
            assertEquals(MonitoringStatus.Watching, restored.status.value)
        }
    }

    @Test
    fun `un proceso perdido mientras vigilaba exige reanudar al abrir`() = runBlocking {
        withStore("process-loss") { store ->
            assertTrue(store.beginStart(explicit = false))
            store.foregroundReady()
        }
        withStore("process-loss") { restored ->
            assertEquals(
                MonitoringStatus.Interrupted(MonitoringStopReason.SERVICE_LOST),
                restored.status.value,
            )
            assertFalse(restored.beginStart(explicit = false))
            assertTrue(restored.beginStart(explicit = true))
        }
    }

    private suspend fun withStore(name: String, block: suspend (MonitoringStore) -> Unit) {
        val scope = CoroutineScope(SupervisorJob())
        try {
            val store = MonitoringStore({ context.getSharedPreferences(name, Context.MODE_PRIVATE) }, scope)
            withTimeout(5_000L) {
                store.status.first { it != MonitoringStatus.Loading }
                block(store)
            }
        } finally {
            scope.cancel()
        }
    }
}
