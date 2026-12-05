package eus.busdonostia.app.ui.home

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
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
import eus.busdonostia.app.domain.AlertTriggerPreview
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.inapp.liveAvailableFetchedAtMs
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.ui.Destination
import eus.busdonostia.app.ui.LocalAppSnackbarHostState
import eus.busdonostia.app.ui.alerts.AlertArrivalTarget
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.alerts.AlertSummaryCard
import eus.busdonostia.app.ui.alerts.SettingsActionIcon
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.ArrivalDisplayFormatter
import eus.busdonostia.app.ui.components.ArrivalEtaCell
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.BrandPullToRefreshBox
import eus.busdonostia.app.ui.components.EmptyStopsIllustration
import eus.busdonostia.app.ui.components.ErrorSignalIllustration
import eus.busdonostia.app.ui.components.ExpandableCard
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SearchEmptyIllustration
import eus.busdonostia.app.ui.components.SearchPill
import eus.busdonostia.app.ui.components.SectionLabel
import eus.busdonostia.app.ui.components.SharedKeys
import eus.busdonostia.app.ui.components.SharedOrigins
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.SkeletonVariant
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.components.optionalSharedElement
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.inapp.DisposableBlockerEffect
import eus.busdonostia.app.ui.inapp.HostUiBlockerController
import eus.busdonostia.app.ui.inapp.LocalSeasonalSuppressed
import eus.busdonostia.app.ui.screens.EmptyAction
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.seasonal.SeasonalHeaderEffect
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.stopdetail.alertFilterDestination
import eus.busdonostia.app.ui.stopdetail.alertMatchesRowDestination
import eus.busdonostia.app.data.system.readSystemStatus
import eus.busdonostia.app.ui.system.shouldShowSettingsIndicator
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val HOME_NEXT_ALERT_ITEM_KEY = "next"

/**
 * Extrae las marcas `fetchedAtMs` de llegadas reales únicamente de tarjetas actualmente visibles en
 * el viewport de `LazyColumn` y fuera de búsqueda activa.
 */
internal fun visibleHomeLiveFetchedAtMs(
    query: String,
    visibleItemKeys: Set<Any>,
    expandedCard: FavoriteStopCard?,
    nextAlertView: ArrivalsView?,
    hasNextAlertArrival: Boolean,
): List<Long> {
    if (query.isNotBlank()) return emptyList()
    return buildList {
        if (expandedCard != null && expandedCard.key in visibleItemKeys) {
            liveAvailableFetchedAtMs(expandedCard.view, expandedCard.rows.isNotEmpty())?.let(::add)
        }
        if (HOME_NEXT_ALERT_ITEM_KEY in visibleItemKeys) {
            liveAvailableFetchedAtMs(nextAlertView, hasNextAlertArrival)?.let(::add)
        }
    }
}

/** A01 · Inicio: próximo aviso, paradas favoritas en vivo y búsqueda universal (paradas y líneas). */
@Composable
fun HomeScreen(
    onNavigate: (Destination) -> Unit,
    onOpenStop: (stopId: String, lineId: String?, from: String?) -> Unit,
    onOpenLine: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
) {
    val vm = appViewModel { HomeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var expansionInitialized by rememberSaveable { mutableStateOf(false) }
    val expandedCard = state.favorites.firstOrNull { it.key == expandedKey }
    val expandedStopId = expandedCard?.row?.stopId?.takeIf { state.query.isBlank() }
    val favorites = state.favorites
    LaunchedEffect(expansionInitialized, favorites.size, state.homeExpandedFavoritesMax) {
        if (!expansionInitialized && favorites.isNotEmpty()) {
            if (favorites.size <= state.homeExpandedFavoritesMax) expandedKey = favorites.first().key
            expansionInitialized = true
        }
    }
    BackHandler(enabled = expandedStopId != null) { expandedKey = null }
    val lifecycleOwner = LocalLifecycleOwner.current
    var expandedWalkMinutes by remember(expandedStopId) { mutableStateOf<Int?>(null) }
    LaunchedEffect(vm, lifecycleOwner, expandedStopId) {
        val stopId = expandedStopId ?: return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { expandedWalkMinutes = vm.walkingMinutesTo(stopId) }
            vm.pollWhileVisible(stopId)
        }
    }
    val suggestNearby = state.catalogReady == true && state.alertsLoaded && favorites.isEmpty() && state.query.isBlank()
    val closest = rememberClosestStop(enabled = suggestNearby, resolve = vm::closestStop)
    val context = LocalContext.current
    val container = remember(context) { (context.applicationContext as? BusDonostiaApp)?.container }
    var searchFocused by remember { mutableStateOf(false) }
    val seasonalSuppressed = LocalSeasonalSuppressed.current || state.query.isNotEmpty() || searchFocused
    DisposableBlockerEffect(
        key = "search:home",
        active = state.query.isNotEmpty() || searchFocused,
        update = HostUiBlockerController::setSearchActive,
    )
    var system by remember { mutableStateOf(readSystemStatus(context)) }
    LifecycleResumeEffect(Unit) {
        system = readSystemStatus(context)
        onPauseOrDispose { }
    }
    val snackbar = LocalAppSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val pausedText = stringResource(R.string.alert_paused)
    val undoText = stringResource(R.string.undo)

    PredictiveBackHandler(enabled = state.query.isNotBlank()) { progress ->
        try {
            progress.collect { }
            vm.onQueryChange("")
        } catch (_: CancellationException) {
        }
    }

    HomeContent(
        state = state,
        onNavigate = onNavigate,
        onOpenStop = onOpenStop,
        onOpenLine = onOpenLine,
        onOpenSettings = onOpenSettings,
        onQueryChange = vm::onQueryChange,
        closest = closest,
        expandedKey = expandedKey,
        onToggleFavorite = { key ->
            expansionInitialized = true
            expandedKey = key.takeUnless { it == expandedKey }
        },
        onRefresh = { vm.refresh(expandedStopId) },
        onOpenAlertEditor = onOpenAlertEditor,
        onToggleNextAlert = { rule, active ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (!active) {
                vm.pause(rule)
                snackbar?.let { host ->
                    scope.launch {
                        host.currentSnackbarData?.dismiss()
                        val result = host.showSnackbar(
                            message = pausedText,
                            actionLabel = undoText,
                            withDismissAction = false,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) vm.undoPause(rule)
                    }
                }
            } else {
                vm.undoPause(rule)
            }
        },
        showSettingsIndicator = shouldShowSettingsIndicator(system, state.clockDriftDetected),
        expandedWalkMinutes = expandedWalkMinutes,
        onSearchFocusChange = { searchFocused = it },
        onVisibleLiveArrivals = { fetchedAtMs -> container?.recordVisibleArrivals(fetchedAtMs) },
        seasonalHeaderEffect = {
            if (container != null) {
                val seasonalConfig by container.configRepository.seasonalConfig.collectAsStateWithLifecycle()
                val sessionId by container.sessionTracker.sessionId.collectAsStateWithLifecycle()
                SeasonalHeaderEffect(
                    config = seasonalConfig,
                    sessionId = sessionId,
                    suppressed = seasonalSuppressed,
                    playbackTracker = container.seasonalPlaybackTracker,
                    nowMs = container::currentTimeMs,
                    modifier = Modifier.matchParentSize(),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    state: HomeUiState,
    onNavigate: (Destination) -> Unit,
    onOpenStop: (stopId: String, lineId: String?, from: String?) -> Unit,
    onOpenLine: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onQueryChange: (String) -> Unit,
    expandedKey: String?,
    onToggleFavorite: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
    modifier: Modifier = Modifier,
    onToggleNextAlert: (AlertRule, Boolean) -> Unit = { _, _ -> },
    showSettingsIndicator: Boolean = false,
    expandedWalkMinutes: Int? = null,
    closest: CatalogStop? = null,
    onSearchFocusChange: (Boolean) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    onVisibleLiveArrivals: (Long) -> Unit = {},
    seasonalHeaderEffect: @Composable BoxScope.() -> Unit = {},
) {
    val bottomDockInset = LocalBottomDockInset.current
    val currentState by rememberUpdatedState(state)
    val currentExpandedKey by rememberUpdatedState(expandedKey)
    val currentOnVisibleLiveArrivals by rememberUpdatedState(onVisibleLiveArrivals)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(listState, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow {
                val ui = currentState
                val activeExpandedKey = currentExpandedKey
                val expandedCard = ui.favorites.firstOrNull { it.key == activeExpandedKey }
                val visibleKeys = listState.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key }
                visibleHomeLiveFetchedAtMs(
                    query = ui.query,
                    visibleItemKeys = visibleKeys,
                    expandedCard = expandedCard,
                    nextAlertView = ui.nextAlertView,
                    hasNextAlertArrival = ui.nextAlert?.nextArrival != null,
                )
            }
                .distinctUntilChanged()
                .collect { timestamps ->
                    timestamps.forEach(currentOnVisibleLiveArrivals)
                }
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenChrome {
                Box(Modifier.fillMaxWidth()) {
                    seasonalHeaderEffect()
                    ScreenHeader(title = stringResource(R.string.app_name)) {
                        SettingsActionIcon(
                            showIndicator = showSettingsIndicator,
                            onClick = onOpenSettings,
                        )
                    }
                }
                SearchPill(
                    query = state.query,
                    onQueryChange = onQueryChange,
                    placeholder = stringResource(R.string.home_search_hint),
                    modifier = Modifier.padding(horizontal = DesignTokens.spacingLg),
                    onFocusChanged = onSearchFocusChange,
                )
                Spacer(Modifier.height(DesignTokens.spacingXs))
            }
            when {
                state.catalogReady == false -> EmptyState(
                    title = stringResource(R.string.catalog_error_title),
                    body = stringResource(R.string.catalog_error_body),
                    illustration = { ErrorSignalIllustration() },
                )
                state.query.isNotBlank() -> SearchResults(state, onOpenStop, onOpenLine, bottomDockInset)
                state.loading -> Column(Modifier.fillMaxSize()) {
                    SkeletonList(rows = 1, variant = SkeletonVariant.HERO)
                    SkeletonList(rows = 2, variant = SkeletonVariant.CARD)
                }
                state.isEmpty && closest == null -> EmptyState(
                    title = stringResource(R.string.home_empty_title),
                    body = stringResource(R.string.home_empty_body),
                    actions = listOf(
                        EmptyAction(stringResource(R.string.home_cta_nearby), primary = true) { onNavigate(Destination.STOPS) },
                    ),
                    footer = {
                        TextButton(onClick = { onNavigate(Destination.LINES) }) {
                            Text(stringResource(R.string.home_cta_lines))
                        }
                    },
                    modifier = Modifier.padding(bottom = bottomDockInset),
                    illustration = { EmptyStopsIllustration() },
                )
                else -> BrandPullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom = bottomDockInset)),
                        contentPadding = PaddingValues(
                            start = DesignTokens.spacingLg,
                            end = DesignTokens.spacingLg,
                            top = DesignTokens.spacingSm,
                            bottom = DesignTokens.spacingLg + bottomDockInset,
                        ),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
                    ) {
                        state.nextAlert?.let { next ->
                            item(key = "next-label", contentType = "section_label") {
                                SectionLabel(stringResource(R.string.home_next_alert), horizontalPadding = 0.dp)
                            }
                            item(key = HOME_NEXT_ALERT_ITEM_KEY, contentType = "next_alert") {
                                NextAlertCard(
                                    item = next,
                                    view = state.nextAlertView,
                                    triggerPreview = state.nextAlertTriggerPreview,
                                    onEdit = { onOpenAlertEditor(AlertEditorRequest.Edit(next.rule.id)) },
                                    onOpenStop = { onOpenStop(next.rule.stopId, next.rule.lineId, SharedOrigins.NEXT_ALERT) },
                                    onActiveChange = { onToggleNextAlert(next.rule, it) },
                                    freshnessConfig = state.freshnessConfig,
                                    arrivalDisplayConfig = state.arrivalDisplayConfig,
                                )
                            }
                        }
                        if (closest != null && state.favorites.isEmpty()) {
                            item(key = "nearby-label", contentType = "section_label") {
                                SectionLabel(stringResource(R.string.stops_section_nearby), horizontalPadding = 0.dp)
                            }
                            item(key = "nearby-${closest.cod}", contentType = "nearby_stop") {
                                ResultCardRow(onClick = { onOpenStop(closest.cod, null, null) }) {
                                    Text(displayDestination(closest.desc).ifBlank { stringResource(R.string.stop_unnamed) },
                                        style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                        favorites(
                            favorites = state.favorites,
                            activeAlertsByStopAndLine = state.activeAlertsByStopAndLine,
                            freshnessConfig = state.freshnessConfig,
                            arrivalDisplayConfig = state.arrivalDisplayConfig,
                            expandedKey = expandedKey,
                            expandedWalkMinutes = expandedWalkMinutes,
                            onToggleFavorite = onToggleFavorite,
                            onOpenStop = onOpenStop,
                            onOpenAlertEditor = onOpenAlertEditor,
                            onRetry = onRefresh,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Parada cercana sugerida en Inicio (con ubicación y sin favoritas), re-resuelta en cada RESUMED.
 *
 * Al reanudar se **conserva** la última parada mientras se re-resuelve: vaciarla mostraría el
 * estado vacío (hasta `geo.locationTimeoutSec` por proveedor) en cada RESUMED.
 * Desaparece en cuanto deja de aplicar ([enabled] = false), que es lo que reinicia el estado.
 */
@Composable
internal fun rememberClosestStop(
    enabled: Boolean,
    resolve: suspend () -> CatalogStop?,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
): CatalogStop? {
    var closest by remember(enabled) { mutableStateOf<CatalogStop?>(null) }
    LaunchedEffect(enabled, lifecycleOwner) {
        if (enabled) lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            closest = resolve()
        }
    }
    return closest
}

@Composable
private fun SearchResults(
    state: HomeUiState,
    onOpenStop: (String, String?, String?) -> Unit,
    onOpenLine: (String) -> Unit,
    bottomDockInset: androidx.compose.ui.unit.Dp,
) {
    if (state.stopResults.isEmpty() && state.lineResults.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.home_search_empty_title, state.query),
            body = stringResource(R.string.home_search_empty_body),
            modifier = Modifier.imePadding().padding(bottom = bottomDockInset),
            illustration = { SearchEmptyIllustration() },
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom = bottomDockInset)).imePadding(),
        contentPadding = PaddingValues(
            start = DesignTokens.spacingLg,
            end = DesignTokens.spacingLg,
            top = DesignTokens.spacingXs,
            bottom = DesignTokens.spacingLg + bottomDockInset,
        ),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) {
        if (state.stopResults.isNotEmpty()) {
            item(key = "search-stops-label", contentType = "section_label") {
                SectionLabel(stringResource(R.string.nav_stops), horizontalPadding = 0.dp)
            }
            items(state.stopResults, key = { "s-${it.cod}" }, contentType = { "stop_result" }) { stop ->
                val origin = SharedOrigins.search(stop.cod)
                ResultCardRow(
                    onClick = { onOpenStop(stop.cod, null, origin) },
                    modifier = motionAnimateItem(),
                ) {
                    Text(
                        text = displayDestination(stop.desc),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .optionalSharedElement(SharedKeys.stopTitle(stop.cod, origin)),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (state.lineResults.isNotEmpty()) {
            item(key = "search-lines-label", contentType = "section_label") {
                SectionLabel(stringResource(R.string.nav_lines), horizontalPadding = 0.dp)
            }
            items(state.lineResults, key = { "l-${it.cod}" }, contentType = { "line_result" }) { line ->
                ResultCardRow(
                    onClick = { onOpenLine(line.cod) },
                    modifier = motionAnimateItem(),
                ) {
                    LineBadge(line.cod, size = DesignTokens.lineBadgeMinWidth)
                    Text(
                        text = line.destinations.joinToString(" · ", transform = ::displayDestination),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultCardRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    BorderedCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = DesignTokens.headerMinHeight)
                .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
            content = content,
        )
    }
}

/** Resumen del próximo aviso activo encima de las favoritas (P1-7: misma anatomía que Mis avisos, sin franja). */
@Composable
private fun NextAlertCard(
    item: AlertItem,
    view: ArrivalsView?,
    triggerPreview: AlertTriggerPreview,
    onEdit: () -> Unit,
    onOpenStop: () -> Unit,
    onActiveChange: (Boolean) -> Unit,
    freshnessConfig: FreshnessConfig,
    arrivalDisplayConfig: ArrivalDisplayConfig,
) {
    val rule = item.rule
    AlertSummaryCard(
        item = item,
        stopView = view,
        onEdit = onEdit,
        onActiveChange = onActiveChange,
        onOpenStop = onOpenStop,
        highlightNextAlert = true,
        triggerPreview = triggerPreview,
        badgeModifier = Modifier.optionalSharedElement(
            SharedKeys.line(rule.stopId, rule.lineId, SharedOrigins.NEXT_ALERT),
        ),
        stopNameModifier = Modifier.optionalSharedElement(
            SharedKeys.stopTitle(rule.stopId, SharedOrigins.NEXT_ALERT),
        ),
        freshnessConfig = freshnessConfig,
        arrivalDisplayConfig = arrivalDisplayConfig,
    )
}

private fun LazyListScope.favorites(
    favorites: List<FavoriteStopCard>,
    activeAlertsByStopAndLine: Map<Pair<String, String>, AlertRule>,
    freshnessConfig: FreshnessConfig,
    arrivalDisplayConfig: ArrivalDisplayConfig,
    expandedKey: String?,
    expandedWalkMinutes: Int?,
    onToggleFavorite: (String) -> Unit,
    onOpenStop: (String, String?, String?) -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
    onRetry: () -> Unit,
) {
    if (favorites.isEmpty()) return
    item(key = "fav-label", contentType = "section_label") {
        SectionLabel(
            text = stringResource(R.string.home_favorites),
            trailing = favorites.size.toString(),
            horizontalPadding = 0.dp,
        )
    }
    items(items = favorites, key = { it.key }, contentType = { "favorite_stop" }) { card ->
        FavoriteCard(
            card = card,
            activeAlertsByStopAndLine = activeAlertsByStopAndLine,
            freshnessConfig = freshnessConfig,
            arrivalDisplayConfig = arrivalDisplayConfig,
            expanded = expandedKey == card.key,
            walkMinutes = expandedWalkMinutes.takeIf { expandedKey == card.key },
            onToggle = { onToggleFavorite(card.key) },
            onOpen = { onOpenStop(card.row.stopId, card.row.favoriteLineId, card.key) },
            onOpenAlertEditor = onOpenAlertEditor,
            onRetry = onRetry,
            modifier = motionAnimateItem(),
        )
    }
}

@Composable
private fun FavoriteCard(
    card: FavoriteStopCard,
    activeAlertsByStopAndLine: Map<Pair<String, String>, AlertRule>,
    freshnessConfig: FreshnessConfig,
    arrivalDisplayConfig: ArrivalDisplayConfig,
    expanded: Boolean,
    walkMinutes: Int?,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val row = card.row
    ExpandableCard(
        expanded = expanded,
        onToggle = onToggle,
        modifier = modifier,
        header = {
            Text(
                text = displayDestination(row.name),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.optionalSharedElement(SharedKeys.stopTitle(row.stopId, card.key)),
            )
        },
    ) { footerModifier ->
        FavoriteArrivals(
            card = card,
            onRetry = onRetry,
            onOpenAlertEditor = onOpenAlertEditor,
            activeAlertsByStopAndLine = activeAlertsByStopAndLine,
            freshnessConfig = freshnessConfig,
            arrivalDisplayConfig = arrivalDisplayConfig,
            walkMinutes = walkMinutes,
        )
        TextButton(onClick = onOpen, modifier = footerModifier.heightIn(min = DesignTokens.touchTargetMin)) {
            Text(stringResource(R.string.home_open_stop))
        }
    }
}

/**
 * Contenido de llegadas en una tarjeta favorita.
 * Cada rama multi-línea se envuelve explícitamente en un `Column` dentro de `AnimatedContent`
 * para evitar solapamientos visuales en `(0, 0)`.
 */
@Composable
internal fun FavoriteArrivals(
    card: FavoriteStopCard,
    onRetry: () -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit = {},
    modifier: Modifier = Modifier,
    activeAlertsByStopAndLine: Map<Pair<String, String>, AlertRule> = emptyMap(),
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
    walkMinutes: Int? = null,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val motion = rememberEffectiveMotionTokens()
    AnimatedContent(
        targetState = card.view,
        contentKey = { it::class },
        transitionSpec = {
            (
                fadeIn(tween(motion.arrivalsStateFadeInMs)) +
                    slideInVertically(
                        tween(motion.arrivalsStateFadeInMs, easing = FastOutSlowInEasing),
                    ) { (it * motion.arrivalsStateSlideFraction).toInt() }
                ).togetherWith(fadeOut(tween(motion.arrivalsStateFadeOutMs)))
        },
        label = "arrivalsViewState",
        modifier = modifier,
    ) { view ->
        when (view) {
            ArrivalsView.Loading -> SkeletonList(
                rows = 2,
                variant = SkeletonVariant.ARRIVAL_ROW,
                modifier = Modifier.padding(vertical = DesignTokens.spacingXs),
            )
            ArrivalsView.Error -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.stop_error_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                ) {
                    Text(stringResource(R.string.retry))
                }
            }
            is ArrivalsView.Empty -> Text(
                text = stringResource(R.string.stop_empty_title),
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
            )
            else -> if (view is ArrivalsView.Degraded && view.reason == DegradedReason.NO_SERVICE) {
                Text(
                    text = view.notice ?: stringResource(R.string.stop_no_service_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm)) {
                    if (card.frozenAtMs != null) {
                        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin)) {
                            Text(
                                text = stringResource(R.string.home_arrivals_retry, clockOf(card.frozenAtMs)),
                                style = MaterialTheme.typography.labelMedium,
                                color = LocalStatusColors.current.warning,
                            )
                        }
                    }
                    if (card.rows.isEmpty()) {
                        Text(
                            text = card.row.favoriteLineId?.let { stringResource(R.string.stop_line_empty, it) }
                                ?: stringResource(R.string.stop_empty_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted,
                        )
                    } else {
                        val directions = card.rows.groupBy { it.arrival.lineId to it.arrival.destination }
                        val sharedLines = mutableSetOf<String>()
                        directions.forEach { (direction, rows) ->
                            FavoriteDepartureGroup(
                                rows = rows,
                                frozenAtMs = card.frozenAtMs,
                                sharedOrigin = card.key.takeIf { sharedLines.add(direction.first) },
                                stopId = card.row.stopId,
                                activeAlert = activeAlertForDepartureGroup(
                                    activeAlertsByStopAndLine = activeAlertsByStopAndLine,
                                    stopId = card.row.stopId,
                                    arrival = rows.first().arrival,
                                ),
                                freshnessConfig = freshnessConfig,
                                arrivalDisplayConfig = arrivalDisplayConfig,
                                onOpenAlertEditor = onOpenAlertEditor,
                                walkMinutes = walkMinutes,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Aviso activo que aplica al grupo de salidas de una favorita: exige parada, código público de
 * línea y coincidencia de destino (incluyendo «Cualquier destino» y el comodín legado).
 */
internal fun activeAlertForDepartureGroup(
    activeAlertsByStopAndLine: Map<Pair<String, String>, AlertRule>,
    stopId: String,
    arrival: Arrival,
): AlertRule? {
    val lineKey = normalizeLine(arrival.lineId)
    if (lineKey.isEmpty()) return null
    val candidate = activeAlertsByStopAndLine[stopId to lineKey]
        ?: activeAlertsByStopAndLine[stopId to arrival.lineId]
        ?: activeAlertsByStopAndLine.entries.firstOrNull { (key, _) ->
            key.first == stopId && normalizeLine(key.second) == lineKey
        }?.value
        ?: return null
    if (!candidate.active) return null
    if (candidate.stopId != stopId) return null
    if (normalizeLine(candidate.lineId) != lineKey) return null
    return candidate.takeIf { alertMatchesRowDestination(it, arrival) }
}

@Composable
private fun FavoriteDepartureGroup(
    rows: List<ArrivalRow>,
    frozenAtMs: Long?,
    sharedOrigin: String?,
    stopId: String,
    activeAlert: AlertRule?,
    freshnessConfig: FreshnessConfig,
    arrivalDisplayConfig: ArrivalDisplayConfig,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
    walkMinutes: Int?,
) {
    val first = rows.first()
    val arrival = first.arrival
    // Solo al pintar (texto y accesibilidad); el aviso que se crea conserva `arrival.destination` crudo.
    val destination = displayDestination(arrival.destination).ifBlank { stringResource(R.string.destination_unknown) }
    val target = if (frozenAtMs == null) {
        ArrivalDisplayFormatter.alertTarget(first, null, arrivalDisplayConfig)
            ?: rows.asSequence().drop(1).firstNotNullOfOrNull {
                ArrivalDisplayFormatter.alertTarget(first, it, arrivalDisplayConfig)
            }
    } else {
        null
    }
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
        ) {
            LineBadge(
                lineId = arrival.lineId,
                size = DesignTokens.lineBadgeChipSize,
                modifier = if (sharedOrigin == null) Modifier else Modifier.optionalSharedElement(
                    SharedKeys.line(stopId, arrival.lineId, sharedOrigin),
                ),
            )
            Text(
                text = destination,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            ArrivalEtaCell(
                row = first,
                next = rows.getOrNull(1),
                frozenAtMs = frozenAtMs,
                walkMinutes = walkMinutes,
                freshnessConfig = freshnessConfig,
                displayConfig = arrivalDisplayConfig,
                modifier = Modifier.weight(1f),
            )
            val bellEnabled = activeAlert != null || target != null
            val activeAlertDestination = activeAlert
                ?.let(::alertFilterDestination)
                ?.let(::displayDestination)
                ?.takeIf { it.isNotBlank() }
            val bellDescription = when {
                activeAlert != null && activeAlertDestination != null ->
                    stringResource(R.string.a11y_edit_alert_for_arrival, arrival.lineId, activeAlertDestination)
                activeAlert != null ->
                    stringResource(R.string.a11y_edit_alert_for_line, arrival.lineId)
                else ->
                    stringResource(R.string.a11y_alert_for_arrival, arrival.lineId, destination)
            }
            IconButton(
                enabled = bellEnabled,
                onClick = {
                    if (activeAlert != null) {
                        onOpenAlertEditor(AlertEditorRequest.Edit(activeAlert.id))
                    } else if (target != null) {
                        onOpenAlertEditor(
                            AlertEditorRequest.New(
                                stopId = stopId,
                                lineId = target.arrival.lineId,
                                destination = target.arrival.destination.ifBlank { null },
                                target = AlertArrivalTarget(
                                    arrival = target.arrival,
                                    minutes = target.minutes,
                                    earliestArrivalAtMs = ArrivalDisplayFormatter.earliestArrivalAtMs(
                                        rows = rows,
                                        target = target,
                                        config = arrivalDisplayConfig,
                                    ),
                                ),
                            ),
                        )
                    }
                },
                modifier = Modifier.size(DesignTokens.touchTargetMin),
            ) {
                Icon(
                    imageVector = if (activeAlert != null) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone,
                    contentDescription = bellDescription,
                    tint = if (activeAlert != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        rows.drop(1).forEach { row ->
            ArrivalEtaCell(
                row = row,
                next = null,
                frozenAtMs = frozenAtMs,
                freshnessConfig = freshnessConfig,
                displayConfig = arrivalDisplayConfig,
                modifier = Modifier.align(Alignment.End).padding(end = DesignTokens.touchTargetMin + DesignTokens.spacingSm),
            )
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(showBackground = true, fontScale = 1.5f)
@Composable
private fun HomeLivePreview() {
    val now = 1_700_000_000_000L
    val rule = AlertRule("a1", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now, AlertMode.ALARM)
    val a1 = Arrival("28", "32", "Ospitaleak", 26, "10:15", ArrivalSource.LIVE, now, null)
    val a2 = Arrival("5", "5", "Benta Berri", 1, "10:13", ArrivalSource.LIVE, now, null)
    val a3 = Arrival("13", "13", "Altza", 9, "10:21", ArrivalSource.SCHEDULED, now, null)
    val sample = HomeUiState(
        catalogReady = true,
        alertsLoaded = true,
        nextAlert = AlertItem(rule, ComputedAlertStatus.ACTIVE, AlertDetail.NONE, a1, 26),
        nextAlertView = ArrivalsView.Live(listOf(a1), null, now),
        nextAlertTriggerPreview = AlertTriggerPreview.Scheduled(
            triggerAtMs = now + 21 * 60_000L,
            waitMinutes = 21,
            remainingMin = 26,
        ),
        favorites = listOf(
            FavoriteStopCard(
                row = StopRow("1281", "Boulevard 15", listOf("5", "13"), starred = true),
                view = ArrivalsView.Live(listOf(a2, a3), null, now),
                arrivals = listOf(a2, a3),
                rows = listOf(ArrivalRow("r1", a2, 1), ArrivalRow("r2", a3, 9)),
            ),
        ),
    )
    BusDonostiaTheme {
        HomeContent(
            state = sample,
            onNavigate = {},
            onOpenStop = { _, _, _ -> },
            onOpenLine = {},
            onOpenSettings = {},
            onQueryChange = {},
            onRefresh = {},
            onToggleFavorite = {},
            onOpenAlertEditor = {},
            expandedKey = sample.favorites.first().key,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeEmptyPreview() {
    BusDonostiaTheme {
        HomeContent(
            state = HomeUiState(catalogReady = true, alertsLoaded = true),
            onNavigate = {},
            onOpenStop = { _, _, _ -> },
            onOpenLine = {},
            onOpenSettings = {},
            onQueryChange = {},
            onRefresh = {},
            onToggleFavorite = {},
            onOpenAlertEditor = {},
            expandedKey = null,
        )
    }
}
