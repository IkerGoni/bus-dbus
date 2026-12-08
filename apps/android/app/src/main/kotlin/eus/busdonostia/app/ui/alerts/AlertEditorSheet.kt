package eus.busdonostia.app.ui.alerts

import android.Manifest
import android.content.res.Configuration
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview as ComposePreview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.saveable.Saver
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertTriggerPreview
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.DraftError
import eus.busdonostia.app.domain.destinationChoices
import eus.busdonostia.app.domain.destinationsMatch
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.minutesToSliderPosition
import eus.busdonostia.app.domain.sliderEtaInactiveStartFraction
import eus.busdonostia.app.domain.sliderPositionToMinutes
import eus.busdonostia.app.domain.usableNamedDestination
import eus.busdonostia.app.engine.CHANNEL_ALARM
import eus.busdonostia.app.engine.CHANNEL_ARRIVALS
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.ErrorSignalIllustration
import eus.busdonostia.app.ui.components.HapticTokens
import eus.busdonostia.app.ui.components.InfoBanner
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.SearchPill
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.TabularEtaCounter
import eus.busdonostia.app.ui.components.TransitSegmentedControl
import eus.busdonostia.app.ui.components.TransitSelectableChip
import eus.busdonostia.app.ui.components.arrivalMinutesText
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.inapp.DisposableBlockerEffect
import eus.busdonostia.app.ui.inapp.HostUiBlockerController
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.system.BlockedChannelNotice
import eus.busdonostia.app.ui.system.blockedChannelNoticeForMode
import eus.busdonostia.app.ui.system.channelSettingsIntent
import eus.busdonostia.app.ui.system.needsNotificationPermission
import eus.busdonostia.app.ui.system.openSettings
import eus.busdonostia.app.data.system.readSystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.CountdownRow
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import eus.busdonostia.app.ui.theme.MonoFamily
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

internal val AlertEditorRequestSaver = Saver<AlertEditorRequest?, String>(
    save = { request -> request?.let { Json.encodeToString<AlertEditorRequest>(it) } },
    restore = { Json.decodeFromString<AlertEditorRequest>(it) },
)

/** Conserva el editor abierto en el propietario de la actividad durante una recreación. */
private class AlertEditorStore : ViewModel() {
    private var currentRequest: AlertEditorRequest? = null
    val store = ViewModelStore()

    fun open(request: AlertEditorRequest): ViewModelStore {
        if (currentRequest != request) {
            store.clear()
            currentRequest = request
        }
        return store
    }

    fun dismiss() {
        currentRequest = null
        store.clear()
    }

    fun close(request: AlertEditorRequest) {
        if (currentRequest == request) dismiss()
    }

    override fun onCleared() = dismiss()
}

/**
 * Hoja modal única de aviso (P1-1): sustituye a `AlertEditScreen`, a la hoja antigua de llegadas
 * y al acordeón de Mis avisos. Acepta [AlertEditorRequest.New] y [AlertEditorRequest.Edit].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertEditorSheet(
    request: AlertEditorRequest,
    onDismiss: () -> Unit,
    onDeleted: (AlertRule) -> Unit = {},
) {
    val parent = checkNotNull(LocalViewModelStoreOwner.current)
    val factoryOwner = parent as HasDefaultViewModelProviderFactory
    val editor = appViewModel { AlertEditorStore() }
    val owner = remember(parent, request) {
        object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory by factoryOwner {
            override val viewModelStore = editor.open(request)
        }
    }
    val activity = LocalActivity.current
    DisposableEffect(owner, activity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) editor.close(request)
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        AlertEditorSheetHost(
            request = request,
            onDismiss = onDismiss,
            onDeleted = onDeleted,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlertEditorSheetHost(
    request: AlertEditorRequest,
    onDismiss: () -> Unit,
    onDeleted: (AlertRule) -> Unit,
) {
    val vm = appViewModel { AlertEditViewModel(it, request) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var system by remember { mutableStateOf(readSystemStatus(context)) }
    LifecycleResumeEffect(Unit) {
        system = readSystemStatus(context)
        onPauseOrDispose { }
    }
    val modeChannelNotice = blockedChannelNoticeForMode(system, state.draft.mode)
    val onSave = rememberAlertSaveAction(vm)

    LaunchedEffect(state.saved) {
        if (state.saved) onDismiss()
    }
    LaunchedEffect(state.notFound) {
        if (state.notFound) onDismiss()
    }
    LaunchedEffect(state.deletedRule) {
        val deleted = state.deletedRule ?: return@LaunchedEffect
        onDeleted(deleted)
        onDismiss()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (!state.saving) onDismiss() },
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = DesignTokens.modalScrimAlpha),
    ) {
        AlertEditorSheetContent(
            state = state,
            modeChannelNotice = modeChannelNotice,
            onOpenChannelSettings = {
                val channelId = if (state.draft.mode == AlertMode.ALARM) CHANNEL_ALARM else CHANNEL_ARRIVALS
                context.openSettings(channelSettingsIntent(context, channelId))
            },
            onOpenStopPicker = vm::openStopPicker,
            onStopQuery = vm::onStopQuery,
            onSelectStop = vm::selectStop,
            onSelectLine = vm::selectLine,
            onSelectDestination = vm::selectDestination,
            onSetMinutes = vm::setMinutes,
            onSetMode = vm::setMode,
            onSave = onSave,
            onDelete = vm::delete,
            onConfirmConflict = { vm.save(confirmed = true) },
            onDismissConflict = vm::dismissConflict,
            modifier = Modifier.testTag("alert-editor-sheet"),
        )
    }
}

/**
 * Contenido real de la hoja única de aviso (P1-1): compartido por la ventana modal de producción
 * y por las pruebas de interfaz/captura sin duplicar la UI.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertEditorSheetContent(
    state: AlertEditUiState,
    modifier: Modifier = Modifier,
    modeChannelNotice: BlockedChannelNotice = BlockedChannelNotice.NONE,
    onOpenChannelSettings: () -> Unit = {},
    onOpenStopPicker: () -> Unit = {},
    onStopQuery: (String) -> Unit = {},
    onSelectStop: (CatalogStop) -> Unit = {},
    onSelectLine: (String) -> Unit = {},
    onSelectDestination: (String?) -> Unit = {},
    onSetMinutes: (Int) -> Unit = {},
    onSetMode: (AlertMode) -> Unit = {},
    onSave: () -> Unit = {},
    onDelete: () -> Unit = {},
    onConfirmConflict: () -> Unit = {},
    onDismissConflict: () -> Unit = {},
) {
    when {
        state.loading -> Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingMd),
        ) {
            SkeletonList(rows = 2)
        }
        state.catalogError -> EmptyState(
            title = stringResource(R.string.catalog_error_title),
            body = stringResource(R.string.catalog_error_body),
            illustration = { ErrorSignalIllustration() },
            modifier = modifier,
        )
        state.pickingStop || state.draft.stopId == null -> InlineStopSearch(
            query = state.stopQuery,
            results = state.stopResults,
            onQueryChange = onStopQuery,
            onSelect = onSelectStop,
            modifier = modifier,
        )
        else -> {
            val sliderInteraction = remember { MutableInteractionSource() }
            val dragging by sliderInteraction.collectIsDraggedAsState()

            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = DesignTokens.spacingLg,
                        end = DesignTokens.spacingLg,
                        bottom = DesignTokens.spacingLg,
                    ),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
            ) {
                ContextBlock(
                    state = state,
                    onOpenStopPicker = onOpenStopPicker,
                    onSelectLine = onSelectLine,
                    onSelectDestination = onSelectDestination,
                )

                AdvanceValueBlock(
                    state = state,
                    dragging = dragging,
                )

                PiecewiseAdvanceSlider(
                    minutes = state.draft.minutesAhead,
                    steps = state.sliderSteps,
                    etaMinutes = state.liveEtaMinutes,
                    interactionSource = sliderInteraction,
                    dragging = dragging,
                    onChange = onSetMinutes,
                )

                AlertAdvancePresets(
                    minutes = state.draft.minutesAhead,
                    presets = state.quickPresetMinutes,
                    range = state.minutesRange,
                    etaMinutes = state.liveEtaMinutes,
                    onChange = onSetMinutes,
                )

                ModeBlock(
                    mode = state.draft.mode,
                    alarmTimeoutSec = state.alarmTimeoutSec,
                    modeChannelNotice = modeChannelNotice,
                    onChange = onSetMode,
                    onOpenChannelSettings = onOpenChannelSettings,
                )

                if (state.saveFailed) AlertSaveFailure()

                if (state.showErrors && state.errors.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                        state.errors.forEach { error ->
                            Text(
                                text = if (error == DraftError.MINUTES_OUT_OF_RANGE) {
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

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
                ) {
                    val ctaLabel = when {
                        state.isEditing -> stringResource(R.string.alert_save_changes)
                        state.draft.mode == AlertMode.ALARM -> stringResource(R.string.alert_save_alarm)
                        else -> stringResource(R.string.alert_save)
                    }
                    Button(
                        onClick = onSave,
                        enabled = state.canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = DesignTokens.touchTargetMin),
                    ) {
                        Text(ctaLabel)
                    }
                    Text(
                        text = stringResource(R.string.alert_sheet_once_caption),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                if (state.isEditing) {
                    TextButton(
                        onClick = onDelete,
                        enabled = !state.saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = DesignTokens.touchTargetMin),
                    ) {
                        Text(stringResource(R.string.alert_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    state.conflict?.let { conflict ->
        AlertConflictDialog(conflict, onConfirmConflict, onDismissConflict)
    }
}

@Composable
private fun InlineStopSearch(
    query: String,
    results: List<CatalogStop>,
    onQueryChange: (String) -> Unit,
    onSelect: (CatalogStop) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .fillMaxHeight(DesignTokens.stopPickerHeightFraction)
            .padding(horizontal = DesignTokens.spacingLg),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
    ) {
        SearchPill(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.stops_search_hint),
            modifier = Modifier.focusRequester(focusRequester),
        )
        LaunchedEffect(focusRequester) {
            runCatching { focusRequester.requestFocus() }
        }
        if (query.isNotBlank() && results.isEmpty()) {
            Text(
                text = stringResource(R.string.stops_no_results_title, query),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
        ) {
            items(results, key = { it.cod }, contentType = { "stop" }) { stop ->
                BorderedCard(onClick = { onSelect(stop) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = DesignTokens.touchTargetMin)
                            .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = displayDestination(stop.desc),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContextBlock(
    state: AlertEditUiState,
    onOpenStopPicker: () -> Unit,
    onSelectLine: (String) -> Unit,
    onSelectDestination: (String?) -> Unit,
) {
    val draft = state.draft
    val stopDisplay = state.stopName?.let(::displayDestination)?.takeIf { it.isNotBlank() } ?: stringResource(R.string.stop_unnamed)
    val lineId = draft.lineId

    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
        ) {
            if (lineId != null) {
                LineBadge(lineId = lineId, size = DesignTokens.lineBadgeMinWidth)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (state.canChangeStop) {
                            Modifier
                                .heightIn(min = DesignTokens.touchTargetMin)
                                .clickable(onClick = onOpenStopPicker)
                        } else {
                            Modifier
                        },
                    ),
                verticalArrangement = Arrangement.Center,
            ) {
                val effectiveChosen = draft.destination?.takeIf { usableNamedDestination(it) != null }
                val primaryText = if (lineId != null) {
                    effectiveChosen?.let(::displayDestination)
                        ?: stringResource(R.string.alert_any_destination)
                } else {
                    stopDisplay
                }
                val secondaryText = if (lineId != null) {
                    stopDisplay
                } else {
                    stringResource(R.string.alert_sheet_pick_line)
                }
                Text(
                    text = primaryText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = secondaryText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            state.liveEtaMinutes?.let { eta ->
                Text(
                    text = arrivalMinutesText(eta),
                    style = CountdownRow,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        if (state.feedError) {
            Text(
                text = stringResource(R.string.alert_sheet_feed_error),
                style = MaterialTheme.typography.bodySmall,
                color = LocalStatusColors.current.warning,
            )
        }

        if (state.showLineSelector || lineId == null) {
            if (state.stopLines.isEmpty()) {
                Text(
                    text = stringResource(R.string.alert_stop_no_lines),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
                ) {
                    state.stopLines.forEach { line ->
                        TransitSelectableChip(
                            selected = lineId == line,
                            onClick = { onSelectLine(line) },
                            lineFilter = true,
                            label = { LineBadge(line, size = DesignTokens.lineBadgeChipSize) },
                        )
                    }
                }
            }
        }

        val effectiveChosen = draft.destination?.takeIf { usableNamedDestination(it) != null }
        val choices = destinationChoices(state.destinations, effectiveChosen)
        if (lineId != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
            ) {
                TransitSelectableChip(
                    selected = effectiveChosen == null,
                    onClick = { onSelectDestination(null) },
                    label = {
                        Text(
                            stringResource(R.string.alert_any_destination),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
                choices.forEach { dest ->
                    TransitSelectableChip(
                        selected = effectiveChosen != null && destinationsMatch(dest, effectiveChosen),
                        onClick = { onSelectDestination(dest) },
                        // Solo la etiqueta se normaliza; selección y callback usan `dest` crudo.
                        label = { Text(displayDestination(dest), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AdvanceValueBlock(
    state: AlertEditUiState,
    dragging: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
        TabularEtaCounter(
            minutes = state.draft.minutesAhead,
            style = MaterialTheme.typography.headlineMedium,
            unitStyle = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            isDragging = dragging,
            format = { value -> stringResource(R.string.alert_minutes_readout, value) },
        )
        val timingHint = when (val preview = state.triggerPreview) {
            is AlertTriggerPreview.Scheduled -> stringResource(
                R.string.alert_sheet_trigger_clock,
                clockOf(preview.triggerAtMs),
            )
            is AlertTriggerPreview.ImmediateOnSave -> stringResource(R.string.alert_sheet_trigger_immediate)
            AlertTriggerPreview.NoEta -> state.draft.lineId?.let { line ->
                stringResource(R.string.alert_sheet_trigger_next_line, line)
            }
        }
        if (timingHint != null) {
            Text(
                text = timingHint,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("alert-timing-hint"),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PiecewiseAdvanceSlider(
    minutes: Int,
    steps: List<Int>,
    etaMinutes: Int?,
    interactionSource: MutableInteractionSource,
    dragging: Boolean,
    onChange: (Int) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val maxPosition = (steps.size - 1).coerceAtLeast(1)
    val currentPosition = minutesToSliderPosition(minutes, steps)
    var lastDetent by remember { mutableIntStateOf(currentPosition) }
    LaunchedEffect(currentPosition, dragging) {
        if (!dragging) lastDetent = currentPosition
    }

    val inactiveStartFraction = remember(etaMinutes, steps) {
        sliderEtaInactiveStartFraction(etaMinutes, steps)
    }
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val disabledColor = SliderDefaults.colors().disabledInactiveTrackColor
    val pastEtaActiveColor = MaterialTheme.colorScheme.outline
    val sliderLabel = stringResource(R.string.alert_minutes_slider)

    Slider(
        value = currentPosition.toFloat(),
        onValueChange = { raw ->
            val roundedPos = raw.roundToInt().coerceIn(0, maxPosition)
            if (roundedPos != lastDetent) {
                lastDetent = roundedPos
                haptic.performHapticFeedback(HapticTokens.MinuteTick)
                onChange(sliderPositionToMinutes(roundedPos, steps))
            }
        },
        valueRange = 0f..maxPosition.toFloat(),
        steps = (steps.size - 2).coerceAtLeast(0),
        interactionSource = interactionSource,
        track = { sliderState ->
            val activeFraction = (sliderState.value / maxPosition.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(DesignTokens.spacingXs),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(DesignTokens.spacingXs)) {
                    val y = size.height / 2f
                    val strokeWidth = size.height
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    fun xFor(fraction: Float): Float =
                        if (rtl) size.width * (1f - fraction) else size.width * fraction

                    // Pista base
                    drawLine(
                        color = inactiveColor,
                        start = Offset(xFor(0f), y),
                        end = Offset(xFor(1f), y),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                    if (inactiveStartFraction != null) {
                        // Tramo >= ETA pintado inactivo
                        drawLine(
                            color = disabledColor,
                            start = Offset(xFor(inactiveStartFraction), y),
                            end = Offset(xFor(1f), y),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round,
                        )
                        val activeEnd = minOf(activeFraction, inactiveStartFraction)
                        if (activeEnd > 0f) {
                            drawLine(
                                color = activeColor,
                                start = Offset(xFor(0f), y),
                                end = Offset(xFor(activeEnd), y),
                                strokeWidth = strokeWidth,
                                cap = StrokeCap.Round,
                            )
                        }
                        if (activeFraction > inactiveStartFraction) {
                            drawLine(
                                color = pastEtaActiveColor,
                                start = Offset(xFor(inactiveStartFraction), y),
                                end = Offset(xFor(activeFraction), y),
                                strokeWidth = strokeWidth,
                                cap = StrokeCap.Round,
                            )
                        }
                    } else if (activeFraction > 0f) {
                        drawLine(
                            color = activeColor,
                            start = Offset(xFor(0f), y),
                            end = Offset(xFor(activeFraction), y),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        },
        thumb = {
            Box(Modifier.heightIn(min = DesignTokens.touchTargetMin), contentAlignment = Alignment.Center) {
                SliderDefaults.Thumb(interactionSource = interactionSource)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.touchTargetMin)
            .semantics { contentDescription = sliderLabel },
    )
}

@Composable
internal fun AlertAdvancePresets(
    minutes: Int,
    presets: List<Int>,
    range: IntRange,
    etaMinutes: Int?,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) {
        presets.forEach { value ->
            val enabled = isAdvancePresetEnabled(value, range, etaMinutes)
            TransitSelectableChip(
                selected = isAdvancePresetSelected(minutes, value),
                enabled = enabled,
                onClick = {
                    if (minutes != value) haptic.performHapticFeedback(HapticTokens.MinuteTick)
                    onChange(value)
                },
                label = {
                    Text(
                        text = stringResource(R.string.alert_minutes_chip, value),
                        fontFamily = MonoFamily,
                        maxLines = 1,
                    )
                },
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

@Composable
private fun ModeBlock(
    mode: AlertMode,
    alarmTimeoutSec: Int,
    modeChannelNotice: BlockedChannelNotice,
    onChange: (AlertMode) -> Unit,
    onOpenChannelSettings: () -> Unit,
) {
    val notificationHint = stringResource(R.string.alert_mode_notification_hint)
    val alarmHint = stringResource(R.string.alert_sheet_alarm_hint, alarmTimeoutSec)
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm)) {
        AlertModeControl(mode = mode, onChange = onChange)
        StableModeHelperSlot(
            mode = mode,
            notificationHint = notificationHint,
            alarmHint = alarmHint,
        )
        InfoBanner(
            visible = modeChannelNotice != BlockedChannelNotice.NONE,
            text = stringResource(
                if (mode == AlertMode.ALARM) {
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
    }
}

/**
 * Hueco estable para el texto de ayuda de Notificación/Alarma: mide ambas variantes al ancho y
 * escala actuales para reservar la altura máxima y evitar saltos al alternar de modo, dibujando y
 * exponiendo en semántica únicamente la ayuda activa.
 */
@Composable
private fun StableModeHelperSlot(
    mode: AlertMode,
    notificationHint: String,
    alarmHint: String,
    modifier: Modifier = Modifier,
) {
    val activeText = if (mode == AlertMode.ALARM) alarmHint else notificationHint
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .testTag("alert-mode-helper-slot"),
        content = {
            Text(
                text = activeText,
                style = style,
                color = color,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = notificationHint,
                style = style,
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {},
            )
            Text(
                text = alarmHint,
                style = style,
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {},
            )
        },
    ) { measurables, constraints ->
        val activePlaceable = measurables[0].measure(constraints)
        val notificationHeight = measurables[1].measure(constraints).height
        val alarmHeight = measurables[2].measure(constraints).height
        val slotHeight = maxOf(activePlaceable.height, notificationHeight, alarmHeight)
        layout(constraints.maxWidth, slotHeight) {
            activePlaceable.placeRelative(0, 0)
        }
    }
}

@Composable
internal fun rememberAlertSaveAction(vm: AlertEditViewModel): () -> Unit {
    val context = LocalContext.current
    var permissionDialogActive by remember { mutableStateOf(false) }
    DisposableBlockerEffect("permission:alert_editor", permissionDialogActive, HostUiBlockerController::setPermissionActive)
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionDialogActive = false
        vm.save()
    }
    return {
        if (vm.validateForSave()) {
            if (needsNotificationPermission(context)) {
                permissionDialogActive = true
                try {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } catch (_: RuntimeException) {
                    permissionDialogActive = false
                    vm.save()
                }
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
internal fun AlertConflictDialog(
    conflict: ConflictInfo,
    onConfirmConflict: () -> Unit,
    onDismissConflict: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissConflict,
        title = { Text(stringResource(R.string.alert_conflict_title)) },
        text = {
            Text(
                stringResource(
                    R.string.alert_conflict_body,
                    conflict.lineId,
                    displayDestination(conflict.stopName).ifBlank { stringResource(R.string.stop_unnamed) },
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

@ComposePreview(showBackground = true)
@ComposePreview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@ComposePreview(showBackground = true, fontScale = 1.3f)
@Composable
private fun AlertEditorSheetWithEtaPreview() {
    val state = AlertEditUiState(
        loading = false,
        draft = AlertDraft(
            stopId = "1281",
            stopName = "Boulevard 15",
            lineId = "28",
            destination = "Ospitaleak",
            minutesAhead = 5,
            mode = AlertMode.NOTIFICATION,
        ),
        stopName = "Boulevard 15",
        stopLines = listOf("5", "26", "28"),
        destinations = listOf("Ospitaleak"),
        liveEtaMinutes = 12,
        triggerPreview = AlertTriggerPreview.Scheduled(
            triggerAtMs = 1_700_000_000_000L,
            waitMinutes = 7,
            remainingMin = 12,
        ),
    )
    BusDonostiaTheme {
        AlertEditorSheetContent(state = state)
    }
}

@ComposePreview(showBackground = true)
@Composable
private fun AlertEditorSheetEditAlarmPreview() {
    val state = AlertEditUiState(
        loading = false,
        isEditing = true,
        draft = AlertDraft(
            stopId = "1281",
            stopName = "Boulevard 15",
            lineId = "28",
            destination = "Ospitaleak",
            minutesAhead = 10,
            mode = AlertMode.ALARM,
        ),
        stopName = "Boulevard 15",
        stopLines = listOf("28"),
        destinations = listOf("Ospitaleak", "Amara"),
    )
    BusDonostiaTheme {
        AlertEditorSheetContent(state = state)
    }
}
