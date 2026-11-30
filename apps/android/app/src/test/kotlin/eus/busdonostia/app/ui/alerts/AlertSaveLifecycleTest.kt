package eus.busdonostia.app.ui.alerts

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.TestData
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AlertSaveLifecycleTest {
    @Test
    fun disparoAlPrimerCommitYaEncuentraLaMarcaInmediata() = withCommittedAlert { _, container, id ->
        assertFalse(container.settings.recordAlertFired(id, 40, 36, batteryUnrestricted = false))
    }

    @Test
    fun cancelarElEditorTrasElCommitNoDeshaceLaMarca() = withCommittedAlert { vm, container, id ->
        val jobs = checkNotNull(vm.viewModelScope.coroutineContext[Job]).children.toList()
        check(jobs.isNotEmpty())
        vm.viewModelScope.cancel()
        while (jobs.any { !it.isCompleted }) {
            shadowOf(Looper.getMainLooper()).idle()
            yield()
        }
        assertFalse(container.settings.recordAlertFired(id, 40, 36, batteryUnrestricted = false))
    }

    private fun withCommittedAlert(
        checkCommitted: suspend (AlertEditViewModel, AppContainer, String) -> Unit,
    ) = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(TestData.fixture("tiemposParada-1.json").toResponseBody())
                .build()
        }.build()
        val container = AppContainer(app, httpClient = http, nowMs = { 1_700_000_000_000L })
        try {
            withTimeout(10_000) {
                container.settings.ready.first { it }
                container.catalog.first { it != null }
                container.live.fetchStop("1")
                val vm = AlertEditViewModel(container, AlertEditorRequest.New("1", "28", "Ospitaleak"))
                try {
                    vm.setMinutes(40)
                    vm.save()
                    // Room publica el commit mientras la continuación del guardado sigue en Main.
                    val rule = container.database.alerts().observeAll().first { it.isNotEmpty() }.single()
                    checkCommitted(vm, container, rule.id)
                } finally {
                    vm.viewModelScope.cancel()
                    while (!vm.viewModelScope.coroutineContext.job.isCompleted) {
                        shadowOf(Looper.getMainLooper()).idle()
                        yield()
                    }
                }
            }
        } finally {
            container.appScope.coroutineContext.job.cancelAndJoin()
            container.database.close()
        }
    }
}
