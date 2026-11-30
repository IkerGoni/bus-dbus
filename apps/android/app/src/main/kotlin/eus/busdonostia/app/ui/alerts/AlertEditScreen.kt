package eus.busdonostia.app.ui.alerts

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview as ComposePreview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DraftError
import eus.busdonostia.app.domain.QUICK_MINUTES
import eus.busdonostia.app.domain.destinationChoices
import eus.busdonostia.app.engine.CHANNEL_ALARM
import eus.busdonostia.app.engine.CHANNEL_ARRIVALS
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.AccentRailCard
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.ErrorSignalIllustration
import eus.busdonostia.app.ui.components.InfoBanner
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.HapticTokens
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SearchPill
import eus.busdonostia.app.ui.components.SectionLabel
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.TabularEtaCounter
import eus.busdonostia.app.ui.components.TransitSegmentedControl
import eus.busdonostia.app.ui.components.TransitSelectableChip
import eus.busdonostia.app.ui.components.lineColor
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.system.BlockedChannelNotice
import eus.busdonostia.app.ui.system.blockedChannelNoticeForMode
import eus.busdonostia.app.ui.system.channelSettingsIntent
import eus.busdonostia.app.ui.system.needsNotificationPermission
import eus.busdonostia.app.ui.system.openSettings
import eus.busdonostia.app.ui.system.readSystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.CountdownHero
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import eus.busdonostia.app.ui.theme.MonoFamily
import kotlin.math.roundToInt

/** A06 · Crear aviso, con parada, línea y destino precargados si llegan. */
@Composable
fun AlertEditScreen(
    stopId: String?,
    lineId: String?,
    destination: String?,
    onDone: () -> Unit,
) {
    val vm = appViewModel(key = "alert:new:$stopId:$lineId:$destination") {
        AlertEditViewModel(it, stopId, lineId, destination)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var system by remember { mutableStateOf(readSystemStatus(context)) }
    LifecycleResumeEffect(Unit) {
        system = readSystemStatus(context)
        onPauseOrDispose { }
    }
    val modeChannelNotice = blockedChannelNoticeForMode(system, state.draft.mode)
    LaunchedEffect(state.saved) { if (state.saved) onDone() }
    val onSave = rememberAlertSaveAction(vm)

    AlertEditContentView(
        state = state,
        modeChannelNotice = modeChannelNotice,
        onDone = onDone,
        onOpenChannelSettings = {
            val channelId = if (state.draft.mode == AlertMode.ALARM) CHANNEL_ALARM else CHANNEL_ARRIVALS
            context.openSettings(channelSettingsIntent(context, channelId))
        },
        onOpenStopPicker = vm::openStopPicker,
        onCloseStopPicker = vm::closeStopPicker,
        onStopQuery = vm::onStopQuery,
        onSelectStop = vm::selectStop,
        onSelectLine = vm::selectLine,
        onSelectDestination = vm::selectDestination,
        onSetMinutes = vm::setMinutes,
        onSetMode = vm::setMode,
        onSave = onSave,
        onConfirmConflict = { vm.save(confirmed = true) },
        onDismissConflict = vm::dismissConflict,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertEditContentView(
    state: AlertEditUiState,
    modeChannelNotice: BlockedChannelNotice,
    onDone: () -> Unit,
    onOpenChannelSettings: () -> Unit,
    onOpenStopPicker: () -> Unit,
    onCloseStopPicker: () -> Unit,
    onStopQuery: (String) -> Unit,
    onSelectStop: (CatalogStop) -> Unit,
    onSelectLine: (String) -> Unit,
    onSelectDestination: (String?) -> Unit,
    onSetMinutes: (Int) -> Unit,
    onSetMode: (AlertMode) -> Unit,
    onSave: () -> Unit,
    onConfirmConflict: () -> Unit,
    onDismissConflict: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        ScreenChrome {
            ScreenHeader(
                title = stringResource(R.string.alert_new_title),
                navigation = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        }
        when {
            state.loading -> SkeletonList(rows = 4)
            state.catalogError -> EmptyState(
                title = stringResource(R.string.catalog_error_title),
                body = stringResource(R.string.catalog_error_body),
                illustration = { ErrorSignalIllustration() },
            )
            else -> {
                Column(
                    Modifier
                        .weight(1f)
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = DesignTokens.spacingLg)
                        .padding(bottom = DesignTokens.spacingSm),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
                ) {
                    StopAndLine(
                        state = state,
                        onOpenStopPicker = onOpenStopPicker,
                        onSelectLine = onSelectLine,
                        onSelectDestination = onSelectDestination,
                    )
                    MinutesAhead(state.draft.minutesAhead, state.minutesRange, onSetMinutes)
                    AlertModeSelector(state.draft.mode, state.alarmTimeoutSec, onSetMode)
                    InfoBanner(
                        visible = modeChannelNotice != BlockedChannelNotice.NONE,
                        text = stringResource(
                            if (state.draft.mode == AlertMode.ALARM) {
                                R.string.alerts_channel_alarm_blocked
                            } else {
                                R.string.alerts_channel_arrivals_blocked
                            },
                        ),
                        warning = true,
                    ) {
                        TextButton(
                            onClick = onOpenChannelSettings,
                            modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                        ) {
                            Text(stringResource(R.string.alerts_notifications_enable))
                        }
                    }
                    Text(
                        stringResource(R.string.alert_once_hint, state.expirationDays),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Preview(state)
                    if (state.saveFailed) AlertSaveFailure()
                    if (state.showErrors && state.errors.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                            state.errors.forEach { error ->
                                Text(
                                    if (error == DraftError.MINUTES_OUT_OF_RANGE) {
                                        stringResource(error.message(), state.minutesRange.first, state.minutesRange.last)
                                    } else {
                                        stringResource(error.message())
                                    },
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
                if (!WindowInsets.isImeVisible) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = LocalBottomDockInset.current),
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Button(
                                onClick = onSave,
                                enabled = state.canSave,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm)
                                    .heightIn(min = DesignTokens.touchTargetMin),
                            ) {
                                Text(stringResource(R.string.alert_save))
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.pickingStop && !state.loading && !state.catalogError) {
        StopPickerSheet(state.stopQuery, state.stopResults, onStopQuery, onSelectStop, onCloseStopPicker)
    }
    state.conflict?.let { AlertConflictDialog(it, onConfirmConflict, onDismissConflict) }
}

@Composable
internal fun rememberAlertSaveAction(vm: AlertEditViewModel): () -> Unit {
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.save() }
    return {
        if (vm.validateForSave()) {
            if (needsNotificationPermission(context)) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                vm.save()
            }
        }
    }
}

@Composable
internal fun AlertSaveFailure() {
    Text(stringResource(R.string.alert_save_failed), color = MaterialTheme.colorScheme.error)
}

@Composable
internal fun AlertConflictDialog(conflict: ConflictInfo, onConfirmConflict: () -> Unit, onDismissConflict: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissConflict,
        title = { Text(stringResource(R.string.alert_conflict_title)) },
        text = {
            Text(
                stringResource(
                    R.string.alert_conflict_body,
                    conflict.lineId,
                    conflict.stopName.ifBlank { stringResource(R.string.stop_unnamed) },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmConflict, modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin)) {
                Text(stringResource(R.string.alert_conflict_update))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissConflict, modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin)) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

private fun DraftError.message(): Int = when (this) {
    DraftError.NO_STOP -> R.string.alert_error_no_stop
    DraftError.NO_LINE -> R.string.alert_error_no_line
    DraftError.MINUTES_OUT_OF_RANGE -> R.string.alert_error_minutes
}

/** Paso 1: parada (precargada + Cambiar) y chips animadas con sus líneas reales; destino si hay varios. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StopAndLine(
    state: AlertEditUiState,
    onOpenStopPicker: () -> Unit,
    onSelectLine: (String) -> Unit,
    onSelectDestination: (String?) -> Unit,
) {
    SectionLabel(stringResource(R.string.alert_step_stop), horizontalPadding = 0.dp)
    BorderedCard(onClick = onOpenStopPicker.takeIf { state.draft.stopId == null }) {
        Row(
            Modifier.heightIn(min = DesignTokens.touchTargetMin).padding(
                start = DesignTokens.spacingLg,
                end = DesignTokens.spacingXs,
                top = DesignTokens.spacingXs,
                bottom = DesignTokens.spacingXs,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.draft.lineId?.let { line ->
                LineBadge(line, size = DesignTokens.lineBadgeChipSize, modifier = Modifier.padding(end = DesignTokens.spacingSm))
            }
            Text(
                state.stopName?.takeIf { it.isNotBlank() } ?: stringResource(
                    if (state.draft.stopId == null) R.string.alert_pick_stop else R.string.stop_unnamed,
                ),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (state.draft.stopId != null) {
                TextButton(onClick = onOpenStopPicker, modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin)) {
                    Text(stringResource(R.string.alert_change_stop))
                }
            }
        }
    }
    if (state.draft.stopId == null) return
    if (state.stopLines.isEmpty()) {
        Text(stringResource(R.string.alert_stop_no_lines), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
    ) {
        state.stopLines.forEach { line ->
            TransitSelectableChip(
                selected = state.draft.lineId == line,
                onClick = { onSelectLine(line) },
                lineFilter = true,
                label = { LineBadge(line, size = DesignTokens.lineBadgeChipSize) },
            )
        }
    }
    val destinations = state.destinations
    val chosen = state.draft.destination
    if (state.draft.lineId != null && (destinations.size > 1 || chosen != null)) {
        Text(stringResource(R.string.alert_destination_label), style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
        ) {
            TransitSelectableChip(
                selected = chosen == null,
                onClick = { onSelectDestination(null) },
                label = { Text(stringResource(R.string.alert_any_destination), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
            destinationChoices(destinations, chosen).forEach { dest ->
                TransitSelectableChip(
                    selected = chosen.equals(dest, ignoreCase = true),
                    onClick = { onSelectDestination(dest) },
                    label = { Text(dest, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StopPickerSheet(
    query: String,
    results: List<CatalogStop>,
    onQueryChange: (String) -> Unit,
    onSelect: (CatalogStop) -> Unit,
    onDismiss: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = DesignTokens.modalScrimAlpha),
    ) {
        Column(
            Modifier
                .imePadding()
                .fillMaxHeight(DesignTokens.stopPickerHeightFraction)
                .padding(horizontal = DesignTokens.spacingLg),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            Text(stringResource(R.string.alert_pick_stop), style = MaterialTheme.typography.titleLarge)
            SearchPill(query, onQueryChange, stringResource(R.string.stops_search_hint), Modifier.focusRequester(focusRequester))
            LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
            if (query.isNotBlank() && results.isEmpty()) {
                Text(stringResource(R.string.stops_no_results_title, query), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                items(results, key = { it.cod }, contentType = { "stop" }) { stop ->
                    BorderedCard(onClick = { onSelect(stop) }) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = DesignTokens.touchTargetMin)
                                .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stop.desc, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MinutesAhead(minutes: Int, range: IntRange, onChange: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val sliderInteraction = remember { MutableInteractionSource() }
    val dragging by sliderInteraction.collectIsDraggedAsState()
    var lastDetent by remember { mutableIntStateOf(minutes) }
    LaunchedEffect(minutes, dragging) {
        if (!dragging) lastDetent = minutes
    }

    SectionLabel(stringResource(R.string.alert_step_minutes), horizontalPadding = 0.dp)
    BorderedCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            modifier = Modifier.padding(DesignTokens.spacingLg),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
        ) {
            TabularEtaCounter(
                minutes = minutes,
                style = CountdownHero,
                unitStyle = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                isDragging = dragging,
                format = { value -> stringResource(R.string.alert_minutes_readout, value) },
            )
            AlertAdvancePresets(minutes, range, onChange)
            val sliderLabel = stringResource(R.string.alert_minutes_slider)
            Slider(
                value = minutes.toFloat(),
                onValueChange = { raw ->
                    val rounded = raw.roundToInt().coerceIn(range)
                    if (rounded != lastDetent) {
                        lastDetent = rounded
                        haptic.performHapticFeedback(HapticTokens.MinuteTick)
                        onChange(rounded)
                    }
                },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                interactionSource = sliderInteraction,
                // El área de gesto del Slider sigue el alto del pulgar medido.
                thumb = {
                    Box(Modifier.heightIn(min = DesignTokens.touchTargetMin), contentAlignment = Alignment.Center) {
                        SliderDefaults.Thumb(interactionSource = sliderInteraction)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = DesignTokens.touchTargetMin)
                    .semantics { contentDescription = sliderLabel },
            )
        }
    }
}

@Composable
internal fun AlertAdvancePresets(
    minutes: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
    ) {
        QUICK_MINUTES.forEach { value ->
            TransitSelectableChip(
                selected = isAdvancePresetSelected(minutes, value),
                enabled = value in range,
                onClick = {
                    if (minutes != value) haptic.performHapticFeedback(HapticTokens.MinuteTick)
                    onChange(value)
                },
                label = { Text(stringResource(R.string.alert_minutes_chip, value), fontFamily = MonoFamily, maxLines = 1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun AlertModeControl(
    mode: AlertMode,
    onChange: (AlertMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val modes = AlertMode.entries
    TransitSegmentedControl(
        labels = listOf(
            stringResource(R.string.alert_mode_notification),
            stringResource(R.string.alert_mode_alarm),
        ),
        selectedIndex = modes.indexOf(mode),
        onSelected = { index ->
            val selected = modes[index]
            if (mode != selected) haptic.performHapticFeedback(HapticTokens.MinuteTick)
            onChange(selected)
        },
        modifier = modifier,
    )
}

/** Selector de modo y contexto de la notificación o alarma. */
@Composable
internal fun AlertModeSelector(
    mode: AlertMode,
    alarmTimeoutSec: Int,
    onChange: (AlertMode) -> Unit,
) {
    val motion = rememberEffectiveMotionTokens()
    SectionLabel(stringResource(R.string.alert_step_mode), horizontalPadding = 0.dp)
    AlertModeControl(mode, onChange)
    AnimatedContent(
        targetState = mode,
        transitionSpec = {
            fadeIn(tween(motion.infoBannerMs)) togetherWith fadeOut(tween(motion.infoBannerMs))
        },
        label = "alertModeHint",
    ) { currentMode ->
        Text(
            text = if (currentMode == AlertMode.NOTIFICATION) {
                stringResource(R.string.alert_mode_notification_hint)
            } else {
                stringResource(R.string.alert_mode_alarm_hint, alarmTimeoutSec)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * Signature Moment 3 · Réplica viva de la notificación con firma estable para `AlertModeUiTest`.
 * Nunca muestra `stopId`.
 */
@Composable
internal fun Preview(state: AlertEditUiState) {
    val draft = state.draft
    val line = draft.lineId ?: return
    if (draft.stopId == null) return
    val colors = LocalStatusColors.current
    val isAlarm = draft.mode == AlertMode.ALARM
    val accent = if (isAlarm) colors.alarm else lineColor(line)

    SectionLabel(stringResource(R.string.alert_preview), horizontalPadding = 0.dp)
    AccentRailCard(accentColor = accent) {
        Column(
            modifier = Modifier.padding(DesignTokens.spacingLg),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
            ) {
                Surface(
                    color = if (isAlarm) colors.alarmContainer else MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(DesignTokens.cornerRadiusChip),
                ) {
                    Icon(
                        imageVector = if (isAlarm) Icons.Outlined.Alarm else Icons.Outlined.Notifications,
                        contentDescription = null,
                        tint = if (isAlarm) colors.onAlarmContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(DesignTokens.spacingXs)
                            .size(DesignTokens.iconSmall),
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val title = draft.destination?.let { stringResource(R.string.notif_title, line, it, draft.minutesAhead) }
                ?: stringResource(R.string.notif_title_no_destination, line, draft.minutesAhead)
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    R.string.notif_body,
                    state.stopName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.stop_unnamed),
                    stringResource(R.string.source_live),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isAlarm) {
                Surface(
                    color = colors.alarmContainer,
                    shape = RoundedCornerShape(DesignTokens.cornerRadiusChip),
                    modifier = Modifier.padding(top = DesignTokens.spacingXs),
                ) {
                    Text(
                        text = stringResource(R.string.alert_preview_alarm_note, state.alarmTimeoutSec),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onAlarmContainer,
                        modifier = Modifier.padding(horizontal = DesignTokens.spacingSm, vertical = DesignTokens.spacingXs),
                    )
                }
            }
        }
    }
}

@ComposePreview(showBackground = true)
@ComposePreview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@ComposePreview(showBackground = true, fontScale = 1.5f)
@Composable
private fun AlertEditPreview() {
    val state = AlertEditUiState(
        loading = false,
        draft = AlertDraft(
            stopId = "1281",
            stopName = "Boulevard 15",
            lineId = "28",
            destination = "Ospitaleak",
            minutesAhead = 5,
            mode = AlertMode.ALARM,
        ),
        stopName = "Boulevard 15",
        stopLines = listOf("5", "26", "28"),
        destinations = listOf("Ospitaleak", "Amara"),
    )
    BusDonostiaTheme {
        AlertEditContentView(
            state = state,
            modeChannelNotice = BlockedChannelNotice.NONE,
            onDone = {},
            onOpenChannelSettings = {},
            onOpenStopPicker = {},
            onCloseStopPicker = {},
            onStopQuery = {},
            onSelectStop = {},
            onSelectLine = {},
            onSelectDestination = {},
            onSetMinutes = {},
            onSetMode = {},
            onSave = {},
            onConfirmConflict = {},
            onDismissConflict = {},
        )
    }
}
