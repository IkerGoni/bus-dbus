package eus.busdonostia.app.ui.alerts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertTriggerPreview
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.FeedHint
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.feedHint
import eus.busdonostia.app.ui.components.ArrivalEtaCell
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.arrivalMinutesText
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors

/** Destino del aviso o `Cualquier destino`. */
@Composable
fun alertDestination(rule: AlertRule): String = rule.destination ?: stringResource(R.string.alert_any_destination)

/**
 * Icono de Ajustes con punto opcional de atención cuando la batería está restringida o hay
 * deriva de reloj (P1-7 / P2-1).
 */
@Composable
fun SettingsActionIcon(
    showIndicator: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(
        if (showIndicator) R.string.settings_attention_badge else R.string.settings_open,
    )
    IconButton(onClick = onClick, modifier = modifier) {
        BadgedBox(
            badge = {
                if (showIndicator) {
                    Badge(
                        containerColor = LocalStatusColors.current.warning,
                        modifier = Modifier.testTag("settings-attention-dot"),
                    )
                }
            },
        ) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = description,
            )
        }
    }
}

/**
 * Tarjeta única de aviso compartida por Mis avisos e Inicio (P1-7):
 * - Sin franja lateral de color.
 * - Izquierda: badge + destino/parada + antelación (o en Inicio, hora del próximo aviso destacada
 *   y bus como dato secundario).
 * - Derecha: ETA (si existe) + Switch.
 * - Tocar la tarjeta abre la hoja en `Edit`; tocar el nombre de la parada abre su detalle cuando
 *   se pasa [onOpenStop].
 */
@Composable
fun AlertSummaryCard(
    item: AlertItem,
    stopView: ArrivalsView?,
    onEdit: () -> Unit,
    onActiveChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpenStop: (() -> Unit)? = null,
    highlightNextAlert: Boolean = false,
    triggerPreview: AlertTriggerPreview = AlertTriggerPreview.NoEta,
    notMonitored: Boolean = false,
    resuming: Boolean = false,
    onResumeMonitoring: () -> Unit = {},
    badgeModifier: Modifier = Modifier,
    stopNameModifier: Modifier = Modifier,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
) {
    val rule = item.rule
    val colors = LocalStatusColors.current
    val destination = alertDestination(rule)
    val stopName = rule.stopName.ifBlank { stringResource(R.string.stop_unnamed) }
    val switchLabel = stringResource(R.string.alert_active_switch_for, stopName, rule.lineId, destination)
    val openStopLabel = stringResource(R.string.a11y_open_stop_detail, stopName)
    val hint = feedHintText(rule, stopView)
    val arrival = item.nextArrival
    val etaRow = if (
        !highlightNextAlert &&
        rule.active &&
        !notMonitored &&
        hint == null &&
        arrival != null &&
        item.remainingMin != null
    ) {
        ArrivalRow(rule.id, arrival, item.remainingMin)
    } else {
        null
    }

    BorderedCard(
        modifier = modifier,
        onClick = onEdit,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(DesignTokens.spacingLg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            LineBadge(
                lineId = rule.lineId,
                size = DesignTokens.lineBadgeMinWidth,
                modifier = badgeModifier,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
            ) {
                if (highlightNextAlert) {
                    val headline = when (triggerPreview) {
                        is AlertTriggerPreview.Scheduled -> stringResource(
                            R.string.alert_next_in_clock,
                            triggerPreview.waitMinutes,
                            clockOf(triggerPreview.triggerAtMs),
                        )
                        is AlertTriggerPreview.ImmediateOnSave -> stringResource(R.string.alert_next_now)
                        AlertTriggerPreview.NoEta -> destination
                    }
                    AlertCardTitle(
                        text = headline,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val remaining = when (triggerPreview) {
                        is AlertTriggerPreview.Scheduled -> triggerPreview.remainingMin
                        is AlertTriggerPreview.ImmediateOnSave -> triggerPreview.remainingMin
                        AlertTriggerPreview.NoEta -> null
                    }
                    if (remaining != null) {
                        val busText = stringResource(R.string.alert_next_bus_eta, arrivalMinutesText(remaining))
                        AlertCardTitle(
                            text = "$destination · $busText",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            tag = "alert-card-bus",
                        )
                    }
                } else {
                    AlertCardTitle(
                        text = destination,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (onOpenStop != null) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = DesignTokens.touchTargetMin)
                            .clickable(role = Role.Button, onClick = onOpenStop)
                            .semantics { contentDescription = openStopLabel },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = stopName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = stopNameModifier,
                        )
                    }
                } else {
                    Text(
                        text = stopName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = stopNameModifier,
                    )
                }

                Text(
                    text = stringResource(R.string.alert_minutes_readout, rule.minutesAhead),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                when {
                    notMonitored -> Text(
                        text = stringResource(R.string.alert_not_monitored),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.warning,
                    )
                    hint != null -> Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.warning,
                    )
                    item.detail == AlertDetail.EXPIRED -> Text(
                        text = stringResource(R.string.alert_status_expired),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    rule.active && arrival == null -> Text(
                        text = stringResource(R.string.alert_waiting_for_bus),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
            ) {
                if (etaRow != null) {
                    ArrivalEtaCell(
                        row = etaRow,
                        next = null,
                        freshnessConfig = freshnessConfig,
                        displayConfig = arrivalDisplayConfig,
                    )
                }
                Switch(
                    checked = rule.active && item.detail != AlertDetail.EXPIRED,
                    onCheckedChange = onActiveChange,
                    modifier = Modifier
                        .heightIn(min = DesignTokens.touchTargetMin)
                        .semantics { contentDescription = switchLabel },
                )
                if (notMonitored) {
                    TextButton(
                        onClick = onResumeMonitoring,
                        enabled = !resuming,
                        modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                    ) {
                        Text(stringResource(R.string.alert_resume))
                    }
                }
            }
        }
    }
}

/** Da prioridad a palabras completas incluso si una sola palabra supera el ancho de la columna. */
@Composable
private fun AlertCardTitle(
    text: String,
    style: TextStyle,
    color: Color,
    tag: String = "alert-card-title",
) {
    val breakableText = remember(text) {
        text.replace("-", "-\u200B").replace("–", "–\u200B")
    }
    BoxWithConstraints {
        val measurer = rememberTextMeasurer()
        val longestWord = remember(breakableText, measurer, style) {
            breakableText.split(Regex("[\\s\u200B]+")).maxOf { word ->
                measurer.measure(word, style = style, softWrap = false).size.width
            }
        }
        val width = constraints.maxWidth
        val fittedStyle = if (width in 1 until longestWord) {
            style.copy(fontSize = style.fontSize * (width.toFloat() / longestWord))
        } else {
            style
        }
        Text(
            text = breakableText,
            style = fittedStyle,
            color = color,
            modifier = Modifier.testTag(tag),
        )
    }
}

/** Sin servicio, error o datos viejos de la parada de un aviso activo; null si no hay nada que decir. */
@Composable
internal fun feedHintText(rule: AlertRule, view: ArrivalsView?): String? = when (val hint = feedHint(rule, view)) {
    FeedHint.FeedError -> stringResource(R.string.alert_feed_error)
    FeedHint.NoService -> stringResource(R.string.alert_feed_no_service)
    is FeedHint.Stale -> stringResource(R.string.stop_stale, clockOf(hint.fetchedAtMs))
    null -> null
}
