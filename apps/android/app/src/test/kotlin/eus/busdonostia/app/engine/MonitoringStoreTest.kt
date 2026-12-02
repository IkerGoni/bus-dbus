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
import java.util.concurrent.CountDownLatch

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

    /**
     * Carrera H0: `interrupted()` antes de que termine la lectura inicial de disco. La lectura no
     * puede pisar el estado en memoria (antes dejaba `Idle` con `TIME_LIMIT` en disco).
     */
    @Test
    fun `una interrupcion anterior a la carga inicial no la pisa lo leido de disco`() = runBlocking {
        val timeout = MonitoringStatus.Interrupted(MonitoringStopReason.TIME_LIMIT)

        // Disco vacío: la lectura daría Idle.
        interruptBeforeInitialLoad("early-empty", timeout.reason)
        withStore("early-empty") { assertEquals("Memoria y disco deben coincidir", timeout, it.status.value) }

        // Disco con vigilancia en curso: la lectura daría SERVICE_LOST.
        withStore("early-running") { store ->
            assertTrue(store.beginStart(explicit = false))
            store.foregroundReady()
        }
        interruptBeforeInitialLoad("early-running", timeout.reason)
        withStore("early-running") { assertEquals("Memoria y disco deben coincidir", timeout, it.status.value) }
    }

    /** Retiene la lectura inicial con un latch, interrumpe, la suelta y espera a que la escritura llegue a disco. */
    private suspend fun interruptBeforeInitialLoad(name: String, reason: MonitoringStopReason) {
        val loadGate = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob())
        try {
            val store = MonitoringStore(
                preferences = {
                    loadGate.await()
                    context.getSharedPreferences(name, Context.MODE_PRIVATE)
                },
                scope = scope,
            )
            assertEquals(MonitoringStatus.Loading, store.status.value)
            val saved = store.interrupted(reason)
            assertEquals(MonitoringStatus.Interrupted(reason), store.status.value)
            loadGate.countDown()
            withTimeout(5_000L) { saved.await() }
            assertEquals(MonitoringStatus.Interrupted(reason), store.status.value)
        } finally {
            loadGate.countDown()
            scope.cancel()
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
