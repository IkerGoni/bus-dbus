package eus.busdonostia.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import eus.busdonostia.app.AppContainer
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.GeoConfig
import eus.busdonostia.app.domain.destinationsMatch
import eus.busdonostia.app.domain.estimatedArrivalAtMs
import eus.busdonostia.app.domain.haversineMeters
import eus.busdonostia.app.domain.walkMinutesOrNull
import eus.busdonostia.app.ui.theme.ArrivalActionable
import eus.busdonostia.app.ui.theme.ArrivalClock
import eus.busdonostia.app.ui.theme.ArrivalImminent
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import eus.busdonostia.app.ui.theme.MonoClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Reglas de presentación de llegadas y distancias gobernadas por configuración operativa tipada. */
object ArrivalDisplayFormatter {
    private const val MINUTES_PER_HOUR = 60
    internal const val METERS_PER_KILOMETER = 1_000L

    enum class Horizon { ARRIVING, IMMINENT, ACTIONABLE, DISTANT, FROZEN }

    data class RelativeTime(val hours: Int, val minutes: Int)

    data class WalkingDistance(val meters: Long, val minutes: Int?)

    fun horizon(
        minutes: Int,
        frozen: Boolean = false,
        config: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    ): Horizon = when {
        frozen -> Horizon.FROZEN
        minutes <= config.arrivingMaxMin -> Horizon.ARRIVING
        minutes < config.actionableMin -> Horizon.IMMINENT
        minutes < MINUTES_PER_HOUR -> Horizon.ACTIONABLE
        else -> Horizon.DISTANT
    }

    fun relativeTime(minutes: Int) = RelativeTime(minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)

    fun walkingDistance(
        meters: Long,
        walkMinutes: Int?,
        geoConfig: GeoConfig = GeoConfig(),
    ): WalkingDistance? = when {
        meters > geoConfig.outOfNetworkMeters -> null
        meters > minOf(geoConfig.walkMinutesDisplayMaxMeters, geoConfig.maxWalkMeters) -> WalkingDistance(meters, null)
        else -> WalkingDistance(meters, walkMinutes?.takeIf { it <= geoConfig.maxWalkMinutes })
    }

    fun walkingMinutes(
        meters: Long,
        geoConfig: GeoConfig = GeoConfig(),
    ): Int? = walkMinutesOrNull(meters, geoConfig).takeIf { meters <= geoConfig.walkMinutesDisplayMaxMeters }

    fun alertTarget(
        first: ArrivalRow,
        next: ArrivalRow?,
        config: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    ): ArrivalRow? =
        if (first.minutes >= config.actionableMin) first else next?.takeIf {
            it.minutes >= config.actionableMin && sameDirection(first.arrival, it.arrival)
        }

    fun earliestArrivalAtMs(
        rows: List<ArrivalRow>,
        target: ArrivalRow,
        config: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    ): Long? {
        val targetAt = estimatedArrivalAtMs(target.arrival)
        val excludedAt = rows.asSequence()
            .filter { it.minutes < config.actionableMin && sameDirection(target.arrival, it.arrival) }
            .map { estimatedArrivalAtMs(it.arrival) }
            .filter { it < targetAt }
            .maxOrNull() ?: return null
        return excludedAt + (targetAt - excludedAt + 1) / 2
    }

    fun sameDirection(first: Arrival, other: Arrival): Boolean =
        first.lineId == other.lineId &&
            ((first.destination.isBlank() && other.destination.isBlank()) || destinationsMatch(first.destination, other.destination))

    fun initialAlertAdvance(
        minutes: Int,
        alertsConfig: AlertsConfig = AlertsConfig(),
    ): Int {
        val raw = if (minutes >= MINUTES_PER_HOUR) {
            alertsConfig.defaultDistantMinutesAhead
        } else {
            minOf(alertsConfig.defaultActionableMinutesAhead, minutes - alertsConfig.initialAdvanceMarginMinutes)
        }
        return raw.coerceIn(alertsConfig.minMinutesAhead..alertsConfig.maxMinutesAhead)
    }

    /**
     * Instante estimado de llegada anclado al reloj del móvil (`fetchedAtMs + minutesAtFetch`).
     * Nunca convierte el campo `hora` publicado por Dbus en base temporal para CTA ni motor (P2-1).
     */
    fun arrivalAtMs(arrival: Arrival): Long = estimatedArrivalAtMs(arrival)

    /**
     * Hora `HH:mm` para mostrar una llegada: reloj del móvil o `hora` de Dbus solo si cuadra dentro
     * de `freshnessConfig.clockDriftMaxMinutes`.
     */
    fun arrivalClockText(
        arrival: Arrival,
        freshnessConfig: FreshnessConfig = FreshnessConfig(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = displayArrivalClock(arrival, freshnessConfig, zone)
}

internal suspend fun AppContainer.recentWalkingMinutesTo(stopId: String): Int? = withContext(Dispatchers.IO) {
    val stop = catalogIndex?.stop(stopId) ?: return@withContext null
    val latitude = stop.lat ?: return@withContext null
    val longitude = stop.lon ?: return@withContext null
    val position = location.recent() ?: return@withContext null
    val meters = haversineMeters(position.latitude, position.longitude, latitude, longitude)
    ArrivalDisplayFormatter.walkingMinutes(meters, configRepository.config.value.geo)
}

@Composable
fun walkingDistanceText(
    meters: Long,
    walkMinutes: Int?,
    geoConfig: GeoConfig = GeoConfig(),
): String? {
    val distance = ArrivalDisplayFormatter.walkingDistance(meters, walkMinutes, geoConfig) ?: return null
    val metersPerKm = ArrivalDisplayFormatter.METERS_PER_KILOMETER
    val label = if (distance.meters < metersPerKm) {
        stringResource(R.string.distance_m, distance.meters)
    } else {
        stringResource(R.string.distance_km, distance.meters / metersPerKm.toDouble())
    }
    return distance.minutes?.let { stringResource(R.string.arrival_distance_walk, label, it) } ?: label
}

@Composable
fun ArrivalEtaCell(
    row: ArrivalRow,
    next: ArrivalRow?,
    modifier: Modifier = Modifier,
    frozenAtMs: Long? = null,
    walkMinutes: Int? = null,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    displayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
) {
    val arrival = row.arrival
    val horizon = ArrivalDisplayFormatter.horizon(row.minutes, frozenAtMs != null, displayConfig)
    val clock = remember(arrival, freshnessConfig) {
        ArrivalDisplayFormatter.arrivalClockText(arrival, freshnessConfig)
    }
    val missesBus = walkMinutes != null && walkMinutes > row.minutes
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val metricColor = if (missesBus) muted else MaterialTheme.colorScheme.onSurface
    val showNext = next != null &&
        (missesBus || horizon == ArrivalDisplayFormatter.Horizon.ARRIVING || horizon == ArrivalDisplayFormatter.Horizon.IMMINENT)
    Column(modifier, horizontalAlignment = Alignment.End) {
        when (horizon) {
            ArrivalDisplayFormatter.Horizon.ARRIVING -> Surface(
                shape = CircleShape,
                color = if (missesBus) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (missesBus) muted else MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    stringResource(R.string.arrival_arriving),
                    modifier = Modifier.padding(horizontal = DesignTokens.spacingSm, vertical = DesignTokens.spacingXs),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            ArrivalDisplayFormatter.Horizon.IMMINENT ->
                TabularEtaCounter(row.minutes, style = ArrivalImminent, color = metricColor)
            ArrivalDisplayFormatter.Horizon.ACTIONABLE ->
                TabularEtaCounter(row.minutes, style = ArrivalActionable, color = metricColor)
            ArrivalDisplayFormatter.Horizon.DISTANT ->
                Text(clock, style = ArrivalClock, color = muted)
            ArrivalDisplayFormatter.Horizon.FROZEN ->
                Text(stringResource(R.string.arrival_frozen_clock, clock), style = ArrivalClock, color = muted)
        }
        if (horizon != ArrivalDisplayFormatter.Horizon.FROZEN) {
            if (showNext) {
                val nextLabel = if (ArrivalDisplayFormatter.horizon(next.minutes, config = displayConfig) == ArrivalDisplayFormatter.Horizon.DISTANT) {
                    val nextClock = remember(next.arrival, freshnessConfig) {
                        ArrivalDisplayFormatter.arrivalClockText(next.arrival, freshnessConfig)
                    }
                    stringResource(R.string.arrival_next_clock, nextClock)
                } else {
                    stringResource(R.string.arrival_next_minutes, next.minutes)
                }
                Text(
                    nextLabel,
                    style = if (missesBus) MaterialTheme.typography.labelLarge else MonoClock,
                    color = if (missesBus) MaterialTheme.colorScheme.onSurface else muted,
                    textAlign = TextAlign.End,
                )
            }
            when (horizon) {
                ArrivalDisplayFormatter.Horizon.ARRIVING,
                ArrivalDisplayFormatter.Horizon.IMMINENT,
                ArrivalDisplayFormatter.Horizon.ACTIONABLE,
                -> ArrivalOrigin(
                    isLive = arrival.source == ArrivalSource.LIVE,
                    clock = clock.takeIf { horizon == ArrivalDisplayFormatter.Horizon.ACTIONABLE },
                )
                ArrivalDisplayFormatter.Horizon.DISTANT -> {
                    val duration = ArrivalDisplayFormatter.relativeTime(row.minutes)
                    Text(
                        stringResource(R.string.arrival_scheduled_relative, duration.hours, duration.minutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        textAlign = TextAlign.End,
                    )
                }
                ArrivalDisplayFormatter.Horizon.FROZEN -> Unit
            }
        }
    }
}

@Composable
private fun ArrivalOrigin(isLive: Boolean, clock: String?) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLive) {
            Box(Modifier.size(DesignTokens.Components.ARRIVAL_LIVE_DOT).background(LocalStatusColors.current.live, CircleShape))
        }
        if (clock != null) Text(clock, style = MonoClock, color = color)
        if (!isLive) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(DesignTokens.iconSmall), tint = color)
            Text(stringResource(R.string.source_scheduled), style = MaterialTheme.typography.bodySmall, color = color)
        }
    }
}
