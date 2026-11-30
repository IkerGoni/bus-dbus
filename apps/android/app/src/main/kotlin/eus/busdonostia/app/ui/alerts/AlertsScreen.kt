package eus.busdonostia.app.ui.alerts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.domain.FeedHint
import eus.busdonostia.app.domain.feedHint
import eus.busdonostia.app.engine.CHANNEL_ALARM
import eus.busdonostia.app.engine.CHANNEL_ARRIVALS
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.BrandPullToRefreshBox
import eus.busdonostia.app.ui.components.ExpandableCard
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.LocalAppSnackbarHostState
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.StickySectionChrome
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.ArrivalEtaCell
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SectionLabel
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.SkeletonVariant
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.components.lineColor
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stops.favoriteRows
import eus.busdonostia.app.engine.MonitoringStatus
import eus.busdonostia.app.ui.system.BatteryGuideSheet
import eus.busdonostia.app.ui.system.BlockedChannelNotice
import eus.busdonostia.app.ui.system.SystemStatus
import eus.busdonostia.app.ui.system.channelSettingsIntent
import eus.busdonostia.app.ui.system.notificationSettingsIntent
import eus.busdonostia.app.ui.system.openSettings
import eus.busdonostia.app.ui.system.readSystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch

/** A04 · Mis avisos. */
@Composable
fun AlertsScreen(
    onNewAlert: () -> Unit,
    onChooseStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFavoriteStop: (String) -> Unit,
) {
    val vm = appViewModel { AlertsViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.pollWhileVisible() }
    }
    val snackbar = LocalAppSnackbarHostState.current ?: remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val favoriteStops = if (state.isEmpty) {
        val container = remember(context) { (context.applicationContext as BusDonostiaApp).container }
        val catalog by container.catalog.collectAsStateWithLifecycle()
        val favorites by container.favorites.collectAsStateWithLifecycle()
        remember(catalog, favorites) {
            catalog?.getOrNull()
                ?.let { favoriteRows(it, favorites, container.catalogIndex).distinctBy(StopRow::stopId) }
                .orEmpty()
        }
    } else {
        emptyList()
    }
    var system by remember { mutableStateOf(readSystemStatus(context)) }
    var showBatteryGuide by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        system = readSystemStatus(context)
        onPauseOrDispose { }
    }
    val deletedText = stringResource(R.string.alert_deleted)
    val undoText = stringResource(R.string.undo)
    val onDelete: (AlertRule) -> Unit = { rule ->
        val deletion = vm.delete(rule)
        scope.launch {
            val deleted = deletion.await() ?: return@launch
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(deletedText, undoText, withDismissAction = false, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) vm.undoDelete(deleted)
        }
    }

    if (showBatteryGuide) BatteryGuideSheet(onDismiss = { showBatteryGuide = false })

    AlertsContentView(
        state = state,
        system = system,
        snackbar = snackbar,
        onNewAlert = onNewAlert,
        onChooseStop = onChooseStop,
        onOpenSettings = onOpenSettings,
        onOpenNotificationSettings = { context.openSettings(notificationSettingsIntent(context)) },
        onOpenChannelSettings = { notice ->
            val intent = when (notice) {
                BlockedChannelNotice.BOTH -> notificationSettingsIntent(context)
                BlockedChannelNotice.ARRIVALS -> channelSettingsIntent(context, CHANNEL_ARRIVALS)
                BlockedChannelNotice.ALARM, BlockedChannelNotice.NONE -> channelSettingsIntent(context, CHANNEL_ALARM)
            }
            context.openSettings(intent)
        },
        onRefresh = vm::refresh,
        onOpenBatteryGuide = { showBatteryGuide = true },
        onResumeMonitoring = vm::resumeMonitoring,
        onSetActive = vm::setActive,
        onSetAdvance = vm::setAdvance,
        onSetMode = vm::setMode,
        onDelete = onDelete,
        favoriteStops = favoriteStops,
        onOpenFavoriteStop = onOpenFavoriteStop,
    )
}

@Composable
internal fun AlertsContentView(
    state: AlertsUiState,
    system: SystemStatus,
    snackbar: SnackbarHostState,
    onNewAlert: () -> Unit,
    onChooseStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenChannelSettings: (BlockedChannelNotice) -> Unit,
    onRefresh: () -> Unit,
    onSetActive: (AlertRule, Boolean) -> Unit,
    onSetAdvance: (AlertRule, Int) -> Unit,
    onSetMode: (AlertRule, AlertMode) -> Unit,
    onDelete: (AlertRule) -> Unit,
    onOpenBatteryGuide: () -> Unit = {},
    onResumeMonitoring: () -> Unit = {},
    modifier: Modifier = Modifier,
    favoriteStops: List<StopRow> = emptyList(),
    onOpenFavoriteStop: (String) -> Unit = {},
) {
    val bottomDockInset = LocalBottomDockInset.current
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    var expandedAlertId by rememberSaveable { mutableStateOf<String?>(null) }
    val expanded = expandedAlertId?.let { id ->
        state.active.any { it.rule.id == id } || state.silenced.any { it.rule.id == id }
    } == true
    BackHandler(enabled = expanded) { expandedAlertId = null }
    LaunchedEffect(state.loading, expanded) {
        if (!state.loading && !expanded) expandedAlertId = null
    }
    val toggle: (String) -> Unit = { id -> expandedAlertId = id.takeUnless { it == expandedAlertId } }
    val setActive: (AlertRule, Boolean) -> Unit = { rule, active ->
        expandedAlertId = null
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSetActive(rule, active)
    }
    val delete: (AlertRule) -> Unit = { rule ->
        expandedAlertId = null
        onDelete(rule)
    }
    val diagnostic = alertsDiagnostic(system, state.active.map { it.rule.mode }, state.monitoringStopReason, state.anyError)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenChrome {
                ScreenHeader(title = stringResource(R.string.alerts_title)) {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_open))
                    }
                }
            }
            when {
                state.loading -> SkeletonList(
                    rows = 3,
                    rowHeight = DesignTokens.alertSkeletonHeight,
                    variant = SkeletonVariant.CARD,
                )
                state.isEmpty -> AlertsEmptyState(
                    favoriteStops = favoriteStops,
                    onOpenFavoriteStop = onOpenFavoriteStop,
                    onChooseStop = onChooseStop,
                    modifier = Modifier.padding(bottom = bottomDockInset),
                )
                else -> BrandPullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom = bottomDockInset)),
                        state = listState,
                        contentPadding = PaddingValues(
                            start = DesignTokens.spacingLg,
                            end = DesignTokens.spacingLg,
                            bottom = DesignTokens.floatingDockHeight + DesignTokens.spacingLg + bottomDockInset,
                        ),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
                    ) {
                        if (diagnostic != null) {
                            item(key = "alerts-diagnostic", contentType = "info_banner") {
                                AlertsDiagnosticSlot(
                                    diagnostic = diagnostic,
                                    onNotificationSettings = onOpenNotificationSettings,
                                    onChannelSettings = onOpenChannelSettings,
                                    onBatteryGuide = onOpenBatteryGuide,
                                    onRetry = onRefresh,
                                )
                            }
                        }
                        group(
                            listState = listState,
                            title = R.string.alerts_section_active,
                            items = state.active,
                            state = state,
                            expandedAlertId = expandedAlertId,
                            onToggle = toggle,
                            onSetActive = setActive,
                            onSetAdvance = onSetAdvance,
                            onSetMode = onSetMode,
                            onDelete = delete,
                            onResumeMonitoring = onResumeMonitoring,
                        )
                        group(
                            listState = listState,
                            title = R.string.alerts_section_paused,
                            items = state.silenced,
                            state = state,
                            expandedAlertId = expandedAlertId,
                            onToggle = toggle,
                            onSetActive = setActive,
                            onSetAdvance = onSetAdvance,
                            onSetMode = onSetMode,
                            onDelete = delete,
                            onResumeMonitoring = onResumeMonitoring,
                        )
                    }
                }
            }
        }
        if (!state.loading && !state.isEmpty) {
            ExtendedFloatingActionButton(
                onClick = onNewAlert,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.alerts_new), maxLines = 1) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = DesignTokens.spacingLg, bottom = DesignTokens.spacingLg + bottomDockInset),
            )
        }
        if (LocalAppSnackbarHostState.current == null) {
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = DesignTokens.spacingLg,
                        end = DesignTokens.spacingLg,
                        bottom = DesignTokens.floatingDockHeight + DesignTokens.spacingLg + bottomDockInset,
                    ),
            )
        }
    }
}

private fun LazyListScope.group(
    listState: LazyListState,
    title: Int,
    items: List<AlertItem>,
    state: AlertsUiState,
    expandedAlertId: String?,
    onToggle: (String) -> Unit,
    onSetActive: (AlertRule, Boolean) -> Unit,
    onSetAdvance: (AlertRule, Int) -> Unit,
    onSetMode: (AlertRule, AlertMode) -> Unit,
    onDelete: (AlertRule) -> Unit,
    onResumeMonitoring: () -> Unit,
) {
    if (items.isEmpty()) return
    stickyHeader(key = "section-$title", contentType = "section_label") {
        StickySectionChrome(listState.canScrollBackward) {
            SectionLabel(stringResource(title), horizontalPadding = 0.dp, trailing = items.size.toString())
        }
    }
    items(items, key = { it.rule.id }, contentType = { "alert_card" }) { item ->
        AlertCard(
            item = item,
            stopView = state.stopViews[item.rule.stopId],
            onActiveChange = { onSetActive(item.rule, it) },
            expanded = item.rule.id == expandedAlertId,
            advanceRange = state.advanceRange,
            onToggle = { onToggle(item.rule.id) },
            onAdvanceChange = { onSetAdvance(item.rule, it) },
            onModeChange = { onSetMode(item.rule, it) },
            onDelete = { onDelete(item.rule) },
            notMonitored = item.status != ComputedAlertStatus.INACTIVE && state.monitoringStopReason != null,
            resuming = state.monitoring is MonitoringStatus.Starting,
            onResumeMonitoring = onResumeMonitoring,
            modifier = motionAnimateItem(),
        )
    }
}

@Composable
private fun AlertCard(
    item: AlertItem,
    stopView: ArrivalsView?,
    onActiveChange: (Boolean) -> Unit,
    expanded: Boolean,
    advanceRange: IntRange,
    onToggle: () -> Unit,
    onAdvanceChange: (Int) -> Unit,
    onModeChange: (AlertMode) -> Unit,
    onDelete: () -> Unit,
    notMonitored: Boolean,
    resuming: Boolean,
    onResumeMonitoring: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rule = item.rule
    val colors = LocalStatusColors.current
    val accent = if (rule.active) lineColor(rule.lineId) else MaterialTheme.colorScheme.outlineVariant
    val destination = alertDestination(rule)
    val stopName = rule.stopName.ifBlank { stringResource(R.string.stop_unnamed) }
    val switchLabel = stringResource(R.string.alert_active_switch_for, stopName, rule.lineId, destination)
    ExpandableCard(
        expanded = expanded,
        onToggle = onToggle,
        accent = accent,
        modifier = modifier,
        trailingAction = {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(end = DesignTokens.spacingMd),
            ) {
                Switch(
                    checked = rule.active && item.detail != AlertDetail.EXPIRED,
                    onCheckedChange = onActiveChange,
                    modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin)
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
        },
        header = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
            ) {
                LineBadge(rule.lineId, size = DesignTokens.lineBadgeMinWidth)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                    Text(
                        text = destination,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.alert_subtitle,
                            stopName,
                            rule.minutesAhead,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val arrival = item.nextArrival
                    val hint = feedHintText(rule, stopView)
                    when {
                        notMonitored -> Text(
                            stringResource(R.string.alert_not_monitored),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.warning,
                        )
                        hint != null -> Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.warning)
                        arrival != null && item.remainingMin != null && rule.active -> ArrivalEtaCell(
                            ArrivalRow(rule.id, arrival, item.remainingMin),
                            next = null,
                        )
                        item.detail == AlertDetail.EXPIRED || rule.active -> Text(
                            stringResource(
                                if (item.detail == AlertDetail.EXPIRED) R.string.alert_status_expired
                                else R.string.alert_waiting_for_bus,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
    ) { footerModifier ->
        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm)) {
            Text(
                stringResource(R.string.alert_step_minutes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AlertAdvancePresets(minutes = rule.minutesAhead, range = advanceRange, onChange = onAdvanceChange)
            AlertModeControl(mode = rule.mode, onChange = onModeChange)
            TextButton(
                onClick = onDelete,
                modifier = footerModifier.align(Alignment.End).heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.alert_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** Sin servicio, error o datos viejos de la parada de un aviso activo; null si no hay nada que decir. */
@Composable
private fun feedHintText(rule: AlertRule, view: ArrivalsView?): String? = when (val hint = feedHint(rule, view)) {
    FeedHint.FeedError -> stringResource(R.string.alert_feed_error)
    FeedHint.NoService -> stringResource(R.string.alert_feed_no_service)
    is FeedHint.Stale -> stringResource(R.string.stop_stale, clockOf(hint.fetchedAtMs))
    null -> null
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AlertsListPreview() {
    val now = 1_700_000_000_000L
    val rule1 = AlertRule("1", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now, AlertMode.ALARM)
    val rule2 = AlertRule("2", "340", "Pío Baroja 10", "5", "Benta Berri", 8, false, now, AlertMode.NOTIFICATION)
    val arrival = Arrival("28", "32", "Ospitaleak", 4, "10:15", ArrivalSource.LIVE, now, null)
    val state = AlertsUiState(
        loading = false,
        active = listOf(AlertItem(rule1, ComputedAlertStatus.TRIGGERED, AlertDetail.NONE, arrival, 4)),
        silenced = listOf(AlertItem(rule2, ComputedAlertStatus.INACTIVE, AlertDetail.PAUSED, null, null)),
    )
    BusDonostiaTheme {
        AlertsContentView(
            state = state,
            system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
            snackbar = remember { SnackbarHostState() },
            onNewAlert = {},
            onChooseStop = {},
            onOpenSettings = {},
            onOpenNotificationSettings = {},
            onOpenChannelSettings = {},
            onRefresh = {},
            onSetActive = { _, _ -> },
            onSetAdvance = { _, _ -> },
            onSetMode = { _, _ -> },
            onDelete = {},
        )
    }
}
