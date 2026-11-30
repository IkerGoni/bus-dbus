package eus.busdonostia.app.ui.alerts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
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
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.feedHint
import eus.busdonostia.app.ui.components.ArrivalEtaCell
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.arrivalMinutesText
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors

/** Destino del aviso, normalizado solo para mostrarlo, o `Cualquier destino`. El cotejo usa `rule.destination` crudo. */
@Composable
fun alertDestination(rule: AlertRule): String =
    rule.destination?.let(::displayDestination) ?: stringResource(R.string.alert_any_destination)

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
 * - Interruptor a la derecha. La ETA comparte fila con el destino cuando cabe.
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
    val stopName = displayDestination(rule.stopName).ifBlank { stringResource(R.string.stop_unnamed) }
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

    val title = when {
        !highlightNextAlert -> destination
        triggerPreview is AlertTriggerPreview.Scheduled -> stringResource(
            R.string.alert_next_in_clock, triggerPreview.waitMinutes, clockOf(triggerPreview.triggerAtMs),
        )
        triggerPreview is AlertTriggerPreview.ImmediateOnSave -> stringResource(R.string.alert_next_now)
        else -> destination
    }
    val remaining = when (triggerPreview) {
        is AlertTriggerPreview.Scheduled -> triggerPreview.remainingMin
        is AlertTriggerPreview.ImmediateOnSave -> triggerPreview.remainingMin
        AlertTriggerPreview.NoEta -> null
    }
    val bus = if (highlightNextAlert && remaining != null) {
        val eta = stringResource(R.string.alert_next_bus_eta, arrivalMinutesText(remaining))
        "$destination · $eta"
    } else null
    val titleStyle = if (highlightNextAlert) MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
        else MaterialTheme.typography.titleMedium
    val busStyle = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    val wordWidth = remember(measurer, title, titleStyle, bus, busStyle) {
        fun widestUnit(text: String, style: TextStyle): Int =
            text.withTitleBreaks().split(TitleBreaks).maxOf { unit ->
                measurer.measure(unit, style = style, softWrap = false).size.width
            }
        maxOf(widestUnit(title, titleStyle), bus?.let { widestUnit(it, busStyle) } ?: 0)
    }

    BorderedCard(
        modifier = modifier,
        onClick = onEdit,
    ) {
        AlertCardLayout(
            wordWidth = wordWidth,
            badge = {
                LineBadge(
                    lineId = rule.lineId,
                    size = DesignTokens.lineBadgeMinWidth,
                    modifier = badgeModifier,
                )
            },
            title = {
                AlertCardTitle(title, titleStyle, MaterialTheme.colorScheme.onSurface)
                if (bus != null) {
                    AlertCardTitle(bus, busStyle, MaterialTheme.colorScheme.onSurfaceVariant, tag = "alert-card-bus")
                }
            },
            details = {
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
            },
            controls = {
                Switch(
                    checked = rule.active && item.detail != AlertDetail.EXPIRED,
                    onCheckedChange = onActiveChange,
                    modifier = Modifier
                        .heightIn(min = DesignTokens.touchTargetMin)
                        .testTag("alert-card-switch")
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
            },
            eta = {
                if (etaRow != null) {
                    ArrivalEtaCell(
                        row = etaRow,
                        next = null,
                        modifier = Modifier.testTag("alert-card-eta"),
                        freshnessConfig = freshnessConfig,
                        displayConfig = arrivalDisplayConfig,
                    )
                }
            },
        )
    }
}

private val TitlePunctuation = Regex("[–—/-]")
private val TitleBreaks = Regex("[\\s\u200B]+")

/** La unidad que medimos y pintamos conserva el separador final, p. ej. «Intxaurrondo-». */
private fun String.withTitleBreaks(): String = replace(TitlePunctuation) { it.value + "\u200B" }

/** Mide los controles reales antes de asignar ancho al texto, sin estado entre medidas. */
@Composable
private fun AlertCardLayout(
    wordWidth: Int,
    badge: @Composable () -> Unit,
    title: @Composable () -> Unit,
    details: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    eta: @Composable () -> Unit,
) {
    val spacing = Arrangement.spacedBy(DesignTokens.spacingXs)
    Layout(
        modifier = Modifier.fillMaxWidth().padding(DesignTokens.spacingLg),
        content = {
            Box { badge() }
            Column(verticalArrangement = spacing) { title() }
            Column(verticalArrangement = spacing) { details() }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = spacing) { controls() }
            eta()
        },
    ) { children, constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val horizontalGap = DesignTokens.spacingMd.roundToPx()
        val verticalGap = DesignTokens.spacingXs.roundToPx()
        val (badgeSlot, titleSlot, detailsSlot, controlsSlot) = children
        val badgeBox = badgeSlot.measure(loose)
        val controlsBox = controlsSlot.measure(loose)
        val etaBox = children.getOrNull(4)?.measure(loose)
        val centerX = badgeBox.width + horizontalGap
        fun centerWidth(endWidth: Int) = (width - centerX - horizontalGap - endWidth).coerceAtLeast(0)

        val normalWidth = centerWidth(controlsBox.width)
        val fullTitle = wordWidth > normalWidth
        val endWidthWithEta = maxOf(controlsBox.width, etaBox?.width ?: 0)
        val etaAtEnd = etaBox != null && titleSlot.maxIntrinsicWidth(Constraints.Infinity) <= centerWidth(endWidthWithEta)
        val middleWidth = if (etaAtEnd) centerWidth(endWidthWithEta) else normalWidth
        val titleBox = titleSlot.measure(loose.copy(maxWidth = if (fullTitle) width else middleWidth))
        val detailsBox = detailsSlot.measure(loose.copy(maxWidth = middleWidth))

        val headerHeight = if (fullTitle) titleBox.height + verticalGap else 0
        val titleInRow = if (fullTitle) 0 else titleBox.height + verticalGap
        val etaAboveSwitch = if (etaAtEnd) checkNotNull(etaBox).height + verticalGap else 0
        val centerHeight = titleInRow + detailsBox.height
        val endHeight = etaAboveSwitch + controlsBox.height
        val rowHeight = maxOf(badgeBox.height, centerHeight, endHeight)
        val rowBottom = headerHeight + rowHeight
        val etaBelow = etaBox != null && !etaAtEnd
        val height = rowBottom + if (etaBelow) verticalGap + checkNotNull(etaBox).height else 0

        layout(width, height) {
            val centerY = headerHeight + (rowHeight - centerHeight) / 2
            val endY = headerHeight + (rowHeight - endHeight) / 2
            badgeBox.placeRelative(0, headerHeight + (rowHeight - badgeBox.height) / 2)
            if (fullTitle) titleBox.placeRelative(0, 0) else titleBox.placeRelative(centerX, centerY)
            detailsBox.placeRelative(centerX, centerY + titleInRow)
            controlsBox.placeRelative(width - controlsBox.width, endY + etaAboveSwitch)
            etaBox?.placeRelative(width - etaBox.width, if (etaAtEnd) endY else rowBottom + verticalGap)
        }
    }
}

@Composable
private fun AlertCardTitle(
    text: String,
    style: TextStyle,
    color: Color,
    tag: String = "alert-card-title",
) {
    val visualText = remember(text) { text.withTitleBreaks() }
    Text(
        text = visualText,
        style = style,
        color = color,
        modifier = Modifier.fillMaxWidth().testTag(tag).semantics {
            this.text = AnnotatedString(text)
        },
    )
}

/** Sin servicio, error o datos viejos de la parada de un aviso activo; null si no hay nada que decir. */
@Composable
internal fun feedHintText(rule: AlertRule, view: ArrivalsView?): String? = when (val hint = feedHint(rule, view)) {
    FeedHint.FeedError -> stringResource(R.string.alert_feed_error)
    FeedHint.NoService -> stringResource(R.string.alert_feed_no_service)
    is FeedHint.Stale -> stringResource(R.string.stop_stale, clockOf(hint.fetchedAtMs))
    null -> null
}
