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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.NextAlertSource
import eus.busdonostia.app.domain.nextAlertSource
import eus.busdonostia.app.domain.remainingMinutes
import eus.busdonostia.app.ui.Destination
import eus.busdonostia.app.ui.alerts.AlertEditorSheet
import eus.busdonostia.app.ui.alerts.alertDestination
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.AccentRailCard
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
import eus.busdonostia.app.ui.components.lineColor
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.components.optionalSharedElement
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.screens.EmptyAction
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.stops.StopRow
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A01 · Inicio: próximo aviso, paradas favoritas en vivo y búsqueda universal (paradas y líneas). */
@Composable
fun HomeScreen(
    onNavigate: (Destination) -> Unit,
    onOpenStop: (stopId: String, lineId: String?, from: String?) -> Unit,
    onOpenLine: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm = appViewModel { HomeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var expansionInitialized by rememberSaveable { mutableStateOf(false) }
    val expandedCard = state.favorites.firstOrNull { it.key == expandedKey }
    val expandedStopId = expandedCard?.row?.stopId?.takeIf { state.query.isBlank() }
    val favorites = state.favorites
    LaunchedEffect(expansionInitialized, favorites.size) {
        if (!expansionInitialized && favorites.isNotEmpty()) {
            if (favorites.size <= DEFAULT_EXPANDED_FAVORITES_MAX) expandedKey = favorites.first().key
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
    var quickAlert by remember { mutableStateOf<FavoriteQuickAlert?>(null) }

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
        expandedKey = expandedKey,
        onToggleFavorite = { key ->
            expansionInitialized = true
            expandedKey = key.takeUnless { it == expandedKey }
        },
        onRefresh = { vm.refresh(expandedStopId) },
        onQuickAlert = { quickAlert = it },
        expandedWalkMinutes = expandedWalkMinutes,
    )

    quickAlert?.let { request ->
        val target = request.target
        val arrival = target.arrival
        AlertEditorSheet(
            stopId = request.stopId,
            lineId = arrival.lineId,
            destination = arrival.destination.ifBlank { null },
            arrivalAtMs = ArrivalDisplayFormatter.arrivalAtMs(arrival),
            arrivalMinutes = target.minutes,
            onDismiss = { quickAlert = null },
            earliestArrivalAtMs = request.earliestArrivalAtMs,
        )
    }
}

internal data class FavoriteQuickAlert(
    val stopId: String,
    val target: ArrivalRow,
    val earliestArrivalAtMs: Long?,
)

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
    onQuickAlert: (FavoriteQuickAlert) -> Unit,
    modifier: Modifier = Modifier,
    expandedWalkMinutes: Int? = null,
) {
    val bottomDockInset = LocalBottomDockInset.current

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenChrome {
                ScreenHeader(title = stringResource(R.string.app_name)) {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_open))
                    }
                }
                SearchPill(
                    query = state.query,
                    onQueryChange = onQueryChange,
                    placeholder = stringResource(R.string.home_search_hint),
                    modifier = Modifier.padding(horizontal = DesignTokens.spacingLg),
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
                state.isEmpty -> EmptyState(
                    title = stringResource(R.string.home_empty_title),
                    body = stringResource(R.string.home_empty_body),
                    actions = listOf(
                        EmptyAction(stringResource(R.string.home_cta_nearby), primary = true) { onNavigate(Destination.STOPS) },
                        EmptyAction(stringResource(R.string.home_cta_lines), primary = false) { onNavigate(Destination.LINES) },
                    ),
                    modifier = Modifier.padding(bottom = bottomDockInset),
                    illustration = { EmptyStopsIllustration() },
                )
                else -> BrandPullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom = bottomDockInset)),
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
                            item(key = "next", contentType = "next_alert") {
                                NextAlertCard(
                                    item = next,
                                    view = state.nextAlertView,
                                    frozenAtMs = state.nextAlertFrozenAtMs,
                                    onOpen = { onOpenStop(next.rule.stopId, next.rule.lineId, SharedOrigins.NEXT_ALERT) },
                                )
                            }
                        }
                        favorites(state.favorites, expandedKey, expandedWalkMinutes, onToggleFavorite, onOpenStop, onQuickAlert, onRefresh)
                    }
                }
            }
        }
    }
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
                        text = stop.desc,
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
                        text = line.destinations.joinToString(" · "),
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

/** Resumen del próximo aviso activo encima de las favoritas. */
@Composable
private fun NextAlertCard(
    item: AlertItem,
    view: ArrivalsView?,
    frozenAtMs: Long?,
    onOpen: () -> Unit,
) {
    val rule = item.rule
    val arrival = item.nextArrival
    AccentRailCard(accentColor = lineColor(rule.lineId), onClick = onOpen) {
        Row(
            modifier = Modifier.padding(DesignTokens.spacingLg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            LineBadge(
                lineId = rule.lineId,
                size = DesignTokens.lineBadgeMinWidth,
                modifier = Modifier.optionalSharedElement(
                    SharedKeys.line(rule.stopId, rule.lineId, SharedOrigins.NEXT_ALERT),
                ),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                Text(
                    text = alertDestination(rule),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = rule.stopName.ifBlank { stringResource(R.string.stop_unnamed) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.optionalSharedElement(SharedKeys.stopTitle(rule.stopId, SharedOrigins.NEXT_ALERT)),
                )
                Text(
                    text = nextAlertSourceText(item, view),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (arrival != null && item.remainingMin != null) {
                val minutes = frozenAtMs?.let { remainingMinutes(arrival, it) } ?: item.remainingMin
                ArrivalEtaCell(
                    ArrivalRow(rule.id, arrival, minutes),
                    next = null,
                    frozenAtMs = frozenAtMs,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

/** La antelación del aviso o el estado de servicio de su parada. */
@Composable
private fun nextAlertSourceText(item: AlertItem, view: ArrivalsView?): String {
    val ahead = stringResource(R.string.alert_ahead_short, item.rule.minutesAhead)
    return when (val source = nextAlertSource(item, view)) {
        is NextAlertSource.Known -> ahead
        NextAlertSource.Waiting -> ahead
        NextAlertSource.FeedError -> stringResource(R.string.alert_feed_error)
        NextAlertSource.NoService -> stringResource(R.string.alert_feed_no_service)
        NextAlertSource.NoArrivals -> stringResource(R.string.home_next_no_arrivals, ahead)
    }
}

private fun LazyListScope.favorites(
    favorites: List<FavoriteStopCard>,
    expandedKey: String?,
    expandedWalkMinutes: Int?,
    onToggleFavorite: (String) -> Unit,
    onOpenStop: (String, String?, String?) -> Unit,
    onQuickAlert: (FavoriteQuickAlert) -> Unit,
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
            expanded = expandedKey == card.key,
            walkMinutes = expandedWalkMinutes.takeIf { expandedKey == card.key },
            onToggle = { onToggleFavorite(card.key) },
            onOpen = { onOpenStop(card.row.stopId, card.row.favoriteLineId, card.key) },
            onQuickAlert = onQuickAlert,
            onRetry = onRetry,
            modifier = motionAnimateItem(),
        )
    }
}

@Composable
private fun FavoriteCard(
    card: FavoriteStopCard,
    expanded: Boolean,
    walkMinutes: Int?,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onQuickAlert: (FavoriteQuickAlert) -> Unit,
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
                text = row.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.optionalSharedElement(SharedKeys.stopTitle(row.stopId, card.key)),
            )
        },
    ) { footerModifier ->
        FavoriteArrivals(card = card, onRetry = onRetry, onQuickAlert = onQuickAlert, walkMinutes = walkMinutes)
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
    onQuickAlert: (FavoriteQuickAlert) -> Unit = {},
    modifier: Modifier = Modifier,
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
                                onQuickAlert = onQuickAlert,
                                walkMinutes = walkMinutes,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteDepartureGroup(
    rows: List<ArrivalRow>,
    frozenAtMs: Long?,
    sharedOrigin: String?,
    stopId: String,
    onQuickAlert: (FavoriteQuickAlert) -> Unit,
    walkMinutes: Int?,
) {
    val first = rows.first()
    val arrival = first.arrival
    val destination = arrival.destination.ifBlank { stringResource(R.string.destination_unknown) }
    val target = if (frozenAtMs == null) {
        ArrivalDisplayFormatter.alertTarget(first, null)
            ?: rows.asSequence().drop(1).firstNotNullOfOrNull { ArrivalDisplayFormatter.alertTarget(first, it) }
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
                modifier = Modifier.weight(1f),
            )
            IconButton(
                enabled = target != null,
                onClick = {
                    if (target != null) {
                        onQuickAlert(FavoriteQuickAlert(stopId, target, ArrivalDisplayFormatter.earliestArrivalAtMs(rows, target)))
                    }
                },
                modifier = Modifier.size(DesignTokens.touchTargetMin),
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsNone,
                    contentDescription = stringResource(R.string.a11y_alert_for_arrival, arrival.lineId, destination),
                )
            }
        }
        rows.drop(1).forEach { row ->
            ArrivalEtaCell(
                row = row,
                next = null,
                frozenAtMs = frozenAtMs,
                modifier = Modifier.align(Alignment.End).padding(end = DesignTokens.touchTargetMin + DesignTokens.spacingSm),
            )
        }
    }
}

private const val DEFAULT_EXPANDED_FAVORITES_MAX = 3

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(showBackground = true, fontScale = 1.5f)
@Composable
private fun HomeLivePreview() {
    val now = 1_700_000_000_000L
    val rule = AlertRule("a1", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now, AlertMode.ALARM)
    val a1 = Arrival("28", "32", "Ospitaleak", 3, "10:15", ArrivalSource.LIVE, now, null)
    val a2 = Arrival("5", "5", "Benta Berri", 1, "10:13", ArrivalSource.LIVE, now, null)
    val a3 = Arrival("13", "13", "Altza", 9, "10:21", ArrivalSource.SCHEDULED, now, null)
    val sample = HomeUiState(
        catalogReady = true,
        alertsLoaded = true,
        nextAlert = AlertItem(rule, ComputedAlertStatus.TRIGGERED, AlertDetail.NONE, a1, 3),
        nextAlertView = ArrivalsView.Live(listOf(a1), null, now),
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
            onQuickAlert = {},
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
            onQuickAlert = {},
            expandedKey = null,
        )
    }
}
