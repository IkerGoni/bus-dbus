package eus.busdonostia.app.ui.alerts

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.TestData
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.UNKNOWN_DESTINATION
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun crearOtroDestinoEnMismaParadaYLineaNoSobrescribeHastaConfirmar() = runBlocking {
        val now = 1_700_000_000_000L
        val app = ApplicationProvider.getApplicationContext<Application>()
        val http = staticHttp(TestData.fixture("tiemposParada-1.json"))
        val container = AppContainer(app, httpClient = http, nowMs = { now })
        try {
            withTimeout(10_000) {
                container.settings.ready.first { it }
                container.catalog.first { it != null }
                val existing = AlertRule(
                    id = "existing-28",
                    stopId = "1",
                    stopName = "Boulevard 9",
                    lineId = "28",
                    destination = "Boulevard",
                    minutesAhead = 5,
                    active = true,
                    createdAtMs = now - 60_000L,
                )
                container.database.alerts().insert(existing.toEntity())
                container.live.fetchStop("1")

                val targetArrival = Arrival("28", "32", "Ospitaleak", 36, "07:30", ArrivalSource.SCHEDULED, now, null)
                val vm = AlertEditViewModel(
                    container,
                    AlertEditorRequest.New("1", "28", "Ospitaleak", AlertArrivalTarget(targetArrival, 36)),
                )
                try {
                    val ready = awaitState(vm) { !it.loading }
                    assertEquals("Ospitaleak", ready.draft.destination)
                    vm.setMinutes(10)
                    vm.save(confirmed = false)
                    val conflictState = awaitState(vm) { it.conflict != null }
                    assertNotNull(conflictState.conflict)
                    assertFalse(conflictState.saved)
                    // La regla previa en Room sigue intacta hasta confirmación explícita.
                    val storedBefore = container.database.alerts().findById("existing-28")!!
                    assertEquals("Boulevard", storedBefore.destination)
                    assertEquals(5, storedBefore.minutesAhead)

                    // Confirmar reemplazo actualiza conservando unicidad `(stopId, lineId)`.
                    vm.save(confirmed = true)
                    assertTrue(awaitState(vm) { it.saved }.saved)
                    val all = container.database.alerts().observeAll().first { it.any { r -> r.destination == "Ospitaleak" } }
                    assertEquals(1, all.size)
                    assertEquals("existing-28", all.single().id)
                    assertEquals("Ospitaleak", all.single().destination)
                    assertEquals(10, all.single().minutesAhead)
                } finally {
                    cancelVm(vm)
                }
            }
        } finally {
            container.appScope.coroutineContext.job.cancelAndJoin()
            container.database.close()
        }
    }

    @Test
    fun edicionOfflineConservaDestinoGuardadoYLegadoSinReescribirNiAmpliar() = runBlocking {
        val now = 1_700_000_000_000L
        val app = ApplicationProvider.getApplicationContext<Application>()
        val http = staticHttp("""{"estado":"NO DESC","avisos":null,"parada":null,"tiempos":[]}""")
        val container = AppContainer(app, httpClient = http, nowMs = { now })
        try {
            withTimeout(10_000) {
                container.settings.ready.first { it }
                container.catalog.first { it != null }
                val named = AlertRule("r-named", "445", "Ubarburu 54", "26", "Martutene", 5, true, now - 60_000L)
                val legacy = AlertRule("r-legacy", "516", "Rodil 91", "37", UNKNOWN_DESTINATION, 5, true, now - 60_000L)
                container.database.alerts().insert(named.toEntity())
                container.database.alerts().insert(legacy.toEntity())
                container.alerts.first { it != null && it.size == 2 }

                // 1. Edición offline de regla nominal: no ofrece cadenas de catálogo, conserva «Martutene».
                val vmNamed = AlertEditViewModel(container, AlertEditorRequest.Edit("r-named"))
                try {
                    val st = awaitState(vmNamed) { !it.loading }
                    assertEquals("Martutene", st.draft.destination)
                    assertEquals(listOf("Martutene"), st.destinations)
                    // Rechaza intentar seleccionar una cadena del catálogo offline.
                    vmNamed.selectDestination("Amara - Riberas - Poligono 27")
                    vmNamed.setMinutes(8)
                    vmNamed.save()
                    assertTrue(awaitState(vmNamed) { it.saved }.saved)
                    val stored = container.database.alerts().findById("r-named")!!
                    assertEquals("Martutene", stored.destination)
                    assertEquals(8, stored.minutesAhead)
                } finally {
                    cancelVm(vmNamed)
                }

                // 2. Edición offline de regla con marcador heredado: no ofrece chip heredado y no reescribe destino al guardar.
                val vmLegacy = AlertEditViewModel(container, AlertEditorRequest.Edit("r-legacy"))
                try {
                    val st = awaitState(vmLegacy) { !it.loading }
                    assertEquals(UNKNOWN_DESTINATION, st.draft.destination)
                    assertEquals(emptyList<String>(), st.destinations)
                    vmLegacy.selectDestination(null)
                    vmLegacy.setMinutes(9)
                    vmLegacy.save()
                    assertTrue(awaitState(vmLegacy) { it.saved }.saved)
                    val stored = container.database.alerts().findById("r-legacy")!!
                    assertEquals(UNKNOWN_DESTINATION, stored.destination)
                    assertEquals(9, stored.minutesAhead)
                } finally {
                    cancelVm(vmLegacy)
                }
            }
        } finally {
            container.appScope.coroutineContext.job.cancelAndJoin()
            container.database.close()
        }
    }

    @Test
    fun carreraDeSondeoYCambioDeLineaProtegenDestinoVerificadoYRechazanNoVerificados() = runBlocking {
        var now = 1_700_000_000_000L
        var body = TestData.fixture("tiemposParada-1.json")
        val app = ApplicationProvider.getApplicationContext<Application>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody())
                .build()
        }.build()
        val container = AppContainer(app, httpClient = http, nowMs = { now })
        try {
            withTimeout(10_000) {
                container.settings.ready.first { it }
                container.catalog.first { it != null }
                container.live.fetchStop("1")

                val vm = AlertEditViewModel(container, AlertEditorRequest.New("1", "28"))
                try {
                    val initial = awaitState(vm) { !it.loading }
                    assertNull(initial.draft.destination)
                    assertEquals(listOf("Ospitaleak"), initial.destinations)

                    // Selecciona cabecera viva verificada.
                    vm.selectDestination("Ospitaleak")
                    assertEquals("Ospitaleak", awaitState(vm) { it.draft.destination == "Ospitaleak" }.draft.destination)

                    // El sondeo posterior cambia el feed (la cabecera ya no aparece): no se amplía silenciosamente a Any.
                    body = """{"estado":"DATOS","avisos":null,"parada":{"id":"64","cod":"1","desc":"Boulevard 9","ordenParada":0,"habitual":null},"tiempos":[]}"""
                    now += 10_000L
                    container.live.fetchStop("1")
                    val afterPoll = awaitState(vm) { it.destinations.isEmpty() }
                    assertEquals("Ospitaleak", afterPoll.draft.destination)

                    // Cambiar de línea limpia el destino y rechaza el destino de la línea anterior.
                    vm.selectLine("21")
                    val afterLine = awaitState(vm) { it.draft.lineId == "21" }
                    assertNull(afterLine.draft.destination)
                    vm.selectDestination("Ospitaleak")
                    shadowOf(Looper.getMainLooper()).idle()
                    assertNull(awaitState(vm) { it.draft.lineId == "21" }.draft.destination)

                    // Guardar en línea 21 sin vivo guarda Any explícito (`null`).
                    vm.save()
                    assertTrue(awaitState(vm) { it.saved }.saved)
                    val stored = container.database.alerts().observeAll().first { it.isNotEmpty() }.single()
                    assertEquals("21", stored.lineId)
                    assertNull(stored.destination)
                } finally {
                    cancelVm(vm)
                }
            }
        } finally {
            container.appScope.coroutineContext.job.cancelAndJoin()
            container.database.close()
        }
    }

    @Test
    fun edicionEligeNuevoDestinoVivoYSondeoLoRetiraAntesDeGuardarGuardaElValorExacto() = runBlocking {
        var now = 1_700_000_000_000L
        var body = TestData.fixture("tiemposParada-1.json")
        val app = ApplicationProvider.getApplicationContext<Application>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody())
                .build()
        }.build()
        val container = AppContainer(app, httpClient = http, nowMs = { now })
        try {
            withTimeout(10_000) {
                container.settings.ready.first { it }
                container.catalog.first { it != null }
                val existing = AlertRule(
                    id = "edit-race-28",
                    stopId = "1",
                    stopName = "Boulevard 9",
                    lineId = "28",
                    destination = "Boulevard",
                    minutesAhead = 5,
                    active = false, // También cubre Reanudar/Editar sobre aviso pausado
                    createdAtMs = now - 60_000L,
                )
                container.database.alerts().insert(existing.toEntity())
                container.alerts.first { it != null && it.any { r -> r.id == existing.id } }
                container.live.fetchStop("1")

                val vm = AlertEditViewModel(container, AlertEditorRequest.Edit(existing.id))
                try {
                    val ready = awaitState(vm) { !it.loading && "Ospitaleak" in it.destinations }
                    assertEquals("Boulevard", ready.draft.destination)
                    assertTrue(ready.canSave)

                    // El usuario elige el nuevo destino observado en vivo («Ospitaleak»).
                    vm.selectDestination("Ospitaleak")
                    val selected = awaitState(vm) { it.draft.destination == "Ospitaleak" }
                    assertTrue(selected.canSave)

                    // Un sondeo retira «Ospitaleak» del feed antes de pulsar Guardar / volver de permisos.
                    body = """{"estado":"DATOS","avisos":null,"parada":{"id":"64","cod":"1","desc":"Boulevard 9","ordenParada":0,"habitual":null},"tiempos":[]}"""
                    now += 10_000L
                    container.live.fetchStop("1")
                    val afterPoll = awaitState(vm) { "Ospitaleak" !in it.destinations }
                    assertEquals("Ospitaleak", afterPoll.draft.destination)
                    assertTrue("canSave debe seguir coherente con el destino verificado", afterPoll.canSave)
                    assertTrue(vm.validateForSave())

                    // Guardar persiste exactamente el nuevo destino elegido (sin no-op ni vuelta silenciosa).
                    vm.save()
                    assertTrue(awaitState(vm) { it.saved }.saved)
                    val stored = container.database.alerts().findById(existing.id)!!
                    assertEquals("Ospitaleak", stored.destination)
                    assertTrue(stored.active)
                } finally {
                    cancelVm(vm)
                }
            }
        } finally {
            container.appScope.coroutineContext.job.cancelAndJoin()
            container.database.close()
        }
    }

    private suspend fun awaitState(
        vm: AlertEditViewModel,
        predicate: (AlertEditUiState) -> Boolean,
    ): AlertEditUiState {
        var latest = vm.state.value
        val collector = vm.viewModelScope.launch {
            vm.state.collect { latest = it }
        }
        try {
            while (!predicate(latest)) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
            return latest
        } finally {
            collector.cancel()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun staticHttp(json: String): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(json.toResponseBody())
            .build()
    }.build()

    private suspend fun cancelVm(vm: AlertEditViewModel) {
        vm.viewModelScope.cancel()
        while (!vm.viewModelScope.coroutineContext.job.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            yield()
        }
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
