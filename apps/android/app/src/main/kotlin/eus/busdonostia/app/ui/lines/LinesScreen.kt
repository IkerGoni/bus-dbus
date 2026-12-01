package eus.busdonostia.app.ui.lines

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.CatalogItinerary
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.ItineraryGroup
import eus.busdonostia.app.domain.ItineraryOption
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.groupItineraryOptions
import eus.busdonostia.app.domain.itineraryOptions
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.appSavedStateViewModel
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.EmptyStopsIllustration
import eus.busdonostia.app.ui.components.ErrorSignalIllustration
import eus.busdonostia.app.ui.components.FavoriteStar
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SearchEmptyIllustration
import eus.busdonostia.app.ui.components.SearchPill
import eus.busdonostia.app.ui.components.SharedKeys
import eus.busdonostia.app.ui.components.SharedOrigins
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.TransitSegmentedControl
import eus.busdonostia.app.ui.components.lineColor
import eus.busdonostia.app.ui.components.motionAnimateItem
import eus.busdonostia.app.ui.components.optionalSharedElement
import eus.busdonostia.app.ui.components.pressScale
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.components.rememberStaggerEntrance
import eus.busdonostia.app.ui.components.staggerEntrance
import eus.busdonostia.app.ui.screens.EmptyAction
import eus.busdonostia.app.ui.screens.EmptyState
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import kotlinx.coroutines.CancellationException

internal const val LINES_FILTER_TAG = "lines-filter"
internal const val LINE_ITINERARY_SELECTOR_TAG = "line-itinerary-selector"
internal const val LINE_ITINERARY_REVERSE_TAG = "line-itinerary-reverse"
internal const val LINE_ITINERARY_PICKER_TAG = "line-itinerary-picker"

/** A03 · Líneas. */
@Composable
fun LinesScreen(onOpenLine: (String) -> Unit) {
    val vm = appViewModel { LinesViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()

    PredictiveBackHandler(enabled = state.query.isNotBlank()) { progress ->
        try {
            progress.collect { }
            vm.onQueryChange("")
        } catch (_: CancellationException) {
        }
    }

    LinesContentView(
        state = state,
        onQueryChange = vm::onQueryChange,
        onFilterChange = vm::onFilterChange,
        onOpenLine = onOpenLine,
        onToggleStar = vm::toggleStar,
    )
}

@Composable
internal fun LinesContentView(
    state: LinesUiState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (LinesFilter) -> Unit,
    onOpenLine: (String) -> Unit,
    onToggleStar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bottomDockInset = LocalBottomDockInset.current

    Column(modifier.fillMaxSize()) {
        ScreenChrome {
            ScreenHeader(title = stringResource(R.string.lines_title))
            SearchPill(
                query = state.query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.lines_search_hint),
                modifier = Modifier.padding(horizontal = DesignTokens.spacingLg),
            )
            // P1-6: el mismo segmented a ancho completo que Paradas; icono siempre a la izquierda.
            TransitSegmentedControl(
                labels = LinesFilter.entries.map { filter ->
                    stringResource(
                        when (filter) {
                            LinesFilter.ALL -> R.string.filter_all
                            LinesFilter.FAVORITES -> R.string.lines_filter_favorites
                            LinesFilter.NIGHT -> R.string.lines_filter_night
                        },
                    )
                },
                selectedIndex = state.filter.ordinal,
                onSelected = { onFilterChange(LinesFilter.entries[it]) },
                leadingIcons = LinesFilter.entries.map { filter ->
                    when (filter) {
                        LinesFilter.ALL -> null
                        LinesFilter.FAVORITES -> Icons.Filled.Star
                        LinesFilter.NIGHT -> Icons.Outlined.NightsStay
                    }
                },
                modifier = Modifier
                    .padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm)
                    .testTag(LINES_FILTER_TAG),
            )
        }
        when {
            state.catalogReady == null -> SkeletonList()
            state.catalogReady == false -> EmptyState(
                title = stringResource(R.string.catalog_error_title),
                body = stringResource(R.string.catalog_error_body),
                illustration = { ErrorSignalIllustration() },
            )
            state.rows.isEmpty() && state.query.isNotBlank() -> EmptyState(
                title = stringResource(R.string.lines_no_results_title, state.query),
                body = stringResource(R.string.lines_no_results_body),
                modifier = Modifier.imePadding().padding(bottom = bottomDockInset),
                illustration = { SearchEmptyIllustration() },
            )
            state.rows.isEmpty() && state.filter == LinesFilter.FAVORITES -> EmptyState(
                title = stringResource(R.string.lines_favorites_empty_title),
                body = stringResource(R.string.lines_favorites_empty_body),
                actions = listOf(EmptyAction(stringResource(R.string.lines_show_all), primary = true) { onFilterChange(LinesFilter.ALL) }),
                modifier = Modifier.padding(bottom = bottomDockInset),
                illustration = { EmptyStopsIllustration() },
            )
            else -> {
                val entrance = rememberStaggerEntrance(state.filter)
                LazyColumn(
                    modifier = Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom = bottomDockInset)).imePadding(),
                    contentPadding = PaddingValues(
                        start = DesignTokens.spacingLg,
                        end = DesignTokens.spacingLg,
                        bottom = DesignTokens.spacingLg + bottomDockInset,
                    ),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
                ) {
                    itemsIndexed(state.rows, key = { _, it -> it.lineId }, contentType = { _, _ -> "line_card" }) { index, row ->
                        LineCard(
                            row = row,
                            onClick = { onOpenLine(row.lineId) },
                            onStar = { onToggleStar(row.lineId) },
                            modifier = motionAnimateItem()
                                .staggerEntrance(index = index, state = entrance),
                        )
                    }
                }
            }
        }
    }
}

/** Badge + nombre de la línea (`destinations.first()`), sin el resto de destinos ni franja lateral. */
@Composable
private fun LineCard(
    row: LineRow,
    onClick: () -> Unit,
    onStar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BorderedCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.padding(
                start = DesignTokens.spacingMd,
                end = DesignTokens.spacingXs,
                top = DesignTokens.spacingSm,
                bottom = DesignTokens.spacingSm,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            LineBadge(row.lineId, size = DesignTokens.lineBadgeLarge)
            val cleanName = displayDestination(row.destinations.firstOrNull().orEmpty())
            Text(
                text = breakableLineRouteText(cleanName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { text = AnnotatedString(cleanName) },
            )
            FavoriteStar(row.starred, onStar, stringResource(R.string.a11y_favorite_line, row.lineId))
        }
    }
}

/**
 * A03b · Itinerario: Signature Moment 4 — Donostia Transit Schematic Timeline.
 * Cabecera `[23] Errondo-Puio ☆`, selector de recorrido único (P1-6) y espina dorsal continua en `drawWithCache`.
 */
@Composable
fun LineDetailScreen(
    lineId: String,
    onBack: () -> Unit,
    onOpenStop: (stopId: String, lineId: String, from: String) -> Unit,
) {
    val vm = appSavedStateViewModel(key = "line:$lineId") { app, savedState ->
        LineDetailViewModel(app, savedState.get<String>("lineId") ?: lineId)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    LineDetailContentView(
        lineId = lineId,
        state = state,
        onBack = onBack,
        onSelectDirection = vm::select,
        onToggleStar = vm::toggleStar,
        onOpenStop = onOpenStop,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LineDetailContentView(
    lineId: String,
    state: LineDetailUiState,
    onBack: () -> Unit,
    onSelectDirection: (Int) -> Unit,
    onToggleStar: () -> Unit,
    onOpenStop: (stopId: String, lineId: String, from: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val line = state.line
    val officialColor = lineColor(line?.cod.orEmpty())
    val bottomInset = LocalBottomDockInset.current
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        ScreenChrome {
            val cleanTitle = displayDestination(line?.destinations?.firstOrNull().orEmpty())
            ScreenHeader(
                title = breakableLineRouteText(cleanTitle),
                titleMaxLines = 2,
                titleModifier = Modifier.semantics { text = AnnotatedString(cleanTitle) },
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    if (line != null) {
                        LineBadge(line.cod, Modifier.padding(end = DesignTokens.spacingMd), size = DesignTokens.lineBadgeMinWidth)
                    }
                },
            ) {
                if (line != null) {
                    FavoriteStar(state.starred, onToggleStar, stringResource(R.string.a11y_favorite_line, line.cod))
                }
            }
            val option = state.options.getOrNull(state.selected)
            if (line != null && option != null) {
                ItinerarySelectorCard(
                    option = option,
                    canChoose = state.options.size > 1,
                    onOpenPicker = { pickerOpen = true },
                    onReverse = state.reverse?.let { reverse -> { onSelectDirection(reverse) } },
                    modifier = Modifier.padding(horizontal = DesignTokens.spacingLg, vertical = DesignTokens.spacingSm),
                )
            }
        }
        when {
            state.catalogReady == null -> SkeletonList()
            state.catalogReady == false -> EmptyState(
                title = stringResource(R.string.catalog_error_title),
                body = stringResource(R.string.catalog_error_body),
                illustration = { ErrorSignalIllustration() },
            )
            line == null -> EmptyState(
                title = stringResource(R.string.line_not_found_title, lineId),
                body = stringResource(R.string.line_not_found_body),
                illustration = { ErrorSignalIllustration() },
            )
            state.itineraries.isEmpty() -> EmptyState(
                title = stringResource(R.string.line_no_itineraries_title),
                body = stringResource(R.string.line_no_itineraries_body),
                illustration = { EmptyStopsIllustration() },
            )
            state.stops.isEmpty() -> EmptyState(
                title = stringResource(R.string.lines_itinerary_empty_title),
                body = stringResource(R.string.line_no_itineraries_body),
                illustration = { EmptyStopsIllustration() },
            )
            else -> {
                val hole = MaterialTheme.colorScheme.background
                val motion = rememberEffectiveMotionTokens()
                Crossfade(
                    targetState = state.selected to state.stops,
                    animationSpec = tween(motion.lineDirectionCrossfadeMs),
                    label = "lineDirectionCrossfade",
                ) { (selectedIndex, stops) ->
                    val entrance = rememberStaggerEntrance(selectedIndex)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().consumeWindowInsets(PaddingValues(bottom = bottomInset)),
                        contentPadding = PaddingValues(top = DesignTokens.spacingMd, bottom = DesignTokens.spacingLg + bottomInset),
                    ) {
                        itemsIndexed(
                            stops,
                            key = { index, stop -> "$index-${stop.stopId}" },
                            contentType = { _, _ -> "timeline_row" },
                        ) { index, stop ->
                            val origin = SharedOrigins.timeline(selectedIndex, index)
                            TimelineRow(
                                stop = stop,
                                first = index == 0,
                                last = index == stops.lastIndex,
                                color = officialColor,
                                hole = hole,
                                origin = origin,
                                onClick = { onOpenStop(stop.stopId, line.cod, origin) },
                                modifier = motionAnimateItem()
                                    .staggerEntrance(index = index, state = entrance),
                            )
                        }
                    }
                }
            }
        }
    }

    if (pickerOpen && state.groups.isNotEmpty()) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { pickerOpen = false },
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = DesignTokens.modalScrimAlpha),
        ) {
            ItineraryPickerContent(
                groups = state.groups,
                selected = state.selected,
                onSelect = {
                    onSelectDirection(it)
                    pickerOpen = false
                },
            )
        }
    }
}

/**
 * `Origen → Destino · N paradas`; sin origen conocido, `Destino · N paradas`. Los nombres se
 * normalizan solo aquí, al pintar; el estado y la agrupación conservan el texto del catálogo.
 */
@Composable
private fun itineraryRouteText(option: ItineraryOption): String {
    val n = option.stopCount
    val destination = displayDestination(option.destination)
    return if (option.origin != null) {
        pluralStringResource(R.plurals.lines_itinerary_route, n, displayDestination(option.origin), destination, n)
    } else {
        pluralStringResource(R.plurals.lines_itinerary_route_no_origin, n, destination, n)
    }
}

/** Lectura accesible sin flechas ni puntos medios. */
@Composable
private fun itineraryRouteDescription(option: ItineraryOption): String {
    val n = option.stopCount
    val destination = displayDestination(option.destination)
    return if (option.origin != null) {
        pluralStringResource(R.plurals.lines_itinerary_a11y, n, displayDestination(option.origin), destination, n)
    } else {
        pluralStringResource(R.plurals.lines_itinerary_route_no_origin, n, destination, n)
    }
}

/** Tarjeta del recorrido elegido: ⇄ salta al inverso (si existe) y ▾ abre la lista agrupada. */
@Composable
private fun ItinerarySelectorCard(
    option: ItineraryOption,
    canChoose: Boolean,
    onOpenPicker: () -> Unit,
    onReverse: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val description = itineraryRouteDescription(option)
    BorderedCard(
        modifier = modifier.testTag(LINE_ITINERARY_SELECTOR_TAG),
        onClick = if (canChoose) onOpenPicker else null,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = DesignTokens.touchTargetMin)
                .padding(start = DesignTokens.spacingMd, end = DesignTokens.spacingXs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val cleanRoute = itineraryRouteText(option)
            Text(
                text = breakableLineRouteText(cleanRoute),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = DesignTokens.spacingSm)
                    .semantics {
                        text = AnnotatedString(cleanRoute)
                        contentDescription = description
                    },
            )
            if (onReverse != null) {
                IconButton(onClick = onReverse, modifier = Modifier.testTag(LINE_ITINERARY_REVERSE_TAG)) {
                    Icon(Icons.Filled.SwapHoriz, contentDescription = stringResource(R.string.lines_itinerary_reverse))
                }
            }
            if (canChoose) {
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = stringResource(R.string.lines_itinerary_choose),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = DesignTokens.spacingSm),
                )
            }
        }
    }
}

/**
 * Lista de radio agrupada por destino. Un destino con un solo recorrido es una fila con su nombre;
 * con varios, el destino es la cabecera y cada fila añade «desde X · N paradas».
 */
@Composable
internal fun ItineraryPickerContent(
    groups: List<ItineraryGroup>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(LINE_ITINERARY_PICKER_TAG)
            .verticalScroll(rememberScrollState())
            .selectableGroup()
            .padding(bottom = DesignTokens.spacingLg),
    ) {
        groups.forEach { group ->
            if (group.options.size > 1) {
                val cleanGroup = displayDestination(group.destination)
                Text(
                    text = breakableLineRouteText(cleanGroup),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(
                            start = DesignTokens.spacingLg,
                            end = DesignTokens.spacingLg,
                            top = DesignTokens.spacingMd,
                            bottom = DesignTokens.spacingXs,
                        )
                        .semantics {
                            heading()
                            text = AnnotatedString(cleanGroup)
                        },
                )
            }
            group.options.forEach { option ->
                val n = option.stopCount
                val label = when {
                    !option.ambiguous -> displayDestination(option.destination)
                    option.origin != null -> pluralStringResource(R.plurals.lines_itinerary_from, n, displayDestination(option.origin), n)
                    else -> pluralStringResource(R.plurals.stops_count, n, n)
                }
                ItineraryRadioRow(
                    label = label,
                    description = if (option.ambiguous) itineraryRouteDescription(option) else null,
                    selected = option.index == selected,
                    onClick = { onSelect(option.index) },
                )
            }
        }
    }
}

@Composable
private fun ItineraryRadioRow(
    label: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.touchTargetMin)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = DesignTokens.spacingLg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = breakableLineRouteText(label),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { text = AnnotatedString(label) },
        )
    }
}

/** Fila del timeline: nodo + nombre; origen y destino en negrita, sin números de orden ni chevrons. */
@Composable
private fun TimelineRow(
    stop: ItineraryStop,
    first: Boolean,
    last: Boolean,
    color: Color,
    hole: Color,
    origin: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val strokeToken = DesignTokens.timelineStroke
    val terminalRadiusToken = DesignTokens.timelineTerminalNode
    val intermediateRadiusToken = DesignTokens.timelineIntermediateNode
    val horizontalPadToken = DesignTokens.spacingLg
    val columnWidthToken = DesignTokens.timelineColumnWidth
    val terminal = first || last

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.arrivalRowMinHeight)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .drawWithCache {
                val strokePx = strokeToken.toPx()
                val padPx = horizontalPadToken.toPx()
                val colPx = columnWidthToken.toPx()
                val outerR = if (terminal) terminalRadiusToken.toPx() else intermediateRadiusToken.toPx()
                val innerR = (outerR - strokePx * 0.55f).coerceAtLeast(1f)
                onDrawBehind {
                    val x = if (layoutDirection == LayoutDirection.Rtl) {
                        size.width - padPx - colPx / 2f
                    } else {
                        padPx + colPx / 2f
                    }
                    val y = size.height / 2f
                    if (!first) drawLine(color, Offset(x, 0f), Offset(x, y), strokePx)
                    if (!last) drawLine(color, Offset(x, y), Offset(x, size.height), strokePx)
                    drawCircle(color, outerR, Offset(x, y))
                    drawCircle(hole, innerR, Offset(x, y))
                }
            }
            .padding(horizontal = horizontalPadToken),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(columnWidthToken))
        Text(
            text = stop.name?.let(::displayDestination) ?: stringResource(R.string.stop_unnamed),
            style = if (terminal) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = if (terminal) FontWeight.Bold else null,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = DesignTokens.spacingMd)
                .optionalSharedElement(SharedKeys.stopTitle(stop.stopId, origin)),
        )
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LinesListPreview() {
    val state = LinesUiState(
        catalogReady = true,
        rows = listOf(
            LineRow("28", listOf("Amara", "Ospitaleak"), night = false, starred = true),
            LineRow("B4", listOf("Amara", "Riberas", "Loiola"), night = true, starred = false),
        ),
    )
    BusDonostiaTheme {
        LinesContentView(
            state = state,
            onQueryChange = {},
            onFilterChange = {},
            onOpenLine = {},
            onToggleStar = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LineDetailTimelinePreview() {
    val line = CatalogLine("32", "28", listOf("Boulevard", "Ospitaleak"), listOf("1", "2", "3"))
    val itineraries = listOf(
        CatalogItinerary("it-1", "32", "28", "Ospitaleak", listOf("1", "2", "3")),
        CatalogItinerary("it-2", "32", "28", "Boulevard", listOf("3", "2", "1")),
    )
    val names = mapOf("1" to "Boulevard 15", "2" to "Easo 19", "3" to "Ospitaleak")
    val options = itineraryOptions(itineraries, names::get)
    val state = LineDetailUiState(
        catalogReady = true,
        line = line,
        itineraries = itineraries,
        stops = listOf("1", "2", "3").map { ItineraryStop(it, names[it]) },
        starred = true,
        options = options,
        groups = groupItineraryOptions(options),
        reverse = 1,
    )
    BusDonostiaTheme {
        LineDetailContentView(
            lineId = "28",
            state = state,
            onBack = {},
            onSelectDirection = {},
            onToggleStar = {},
            onOpenStop = { _, _, _ -> },
        )
    }
}
