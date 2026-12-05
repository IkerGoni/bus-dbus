package eus.busdonostia.app.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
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
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.engine.CHANNEL_ALARM
import eus.busdonostia.app.engine.CHANNEL_ARRIVALS
import eus.busdonostia.app.engine.MonitoringStatus
import eus.busdonostia.app.ui.LocalAppSnackbarHostState
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.StickySectionChrome
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.BrandPullToRefreshBox
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SectionLabel
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.SkeletonVariant
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.inapp.DisposableBlockerEffect
import eus.busdonostia.app.ui.inapp.HostUiBlockerController
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stops.favoriteRows
import eus.busdonostia.app.ui.system.BatteryGuideSheet
import eus.busdonostia.app.ui.system.BlockedChannelNotice
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.ui.system.channelSettingsIntent
import eus.busdonostia.app.ui.system.notificationSettingsIntent
import eus.busdonostia.app.ui.system.openSettings
import eus.busdonostia.app.data.system.readSystemStatus
import eus.busdonostia.app.ui.system.shouldShowSettingsIndicator
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens

/** A04 · Mis avisos. */
@Composable
fun AlertsScreen(
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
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
    DisposableBlockerEffect("sheet:alerts_battery", showBatteryGuide, HostUiBlockerController::setModalSheetActive)
    LifecycleResumeEffect(Unit) {
        system = readSystemStatus(context)
        onPauseOrDispose { }
    }

    if (showBatteryGuide) BatteryGuideSheet(onDismiss = { showBatteryGuide = false })

    AlertsContentView(
        state = state,
        system = system,
        snackbar = snackbar,
        onNewAlert = { onOpenAlertEditor(AlertEditorRequest.New()) },
        onEditAlert = { alertId -> onOpenAlertEditor(AlertEditorRequest.Edit(alertId)) },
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
        onDismissBatteryBanner = vm::dismissBatteryBanner,
        onResumeMonitoring = vm::resumeMonitoring,
        onSetActive = vm::setActive,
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
    onEditAlert: (String) -> Unit,
    onChooseStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenChannelSettings: (BlockedChannelNotice) -> Unit,
    onRefresh: () -> Unit,
    onSetActive: (AlertRule, Boolean) -> Unit,
    onOpenBatteryGuide: () -> Unit = {},
    onDismissBatteryBanner: () -> Unit = {},
    onResumeMonitoring: () -> Unit = {},
    modifier: Modifier = Modifier,
    favoriteStops: List<StopRow> = emptyList(),
    onOpenFavoriteStop: (String) -> Unit = {},
) {
    val bottomDockInset = LocalBottomDockInset.current
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val setActive: (AlertRule, Boolean) -> Unit = { rule, active ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSetActive(rule, active)
    }
    val diagnostic = alertsDiagnostic(
        system = system,
        activeModes = state.active.map { it.rule.mode },
        stopReason = state.monitoringStopReason,
        pollWarning = state.anyError,
        batteryBannerDismissed = state.batteryBannerDismissed,
    )
    val showSettingsIndicator = shouldShowSettingsIndicator(system, state.clockDriftDetected)

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenChrome {
                ScreenHeader(title = stringResource(R.string.alerts_title)) {
                    SettingsActionIcon(
                        showIndicator = showSettingsIndicator,
                        onClick = onOpenSettings,
                    )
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
                                    onDismissBattery = onDismissBatteryBanner,
                                    onRetry = onRefresh,
                                )
                            }
                        }
                        alertGroup(
                            listState = listState,
                            title = R.string.alerts_section_active,
                            showHeader = state.showActiveSectionHeader,
                            items = state.active,
                            state = state,
                            onEditAlert = onEditAlert,
                            onSetActive = setActive,
                            onResumeMonitoring = onResumeMonitoring,
                        )
                        alertGroup(
                            listState = listState,
                            title = R.string.alerts_section_paused,
                            showHeader = state.silenced.isNotEmpty(),
                            items = state.silenced,
                            state = state,
                            onEditAlert = onEditAlert,
                            onSetActive = setActive,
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

private fun LazyListScope.alertGroup(
    listState: LazyListState,
    title: Int,
    showHeader: Boolean,
    items: List<AlertItem>,
    state: AlertsUiState,
    onEditAlert: (String) -> Unit,
    onSetActive: (AlertRule, Boolean) -> Unit,
    onResumeMonitoring: () -> Unit,
) {
    if (items.isEmpty()) return
    if (showHeader) {
        stickyHeader(key = "section-$title", contentType = "section_label") {
            StickySectionChrome(listState.canScrollBackward) {
                SectionLabel(stringResource(title), horizontalPadding = 0.dp, trailing = items.size.toString())
            }
        }
    }
    items(items, key = { it.rule.id }, contentType = { "alert_card" }) { item ->
        AlertSummaryCard(
            item = item,
            stopView = state.stopViews[item.rule.stopId],
            onEdit = { onEditAlert(item.rule.id) },
            onActiveChange = { onSetActive(item.rule, it) },
            notMonitored = item.status != ComputedAlertStatus.INACTIVE && state.monitoringStopReason != null,
            resuming = state.monitoring is MonitoringStatus.Starting,
            onResumeMonitoring = onResumeMonitoring,
            freshnessConfig = state.freshnessConfig,
            arrivalDisplayConfig = state.arrivalDisplayConfig,
            modifier = motionAnimateItem(),
        )
    }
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
            onEditAlert = {},
            onChooseStop = {},
            onOpenSettings = {},
            onOpenNotificationSettings = {},
            onOpenChannelSettings = {},
            onRefresh = {},
            onSetActive = { _, _ -> },
        )
    }
}
