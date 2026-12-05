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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalDisplayConfig
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.FreshnessConfig
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.inapp.liveAvailableFetchedAtMs
import eus.busdonostia.app.domain.usableNamedDestination
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.alerts.AlertArrivalTarget
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.appSavedStateViewModel
import eus.busdonostia.app.ui.components.ArrivalDisplayFormatter
import eus.busdonostia.app.ui.components.BrandPullToRefreshBox
import eus.busdonostia.app.ui.components.EmptyStopsIllustration
import eus.busdonostia.app.ui.components.ErrorSignalIllustration
import eus.busdonostia.app.ui.components.FavoriteStar
import eus.busdonostia.app.ui.components.InfoBanner
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.NoServiceIllustration
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SharedKeys
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.SkeletonVariant
import eus.busdonostia.app.ui.components.TabularEtaCounter
import eus.busdonostia.app.ui.components.TransitSelectableChip
import eus.busdonostia.app.ui.components.arrivalMinutesText
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.components.optionalSharedElement
import eus.busdonostia.app.ui.components.pressScale
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.screens.EmptyAction
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.theme.ArrivalActionable
import eus.busdonostia.app.ui.theme.ArrivalClock
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import eus.busdonostia.app.ui.theme.MonoClock

/** Anillo de selección de los filtros de línea de esta pantalla (P1-5). */
private val LineFilterRing = 2.dp

/** Separación óptica entre el badge y su anillo de selección. */
private val LineFilterRingGap = 2.dp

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
    val visibleLiveFetchedAtMs = if (!state.notFound) {
        liveAvailableFetchedAtMs(state.view, state.rows.isNotEmpty())
    } else {
        null
    }
    LaunchedEffect(visibleLiveFetchedAtMs, lifecycleOwner) {
        val fetchedAtMs = visibleLiveFetchedAtMs ?: return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            (context.applicationContext as? BusDonostiaApp)?.container?.recordVisibleArrivals(fetchedAtMs)
        }
    }
    val unnamedStop = stringResource(R.string.stop_unnamed)
    val directions: Intent? = remember(state.lat, state.lon, state.name) {
        val lat = state.lat
        val lon = state.lon
        if (lat == null || lon == null) return@remember null
        val displayName = state.name?.let(::displayDestination)?.takeIf { it.isNotBlank() }
        val label = Uri.encode(displayName ?: unnamedStop)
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
    val stopDisplayName = state.name?.let(::displayDestination)

    Column(modifier.fillMaxSize()) {
        ScreenChrome {
            ScreenHeader(
                title = stopDisplayName.orEmpty(),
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
                if (!state.notFound && stopDisplayName != null) {
                    FavoriteStar(
                        checked = state.starred,
                        onToggle = onToggleStopStar,
                        description = stringResource(R.string.a11y_favorite_stop, stopDisplayName),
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

/** Filtros de línea. Con una sola línea no hay nada que filtrar: se ocultan (P1-5). */
@Composable
private fun LineChips(
    stopId: String,
    state: StopDetailUiState,
    highlightLine: String?,
    sharedOrigin: String?,
    onSelect: (String?) -> Unit,
) {
    if (!shouldShowLineFilters(state.lineIds)) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingXs),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
        verticalAlignment = Alignment.CenterVertically,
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
            LineFilterBadge(
                selected = state.selectedLine == line,
                onClick = { onSelect(if (state.selectedLine == line) null else line) },
                lineId = line,
                badgeModifier = if (sharedKey != null) Modifier.optionalSharedElement(sharedKey) else Modifier,
            )
        }
    }
}

/**
 * Filtro de línea con el badge como única caja (P1-5): sin contenedor de chip debajo para evitar
 * doble caja; la selección se marca con un anillo de 2 dp alrededor del badge y los no
 * seleccionados conservan su contraste sin atenuarse.
 */
@Composable
private fun LineFilterBadge(
    selected: Boolean,
    onClick: () -> Unit,
    lineId: String,
    modifier: Modifier = Modifier,
    badgeModifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val ringShape = RoundedCornerShape(DesignTokens.cornerRadiusBanner)
    val ringColor = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .sizeIn(minWidth = DesignTokens.touchTargetMin, minHeight = DesignTokens.touchTargetMin)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .pressScale(interactionSource),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .then(if (selected) Modifier.border(LineFilterRing, ringColor, ringShape) else Modifier)
                .padding(LineFilterRing + LineFilterRingGap),
            contentAlignment = Alignment.Center,
        ) {
            LineBadge(
                lineId = lineId,
                size = DesignTokens.lineBadgeSize,
                modifier = badgeModifier,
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
        val activeAlert = activeAlertForArrival(state.activeAlertsByLine, target.arrival)
        if (activeAlert != null) {
            onOpenAlertEditor(AlertEditorRequest.Edit(activeAlert.id))
        } else {
            onOpenAlertEditor(
                AlertEditorRequest.New(
                    stopId = stopId,
                    lineId = target.arrival.lineId,
                    // Conserva el destino crudo utilizable de la API para el emparejamiento del aviso.
                    destination = usableNamedDestination(target.arrival.destination),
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
                    title = if (selectedLine != null) {
                        stringResource(R.string.stop_line_empty, selectedLine)
                    } else {
                        stringResource(R.string.stop_empty_title)
                    },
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
            val pillRowKeys = activeAlertPillRowKeys(state.rows, state.activeAlertsByLine)
            val firstByDirection = firstRowKeysByDirection(state.rows)
            val displayRows = buildArrivalRowDisplays(state.rows, state.frozenAtMs, displayCfg)
            itemsIndexed(
                items = displayRows,
                key = { _, item -> item.row.key },
                contentType = { _, _ -> "arrival_row" },
            ) { index, item ->
                val row = item.row
                val rowActiveAlert = activeAlertForArrival(state.activeAlertsByLine, row.arrival)
                Column(modifier = motionAnimateItem()) {
                    ArrivalLine(
                        row = row,
                        next = item.next,
                        modifier = if (index == 0) Modifier.testTag("first-arrival-row") else Modifier,
                        frozenAtMs = state.frozenAtMs,
                        walkMinutes = state.walkMinutes.takeIf { row.key in firstByDirection },
                        activeAlert = rowActiveAlert,
                        showActiveAlertPill = rowActiveAlert != null && row.key in pillRowKeys,
                        freshnessConfig = state.freshnessConfig,
                        arrivalDisplayConfig = displayCfg,
                        onBell = when {
                            rowActiveAlert != null -> { { onOpenAlertEditor(AlertEditorRequest.Edit(rowActiveAlert.id)) } }
                            item.target != null -> { { openArrivalBell(item.target) } }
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

/** `Live` y `STALE` traen filas; `NO_SERVICE`, `Empty` y `Error` no. */
private val StopDetailUiState.showsArrivals: Boolean
    get() = when (val current = view) {
        ArrivalsView.Loading, ArrivalsView.Error, is ArrivalsView.Empty -> false
        is ArrivalsView.Live -> true
        is ArrivalsView.Degraded -> current.reason == DegradedReason.STALE
    }

/** Hora de la última respuesta válida o del dato en pantalla, para la línea «Actualizado HH:mm ↻». */
private val StopDetailUiState.lastUpdatedMsOrNull: Long?
    get() = frozenAtMs ?: (view as? ArrivalsView.Degraded)?.takeIf { it.reason == DegradedReason.STALE }?.fetchedAtMs
        ?: lastUpdatedMs ?: (view as? ArrivalsView.Live)?.fetchedAtMs

@Composable
private fun ArrivalsHeader(state: StopDetailUiState, onRetry: () -> Unit) {
    val view = state.view
    val stale = (view as? ArrivalsView.Degraded)?.takeIf { it.reason == DegradedReason.STALE }
    val warning = state.frozenAtMs != null || stale != null || view == ArrivalsView.Error
    val lastUpdatedMs = state.lastUpdatedMsOrNull
    val diagnostic = when {
        lastUpdatedMs != null -> stringResource(
            if (warning) R.string.stop_diagnostic_stale else R.string.stop_diagnostic_updated,
            clockOf(lastUpdatedMs),
        )
        warning -> stringResource(R.string.stop_diagnostic_error)
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.touchTargetMin)
            .padding(end = DesignTokens.spacingSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = DesignTokens.stopDiagnosticHeight)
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
        when {
            state.refreshing -> Box(
                modifier = Modifier.size(DesignTokens.touchTargetMin),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    Modifier.size(DesignTokens.progressIndicatorSize),
                    strokeWidth = DesignTokens.progressIndicatorStroke,
                )
            }
            warning -> TextButton(
                onClick = onRetry,
                modifier = Modifier.height(DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.retry), maxLines = 1, softWrap = false)
            }
            else -> IconButton(
                onClick = onRetry,
                modifier = Modifier.size(DesignTokens.touchTargetMin),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
            }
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
            ArrivalsView.Loading -> SkeletonList(rows = 4, variant = SkeletonVariant.ARRIVAL_ROW)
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
    modifier: Modifier = Modifier,
    onBell: (() -> Unit)? = null,
    frozenAtMs: Long? = null,
    walkMinutes: Int? = null,
    activeAlert: AlertRule? = null,
    showActiveAlertPill: Boolean = false,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    arrivalDisplayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
) {
    val arrival = row.arrival
    // Solo al pintar; el aviso conserva `arrival.destination` crudo para emparejar con la API.
    val destination = displayDestination(arrival.destination).ifBlank { stringResource(R.string.destination_unknown) }
    val hasActiveAlert = activeAlert != null
    val activeAlertDestination = activeAlert?.let(::alertFilterDestination)?.let(::displayDestination)
    val bellDescription = when {
        activeAlert != null && activeAlertDestination != null ->
            stringResource(R.string.a11y_edit_alert_for_arrival, arrival.lineId, activeAlertDestination)
        activeAlert != null ->
            stringResource(R.string.a11y_edit_alert_for_line, arrival.lineId)
        else ->
            stringResource(R.string.a11y_alert_for_arrival, arrival.lineId, destination)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.arrivalRowMinHeight)
            .padding(
                start = DesignTokens.spacingLg,
                end = DesignTokens.spacingXs,
                top = DesignTokens.spacingXs,
                bottom = DesignTokens.spacingXs,
            ),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineBadge(arrival.lineId)
        Text(
            text = destination,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            // Solo el destino lleva peso: la columna de hora va a ancho intrínseco (P1-5).
            modifier = Modifier.weight(1f),
        )
        StopDetailEtaCell(
            row = row,
            next = next,
            frozenAtMs = frozenAtMs,
            walkMinutes = walkMinutes,
            freshnessConfig = freshnessConfig,
            displayConfig = arrivalDisplayConfig,
        )
        if (activeAlert != null && showActiveAlertPill) {
            ActiveAlertBellWithPill(
                minutesAhead = activeAlert.minutesAhead,
                contentDescription = bellDescription,
                onClick = { onBell?.invoke() },
            )
        } else {
            IconButton(
                onClick = { onBell?.invoke() },
                enabled = onBell != null,
                modifier = Modifier.size(DesignTokens.touchTargetMin),
            ) {
                Icon(
                    imageVector = if (hasActiveAlert) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationAdd,
                    contentDescription = bellDescription,
                    tint = if (hasActiveAlert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(if (hasActiveAlert) "arrival-bell-active" else "arrival-bell-create"),
                )
            }
        }
    }
}

@Composable
private fun ActiveAlertBellWithPill(
    minutesAhead: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(DesignTokens.cornerRadiusBanner)
    Box(
        modifier = modifier
            .sizeIn(minWidth = DesignTokens.touchTargetMin, minHeight = DesignTokens.touchTargetMin)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .pressScale(interactionSource)
            .padding(horizontal = DesignTokens.spacingXs, vertical = DesignTokens.spacingXs),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(DesignTokens.iconMedium)
                    .testTag("arrival-bell-active"),
            )
            Surface(
                shape = RoundedCornerShape(DesignTokens.cornerRadiusPill),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("active-alert-pill"),
            ) {
                Text(
                    text = stringResource(R.string.minutes_short, minutesAhead),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = DesignTokens.spacingXxs, vertical = 1.dp),
                )
            }
        }
    }
}

/**
 * Columna de hora del detalle a **ancho intrínseco** (P1-5): solo el destino lleva peso.
 * Conserva horizontes, reloj del móvil y «sig.» si el autobús actual se pierde o es inminente;
 * enfatiza únicamente llegadas alcanzables en `<= actionableMin` (5 min) y muestra fuente GPS/horario
 * como icono accesible sin palabra en las filas.
 */
@Composable
internal fun StopDetailEtaCell(
    row: ArrivalRow,
    next: ArrivalRow?,
    modifier: Modifier = Modifier,
    frozenAtMs: Long? = null,
    walkMinutes: Int? = null,
    freshnessConfig: FreshnessConfig = FreshnessConfig(),
    displayConfig: ArrivalDisplayConfig = ArrivalDisplayConfig(),
) {
    val arrival = row.arrival
    val horizon = ArrivalDisplayFormatter.horizon(row.minutes, frozenAtMs != null, displayConfig)
    val clock = remember(arrival, freshnessConfig) {
        ArrivalDisplayFormatter.arrivalClockText(arrival, freshnessConfig)
    }
    val missesBus = walkMinutes != null && walkMinutes > row.minutes
    val emphasized = !missesBus && isEmphasizedArrival(row.minutes, displayConfig)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val metricColor = when {
        missesBus -> muted
        emphasized -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val showNext = next != null &&
        (missesBus || horizon == ArrivalDisplayFormatter.Horizon.ARRIVING || horizon == ArrivalDisplayFormatter.Horizon.IMMINENT)
    Column(modifier, horizontalAlignment = Alignment.End) {
        when (horizon) {
            ArrivalDisplayFormatter.Horizon.ARRIVING -> Surface(
                shape = CircleShape,
                color = if (missesBus) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (missesBus) muted else MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    text = stringResource(R.string.arrival_arriving),
                    modifier = Modifier.padding(horizontal = DesignTokens.spacingSm, vertical = DesignTokens.spacingXs),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            ArrivalDisplayFormatter.Horizon.IMMINENT,
            ArrivalDisplayFormatter.Horizon.ACTIONABLE,
            -> TabularEtaCounter(row.minutes, style = ArrivalActionable, color = metricColor)
            ArrivalDisplayFormatter.Horizon.DISTANT -> Text(
                text = clock,
                style = ArrivalClock,
                color = muted,
                maxLines = 1,
                softWrap = false,
            )
            ArrivalDisplayFormatter.Horizon.FROZEN -> Text(
                text = stringResource(R.string.arrival_frozen_clock, clock),
                style = ArrivalClock,
                color = muted,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (horizon != ArrivalDisplayFormatter.Horizon.FROZEN) {
            if (showNext) {
                val nextLabel = if (ArrivalDisplayFormatter.horizon(next.minutes, config = displayConfig) == ArrivalDisplayFormatter.Horizon.DISTANT) {
                    val nextClock = remember(next.arrival, freshnessConfig) {
                        ArrivalDisplayFormatter.arrivalClockText(next.arrival, freshnessConfig)
                    }
                    stringResource(R.string.arrival_next_clock, nextClock)
                } else {
                    stringResource(R.string.arrival_next_minutes, next.minutes)
                }
                Text(
                    text = nextLabel,
                    style = if (missesBus) MaterialTheme.typography.labelLarge else MonoClock,
                    color = if (missesBus) MaterialTheme.colorScheme.onSurface else muted,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            when (horizon) {
                ArrivalDisplayFormatter.Horizon.ARRIVING,
                ArrivalDisplayFormatter.Horizon.IMMINENT,
                ArrivalDisplayFormatter.Horizon.ACTIONABLE,
                -> StopDetailArrivalOrigin(
                    isLive = arrival.source == ArrivalSource.LIVE,
                    label = clock.takeIf { horizon == ArrivalDisplayFormatter.Horizon.ACTIONABLE },
                )
                ArrivalDisplayFormatter.Horizon.DISTANT -> StopDetailArrivalOrigin(
                    isLive = arrival.source == ArrivalSource.LIVE,
                    label = arrivalMinutesText(row.minutes),
                    isRelativeDuration = true,
                )
                ArrivalDisplayFormatter.Horizon.FROZEN -> Unit
            }
        }
    }
}

@Composable
private fun StopDetailArrivalOrigin(
    isLive: Boolean,
    label: String?,
    isRelativeDuration: Boolean = false,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = if (isLive) LocalStatusColors.current.live else muted
    val sourceDescription = stringResource(if (isLive) R.string.source_live else R.string.source_scheduled)
    Row(
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (isLive) Icons.Outlined.Sensors else Icons.Outlined.Schedule,
            contentDescription = sourceDescription,
            modifier = Modifier.size(DesignTokens.iconSmall),
            tint = iconTint,
        )
        if (label != null) {
            Text(
                text = label,
                style = if (isRelativeDuration) MaterialTheme.typography.bodySmall else MonoClock,
                color = muted,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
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
