package eus.busdonostia.app.ui.alerts

import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.DraftError
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.LocalRootInsets
import eus.busdonostia.app.ui.components.RootInsets
import eus.busdonostia.app.ui.system.BlockedChannelNotice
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
class AlertEditGeometryUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun filledState(): AlertEditUiState = AlertEditUiState(
        loading = false,
        draft = AlertDraft(
            stopId = "1281",
            stopName = "Boulevard 15",
            lineId = "28",
            destination = "Ospitaleak",
            minutesAhead = 5,
            mode = AlertMode.ALARM,
        ),
        stopName = "Boulevard 15",
        stopLines = listOf("5", "26", "28"),
        destinations = listOf("Ospitaleak", "Amara"),
        alarmTimeoutSec = 90,
    )

    @Test
    fun `CTA Guardar sube con IME sin duplicar padding en la columna hermana desplazable`() {
        var bottomInset by mutableStateOf(48.dp)
        var hostView: View? = null
        val state = filledState()

        compose.setContent {
            hostView = LocalView.current
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        topBar = 24.dp,
                        bottomBar = 48.dp,
                        imeBottom = if (bottomInset > 48.dp) bottomInset else 0.dp,
                        dockVisible = false,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("edit-root")) {
                        AlertEditContentView(
                            state = state,
                            modeChannelNotice = BlockedChannelNotice.NONE,
                            onDone = {},
                            onOpenChannelSettings = {},
                            onOpenStopPicker = {},
                            onCloseStopPicker = {},
                            onStopQuery = {},
                            onSelectStop = {},
                            onSelectLine = {},
                            onSelectDestination = {},
                            onSetMinutes = {},
                            onSetMode = {},
                            onSave = {},
                            onConfirmConflict = {},
                            onDismissConflict = {},
                            bottomCtaInsets = WindowInsets(bottom = bottomInset),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("edit-root").getBoundsInRoot().bottom
        val saveLabel = context.getString(R.string.alert_save)
        val saveClosed = compose.onNodeWithText(saveLabel).getBoundsInRoot()
        assertEquals(
            "Con IME cerrado el botón Guardar despeja los 48 dp inferiores más spacingSm",
            (rootHeight - 48.dp - DesignTokens.spacingSm).value,
            saveClosed.bottom.value,
            2f,
        )

        bottomInset = 280.dp
        compose.runOnUiThread {
            val withIme = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 280))
                .build()
            ViewCompat.dispatchApplyWindowInsets(checkNotNull(hostView), withIme)
        }
        compose.waitForIdle()

        val saveWithIme = compose.onNodeWithText(saveLabel).getBoundsInRoot()
        assertEquals(
            "El botón Guardar debe subir exactamente el delta del IME",
            232f,
            saveClosed.bottom.value - saveWithIme.bottom.value,
            2f,
        )
        assertTrue(
            "El botón Guardar debe quedar estrictamente por encima del IME (280 dp)",
            saveWithIme.bottom <= rootHeight - 280.dp,
        )

        repeat(8) {
            compose.onNodeWithTag("edit-root").performTouchInput {
                swipeUp(startY = saveWithIme.top.value * 0.85f, endY = saveWithIme.top.value * 0.25f)
            }
        }
        compose.waitForIdle()

        val alarmNote = context.getString(R.string.alert_preview_alarm_note, state.alarmTimeoutSec)
        val lastItemBounds = compose.onNodeWithText(alarmNote).getBoundsInRoot()
        assertTrue("El último bloque debe ser visible tras hacer scroll", lastItemBounds.bottom > lastItemBounds.top)
        val gapAboveCta = saveWithIme.top - lastItemBounds.bottom
        assertTrue(
            "El último bloque del formulario debe quedar justo encima de la barra CTA, sin padding IME duplicado (gap=$gapAboveCta)",
            gapAboveCta >= 0.dp && gapAboveCta <= 64.dp,
        )
    }

    @Test
    fun `bottomChromeOrImeInsets por defecto responde a WindowInsetsCompat de nav bar cutout e IME`() {
        var hostView: View? = null
        val state = filledState()

        compose.setContent {
            hostView = LocalView.current
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    Box(Modifier.fillMaxSize().testTag("edit-insets-root")) {
                        AlertEditContentView(
                            state = state,
                            modeChannelNotice = BlockedChannelNotice.NONE,
                            onDone = {},
                            onOpenChannelSettings = {},
                            onOpenStopPicker = {},
                            onCloseStopPicker = {},
                            onStopQuery = {},
                            onSelectStop = {},
                            onSelectLine = {},
                            onSelectDestination = {},
                            onSetMinutes = {},
                            onSetMode = {},
                            onSave = {},
                            onConfirmConflict = {},
                            onDismissConflict = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("edit-insets-root").getBoundsInRoot().bottom
        val saveLabel = context.getString(R.string.alert_save)
        val view = checkNotNull(hostView)

        compose.runOnUiThread {
            val navAndCutout = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, 0, 0, 40))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, navAndCutout)
        }
        compose.waitForIdle()

        val saveWithCutout = compose.onNodeWithText(saveLabel).getBoundsInRoot()

        compose.runOnUiThread {
            val withIme = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, 0, 0, 40))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 260))
                .build()
            ViewCompat.dispatchApplyWindowInsets(view, withIme)
        }
        compose.waitForIdle()

        val saveWithIme = compose.onNodeWithText(saveLabel).getBoundsInRoot()
        assertEquals(
            "bottomChromeOrImeInsets debe usar la unión (260 - 40 = 220 px) sin sumar nav bar + IME",
            220f,
            saveWithCutout.bottom.value - saveWithIme.bottom.value,
            2f,
        )
        assertTrue(
            "El botón Guardar debe quedar estrictamente por encima del IME real (260 px)",
            saveWithIme.bottom <= rootHeight - 260.dp,
        )

        repeat(8) {
            compose.onNodeWithTag("edit-insets-root").performTouchInput {
                swipeUp(startY = saveWithIme.top.value * 0.85f, endY = saveWithIme.top.value * 0.25f)
            }
        }
        compose.waitForIdle()

        val alarmNote = context.getString(R.string.alert_preview_alarm_note, state.alarmTimeoutSec)
        val lastItemBounds = compose.onNodeWithText(alarmNote).getBoundsInRoot()
        assertTrue(
            "Con IME real despachado el último bloque del formulario debe seguir siendo visible",
            lastItemBounds.bottom > lastItemBounds.top,
        )
        val gapAboveCta = saveWithIme.top - lastItemBounds.bottom
        assertTrue(
            "La columna hermana desplazable no debe aplicar imePadding duplicado (gap=$gapAboveCta)",
            gapAboveCta >= 0.dp && gapAboveCta <= 64.dp,
        )
    }

    @Test
    fun `estado no encontrado en AlertEditContentView respeta bottomContent`() {
        var bottomBar by mutableStateOf(0.dp)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        bottomBar = bottomBar,
                        dockVisible = false,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("edit-notfound-root")) {
                        AlertEditContentView(
                            state = AlertEditUiState(loading = false, notFound = true),
                            modeChannelNotice = BlockedChannelNotice.NONE,
                            onDone = {},
                            onOpenChannelSettings = {},
                            onOpenStopPicker = {},
                            onCloseStopPicker = {},
                            onStopQuery = {},
                            onSelectStop = {},
                            onSelectLine = {},
                            onSelectDestination = {},
                            onSetMinutes = {},
                            onSetMode = {},
                            onSave = {},
                            onConfirmConflict = {},
                            onDismissConflict = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val rootHeight = compose.onNodeWithTag("edit-notfound-root").getBoundsInRoot().bottom
        val backLabel = context.getString(R.string.back)
        val boundsNoInset = compose.onNodeWithText(backLabel).getBoundsInRoot()

        bottomBar = 48.dp
        compose.waitForIdle()

        val boundsWithInset = compose.onNodeWithText(backLabel).getBoundsInRoot()
        assertTrue(
            "El botón Volver en estado no encontrado debe desplazarse arriba al aplicar bottomContent",
            boundsWithInset.bottom < boundsNoInset.bottom,
        )
        assertTrue(
            "El botón Volver debe quedar por encima de la barra inferior",
            boundsWithInset.bottom <= rootHeight - 48.dp,
        )
    }

    @Test
    fun `errores de validacion hacen auto scroll sobre Guardar con IME sin swipe manual`() {
        val base = filledState()
        var uiState by mutableStateOf(
            base.copy(
                draft = base.draft.copy(lineId = null, destination = null),
                errors = emptyList(),
                showErrors = false,
            ),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        topBar = 24.dp,
                        bottomBar = 48.dp,
                        imeBottom = 280.dp,
                        dockVisible = false,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("edit-errors-root")) {
                        AlertEditContentView(
                            state = uiState,
                            modeChannelNotice = BlockedChannelNotice.NONE,
                            onDone = {},
                            onOpenChannelSettings = {},
                            onOpenStopPicker = {},
                            onCloseStopPicker = {},
                            onStopQuery = {},
                            onSelectStop = {},
                            onSelectLine = {},
                            onSelectDestination = {},
                            onSetMinutes = {},
                            onSetMode = {},
                            onSave = {},
                            onConfirmConflict = {},
                            onDismissConflict = {},
                            bottomCtaInsets = WindowInsets(bottom = 280.dp),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        uiState = uiState.copy(
            errors = listOf(DraftError.NO_LINE),
            showErrors = true,
        )
        compose.waitForIdle()

        val saveLabel = context.getString(R.string.alert_save)
        val errorLabel = context.getString(R.string.alert_error_no_line)
        val saveBounds = compose.onNodeWithText(saveLabel).getBoundsInRoot()
        val errorBounds = compose.onNodeWithText(errorLabel).getBoundsInRoot()

        assertTrue("El error debe ser visible sin swipe manual", errorBounds.bottom > errorBounds.top)
        assertTrue("El error debe quedar dentro de la parte superior del viewport", errorBounds.top >= 0.dp)
        val gapAboveCta = saveBounds.top - errorBounds.bottom
        assertTrue(
            "El error debe quedar sobre el CTA Guardar con holgura acotada (gap=$gapAboveCta)",
            gapAboveCta >= 8.dp && gapAboveCta <= 64.dp,
        )
    }

    @Test
    fun `selector de antelacion muestra slider sin chips rapidos clickables duplicados`() {
        val state = filledState()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                ) {
                    AlertEditContentView(
                        state = state,
                        modeChannelNotice = BlockedChannelNotice.NONE,
                        onDone = {},
                        onOpenChannelSettings = {},
                        onOpenStopPicker = {},
                        onCloseStopPicker = {},
                        onStopQuery = {},
                        onSelectStop = {},
                        onSelectLine = {},
                        onSelectDestination = {},
                        onSetMinutes = {},
                        onSetMode = {},
                        onSave = {},
                        onConfirmConflict = {},
                        onDismissConflict = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription(context.getString(R.string.alert_minutes_slider)).assertExists()
        listOf(2, 5, 10, 15).forEach { minutes ->
            val chipLabel = context.getString(R.string.alert_minutes_chip, minutes)
            compose.onNode(hasText(chipLabel) and hasClickAction()).assertDoesNotExist()
        }
    }

    @Test
    fun `cambiar errores con showErrors activo no fuerza scroll al final pero pulsar Guardar si`() {
        val base = filledState()
        var uiState by mutableStateOf(
            base.copy(
                draft = base.draft.copy(stopId = null, stopName = null, lineId = null, destination = null),
                stopName = null,
                stopLines = emptyList(),
                destinations = emptyList(),
                errors = listOf(DraftError.NO_STOP, DraftError.NO_LINE),
                showErrors = false,
            ),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalDensity provides Density(1f),
                    LocalRootInsets provides RootInsets(
                        topBar = 24.dp,
                        bottomBar = 48.dp,
                        imeBottom = 280.dp,
                        dockVisible = false,
                        horizontalConsumedByShell = true,
                    ),
                ) {
                    Box(Modifier.fillMaxSize().testTag("edit-errors-scroll-root")) {
                        AlertEditContentView(
                            state = uiState,
                            modeChannelNotice = BlockedChannelNotice.NONE,
                            onDone = {},
                            onOpenChannelSettings = {},
                            onOpenStopPicker = {},
                            onCloseStopPicker = {},
                            onStopQuery = {},
                            onSelectStop = {},
                            onSelectLine = {},
                            onSelectDestination = {},
                            onSetMinutes = {},
                            onSetMode = {},
                            onSave = {},
                            onConfirmConflict = {},
                            onDismissConflict = {},
                            bottomCtaInsets = WindowInsets(bottom = 280.dp),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        uiState = uiState.copy(showErrors = true)
        compose.waitForIdle()

        val saveLabel = context.getString(R.string.alert_save)
        val saveBounds = compose.onNodeWithText(saveLabel).getBoundsInRoot()
        val initialErrorBounds = compose.onNodeWithText(context.getString(R.string.alert_error_no_stop)).getBoundsInRoot()
        assertTrue(
            "El primer showErrors debe desplazar los errores por encima del CTA Guardar",
            initialErrorBounds.bottom > initialErrorBounds.top && initialErrorBounds.bottom <= saveBounds.top,
        )

        // Usuario sube manualmente a la cabecera del formulario para elegir parada y línea.
        repeat(8) {
            compose.onNodeWithTag("edit-errors-scroll-root").performTouchInput {
                swipeDown(startY = saveBounds.top.value * 0.25f, endY = saveBounds.top.value * 0.85f)
            }
        }
        compose.waitForIdle()

        val stepStopLabel = context.getString(R.string.alert_step_stop).uppercase()
        val topBefore = compose.onNodeWithText(stepStopLabel).getBoundsInRoot().top
        assertTrue("El bloque superior debe ser visible tras volver arriba (top=$topBefore)", topBefore >= 0.dp)

        // Elegir parada cambia errors a [NO_LINE] manteniendo showErrors = true: NO debe saltar al final.
        uiState = uiState.copy(
            draft = uiState.draft.copy(stopId = "1281", stopName = "Boulevard 15"),
            stopName = "Boulevard 15",
            stopLines = listOf("5", "26", "28"),
            errors = listOf(DraftError.NO_LINE),
        )
        compose.waitForIdle()

        val topAfter = compose.onNodeWithText(stepStopLabel).getBoundsInRoot().top
        assertTrue(
            "Cambiar errores con showErrors activo no debe forzar scroll abajo (antes=$topBefore, despues=$topAfter)",
            kotlin.math.abs((topAfter - topBefore).value) < 4f,
        )

        // Volver a pulsar Guardar incrementa saveAttempt y sí desplaza a los errores pendientes.
        compose.onNodeWithText(saveLabel).performClick()
        compose.waitForIdle()

        val noLineBounds = compose.onNodeWithText(context.getString(R.string.alert_error_no_line)).getBoundsInRoot()
        assertTrue(
            "Pulsar Guardar con errores pendientes debe hacer scroll al error",
            noLineBounds.bottom > noLineBounds.top && noLineBounds.top >= 0.dp && noLineBounds.bottom <= saveBounds.top,
        )
    }
}
