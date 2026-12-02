package eus.busdonostia.app.ui.alerts

import androidx.room.withTransaction
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.data.db.AppDatabase
import eus.busdonostia.app.data.db.toEntity
import eus.busdonostia.app.data.live.feedView
import eus.busdonostia.app.data.live.StopFeeds
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.alertItem
import eus.busdonostia.app.domain.usableArrivals
import eus.busdonostia.app.domain.withActive
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.UUID

/** Estado calculado de cada aviso con las llegadas que haya de su parada (A01, A04 y badge). */
fun alertItems(
    rules: List<AlertRule>,
    feeds: Map<String, StopFeeds>,
    nowMs: Long,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    alertsConfig: AlertsConfig = AlertsConfig(),
): List<AlertItem> =
    rules.map { rule ->
        alertItem(
            rule = rule,
            arrivals = usableArrivals(feedView(feeds, rule.stopId, nowMs, freshnessConfig)),
            nowMs = nowMs,
            config = alertsConfig,
        )
    }

/** Paradas que hay que sondear: las de avisos activos (los pausados no necesitan llegadas). */
fun stopsToWatch(rules: List<AlertRule>): Set<String> = rules.filter { it.active }.mapTo(sortedSetOf()) { it.stopId }

/**
 * Sondea las paradas de [stops] cada `foregroundVisibleSec` mientras se colecta (la UI lo
 * lanza con `repeatOnLifecycle(STARTED)`). Si cambia el conjunto, consulta ya el nuevo.
 * Lo que el motor acaba de consultar no se vuelve a pedir (`LiveRepository.pollStop`).
 */
suspend fun AppContainer.pollStops(stops: Flow<Set<String>>) {
    stops.distinctUntilChanged().collectLatest { set ->
        if (set.isEmpty()) return@collectLatest
        while (true) {
            coroutineScope { set.map { async { live.pollStop(it) } }.awaitAll() }
            delay(configRepository.pollingConfig.value.foregroundVisibleSec * 1_000L)
        }
    }
}

/*
 * Mutaciones reales de avisos (guardrails §3). Van en `appScope` para que no se
 * cancelen al salir de la pantalla. Las que admiten «Deshacer» restauran la regla anterior.
 */

fun AppContainer.updateAlert(rule: AlertRule) {
    appScope.launch { database.alerts().update(rule.toEntity()) }
}

fun AppContainer.setAlertActive(rule: AlertRule, active: Boolean) =
    updateAlert(rule.withActive(active, System.currentTimeMillis()))

fun AppContainer.deleteAlert(rule: AlertRule) {
    appScope.launch { database.alerts().delete(rule.id) }
}

/**
 * Deshacer un borrado: vuelve a insertar la regla con un `id` nuevo distinto de `rule.id`
 * (identidad de instancia determinista frente al motor en vuelo), preservando `createdAtMs` y el
 * resto de campos, salvo que ya exista otra para `(parada, línea)`.
 */
internal suspend fun AppDatabase.restoreDeletedAlert(
    rule: AlertRule,
    newId: () -> String = { UUID.randomUUID().toString() },
): AlertRule? = withTransaction {
    val dao = alerts()
    if (dao.findById(rule.id) != null || dao.findByStopAndLine(rule.stopId, rule.lineId) != null) {
        return@withTransaction null
    }
    var resolvedId = newId()
    while (resolvedId == rule.id || dao.findById(resolvedId) != null) {
        resolvedId = UUID.randomUUID().toString()
    }
    val restored = rule.copy(id = resolvedId)
    dao.insert(restored.toEntity())
    restored
}

/** Deshacer un borrado: vuelve a insertar la misma regla con nuevo `id`, salvo que ya exista otra para (parada, línea). */
fun AppContainer.restoreAlert(rule: AlertRule) {
    appScope.launch { database.restoreDeletedAlert(rule) }
}
