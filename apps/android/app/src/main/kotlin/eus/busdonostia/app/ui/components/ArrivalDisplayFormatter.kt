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
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.destinationsMatch
import eus.busdonostia.app.domain.estimatedArrivalAtMs
import eus.busdonostia.app.domain.haversineMeters
import eus.busdonostia.app.domain.walkMinutes
import eus.busdonostia.app.ui.theme.ArrivalActionable
import eus.busdonostia.app.ui.theme.ArrivalClock
import eus.busdonostia.app.ui.theme.ArrivalImminent
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import eus.busdonostia.app.ui.theme.MonoClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Reglas de presentación de llegadas y distancias del contrato de cinco horizontes. */
object ArrivalDisplayFormatter {
    private const val ARRIVING_MAX_MIN = 1
    internal const val ACTIONABLE_MIN = 5
    private const val MINUTES_PER_HOUR = 60
    private const val WALKING_LIMIT_METERS = 1_200L
    private const val DISTANCE_LIMIT_METERS = 5_000L
    internal const val METERS_PER_KILOMETER = 1_000L
    private const val ACTIONABLE_PRESET_MIN = 5
    private const val DISTANT_PRESET_MIN = 10
    private const val PRESET_MARGIN_MIN = 2

    enum class Horizon { ARRIVING, IMMINENT, ACTIONABLE, DISTANT, FROZEN }

    data class RelativeTime(val hours: Int, val minutes: Int)

    data class WalkingDistance(val meters: Long, val minutes: Int?)

    fun horizon(minutes: Int, frozen: Boolean = false): Horizon = when {
        frozen -> Horizon.FROZEN
        minutes <= ARRIVING_MAX_MIN -> Horizon.ARRIVING
        minutes < ACTIONABLE_MIN -> Horizon.IMMINENT
        minutes < MINUTES_PER_HOUR -> Horizon.ACTIONABLE
        else -> Horizon.DISTANT
    }

    fun relativeTime(minutes: Int) = RelativeTime(minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)

    fun walkingDistance(meters: Long, walkMinutes: Int?): WalkingDistance? = when {
        meters > DISTANCE_LIMIT_METERS -> null
        meters > WALKING_LIMIT_METERS -> WalkingDistance(meters, null)
        else -> WalkingDistance(meters, walkMinutes)
    }

    fun walkingMinutes(meters: Long, speedKmh: Double): Int? =
        if (meters <= WALKING_LIMIT_METERS) walkMinutes(meters, walkingSpeedKmh = speedKmh) else null

    fun alertTarget(first: ArrivalRow, next: ArrivalRow?): ArrivalRow? =
        if (first.minutes >= ACTIONABLE_MIN) first else next?.takeIf {
            it.minutes >= ACTIONABLE_MIN && sameDirection(first.arrival, it.arrival)
        }

    fun earliestArrivalAtMs(rows: List<ArrivalRow>, target: ArrivalRow): Long? {
        val targetAt = estimatedArrivalAtMs(target.arrival)
        val excludedAt = rows.asSequence()
            .filter { it.minutes < ACTIONABLE_MIN && sameDirection(target.arrival, it.arrival) }
            .map { estimatedArrivalAtMs(it.arrival) }
            .filter { it < targetAt }
            .maxOrNull() ?: return null
        return excludedAt + (targetAt - excludedAt + 1) / 2
    }

    fun sameDirection(first: Arrival, other: Arrival): Boolean =
        first.lineId == other.lineId &&
            ((first.destination.isBlank() && other.destination.isBlank()) || destinationsMatch(first.destination, other.destination))

    fun initialAlertAdvance(minutes: Int): Int =
        if (minutes >= MINUTES_PER_HOUR) DISTANT_PRESET_MIN else minOf(ACTIONABLE_PRESET_MIN, minutes - PRESET_MARGIN_MIN)

    /** La hora de Dbus prevalece. Su fecha se deduce de la estimación del fetch, también al cruzar medianoche. */
    fun arrivalAtMs(arrival: Arrival, zone: ZoneId = ZoneId.systemDefault()): Long {
        val projected = Instant.ofEpochMilli(estimatedArrivalAtMs(arrival))
        val clock = arrival.clockTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            ?: return projected.toEpochMilli()
        val date = projected.atZone(zone).toLocalDate()
        return listOf(date.minusDays(1), date, date.plusDays(1))
            .map { it.atTime(clock).atZone(zone).toInstant() }
            .minBy { Duration.between(projected, it).abs() }
            .toEpochMilli()
    }
}

internal suspend fun AppContainer.recentWalkingMinutesTo(stopId: String): Int? = withContext(Dispatchers.IO) {
    val stop = catalogIndex?.stop(stopId) ?: return@withContext null
    val latitude = stop.lat ?: return@withContext null
    val longitude = stop.lon ?: return@withContext null
    val position = location.recent() ?: return@withContext null
    val meters = haversineMeters(position.latitude, position.longitude, latitude, longitude)
    ArrivalDisplayFormatter.walkingMinutes(meters, configRepository.config.value.geo.walkingSpeedKmh)
}

@Composable
fun walkingDistanceText(meters: Long, walkMinutes: Int?): String? {
    val distance = ArrivalDisplayFormatter.walkingDistance(meters, walkMinutes) ?: return null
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
    frozenAtMs: Long? = null,
    walkMinutes: Int? = null,
    modifier: Modifier = Modifier,
) {
    val arrival = row.arrival
    val horizon = ArrivalDisplayFormatter.horizon(row.minutes, frozenAtMs != null)
    val clock = remember(arrival) { clockOf(ArrivalDisplayFormatter.arrivalAtMs(arrival)) }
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
                val nextLabel = if (ArrivalDisplayFormatter.horizon(next.minutes) == ArrivalDisplayFormatter.Horizon.DISTANT) {
                    val nextClock = remember(next.arrival) { clockOf(ArrivalDisplayFormatter.arrivalAtMs(next.arrival)) }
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
