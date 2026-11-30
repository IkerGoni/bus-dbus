package eus.busdonostia.app.ui.alerts

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.ui.RootInsetsHost
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.LocalRootInsets
import eus.busdonostia.app.ui.components.RootInsets
import eus.busdonostia.app.ui.system.SystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class AlertsGeometryUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun sampleItems(count: Int): List<AlertItem> = (1..count).map { idx ->
        val rule = AlertRule(
            id = "alert-$idx",
            stopId = "10$idx",
            stopName = "Boulevard $idx",
            lineId = "28",
            destination = "Destino $idx",
            minutesAhead = 5,
            active = true,
            createdAtMs = 1_700_000_000_000L + idx,
            mode = AlertMode.NOTIFICATION,
        )
        AlertItem(rule, ComputedAlertStatus.ACTIVE, AlertDetail.NONE, null, null)
    }

    @Test
    fun `estado vacio respeta bottomContent y mantiene CTA por encima del dock`() {
        var bottomContent by mutableStateOf(0.dp)
        val dockPlusNav = 144.dp

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        bottomBar = 48.dp,
                        bottomDock = bottomContent,
                        dockVisible = bottomContent > 0.dp,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("alerts-empty-root")) {
                        AlertsContentView(
                            state = AlertsUiState(loading = false),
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
                            onDelete = {},
                        )
                    }
                }
            }
        }

        val rootHeight = compose.onNodeWithTag("alerts-empty-root").getBoundsInRoot().bottom
        val ctaLabel = context.getString(R.string.alerts_empty_cta)
        val boundsNoDock = compose.onNodeWithText(ctaLabel).getBoundsInRoot()

        bottomContent = dockPlusNav
        compose.waitForIdle()

        val boundsWithDock = compose.onNodeWithText(ctaLabel).getBoundsInRoot()
        assertTrue(
            "El CTA vacío debe quedar por encima de bottomContent ($dockPlusNav)",
            boundsWithDock.bottom <= rootHeight - dockPlusNav,
        )
        assertTrue(
            "El estado vacío debe desplazarse hacia arriba al reservar bottomContent",
            boundsWithDock.bottom < boundsNoDock.bottom,
        )
    }

    @Test
    fun `lista FAB y snackbar respetan bottomContent sin solaparse entre si`() {
        val bottomContent = 144.dp
        val items = sampleItems(8)
        val snackbarMessage = context.getString(R.string.alert_deleted)
        val undoLabel = context.getString(R.string.undo)

        compose.setContent {
            val snackbar = remember { SnackbarHostState() }
            LaunchedEffect(Unit) {
                snackbar.showSnackbar(snackbarMessage, undoLabel)
            }
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        bottomBar = 48.dp,
                        bottomDock = bottomContent,
                        dockVisible = true,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("alerts-root")) {
                        AlertsContentView(
                            state = AlertsUiState(loading = false, active = items),
                            system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                            snackbar = snackbar,
                            onNewAlert = {},
                            onEditAlert = {},
                            onChooseStop = {},
                            onOpenSettings = {},
                            onOpenNotificationSettings = {},
                            onOpenChannelSettings = {},
                            onRefresh = {},
                            onSetActive = { _, _ -> },
                            onDelete = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("alerts-root").getBoundsInRoot().bottom
        val fabLabel = context.getString(R.string.alerts_new)
        val fabBounds = compose.onNode(
            hasClickAction() and hasAnyDescendant(hasText(fabLabel)),
            useUnmergedTree = true,
        ).getBoundsInRoot()
        val snackbarBounds = compose.onNodeWithText(snackbarMessage).getBoundsInRoot()

        val expectedFabBottom = rootHeight - (DesignTokens.spacingLg + bottomContent)
        assertEquals(
            "El FAB debe despejar bottomContent + spacingLg",
            expectedFabBottom.value,
            fabBounds.bottom.value,
            2f,
        )
        assertTrue(
            "El snackbar debe situarse por encima del FAB sin solaparlo",
            snackbarBounds.bottom <= fabBounds.top,
        )

        repeat(8) {
            compose.onNodeWithTag("alerts-root").performTouchInput {
                swipeUp(startY = bottom * 0.65f, endY = bottom * 0.15f)
            }
        }
        compose.waitForIdle()

        val lastCardBounds = compose.onNodeWithText("Destino 8").getBoundsInRoot()
        assertTrue("La última tarjeta debe ser visible tras hacer scroll", lastCardBounds.bottom > lastCardBounds.top)
        assertTrue(
            "La última tarjeta de la lista debe despejar el FAB y el dock al llegar al final",
            lastCardBounds.bottom <= fabBounds.top,
        )
    }

    @Test
    fun `snackbar en estado vacio despeja bottomContent sin sumar hueco del FAB`() {
        val bottomContent = 144.dp
        val snackbarMessage = context.getString(R.string.alert_deleted)
        var activeItems by mutableStateOf(sampleItems(1))

        compose.setContent {
            val snackbar = remember { SnackbarHostState() }
            LaunchedEffect(Unit) { snackbar.showSnackbar(snackbarMessage) }
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        bottomBar = 48.dp,
                        bottomDock = bottomContent,
                        dockVisible = true,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("alerts-empty-snackbar-root")) {
                        AlertsContentView(
                            state = AlertsUiState(loading = false, active = activeItems),
                            system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                            snackbar = snackbar,
                            onNewAlert = {},
                            onEditAlert = {},
                            onChooseStop = {},
                            onOpenSettings = {},
                            onOpenNotificationSettings = {},
                            onOpenChannelSettings = {},
                            onRefresh = {},
                            onSetActive = { _, _ -> },
                            onDelete = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("alerts-empty-snackbar-root").getBoundsInRoot().bottom
        val snackbarWithFab = compose.onNodeWithText(snackbarMessage).getBoundsInRoot()

        activeItems = emptyList()
        compose.waitForIdle()

        val snackbarEmpty = compose.onNodeWithText(snackbarMessage).getBoundsInRoot()
        val expectedEmptyBottom = rootHeight - (DesignTokens.spacingLg + bottomContent)
        assertTrue(
            "El snackbar vacío debe quedar por encima de bottomContent + spacingLg (bottom=${snackbarEmpty.bottom}, max=$expectedEmptyBottom)",
            snackbarEmpty.bottom <= expectedEmptyBottom,
        )
        assertTrue(
            "El snackbar vacío no debe desplazarse hacia arriba por floatingDockHeight (bottom=${snackbarEmpty.bottom}, min=${expectedEmptyBottom - DesignTokens.spacingXl})",
            snackbarEmpty.bottom >= expectedEmptyBottom - DesignTokens.spacingXl,
        )
        assertEquals(
            "Al ocultarse el FAB el snackbar debe bajar exactamente floatingDockHeight",
            DesignTokens.floatingDockHeight.value,
            snackbarEmpty.bottom.value - snackbarWithFab.bottom.value,
            2f,
        )
    }

    @Test
    fun `AlertsContentView dentro de RootInsetsHost despeja el dock medido`() {
        val items = sampleItems(2)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.fillMaxSize().testTag("alerts-shell-root")) {
                        RootInsetsHost(
                            routeShowsDock = true,
                            topChrome = WindowInsets(top = 24.dp),
                            horizontalChrome = WindowInsets(0.dp),
                            bottomChrome = WindowInsets(bottom = 48.dp),
                            imeInsets = WindowInsets(0.dp),
                            dock = { onMeasured ->
                                Box(
                                    Modifier
                                        .testTag("dock")
                                        .fillMaxWidth()
                                        .height(80.dp),
                                )
                                onMeasured(80.dp)
                            },
                        ) {
                            AlertsContentView(
                                state = AlertsUiState(loading = false, active = items),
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
                                onDelete = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("alerts-shell-root").getBoundsInRoot().bottom
        val fabLabel = context.getString(R.string.alerts_new)
        val fabBounds = compose.onNode(
            hasClickAction() and hasAnyDescendant(hasText(fabLabel)),
            useUnmergedTree = true,
        ).getBoundsInRoot()
        val expectedBottomContent = DesignTokens.bottomDockClearance + 48.dp
        assertEquals(
            (rootHeight - expectedBottomContent - DesignTokens.spacingLg).value,
            fabBounds.bottom.value,
            2f,
        )
    }
}
