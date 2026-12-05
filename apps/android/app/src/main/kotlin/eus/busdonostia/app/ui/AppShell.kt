package eus.busdonostia.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.badgeText
import eus.busdonostia.app.domain.inapp.EntrySource
import eus.busdonostia.app.domain.inapp.HostUiContext
import eus.busdonostia.app.ui.inapp.HostUiBlockerController
import eus.busdonostia.app.ui.inapp.InAppMessageHost
import eus.busdonostia.app.ui.inapp.LocalHostUiBlocker
import eus.busdonostia.app.ui.inapp.LocalSeasonalSuppressed
import eus.busdonostia.app.ui.alerts.AlertEditorRequest
import eus.busdonostia.app.ui.alerts.AlertEditorRequestSaver
import eus.busdonostia.app.ui.alerts.AlertEditorSheet
import eus.busdonostia.app.ui.alerts.AlertsScreen
import eus.busdonostia.app.ui.alerts.restoreAlert
import eus.busdonostia.app.ui.components.AlertBadge
import eus.busdonostia.app.ui.components.LocalAnimatedVisibilityScope
import eus.busdonostia.app.ui.components.LocalBottomDockInset
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.LocalSharedTransitionScope
import eus.busdonostia.app.ui.components.pressScale
import eus.busdonostia.app.ui.components.rememberEffectiveMotionTokens
import eus.busdonostia.app.ui.components.rememberMotionSpring
import eus.busdonostia.app.ui.home.HomeScreen
import eus.busdonostia.app.ui.lines.LineDetailScreen
import eus.busdonostia.app.ui.lines.LinesScreen
import eus.busdonostia.app.ui.settings.SettingsScreen
import eus.busdonostia.app.ui.stopdetail.StopDetailScreen
import eus.busdonostia.app.ui.stops.StopsScreen
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.MotionTokens
import kotlinx.coroutines.launch
import kotlin.math.ceil

/** Rutas de detalle (A05, A03b, A07). Los parámetros son códigos públicos reales. */
object DetailRoutes {
    const val STOP = "stop/{stopId}?line={line}&from={from}"
    const val LINE = "line/{lineId}"
    const val SETTINGS = "settings"

    /** Tap en la notificación de un aviso (manifest: scheme `dbus`, host `stop`). */
    const val STOP_DEEP_LINK = "dbus://stop/{stopId}?highlightLine={line}"

    fun stop(stopId: String, lineId: String? = null, from: String? = null): String =
        "stop/${Uri.encode(stopId)}" + stopRouteQuery(lineId, from)

    fun line(lineId: String): String = "line/${Uri.encode(lineId)}"
}

/**
 * Query de la ruta de parada. Función pura y sin `Uri` para poder testearla: los códigos
 * públicos de línea y los orígenes de shared element son tokens seguros (sin espacios ni `&`).
 */
internal fun stopRouteQuery(lineId: String?, from: String?): String {
    val params = listOfNotNull(
        lineId?.let { "line=$it" },
        from?.let { "from=$it" },
    )
    return if (params.isEmpty()) "" else "?" + params.joinToString("&")
}

private val LocalRootBottomDockInset = compositionLocalOf { 0.dp }
private val LocalDetailBottomDockInset = compositionLocalOf { 0.dp }

internal fun isTabSwitchTransition(
    initialRoute: String?,
    targetRoute: String?,
    tabRoutes: Set<String>,
): Boolean = initialRoute != null && targetRoute != null && initialRoute in tabRoutes && targetRoute in tabRoutes

/**
 * La barra inferior solo es visible cuando el teclado está oculto y todas las entradas visibles
 * de Navigation pertenecen a pestañas raíz (evita que aparezca antes de terminar el pop).
 */
internal fun shouldShowBottomDock(
    visibleRoutes: List<String?>,
    tabRoutes: Set<String>,
    imeVisible: Boolean,
): Boolean = !imeVisible && visibleRoutes.isNotEmpty() && visibleRoutes.all { it != null && it in tabRoutes }

internal fun resolveRootBottomDockInset(
    dockInset: Dp,
    systemBottomInset: Dp,
    imeVisible: Boolean,
): Dp = if (imeVisible) systemBottomInset else maxOf(dockInset, systemBottomInset)

internal fun resolveAlertsFabObstacle(
    route: String?,
    visibleRoutes: List<String?>,
    rootBottomInset: Dp,
    imeVisible: Boolean,
    imeBottomInset: Dp,
): Dp {
    val alertsVisible = route == Destination.ALERTS.route || Destination.ALERTS.route in visibleRoutes
    return if (alertsVisible && !imeVisible && imeBottomInset <= 0.dp) {
        rootBottomInset + DesignTokens.floatingDockHeight + DesignTokens.spacingLg
    } else {
        0.dp
    }
}

internal fun resolveSnackbarBottomClearance(
    visibleDockHeight: Dp,
    imeBottomInset: Dp,
    alertsFabObstacle: Dp,
    systemBottomInset: Dp,
): Dp {
    val bottomObstacle = maxOf(systemBottomInset, visibleDockHeight, imeBottomInset, alertsFabObstacle)
    return (bottomObstacle - systemBottomInset).coerceAtLeast(0.dp)
}

internal data class AppNavTransitions(
    val enterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    val exitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
    val popEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    val popExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
)

/**
 * Transiciones de navegación de `AppShell`:
 * - Pestañas raíz: fade puro (`bottomTabFadeInMs` / `bottomTabFadeOutMs`).
 * - Detalle push: entrada opaca deslizante (`detailPushFraction`, sin alpha) sobre parallax de salida (`detailParallaxFraction`).
 * - Detalle pop: simétrico (parallax inverso de entrada y salida opaca deslizante).
 * - Reduced motion: `None` en las cuatro transiciones.
 */
internal fun appNavTransitions(
    tabRoutes: Set<String>,
    motion: MotionTokens.ResolvedMotionTokens,
    reducedMotion: Boolean,
): AppNavTransitions = AppNavTransitions(
    enterTransition = {
        val isTabSwitch = isTabSwitchTransition(
            initialRoute = initialState.destination.route,
            targetRoute = targetState.destination.route,
            tabRoutes = tabRoutes,
        )
        when {
            reducedMotion -> EnterTransition.None
            isTabSwitch -> fadeIn(tween(motion.bottomTabFadeInMs))
            else -> slideInHorizontally(
                animationSpec = tween(motion.detailSlideInMs, easing = FastOutSlowInEasing),
                initialOffsetX = { (it * motion.detailPushFraction).toInt() },
            )
        }
    },
    exitTransition = {
        val isTabSwitch = isTabSwitchTransition(
            initialRoute = initialState.destination.route,
            targetRoute = targetState.destination.route,
            tabRoutes = tabRoutes,
        )
        when {
            reducedMotion -> ExitTransition.None
            isTabSwitch -> fadeOut(tween(motion.bottomTabFadeOutMs))
            else -> slideOutHorizontally(
                animationSpec = tween(motion.detailSlideInMs, easing = FastOutSlowInEasing),
                targetOffsetX = { -(it * motion.detailParallaxFraction).toInt() },
            )
        }
    },
    popEnterTransition = {
        val isTabSwitch = isTabSwitchTransition(
            initialRoute = initialState.destination.route,
            targetRoute = targetState.destination.route,
            tabRoutes = tabRoutes,
        )
        when {
            reducedMotion -> EnterTransition.None
            isTabSwitch -> fadeIn(tween(motion.bottomTabFadeInMs))
            else -> slideInHorizontally(
                animationSpec = tween(motion.detailSlideOutMs, easing = FastOutSlowInEasing),
                initialOffsetX = { -(it * motion.detailParallaxFraction).toInt() },
            )
        }
    },
    popExitTransition = {
        val isTabSwitch = isTabSwitchTransition(
            initialRoute = initialState.destination.route,
            targetRoute = targetState.destination.route,
            tabRoutes = tabRoutes,
        )
        when {
            reducedMotion -> ExitTransition.None
            isTabSwitch -> fadeOut(tween(motion.bottomTabFadeOutMs))
            else -> slideOutHorizontally(
                animationSpec = tween(motion.detailSlideOutMs, easing = FastOutSlowInEasing),
                targetOffsetX = { (it * motion.detailPushFraction).toInt() },
            )
        }
    },
)

internal fun bottomDockEnterTransition(
    motion: MotionTokens.ResolvedMotionTokens,
    reducedMotion: Boolean,
): EnterTransition = if (reducedMotion) {
    EnterTransition.None
} else {
    slideInVertically(
        animationSpec = tween(motion.dockVisibilityMs, easing = FastOutSlowInEasing),
        initialOffsetY = { it },
    ) + fadeIn(tween(motion.dockVisibilityMs))
}

internal fun bottomDockExitTransition(
    motion: MotionTokens.ResolvedMotionTokens,
    reducedMotion: Boolean,
): ExitTransition = if (reducedMotion) {
    ExitTransition.None
} else {
    slideOutVertically(
        animationSpec = tween(motion.dockVisibilityMs, easing = FastOutSlowInEasing),
        targetOffsetY = { it },
    ) + fadeOut(tween(motion.dockVisibilityMs))
}

/**
 * Contenedor opaco aplicado centralmente a cada destino en `AppShell` para impedir que se
 * filtre la pantalla anterior durante las transiciones deslizantes.
 */
@Composable
internal fun AppDestinationContainer(
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = backgroundColor,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        content()
    }
}

private fun NavGraphBuilder.appDestination(
    route: String,
    isRootTab: Boolean,
    arguments: List<NamedNavArgument> = emptyList(),
    deepLinks: List<NavDeepLink> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable(route = route, arguments = arguments, deepLinks = deepLinks) { entry ->
        val bottomInset = if (isRootTab) LocalRootBottomDockInset.current else LocalDetailBottomDockInset.current
        CompositionLocalProvider(LocalBottomDockInset provides bottomInset) {
            AppDestinationContainer {
                content(entry)
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun AppShellScaffoldLayout(
    route: String?,
    visibleRoutes: List<String?>,
    currentTab: String,
    tabRoutes: Set<String>,
    alertBadge: Int,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (Destination) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (
        viewportPadding: PaddingValues,
        rootBottomInset: Dp,
        detailBottomInset: Dp,
    ) -> Unit,
) {
    val imeVisible = WindowInsets.isImeVisible
    val focusManager = LocalFocusManager.current
    var wasImeVisible by remember { mutableStateOf(imeVisible) }
    SideEffect {
        if (wasImeVisible && !imeVisible && route in tabRoutes) focusManager.clearFocus()
        wasImeVisible = imeVisible
    }
    val imeBottomInset = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val showBottomDock = shouldShowBottomDock(
        visibleRoutes = visibleRoutes,
        tabRoutes = tabRoutes,
        imeVisible = imeVisible,
    )
    val motion = rememberEffectiveMotionTokens()
    val reducedMotion = LocalReducedMotion.current
    val contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val systemBottomInset = contentWindowInsets.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    var measuredDockHeightPx by remember { mutableIntStateOf(0) }
    val fallbackDockInset = systemBottomInset + DesignTokens.floatingDockHeight + DesignTokens.spacingSm * 2 + 1.dp
    val dockInset = if (measuredDockHeightPx > 0) {
        maxOf(with(density) { measuredDockHeightPx.toDp() }, systemBottomInset)
    } else {
        fallbackDockInset
    }
    val rootBottomInset = resolveRootBottomDockInset(
        dockInset = dockInset,
        systemBottomInset = systemBottomInset,
        imeVisible = imeVisible,
    )
    val dockTransition = updateTransition(targetState = showBottomDock, label = "bottomDockVisibility")
    val dockVisibleFraction by dockTransition.animateFloat(
        transitionSpec = {
            if (reducedMotion) snap() else tween(motion.dockVisibilityMs, easing = FastOutSlowInEasing)
        },
        label = "bottomDockVisibleFraction",
    ) { visible -> if (visible) 1f else 0f }
    val visibleDockHeight = with(density) {
        ceil(dockInset.toPx() * dockVisibleFraction).toDp()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = {
            val alertsFabObstacle = resolveAlertsFabObstacle(
                route = route,
                visibleRoutes = visibleRoutes,
                rootBottomInset = rootBottomInset,
                imeVisible = imeVisible,
                imeBottomInset = imeBottomInset,
            )
            val extraBottomPadding = resolveSnackbarBottomClearance(
                visibleDockHeight = visibleDockHeight,
                imeBottomInset = imeBottomInset,
                alertsFabObstacle = alertsFabObstacle,
                systemBottomInset = systemBottomInset,
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .testTag("app-shell-snackbar-host")
                    .padding(
                        start = DesignTokens.spacingLg,
                        end = DesignTokens.spacingLg,
                        bottom = extraBottomPadding,
                    ),
            )
        },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val viewportPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection),
            top = innerPadding.calculateTopPadding(),
            end = innerPadding.calculateEndPadding(layoutDirection),
        )
        Box(Modifier.fillMaxSize()) {
            content(viewportPadding, rootBottomInset, systemBottomInset)
            dockTransition.AnimatedVisibility(
                visible = { it },
                enter = bottomDockEnterTransition(motion = motion, reducedMotion = reducedMotion),
                exit = bottomDockExitTransition(motion = motion, reducedMotion = reducedMotion),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("app-shell-bottom-dock")
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .onSizeChanged { size ->
                            if (size.height > 0) measuredDockHeightPx = size.height
                        },
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FloatingNavDock(
                        currentTab = currentTab,
                        visible = showBottomDock,
                        alertBadge = alertBadge,
                        onSelect = onSelectTab,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
fun AppShell(
    navController: NavHostController = rememberNavController(),
    entrySource: EntrySource = EntrySource.NORMAL,
    externalIntentEvent: Pair<Long, Intent>? = null,
    onboardingCompleted: Boolean? = true,
) {
    var currentTab by rememberSaveable { mutableStateOf(Destination.HOME.route) }
    val route = navController.currentBackStackEntryAsState().value?.destination?.route
    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
    val tabRoutes = remember { Destination.entries.map { it.route }.toSet() }
    LaunchedEffect(route) {
        if (route in tabRoutes) currentTab = checkNotNull(route)
    }
    LaunchedEffect(externalIntentEvent) {
        val externalIntent = externalIntentEvent?.second ?: return@LaunchedEffect
        if (externalIntent.data != null) {
            navController.handleDeepLink(externalIntent)
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val navigateTo: (Destination) -> Unit = { dest ->
        val reselected = dest.route == currentTab
        currentTab = dest.route
        if (reselected) {
            navController.popBackStack(dest.route, inclusive = false)
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
            navController.navigate(dest.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    val openStop: (String, String?, String?) -> Unit = { stopId, lineId, from ->
        navController.navigate(DetailRoutes.stop(stopId, lineId, from))
    }
    val openLine: (String) -> Unit = { navController.navigate(DetailRoutes.line(it)) }
    val openSettings: () -> Unit = { navController.navigate(DetailRoutes.SETTINGS) { launchSingleTop = true } }
    val shell = appViewModel { ShellViewModel(it) }
    val badge by shell.alertBadge.collectAsStateWithLifecycle()
    val motion = rememberEffectiveMotionTokens()
    val reducedMotion = LocalReducedMotion.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val container = remember(context) { (context.applicationContext as BusDonostiaApp).container }
    val hostUiBlocker = LocalHostUiBlocker.current ?: remember { HostUiBlockerController() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isActivityResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isActivityResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    val imeVisible = WindowInsets.isImeVisible
    val deletedText = stringResource(R.string.alert_deleted)
    val undoText = stringResource(R.string.undo)
    var activeAlertEditor by rememberSaveable(stateSaver = AlertEditorRequestSaver) {
        mutableStateOf<AlertEditorRequest?>(null)
    }
    val openAlertEditor: (AlertEditorRequest) -> Unit = { activeAlertEditor = it }
    val hostUi = HostUiContext(
        route = route,
        onboardingCompleted = onboardingCompleted,
        isWindowFocused = isWindowFocused,
        isActivityResumed = isActivityResumed,
        permissionDialogActive = hostUiBlocker.permissionDialogActive,
        alertEditorOpen = activeAlertEditor != null,
        homeSearchActive = hostUiBlocker.homeSearchActive || imeVisible,
        modalSheetOpen = hostUiBlocker.modalSheetOpen,
        pendingExternalEntry = entrySource != EntrySource.NORMAL,
    )
    val sessionId by container.sessionTracker.sessionId.collectAsStateWithLifecycle()
    val inAppConfig by container.configRepository.inAppMessagingConfig.collectAsStateWithLifecycle()
    val activeInAppPresentation by container.inAppCoordinator.activePresentation.collectAsStateWithLifecycle()
    val transitions = appNavTransitions(
        tabRoutes = tabRoutes,
        motion = motion,
        reducedMotion = reducedMotion,
    )

    CompositionLocalProvider(
        LocalHostUiBlocker provides hostUiBlocker,
        LocalSeasonalSuppressed provides (hostUi.blocksSeasonalAnimation() || activeInAppPresentation != null),
    ) {
        AppShellScaffoldLayout(
        route = route,
        visibleRoutes = visibleEntries.map { it.destination.route },
        currentTab = currentTab,
        tabRoutes = tabRoutes,
        alertBadge = badge,
        snackbarHostState = snackbar,
        onSelectTab = navigateTo,
    ) { viewportPadding, rootBottomInset, detailBottomInset ->
        SharedTransitionLayout {
            CompositionLocalProvider(
                LocalSharedTransitionScope provides this,
                LocalRootBottomDockInset provides rootBottomInset,
                LocalDetailBottomDockInset provides detailBottomInset,
                LocalBottomDockInset provides detailBottomInset,
                LocalAppSnackbarHostState provides snackbar,
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Destination.HOME.route,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(viewportPadding)
                        .consumeWindowInsets(viewportPadding)
                        .background(MaterialTheme.colorScheme.background),
                    enterTransition = transitions.enterTransition,
                    exitTransition = transitions.exitTransition,
                    popEnterTransition = transitions.popEnterTransition,
                    popExitTransition = transitions.popExitTransition,
                ) {
                    appDestination(Destination.HOME.route, isRootTab = true) {
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            HomeScreen(
                                onNavigate = navigateTo,
                                onOpenStop = openStop,
                                onOpenLine = openLine,
                                onOpenSettings = openSettings,
                                onOpenAlertEditor = openAlertEditor,
                            )
                        }
                    }
                    appDestination(Destination.STOPS.route, isRootTab = true) {
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            StopsScreen(onOpenStop = openStop)
                        }
                    }
                    appDestination(Destination.LINES.route, isRootTab = true) {
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            LinesScreen(onOpenLine = openLine)
                        }
                    }
                    appDestination(Destination.ALERTS.route, isRootTab = true) {
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            AlertsScreen(
                                onOpenAlertEditor = openAlertEditor,
                                onChooseStop = { navigateTo(Destination.STOPS) },
                                onOpenFavoriteStop = { openStop(it, null, null) },
                                onOpenSettings = openSettings,
                            )
                        }
                    }
                    appDestination(DetailRoutes.SETTINGS, isRootTab = false) {
                        SettingsScreen(onBack = { navController.popBackStack() })
                    }
                    appDestination(
                        DetailRoutes.STOP,
                        isRootTab = false,
                        arguments = listOf(
                            navArgument("stopId") { type = NavType.StringType },
                            navArgument("line") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                            navArgument("from") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                        deepLinks = listOf(navDeepLink { uriPattern = DetailRoutes.STOP_DEEP_LINK }),
                    ) { entry ->
                        val args = checkNotNull(entry.arguments)
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            StopDetailScreen(
                                stopId = checkNotNull(args.getString("stopId")),
                                highlightLine = args.getString("line"),
                                sharedOrigin = args.getString("from"),
                                onBack = { navController.popBackStack() },
                                onOpenAlertEditor = openAlertEditor,
                            )
                        }
                    }
                    appDestination(
                        DetailRoutes.LINE,
                        isRootTab = false,
                        arguments = listOf(navArgument("lineId") { type = NavType.StringType }),
                    ) { entry ->
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            LineDetailScreen(
                                lineId = checkNotNull(checkNotNull(entry.arguments).getString("lineId")),
                                onBack = { navController.popBackStack() },
                                onOpenStop = openStop,
                            )
                        }
                    }
                }
            }
        }
    }

        activeAlertEditor?.let { request ->
            AlertEditorSheet(
                request = request,
                onDismiss = { activeAlertEditor = null },
                onDeleted = { deleted ->
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val result = snackbar.showSnackbar(
                            message = deletedText,
                            actionLabel = undoText,
                            withDismissAction = false,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            container.restoreAlert(deleted)
                        }
                    }
                },
            )
        }

        InAppMessageHost(
            coordinator = container.inAppCoordinator,
            sessionId = sessionId,
            hostUi = hostUi,
            inAppConfig = inAppConfig,
            reviewGateway = container.reviewGateway,
            nowMs = container::currentTimeMs,
            onNavigate = { destination ->
                when (destination) {
                    InAppActionDestination.HOME -> navigateTo(Destination.HOME)
                    InAppActionDestination.ALERTS -> navigateTo(Destination.ALERTS)
                    InAppActionDestination.SETTINGS -> openSettings()
                    InAppActionDestination.NONE -> Unit
                }
            },
        )
    }
}

/**
 * Signature Moment 2 · Floating Pill Dock: cápsula flotante sobre las 4 pestañas raíz
 * con indicador spring, badge animado de avisos y ocultación limpia en rutas secundarias.
 */
@Composable
private fun FloatingNavDock(
    currentTab: String,
    visible: Boolean,
    alertBadge: Int,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val inputMode = LocalInputModeManager.current
    val selectedTabFocus = remember { FocusRequester() }
    LaunchedEffect(currentTab, visible) {
        // En modo teclado Android reasigna el foco al primer campo si no hay otro destino.
        if (visible && inputMode.inputMode == InputMode.Keyboard) selectedTabFocus.requestFocus()
    }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = DesignTokens.spacingXs,
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = DesignTokens.spacingMd, vertical = DesignTokens.spacingSm)
            .fillMaxWidth()
            .heightIn(min = DesignTokens.floatingDockHeight),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DesignTokens.spacingXs, vertical = DesignTokens.spacingXs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs),
        ) {
            Destination.entries.forEach { dest ->
                val selected = currentTab == dest.route
                FloatingDockItem(
                    destination = dest,
                    selected = selected,
                    alertBadge = alertBadge,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(dest)
                    },
                    modifier = Modifier.weight(1f)
                        .then(if (selected) Modifier.focusRequester(selectedTabFocus) else Modifier),
                )
            }
        }
    }
}

@Composable
private fun FloatingDockItem(
    destination: Destination,
    selected: Boolean,
    alertBadge: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val motion = rememberEffectiveMotionTokens()
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = rememberMotionSpring(),
        label = "dockSelection",
    )
    val pillColor = MaterialTheme.colorScheme.primaryContainer
    val contentTint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .heightIn(min = DesignTokens.touchTargetMin)
            .clip(CircleShape)
            .pressScale(interactionSource)
            .drawBehind {
                if (progress <= 0f) return@drawBehind
                val start = motion.chipIndicatorStartScale
                val w = size.width * (start + (1f - start) * progress)
                val h = size.height * (start + (1f - start) * progress)
                drawRoundRect(
                    color = pillColor.copy(alpha = progress),
                    topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .padding(horizontal = DesignTokens.spacingXs, vertical = DesignTokens.spacingXxs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val badgeLabel = if (destination == Destination.ALERTS) badgeText(alertBadge) else null
        BadgedBox(
            badge = {
                if (destination == Destination.ALERTS) {
                    AlertBadge(count = alertBadge, text = badgeLabel)
                }
            },
        ) {
            Icon(
                imageVector = if (selected) destination.selectedIcon else destination.icon,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(DesignTokens.iconDefault),
            )
        }
        Text(
            text = stringResource(destination.label),
            style = MaterialTheme.typography.labelSmall,
            color = contentTint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
