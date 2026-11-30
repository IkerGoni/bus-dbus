package eus.busdonostia.app.ui.stopdetail

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.normalizeLine
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.appSavedStateViewModel
import eus.busdonostia.app.ui.alerts.AlertArrivalTarget
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.components.AccentRailCard
import eus.busdonostia.app.ui.components.ArrivalDisplayFormatter
import eus.busdonostia.app.ui.components.ArrivalEtaCell
import eus.busdonostia.app.ui.components.BrandPullToRefreshBox
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.EmptyStopsIllustration
import eus.busdonostia.app.ui.components.ErrorSignalIllustration
import eus.busdonostia.app.ui.components.FavoriteStar
import eus.busdonostia.app.ui.components.InfoBanner
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.TransitSelectableChip
import eus.busdonostia.app.ui.components.NoServiceIllustration
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SectionLabel
import eus.busdonostia.app.ui.components.SharedKeys
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.SkeletonVariant
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.components.lineColor
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.components.optionalSharedElement
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.screens.EmptyAction
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors

/** A05 · Detalle de parada. Sondea `tiemposParada` cada `pollIntervalSec` mientras está visible. */
@Composable
fun StopDetailScreen(
    stopId: String,
    highlightLine: String?,
    sharedOrigin: String?,
    onBack: () -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
) {
    val vm = appSavedStateViewModel(key = "stop:$stopId") { app, savedState ->
        StopDetailViewModel(app, savedState.get<String>("stopId") ?: stopId, savedState.get<String>("line") ?: highlightLine)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.pollWhileVisible() }
    }
    val context = LocalContext.current
    val unnamedStop = stringResource(R.string.stop_unnamed)
    val directions: Intent? = remember(state.lat, state.lon, state.name) {
        val lat = state.lat
        val lon = state.lon
        if (lat == null || lon == null) return@remember null
        val label = Uri.encode(state.name?.takeIf { it.isNotBlank() } ?: unnamedStop)
        Intent(Intent.ACTION_VIEW, "geo:$lat,$lon?q=$lat,$lon($label)".toUri())
            .takeIf { it.resolveActivity(context.packageManager) != null }
    }

    StopDetailContent(
        state = state,
        highlightLine = highlightLine,
        sharedOrigin = sharedOrigin,
        hasDirections = directions != null,
        onBack = onBack,
        onOpenDirections = { directions?.let { context.startActivity(it) } },
        onToggleStopStar = vm::toggleStopStar,
        onSelectLine = vm::selectLine,
        onRefresh = vm::refresh,
        onOpenAlertEditor = onOpenAlertEditor,
    )
}

@Composable
internal fun StopDetailContent(
    state: StopDetailUiState,
    highlightLine: String?,
    sharedOrigin: String?,
    hasDirections: Boolean,
    onBack: () -> Unit,
    onOpenDirections: () -> Unit,
    onToggleStopStar: () -> Unit,
    onSelectLine: (String?) -> Unit,
    onRefresh: () -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stopId = state.stopId

    Column(modifier.fillMaxSize()) {
        ScreenChrome {
            ScreenHeader(
                title = state.name.orEmpty(),
                titleMaxLines = 2,
                titleModifier = if (sharedOrigin != null) {
                    Modifier.optionalSharedElement(SharedKeys.stopTitle(stopId, sharedOrigin))
                } else {
                    Modifier
                },
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            ) {
                if (hasDirections) {
                    IconButton(onClick = onOpenDirections, modifier = Modifier.size(DesignTokens.touchTargetMin)) {
                        Icon(Icons.Filled.Directions, contentDescription = stringResource(R.string.stop_directions))
                    }
                }
                val name = state.name
                if (!state.notFound && name != null) {
                    FavoriteStar(
                        checked = state.starred,
                        onToggle = onToggleStopStar,
                        description = stringResource(R.string.a11y_favorite_stop, name),
                    )
                }
            }
        }

        if (state.notFound) {
            Box(Modifier.weight(1f)) {
                EmptyState(
                    title = stringResource(R.string.stop_not_found_title),
                    body = stringResource(R.string.stop_not_found_body),
                    actions = listOf(EmptyAction(stringResource(R.string.back), primary = true, onClick = onBack)),
                    illustration = { ErrorSignalIllustration() },
                )
            }
        } else {
            LineChips(stopId, state, highlightLine, sharedOrigin, onSelectLine)
            Box(Modifier.weight(1f)) {
                Arrivals(
                    state = state,
                    onRetry = onRefresh,
                    onSelectLine = onSelectLine,
                    onOpenAlertEditor = onOpenAlertEditor,
                )
            }
        }
    }
}

@Composable
private fun LineChips(
    stopId: String,
    state: StopDetailUiState,
    highlightLine: String?,
    sharedOrigin: String?,
    onSelect: (String?) -> Unit,
) {
    if (state.lineIds.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingXs),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) {
        TransitSelectableChip(
            selected = state.selectedLine == null,
            onClick = { onSelect(null) },
            label = { Text(stringResource(R.string.filter_all), maxLines = 1, softWrap = false) },
        )
        state.lineIds.forEach { line ->
            val sharedKey = if (sharedOrigin != null && line == highlightLine) {
                SharedKeys.line(stopId, line, sharedOrigin)
            } else {
                null
            }
            TransitSelectableChip(
                selected = state.selectedLine == line,
                lineFilter = true,
                onClick = { onSelect(if (state.selectedLine == line) null else line) },
                label = {
                    LineBadge(
                        lineId = line,
                        size = DesignTokens.lineBadgeChipSize,
                        modifier = if (sharedKey != null) Modifier.optionalSharedElement(sharedKey) else Modifier,
                    )
                },
            )
        }
    }
}

@Composable
private fun Arrivals(
    state: StopDetailUiState,
    onRetry: () -> Unit,
    onSelectLine: (String?) -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
) {
    val bottomDockInset = LocalBottomDockInset.current
    BrandPullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRetry,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom = bottomDockInset)),
            contentPadding = PaddingValues(bottom = DesignTokens.spacingLg + bottomDockInset),
        ) {
            stopDetailItems(state, onRetry, onSelectLine, onOpenAlertEditor)
        }
    }
}

private fun LazyListScope.stopDetailItems(
    state: StopDetailUiState,
    onRetry: () -> Unit,
    onSelectLine: (String?) -> Unit,
    onOpenAlertEditor: (AlertEditorRequest) -> Unit,
) {
    val stopId = state.stopId
    val displayCfg = state.arrivalDisplayConfig
    val openArrivalBell: (ArrivalRow) -> Unit = { target ->
        val activeAlert = state.activeAlertsByLine[normalizeLine(target.arrival.lineId)]
        if (activeAlert != null) {
            onOpenAlertEditor(AlertEditorRequest.Edit(activeAlert.id))
        } else {
            onOpenAlertEditor(
                AlertEditorRequest.New(
                    stopId = stopId,
                    lineId = target.arrival.lineId,
                    destination = target.arrival.destination.ifBlank { null },
                    target = AlertArrivalTarget(
                        arrival = target.arrival,
                        minutes = target.minutes,
                        earliestArrivalAtMs = ArrivalDisplayFormatter.earliestArrivalAtMs(state.rows, target, displayCfg),
                    ),
                ),
            )
        }
    }

    item(key = "stop-arrivals-header", contentType = "arrival_header") {
        ArrivalsHeader(state, onRetry = onRetry)
    }
    item(key = "stop-arrivals-status", contentType = "arrivals_status") {
        ArrivalsStatus(
            view = state.view,
            onCreateAlert = { onOpenAlertEditor(AlertEditorRequest.New(stopId = stopId)) },
        )
    }
    if (state.showsArrivals) {
        if (state.rows.isEmpty()) {
            val selectedLine = state.selectedLine
            item(key = "stop-line-empty", contentType = "status_message") {
                StatusMessage(
                    illustration = { EmptyStopsIllustration() },
                    title = stringResource(R.string.stop_line_empty, selectedLine.orEmpty()),
                    body = null,
                    tonalAction = selectedLine?.let { line ->
                        stringResource(R.string.stop_filtered_empty_alert) to {
                            onOpenAlertEditor(AlertEditorRequest.New(stopId = stopId, lineId = line))
                        }
                    },
                    textAction = if (selectedLine != null) {
                        stringResource(R.string.stop_filtered_empty_show_all) to { onSelectLine(null) }
                    } else {
                        null
                    },
                )
            }
        } else {
            val hero = state.rows.first()
            val nextRows = state.rows.mapIndexed { index, row ->
                val following = state.rows.asSequence().drop(index + 1)
                    .filter { ArrivalDisplayFormatter.sameDirection(row.arrival, it.arrival) }
                val next = following.firstOrNull()
                val eligibleNext = following.firstOrNull { ArrivalDisplayFormatter.alertTarget(row, it, displayCfg) == it }
                val target = ArrivalDisplayFormatter.alertTarget(row, eligibleNext, displayCfg).takeIf { state.frozenAtMs == null }
                Triple(row, if (target == row) next else target ?: next, target)
            }
            val (_, heroNext, heroTarget) = nextRows.first()
            val heroActiveAlert = state.activeAlertsByLine[normalizeLine(hero.arrival.lineId)]
            item(key = "hero-${hero.key}", contentType = "hero_arrival") {
                NextBusHeroBoard(
                    row = hero,
                    next = heroNext,
                    frozenAtMs = state.frozenAtMs,
                    walkMinutes = state.walkMinutes,
                    hasActiveAlert = heroActiveAlert != null,
                    freshnessConfig = state.freshnessConfig,
                    arrivalDisplayConfig = displayCfg,
                    onBell = when {
                        heroActiveAlert != null -> { { onOpenAlertEditor(AlertEditorRequest.Edit(heroActiveAlert.id)) } }
                        heroTarget != null -> { { openArrivalBell(heroTarget) } }
                        else -> null
                    },
                    modifier = Modifier.padding(
                        horizontal = DesignTokens.spacingLg,
                        vertical = DesignTokens.spacingXs,
                    ),
                )
            }
            val following = nextRows.drop(1)
            if (following.isNotEmpty()) {
                item(key = "following-label", contentType = "section_label") {
                    SectionLabel(stringResource(R.string.stop_following_arrivals))
                }
                items(following, key = { it.first.key }, contentType = { "arrival_row" }) { (row, next, target) ->
                    val rowActiveAlert = state.activeAlertsByLine[normalizeLine(row.arrival.lineId)]
                    Column(modifier = motionAnimateItem()) {
                        ArrivalLine(
                            row = row,
                            next = next,
                            frozenAtMs = state.frozenAtMs,
                            walkMinutes = state.walkMinutes.takeIf {
                                state.rows.first { candidate ->
                                    ArrivalDisplayFormatter.sameDirection(candidate.arrival, row.arrival)
                                } == row
                            },
                            hasActiveAlert = rowActiveAlert != null,
                            freshnessConfig = state.freshnessConfig,
                            arrivalDisplayConfig = displayCfg,
                            onBell = when {
                                rowActiveAlert != null -> { { onOpenAlertEditor(AlertEditorRequest.Edit(rowActiveAlert.id)) } }
                                target != null -> { { openArrivalBell(target) } }
                                else -> null
                            },
                        )
                        HorizontalDivider(
                            Modifier.padding(start = DesignTokens.arrivalDividerInset),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
    val attribution = state.coordinatesAttribution
    if (state.lat != null && attribution != null) {
        item(key = "stop-attribution", contentType = "attribution") {
            Text(
                stringResource(R.string.osm_attribution, attribution),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingMd),
            )
        }
    }
}

/** `Live` y `STALE` traen filas; `NO_SERVICE`, `Empty` y `Error` no. */
private val StopDetailUiState.showsArrivals: Boolean
    get() = when (val current = view) {
        ArrivalsView.Loading, ArrivalsView.Error, is ArrivalsView.Empty -> false
        is ArrivalsView.Live -> true
        is ArrivalsView.Degraded -> current.reason == DegradedReason.STALE
    }

@Composable
private fun ArrivalsHeader(state: StopDetailUiState, onRetry: () -> Unit) {
    val view = state.view
    val stale = (view as? ArrivalsView.Degraded)?.takeIf { it.reason == DegradedReason.STALE }
    val warning = state.frozenAtMs != null || stale != null || view == ArrivalsView.Error
    val lastUpdatedMs = state.frozenAtMs ?: stale?.fetchedAtMs ?: state.lastUpdatedMs
        ?: (view as? ArrivalsView.Live)?.fetchedAtMs
    val diagnostic = when {
        lastUpdatedMs != null -> stringResource(
            if (warning) R.string.stop_diagnostic_stale else R.string.stop_diagnostic_updated,
            clockOf(lastUpdatedMs),
        )
        warning -> stringResource(R.string.stop_diagnostic_error)
        else -> null
    }
    Row(
        modifier = Modifier.padding(end = DesignTokens.spacingSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            SectionLabel(stringResource(R.string.stop_next_arrivals))
            Box(
                modifier = Modifier
                    .height(DesignTokens.stopDiagnosticHeight)
                    .padding(horizontal = DesignTokens.spacingLg),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (diagnostic != null) {
                    Text(
                        text = diagnostic,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (warning) LocalStatusColors.current.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        when {
            state.refreshing -> Box(Modifier.size(DesignTokens.touchTargetMin), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    Modifier.size(DesignTokens.progressIndicatorSize),
                    strokeWidth = DesignTokens.progressIndicatorStroke,
                )
            }
            warning -> TextButton(
                onClick = onRetry,
                modifier = Modifier.height(DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.retry), maxLines = 1)
            }
            else -> IconButton(onClick = onRetry, modifier = Modifier.size(DesignTokens.touchTargetMin)) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
            }
        }
    }
}

@Composable
internal fun NextBusHeroBoard(
    row: ArrivalRow,
    next: ArrivalRow? = null,
    frozenAtMs: Long? = null,
    onBell: (() -> Unit)?,
    modifier: Modifier = Modifier,
    walkMinutes: Int? = null,
    hasActiveAlert: Boolean = false,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
) {
    AccentRailCard(accentColor = lineColor(row.arrival.lineId), modifier = modifier) {
        Column(Modifier.padding(vertical = DesignTokens.spacingSm)) {
            SectionLabel(stringResource(R.string.stop_next_bus))
            ArrivalLine(
                row = row,
                next = next,
                frozenAtMs = frozenAtMs,
                onBell = onBell,
                hero = true,
                walkMinutes = walkMinutes,
                hasActiveAlert = hasActiveAlert,
                freshnessConfig = freshnessConfig,
                arrivalDisplayConfig = arrivalDisplayConfig,
            )
        }
    }
}

/**
 * Aviso de Dbus, carga, vacío, sin servicio o error.
 * Todas las ramas con múltiples elementos se envuelven en un `Column` para evitar solapamiento en `AnimatedContent`.
 */
@Composable
internal fun ArrivalsStatus(
    view: ArrivalsView,
    modifier: Modifier = Modifier,
    onCreateAlert: (() -> Unit)? = null,
) {
    val motion = rememberEffectiveMotionTokens()
    AnimatedContent(
        targetState = view,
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
    ) { currentView ->
        when (currentView) {
            ArrivalsView.Loading -> Column {
                SkeletonList(rows = 1, variant = SkeletonVariant.HERO)
                SkeletonList(rows = 3, variant = SkeletonVariant.ARRIVAL_ROW)
            }
            is ArrivalsView.Empty -> Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                NoticeBanner(currentView.notice)
                StatusMessage(
                    illustration = { EmptyStopsIllustration() },
                    title = stringResource(R.string.stop_empty_title),
                    body = null,
                )
            }
            is ArrivalsView.Live -> NoticeBanner(currentView.notice)
            is ArrivalsView.Degraded -> when (currentView.reason) {
                DegradedReason.NO_SERVICE -> StatusMessage(
                    illustration = { NoServiceIllustration() },
                    title = stringResource(R.string.stop_no_service_title),
                    body = currentView.notice ?: stringResource(R.string.stop_no_service_body),
                    action = onCreateAlert?.let { stringResource(R.string.stop_create_alert) to it },
                )
                DegradedReason.STALE -> NoticeBanner(currentView.notice)
            }
            ArrivalsView.Error -> Unit
        }
    }
}

/** `avisos` de Dbus: visibles también cuando hay datos. */
@Composable
private fun NoticeBanner(text: String?) {
    if (text == null) return
    InfoBanner(
        visible = true,
        text = stringResource(R.string.stop_notice, text),
        warning = true,
        modifier = Modifier.padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingXs),
    )
}

@Composable
private fun ArrivalLine(
    row: ArrivalRow,
    next: ArrivalRow?,
    frozenAtMs: Long?,
    onBell: (() -> Unit)?,
    hero: Boolean = false,
    walkMinutes: Int? = null,
    hasActiveAlert: Boolean = false,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
) {
    val arrival = row.arrival
    val destination = arrival.destination.ifBlank { stringResource(R.string.destination_unknown) }
    Row(
        modifier = Modifier
            .then(if (hero) Modifier.testTag("first-arrival-row") else Modifier)
            .fillMaxWidth()
            .heightIn(min = DesignTokens.arrivalRowMinHeight)
            .padding(
                start = DesignTokens.spacingLg,
                end = DesignTokens.spacingXs,
                top = DesignTokens.spacingXs,
                bottom = DesignTokens.spacingXs,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) {
        if (hero) LineBadge(arrival.lineId, size = DesignTokens.lineBadgeLarge) else LineBadge(arrival.lineId)
        Text(
            text = destination,
            style = if (hero) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ArrivalEtaCell(
            row = row,
            next = next,
            frozenAtMs = frozenAtMs,
            walkMinutes = walkMinutes,
            freshnessConfig = freshnessConfig,
            displayConfig = arrivalDisplayConfig,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = { onBell?.invoke() },
            enabled = onBell != null,
            modifier = Modifier.size(DesignTokens.touchTargetMin),
        ) {
            Icon(
                imageVector = if (hasActiveAlert) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationAdd,
                contentDescription = stringResource(
                    if (hasActiveAlert) R.string.a11y_edit_alert_for_arrival else R.string.a11y_alert_for_arrival,
                    arrival.lineId,
                    destination,
                ),
                tint = if (hasActiveAlert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusMessage(
    illustration: @Composable () -> Unit,
    title: String,
    body: String?,
    action: Pair<String, () -> Unit>? = null,
    tonalAction: Pair<String, () -> Unit>? = null,
    textAction: Pair<String, () -> Unit>? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = DesignTokens.spacingXl,
                vertical = DesignTokens.stateMessageVerticalPadding,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) {
        illustration()
        Spacer(Modifier.size(DesignTokens.spacingXs))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        if (body != null) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Button(
                onClick = action.second,
                modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(action.first)
            }
        }
        if (tonalAction != null) {
            FilledTonalButton(
                onClick = tonalAction.second,
                modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(tonalAction.first)
            }
        }
        if (textAction != null) {
            TextButton(
                onClick = textAction.second,
                modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(textAction.first)
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(showBackground = true, fontScale = 1.5f)
@Composable
private fun StopDetailLivePreview() {
    val now = 1_700_000_000_000L
    val a1 = Arrival("28", "32", "Ospitaleak", 2, "10:14", ArrivalSource.LIVE, now, null)
    val a2 = Arrival("5", "5", "Benta Berri", 7, "10:19", ArrivalSource.LIVE, now, null)
    val a3 = Arrival("26", "26", "Martutene", 14, "10:26", ArrivalSource.SCHEDULED, now, null)
    val state = StopDetailUiState(
        stopId = "1281",
        name = "Boulevard 15",
        lat = 43.32,
        lon = -1.98,
        lineIds = listOf("5", "26", "28"),
        view = ArrivalsView.Live(listOf(a1, a2, a3), null, now),
        rows = listOf(ArrivalRow("1", a1, 2), ArrivalRow("2", a2, 7), ArrivalRow("3", a3, 14)),
        starred = true,
    )
    BusDonostiaTheme {
        StopDetailContent(
            state = state,
            highlightLine = null,
            sharedOrigin = null,
            hasDirections = true,
            onBack = {},
            onOpenDirections = {},
            onToggleStopStar = {},
            onSelectLine = {},
            onRefresh = {},
            onOpenAlertEditor = {},
        )
    }
}
