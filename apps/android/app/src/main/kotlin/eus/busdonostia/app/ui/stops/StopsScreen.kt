package eus.busdonostia.app.ui.stops

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.EmptyStopsIllustration
import eus.busdonostia.app.ui.components.ErrorSignalIllustration
import eus.busdonostia.app.ui.components.FavoriteStar
import eus.busdonostia.app.ui.components.InfoBanner
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.LocalRootInsets
import eus.busdonostia.app.ui.components.MotionFilterChip
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SearchEmptyIllustration
import eus.busdonostia.app.ui.components.SearchPill
import eus.busdonostia.app.ui.components.SectionLabel
import eus.busdonostia.app.ui.components.SharedKeys
import eus.busdonostia.app.ui.components.SharedOrigins
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.components.optionalSharedElement
import eus.busdonostia.app.ui.components.topSystemChromeInsets
import eus.busdonostia.app.ui.screens.EmptyAction
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MonoClock
import kotlinx.coroutines.CancellationException

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_COARSE_LOCATION,
    Manifest.permission.ACCESS_FINE_LOCATION,
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** A02 · Paradas. [onOpenStop] recibe parada y, si la fila es parada+línea, la línea. */
@Composable
fun StopsScreen(onOpenStop: (stopId: String, lineId: String?, from: String?) -> Unit) {
    val vm = appViewModel { StopsViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result.values.any { it }
        askedOnce = true
        vm.onPermissionResult(granted)
    }
    val askLocation: () -> Unit = {
        val activity = context.findActivity()
        val canAskAgain = !askedOnce || (
            activity != null && LOCATION_PERMISSIONS.any {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            }
            )
        if (!canAskAgain) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        } else {
            launcher.launch(LOCATION_PERMISSIONS)
        }
    }

    PredictiveBackHandler(enabled = state.query.isNotBlank()) { progress ->
        try {
            progress.collect { }
            vm.onQueryChange("")
        } catch (_: CancellationException) {
        }
    }

    StopsContentView(
        state = state,
        onQueryChange = vm::onQueryChange,
        onTabChange = vm::onTabChange,
        onRefreshLocation = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (state.location == LocationState.NoPermission) askLocation() else vm.refreshLocation()
        },
        onOpenStop = onOpenStop,
        onToggleStar = vm::toggleStar,
        onAskLocation = askLocation,
        onRetryLocation = vm::refreshLocation,
    )
}

@Composable
internal fun StopsContentView(
    state: StopsUiState,
    onQueryChange: (String) -> Unit,
    onTabChange: (StopsTab) -> Unit,
    onRefreshLocation: () -> Unit,
    onOpenStop: (stopId: String, lineId: String?, from: String?) -> Unit,
    onToggleStar: (StopRow) -> Unit,
    onAskLocation: () -> Unit,
    onRetryLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rootInsets = LocalRootInsets.current
    val bottomInset = rootInsets.bottomContentWithIme
    val imeBottom = rootInsets.imeBottom
    val density = LocalDensity.current
    val topChrome = topSystemChromeInsets()
    val topSafeInset = maxOf(rootInsets.topBar, with(density) { topChrome.getTop(density).toDp() })
    var headerHeightPx by remember { mutableIntStateOf(0) }
    var searchHeightPx by remember { mutableIntStateOf(0) }
    var controlsHeightPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .padding(top = topSafeInset)
            .consumeWindowInsets(topChrome),
    ) {
        val viewportBottomPadding = imeBottom.coerceAtMost(bottomInset).coerceAtLeast(0.dp)
        val scrollBottomPadding = (bottomInset - viewportBottomPadding).coerceAtLeast(0.dp)
        val safeBandHeight = (maxHeight - bottomInset).coerceAtLeast(0.dp)
        // Con letra ampliada, la tarjeta normal deja que los nombres y destinos se ajusten en varias líneas.
        val compactViewport = safeBandHeight <= DesignTokens.alertSkeletonHeight && density.fontScale <= 1f
        val measuredTopHeight = with(density) { (headerHeightPx + searchHeightPx + controlsHeightPx).toDp() }
        val fallbackTopHeight = DesignTokens.headerMinHeight + DesignTokens.touchTargetMin + DesignTokens.spacingSm
        val topItemsHeight = if (headerHeightPx > 0 && searchHeightPx > 0) measuredTopHeight else fallbackTopHeight
        val emptyMinHeight = (safeBandHeight - topItemsHeight - DesignTokens.spacingLg).coerceAtLeast(0.dp)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = viewportBottomPadding),
            contentPadding = PaddingValues(bottom = DesignTokens.spacingLg + scrollBottomPadding),
        ) {
            item(key = "stops-header", contentType = "screen_header") {
                ScreenHeader(
                    title = stringResource(R.string.stops_title),
                    applyStatusBarPadding = false,
                    modifier = Modifier.onSizeChanged { headerHeightPx = it.height },
                ) {
                    IconButton(onClick = onRefreshLocation) {
                        Icon(
                            Icons.Filled.MyLocation,
                            contentDescription = stringResource(R.string.stops_refresh_location),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            item(key = "stops-search", contentType = "search_pill") {
                SearchPill(
                    query = state.query,
                    onQueryChange = onQueryChange,
                    placeholder = stringResource(R.string.stops_search_hint),
                    modifier = Modifier
                        .onSizeChanged { searchHeightPx = it.height }
                        .padding(horizontal = DesignTokens.spacingLg),
                )
            }
            if (state.query.isBlank()) {
                item(key = "stops-tabs", contentType = "filter_chips") {
                    TabChips(
                        selected = state.tab,
                        onSelect = onTabChange,
                        modifier = Modifier.onSizeChanged { controlsHeightPx = it.height },
                    )
                }
            } else {
                item(key = "stops-search-spacer", contentType = "spacer") {
                    Spacer(
                        Modifier
                            .onSizeChanged { controlsHeightPx = it.height }
                            .padding(top = DesignTokens.spacingSm),
                    )
                }
            }
            when (state.catalogReady) {
                null -> item(key = "stops-loading", contentType = "skeleton") { SkeletonList() }
                false -> item(key = "stops-catalog-error", contentType = "empty_state") {
                    EmptyState(
                        title = stringResource(R.string.catalog_error_title),
                        body = stringResource(R.string.catalog_error_body),
                        modifier = Modifier.heightIn(min = emptyMinHeight),
                        illustration = { ErrorSignalIllustration() },
                    )
                }
                true -> stopsListItems(
                    state = state,
                    emptyMinHeight = emptyMinHeight,
                    compactViewport = compactViewport,
                    onOpenStop = onOpenStop,
                    onStar = onToggleStar,
                    askLocation = onAskLocation,
                    retryLocation = onRetryLocation,
                    onTab = onTabChange,
                )
            }
        }
    }
}

@Composable
private fun TabChips(
    selected: StopsTab,
    onSelect: (StopsTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) {
        StopsTab.entries.forEach { tab ->
            MotionFilterChip(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                label = {
                    Text(
                        stringResource(
                            when (tab) {
                                StopsTab.NEARBY -> R.string.stops_tab_nearby
                                StopsTab.FAVORITES -> R.string.stops_tab_favorites
                                StopsTab.RECENTS -> R.string.stops_tab_recents
                            },
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                leadingIcon = {
                    Icon(
                        when (tab) {
                            StopsTab.NEARBY -> Icons.Filled.NearMe
                            StopsTab.FAVORITES -> Icons.Filled.Star
                            StopsTab.RECENTS -> Icons.Outlined.History
                        },
                        contentDescription = null,
                        modifier = Modifier.size(DesignTokens.iconSmall),
                    )
                },
            )
        }
    }
}

private fun LazyListScope.stopsListItems(
    state: StopsUiState,
    emptyMinHeight: Dp,
    compactViewport: Boolean,
    onOpenStop: (String, String?, String?) -> Unit,
    onStar: (StopRow) -> Unit,
    askLocation: () -> Unit,
    retryLocation: () -> Unit,
    onTab: (StopsTab) -> Unit,
) {
    if (state.query.isNotBlank()) {
        if (state.rows.isEmpty()) {
            item(key = "stops-search-empty", contentType = "empty_state") {
                EmptyState(
                    title = stringResource(R.string.stops_no_results_title, state.query),
                    body = stringResource(R.string.stops_no_results_body),
                    modifier = Modifier.heightIn(min = emptyMinHeight),
                    illustration = { SearchEmptyIllustration() },
                )
            }
        } else {
            section(R.string.stops_section_results)
            rows(state.rows, state, "query", compactViewport, onOpenStop, onStar)
        }
        return
    }
    when (state.tab) {
        StopsTab.NEARBY -> when (val location = state.location) {
            LocationState.Locating -> item(key = "stops-locating", contentType = "skeleton") { SkeletonList() }
            is LocationState.Located -> {
                section(R.string.stops_section_nearby, R.string.stops_by_distance)
                rows(state.rows, state, state.tab.name, compactViewport, onOpenStop, onStar)
                item(key = "nearby-footnote", contentType = "footnote") {
                    NearbyFootnote(state.coordinatesAttribution, state.walkMetersPerMin)
                }
            }
            LocationState.NoPermission, LocationState.Unavailable -> {
                item(key = "nearby-location", contentType = "info_banner") {
                    if (location == LocationState.NoPermission) {
                        LocationPrompt(askLocation)
                    } else {
                        InfoBanner(
                            visible = true,
                            text = stringResource(R.string.stops_location_unavailable),
                            warning = true,
                            modifier = Modifier.padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm),
                        ) {
                            TextButton(onClick = retryLocation, modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin)) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
                if (state.recentRows.isNotEmpty()) {
                    section(R.string.stops_tab_recents)
                    rows(state.recentRows, state, "recent", compactViewport, onOpenStop, onStar)
                }
            }
        }
        StopsTab.FAVORITES ->
            if (state.rows.isEmpty()) {
                item(key = "stops-favorites-empty", contentType = "empty_state") {
                    EmptyState(
                        title = stringResource(R.string.stops_favorites_empty_title),
                        body = stringResource(R.string.stops_favorites_empty_body),
                        actions = listOf(EmptyAction(stringResource(R.string.home_cta_nearby), primary = true) { onTab(StopsTab.NEARBY) }),
                        modifier = Modifier.heightIn(min = emptyMinHeight),
                        illustration = { EmptyStopsIllustration() },
                    )
                }
            } else {
                rows(state.rows, state, state.tab.name, compactViewport, onOpenStop, onStar)
            }
        StopsTab.RECENTS ->
            if (state.rows.isEmpty()) {
                item(key = "stops-recents-empty", contentType = "empty_state") {
                    EmptyState(
                        title = stringResource(R.string.stops_recents_empty_title),
                        body = stringResource(R.string.stops_recents_empty_body, state.recentStopsLimit),
                        actions = listOf(EmptyAction(stringResource(R.string.home_cta_nearby), primary = true) { onTab(StopsTab.NEARBY) }),
                        modifier = Modifier.heightIn(min = emptyMinHeight),
                        illustration = { EmptyStopsIllustration() },
                    )
                }
            } else {
                rows(state.rows, state, state.tab.name, compactViewport, onOpenStop, onStar)
            }
    }
}

private fun LazyListScope.section(label: Int, trailing: Int? = null) {
    item(key = "section-$label", contentType = "section_label") {
        SectionLabel(stringResource(label), trailing = trailing?.let { stringResource(it) })
    }
}

private fun LazyListScope.rows(
    rows: List<StopRow>,
    state: StopsUiState,
    originTag: String,
    compactViewport: Boolean,
    onOpenStop: (String, String?, String?) -> Unit,
    onStar: (StopRow) -> Unit,
) {
    items(rows, key = { "${it.stopId}:${it.favoriteLineId.orEmpty()}" }, contentType = { "stop_card" }) { row ->
        val origin = SharedOrigins.stopRow(originTag, row.stopId, row.favoriteLineId)
        StopCard(
            row = row,
            lineColors = state.lineColors,
            origin = origin,
            compactViewport = compactViewport,
            onClick = { onOpenStop(row.stopId, row.favoriteLineId, origin) },
            onStar = { onStar(row) },
            modifier = motionAnimateItem(),
        )
    }
}

@Composable
private fun LocationPrompt(onAllow: () -> Unit) {
    BorderedCard(
        modifier = Modifier.padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(DesignTokens.spacingLg),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
            ) {
                EmptyStopsIllustration(size = DesignTokens.headerMinHeight)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                    Text(
                        stringResource(R.string.stops_location_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.stops_location_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Button(
                onClick = onAllow,
                modifier = Modifier.fillMaxWidth().heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.stops_location_allow))
            }
        }
    }
}

@Composable
private fun NearbyFootnote(attribution: String?, walkMetersPerMin: Int) {
    Column(
        Modifier.padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingMd),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
    ) {
        Text(
            stringResource(R.string.stops_walk_estimate_note, walkMetersPerMin),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (attribution != null) {
            Text(
                stringResource(R.string.osm_attribution, attribution),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** `140 m` / `1,2 km`. */
@Composable
fun distanceText(meters: Long): String =
    if (meters < 1_000) stringResource(R.string.distance_m, meters) else stringResource(R.string.distance_km, meters / 1_000.0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StopCard(
    row: StopRow,
    lineColors: Map<String, Int>,
    origin: String,
    compactViewport: Boolean = false,
    onClick: () -> Unit,
    onStar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badgeSize = DesignTokens.lineBadgeSize * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val starDescription = if (row.favoriteLineId != null) {
        stringResource(R.string.a11y_favorite_stop_line, row.favoriteLineId, row.name)
    } else {
        stringResource(R.string.a11y_favorite_stop, row.name)
    }
    if (compactViewport) {
        BorderedCard(
            modifier = modifier.padding(horizontal = DesignTokens.spacingLg, vertical = 0.dp),
            onClick = onClick,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DesignTokens.spacingMd, vertical = DesignTokens.spacingXs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
                    ) {
                        Text(
                            text = row.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .optionalSharedElement(SharedKeys.stopTitle(row.stopId, origin)),
                        )
                        row.mainDestination?.let { dest ->
                            Text(
                                text = dest,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (row.meters != null) {
                            Text(
                                text = if (row.walkMinutes != null) {
                                    stringResource(R.string.stops_distance_walk, distanceText(row.meters), row.walkMinutes)
                                } else {
                                    distanceText(row.meters)
                                },
                                style = MonoClock,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = DesignTokens.spacingXs)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
                    ) {
                        row.lineIds.forEach { line ->
                            LineBadge(
                                lineId = line,
                                colorArgb = lineColors[line],
                                size = DesignTokens.lineBadgeChipSize,
                                modifier = Modifier.optionalSharedElement(SharedKeys.line(row.stopId, line, origin)),
                            )
                        }
                    }
                }
                FavoriteStar(
                    checked = row.starred,
                    onToggle = onStar,
                    description = starDescription,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }
    BorderedCard(
        modifier = modifier.padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingXxs),
        onClick = onClick,
    ) {
        // A card may exceed a short IME viewport: let the outer list scroll through it.
        // Keep identity and badges on their own full-width rows instead of squeezing them
        // beside distance or clipping them to force the entire card into the safe band.
        Column(
            modifier = Modifier.padding(
                start = DesignTokens.spacingLg,
                end = DesignTokens.spacingLg,
                top = DesignTokens.spacingXs,
                bottom = DesignTokens.spacingMd,
            ),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = DesignTokens.spacingSm)
                        .optionalSharedElement(SharedKeys.stopTitle(row.stopId, origin)),
                )
                FavoriteStar(
                    checked = row.starred,
                    onToggle = onStar,
                    description = starDescription,
                )
            }
            row.mainDestination?.let { dest ->
                Text(
                    text = dest,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = DesignTokens.spacingXs),
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.spacingXs),
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXxs),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXxs),
            ) {
                row.lineIds.forEach { line ->
                    LineBadge(
                        lineId = line,
                        colorArgb = lineColors[line],
                        size = badgeSize,
                        modifier = Modifier.optionalSharedElement(SharedKeys.line(row.stopId, line, origin)),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.spacingXs),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (row.meters != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(DesignTokens.cornerRadiusPill),
                    ) {
                        Text(
                            text = if (row.walkMinutes != null) {
                                stringResource(R.string.stops_distance_walk, distanceText(row.meters), row.walkMinutes)
                            } else {
                                distanceText(row.meters)
                            },
                            style = MonoClock,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = DesignTokens.spacingSm, vertical = DesignTokens.spacingXs),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = DesignTokens.spacingXs),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(showBackground = true, fontScale = 1.5f)
@Composable
private fun StopsNearbyPreview() {
    val state = StopsUiState(
        catalogReady = true,
        tab = StopsTab.NEARBY,
        location = LocationState.Located(43.32, -1.98),
        rows = listOf(
            StopRow("1281", "Boulevard 15", listOf("5", "28", "13"), meters = 140, walkMinutes = 2, mainDestination = "Hacia Ospitaleak", starred = true),
            StopRow("340", "Pío Baroja 10", listOf("16", "24"), meters = 420, walkMinutes = 5, mainDestination = "Hacia Centro", starred = false),
        ),
    )
    BusDonostiaTheme {
        StopsContentView(
            state = state,
            onQueryChange = {},
            onTabChange = {},
            onRefreshLocation = {},
            onOpenStop = { _, _, _ -> },
            onToggleStar = {},
            onAskLocation = {},
            onRetryLocation = {},
        )
    }
}
