package eus.busdonostia.app.ui.alerts

import android.app.Activity
import android.content.Context
import androidx.activity.compose.LocalActivity
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.TestData
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertDetail
import eus.busdonostia.app.domain.AlertDraft
import eus.busdonostia.app.domain.AlertItem
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertTriggerPreview
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalRow
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.ArrivalsView
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.ComputedAlertStatus
import eus.busdonostia.app.domain.DegradedReason
import eus.busdonostia.app.domain.UNKNOWN_DESTINATION
import eus.busdonostia.app.domain.displayDestination
import eus.busdonostia.app.domain.ClockDriftDiagnostic
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.home.HomeContent
import eus.busdonostia.app.ui.home.HomeUiState
import eus.busdonostia.app.ui.settings.ClockDriftNotice
import eus.busdonostia.app.ui.stopdetail.StopDetailContent
import eus.busdonostia.app.ui.stopdetail.StopDetailUiState
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import eus.busdonostia.app.ui.theme.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Cobertura completa de la hoja única de aviso (P1-1), los seis puntos de entrada,
 * tarjeta de próximo aviso en Inicio (P1-7) y diagnóstico de deriva en Ajustes (P2-1).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertEditorSheetUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun hojaConEtaSinEtaYEdicionRespetaJerarquiaPresetsYCtaUnico() {
        val triggerMs = 1_700_000_000_000L
        var state by mutableStateOf(
            AlertEditUiState(
                loading = false,
                draft = AlertDraft(
                    stopId = "1281",
                    stopName = "Boulevard 15",
                    lineId = "28",
                    destination = "Ospitaleak",
                    minutesAhead = 5,
                    mode = AlertMode.NOTIFICATION,
                ),
                stopName = "Boulevard 15",
                stopLines = listOf("28"),
                destinations = listOf("Ospitaleak"),
                liveEtaMinutes = 10,
                triggerPreview = AlertTriggerPreview.Scheduled(triggerMs, waitMinutes = 5, remainingMin = 10),
            ),
        )
        var deleteClicks = 0

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertEditorSheetContent(
                        state = state,
                        onSetMinutes = { m -> state = state.copy(draft = state.draft.copy(minutesAhead = m)) },
                        onDelete = { deleteClicks++ },
                    )
                }
            }
        }

        // 1. Con ETA = 10 min: muestra ETA, «Sonará hacia las HH:mm», preset 5 habilitado, 10 y 15 deshabilitados.
        compose.onNodeWithText(context.getString(R.string.minutes_short, 10)).assertExists()
        compose.onNodeWithText(context.getString(R.string.alert_sheet_trigger_clock, clockOf(triggerMs))).assertExists()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.alert_minutes_chip, 5))).assertIsEnabled()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.alert_minutes_chip, 10))).assertIsNotEnabled()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.alert_minutes_chip, 15))).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.alert_save)).assertExists()
        compose.onNodeWithText(context.getString(R.string.alert_delete)).assertDoesNotExist()

        // 2. Antelación >= ETA: «Sonará al guardar».
        state = state.copy(
            draft = state.draft.copy(minutesAhead = 10),
            triggerPreview = AlertTriggerPreview.ImmediateOnSave(remainingMin = 10),
        )
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.alert_sheet_trigger_immediate)).assertExists()

        // 3. Sin ETA: «Antes del próximo 28» y todos los presets habilitados.
        state = state.copy(
            liveEtaMinutes = null,
            triggerPreview = AlertTriggerPreview.NoEta,
        )
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.alert_sheet_trigger_next_line, "28")).assertExists()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.alert_minutes_chip, 5))).assertIsEnabled()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.alert_minutes_chip, 10))).assertIsEnabled()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.alert_minutes_chip, 15))).assertIsEnabled()

        // 4. Modo edición: CTA «Guardar cambios» y botón «Eliminar aviso».
        state = state.copy(isEditing = true)
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.alert_save_changes)).assertExists()
        compose.onNodeWithText(context.getString(R.string.alert_delete)).performScrollTo().performClick()
        assertEquals(1, deleteClicks)
    }

    @Test
    fun chipsDeDestinoMuestranElNombreNormalizadoYDevuelvenElTextoCrudo() {
        val raw = "BentaBerri-Berio-Añorga-Belartza"
        val selected = mutableListOf<String?>()
        var state by mutableStateOf(
            AlertEditUiState(
                loading = false,
                draft = AlertDraft(stopId = "1096", stopName = "Estaciones- Renfe- Bus- Geltokiak", lineId = "25", minutesAhead = 5),
                stopName = "Estaciones- Renfe- Bus- Geltokiak",
                stopLines = listOf("25"),
                destinations = listOf(raw, "Boulevard"),
            ),
        )
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertEditorSheetContent(
                        state = state,
                        onSelectDestination = { dest ->
                            selected += dest
                            state = state.copy(draft = state.draft.copy(destination = dest))
                        },
                    )
                }
            }
        }

        val shown = "Benta Berri-Berio-Añorga-Belartza"
        compose.onNodeWithText("Estaciones - Renfe - Bus - Geltokiak").assertExists()
        compose.onNodeWithText(raw).assertDoesNotExist()
        compose.onNode(hasClickAction() and hasText(shown)).performClick()
        compose.waitForIdle()

        assertEquals("El callback devuelve el destino crudo", listOf<String?>(raw), selected)
        // La comparación de la selección también usa el crudo: el chip queda marcado.
        compose.onNode(hasClickAction() and hasText(shown)).assertIsSelected()
        compose.onNodeWithText(raw).assertDoesNotExist()
    }

    @Test
    fun sinVivoMuestraCualquierDestinoExplicitoYEdicionConservaGuardadoYLegadoYGrafia() {
        val anyLabel = context.getString(R.string.alert_any_destination)
        var state by mutableStateOf(
            AlertEditUiState(
                loading = false,
                draft = AlertDraft(stopId = "445", stopName = "Ubarburu 54", lineId = "26", destination = null, minutesAhead = 5),
                stopName = "Ubarburu 54",
                stopLines = listOf("26"),
                destinations = emptyList(),
            ),
        )
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertEditorSheetContent(state = state)
                }
            }
        }

        // 1. Sin vivo en Ubarburu 54 L26: «Cualquier destino» explícito y seleccionado, cero cadenas de catálogo.
        compose.onNode(hasClickAction() and hasText(anyLabel)).assertIsSelected()
        compose.onNodeWithText("Amara - Riberas - Poligono 27").assertDoesNotExist()

        // 2. Un destino vivo con draft.destination == null: la cabecera sigue siendo «Cualquier destino» y ofrece ambos chips.
        state = state.copy(destinations = listOf("Martutene"))
        compose.waitForIdle()
        compose.onNode(hasClickAction() and hasText(anyLabel)).assertIsSelected()
        compose.onNode(hasClickAction() and hasText("Martutene")).assertExists()
        assertEquals(2, compose.onAllNodesWithText(anyLabel).fetchSemanticsNodes().size)

        // 3. Edición offline con destino nominal guardado: conserva y selecciona el destino guardado.
        state = state.copy(
            isEditing = true,
            draft = state.draft.copy(destination = "Amara-Altza"),
            destinations = listOf("Amara - Altza"),
        )
        compose.waitForIdle()
        // Deduplica por destinationsMatch y gana la grafía guardada (`Amara-Altza`).
        compose.onNode(hasClickAction() and hasText("Amara-Altza")).assertIsSelected()
        compose.onNodeWithText("Amara - Altza").assertDoesNotExist()

        // 4. Edición offline con marcador heredado (`Servicio programado`): se muestra como Cualquier destino explícito y sin chip heredado.
        state = state.copy(
            draft = state.draft.copy(destination = UNKNOWN_DESTINATION),
            destinations = emptyList(),
        )
        compose.waitForIdle()
        compose.onNode(hasClickAction() and hasText(anyLabel)).assertIsSelected()
        compose.onNodeWithText(UNKNOWN_DESTINATION).assertDoesNotExist()
    }

    @Test
    fun hojaSinParadaMuestraBuscadorInlineYSeleccionaSinExponerStopId() {
        val picked = mutableListOf<CatalogStop>()
        val stop = CatalogStop("1281", "Boulevard 15", listOf("28", "5"), listOf("Ospitaleak"), null, null)

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertEditorSheetContent(
                        state = AlertEditUiState(
                            loading = false,
                            pickingStop = true,
                            stopQuery = "Boule",
                            stopResults = listOf(stop),
                        ),
                        onSelectStop = { picked += it },
                    )
                }
            }
        }

        compose.onNodeWithText("Boulevard 15").assertExists()
        compose.onNodeWithText("1281", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Boulevard 15").performClick()
        assertEquals(listOf(stop), picked)
    }

    @Test
    fun detalleDeParadaAbreLaMismaHojaEnLosCuatroContextosDeParada() {
        val now = 1_700_000_000_000L
        val a28 = Arrival("28", "32", "Ospitaleak", 12, null, ArrivalSource.LIVE, now, null)
        val a5 = Arrival("5", "5", "Benta Berri", 8, null, ArrivalSource.LIVE, now, null)
        val activeRule5 = AlertRule("rule-5", "1281", "Boulevard 15", "5", "Benta Berri", 5, true, now)
        val requests = mutableListOf<AlertEditorRequest>()
        val state = mutableStateOf(
            StopDetailUiState(
                stopId = "1281",
                name = "Boulevard 15",
                lineIds = listOf("28", "5"),
                view = ArrivalsView.Live(listOf(a28, a5), null, now),
                rows = listOf(ArrivalRow("r28", a28, 12), ArrivalRow("r5", a5, 8)),
                activeAlertsByLine = mapOf("5" to activeRule5),
            ),
        )

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    StopDetailContent(
                        state = state.value,
                        highlightLine = null,
                        sharedOrigin = null,
                        hasDirections = false,
                        onBack = {},
                        onOpenDirections = {},
                        onToggleStopStar = {},
                        onSelectLine = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                    )
                }
            }
        }

        // Entrada 1: campana de llegada sin aviso -> New con target real
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_alert_for_arrival, "28", "Ospitaleak"))
            .performClick()
        val firstReq = requests.last() as AlertEditorRequest.New
        assertEquals("1281", firstReq.stopId)
        assertEquals("28", firstReq.lineId)
        assertEquals("Ospitaleak", firstReq.destination)
        assertEquals(12, firstReq.target?.minutes)

        // Entrada 2: campana con aviso activo -> Edit por id real
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_edit_alert_for_arrival, "5", "Benta Berri"))
            .performClick()
        assertEquals(AlertEditorRequest.Edit("rule-5"), requests.last())

        // Entrada 3: sin servicio -> New(stop)
        state.value = state.value.copy(
            view = ArrivalsView.Degraded(DegradedReason.NO_SERVICE, emptyList(), null, now),
            rows = emptyList(),
        )
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.stop_create_alert)).performClick()
        assertEquals(AlertEditorRequest.New(stopId = "1281"), requests.last())

        // Entrada 4: vacío filtrado -> New(stop, línea)
        state.value = state.value.copy(
            selectedLine = "28",
            view = ArrivalsView.Live(emptyList(), null, now),
            rows = emptyList(),
        )
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.stop_filtered_empty_alert)).performClick()
        assertEquals(AlertEditorRequest.New(stopId = "1281", lineId = "28"), requests.last())
    }

    @Test
    fun inicioDestacaHoraDelProximoAvisoTocaTarjetaAEditYParadaADetalle() {
        val now = 1_700_000_000_000L
        val triggerMs = now + 21 * 60_000L
        val rule = AlertRule("next-1", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, now)
        val arrival = Arrival("28", "32", "Ospitaleak", 26, null, ArrivalSource.LIVE, now, null)
        val requests = mutableListOf<AlertEditorRequest>()
        val openedStops = mutableListOf<Triple<String, String?, String?>>()
        val toggled = mutableListOf<Pair<String, Boolean>>()

        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    HomeContent(
                        state = HomeUiState(
                            catalogReady = true,
                            alertsLoaded = true,
                            nextAlert = AlertItem(rule, ComputedAlertStatus.ACTIVE, AlertDetail.NONE, arrival, 26),
                            nextAlertView = ArrivalsView.Live(listOf(arrival), null, now),
                            nextAlertTriggerPreview = AlertTriggerPreview.Scheduled(triggerMs, waitMinutes = 21, remainingMin = 26),
                        ),
                        onNavigate = {},
                        onOpenStop = { stop, line, from -> openedStops += Triple(stop, line, from) },
                        onOpenLine = {},
                        onOpenSettings = {},
                        onQueryChange = {},
                        expandedKey = null,
                        onToggleFavorite = {},
                        onRefresh = {},
                        onOpenAlertEditor = { requests += it },
                        onToggleNextAlert = { r, active -> toggled += r.id to active },
                    )
                }
            }
        }

        // Destaca la hora del aviso y muestra el bus como dato secundario.
        val expectedHeadline = context.getString(R.string.alert_next_in_clock, 21, clockOf(triggerMs))
        compose.onNodeWithText(expectedHeadline).assertExists()
        compose.onNodeWithText("Ospitaleak").assertExists()
        compose.onNodeWithTag("alert-card-eta", useUnmergedTree = true).assertExists()

        // Tocar la tarjeta abre Edit(id).
        compose.onNodeWithText(expectedHeadline).performClick()
        assertEquals(listOf(AlertEditorRequest.Edit("next-1")), requests)

        // Tocar el nombre de la parada abre su detalle.
        compose.onNodeWithContentDescription(context.getString(R.string.a11y_open_stop_detail, "Boulevard 15"))
            .performClick()
        assertEquals("1281", openedStops.single().first)
        assertEquals("28", openedStops.single().second)

        // El switch del próximo aviso dispara callback.
        val switchLabel = context.getString(R.string.alert_active_switch_for, "Boulevard 15", "28", "Ospitaleak")
        compose.onNodeWithContentDescription(switchLabel).performClick()
        assertEquals(listOf("next-1" to false), toggled)
    }

    @Test
    fun fabDeProduccionDeMisAvisosAbreLaHojaEnNew() {
        val requests = mutableListOf<AlertEditorRequest>()
        val rule = AlertRule("a1", "1281", "Boulevard 15", "28", "Ospitaleak", 5, true, 1_700_000_000_000L)
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    AlertsContentView(
                        state = AlertsUiState(
                            loading = false,
                            active = listOf(AlertItem(rule, ComputedAlertStatus.ACTIVE, AlertDetail.NONE, null, null)),
                        ),
                        system = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
                        snackbar = remember { SnackbarHostState() },
                        onNewAlert = { requests += AlertEditorRequest.New() },
                        onEditAlert = { requests += AlertEditorRequest.Edit(it) },
                        onChooseStop = {},
                        onOpenSettings = {},
                        onOpenNotificationSettings = {},
                        onOpenChannelSettings = {},
                        onRefresh = {},
                        onSetActive = { _, _ -> },
                    )
                }
            }
        }

        compose.onNodeWithText(context.getString(R.string.alerts_new), useUnmergedTree = true).performClick()
        assertEquals(listOf(AlertEditorRequest.New()), requests)
    }

    @Test
    fun diagnosticoDeDerivaEnAjustesMuestraBannerConDesfaseReal() {
        val drift = mutableStateOf(
            ClockDriftDiagnostic(driftMinutes = 360, thresholdMinutes = 5, observedAtMs = 1_700_000_000_000L),
        )
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    ClockDriftNotice(drift.value)
                }
            }
        }

        compose.onNodeWithText(
            context.getString(R.string.settings_clock_drift_banner, context.getString(R.string.hours_short, 6)),
        ).assertExists()

        drift.value = drift.value.copy(driftMinutes = 95)
        compose.waitForIdle()
        compose.onNodeWithText(
            context.getString(R.string.settings_clock_drift_banner, context.getString(R.string.hours_minutes_short, 1, 35)),
        ).assertExists()
    }

    @Test
    fun restauraLaHojaAbiertaYElBorradorDelBuscador() {
        val restoration = StateRestorationTester(compose)
        val recreatingActivity = object : Activity() {
            override fun isChangingConfigurations() = true
        }
        restoration.setContent {
            var request by rememberSaveable(stateSaver = AlertEditorRequestSaver) {
                mutableStateOf<AlertEditorRequest?>(null)
            }
            BusDonostiaTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalActivity provides recreatingActivity,
                ) {
                    androidx.compose.material3.Button(onClick = { request = AlertEditorRequest.New() }) {
                        androidx.compose.material3.Text(context.getString(R.string.alerts_new))
                    }
                    request?.let { AlertEditorSheet(it, onDismiss = { request = null }) }
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.alerts_new)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Boulevard")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("alert-editor-sheet").assertExists()
        compose.onNodeWithText("Boulevard", useUnmergedTree = true).assertExists()
    }

    @Test
    fun salirSinDismissDescartaElBorradorAlReabrirLaMismaPeticion() {
        val request = AlertEditorRequest.New()
        val visible = mutableStateOf(true)
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    if (visible.value) AlertEditorSheet(request, onDismiss = {})
                }
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("Boulevard")
        compose.runOnIdle { visible.value = false }
        compose.onNodeWithTag("alert-editor-sheet").assertDoesNotExist()
        compose.runOnIdle { visible.value = true }
        compose.onNodeWithTag("alert-editor-sheet").assertExists()
        compose.onNodeWithText("Boulevard", useUnmergedTree = true).assertDoesNotExist()
    }

    private data class CardScenario(
        val language: String,
        val fontScale: Float,
        val width: Int,
        val home: Boolean = false,
        val eta: Boolean = false,
        val notMonitored: Boolean = false,
    ) {
        val inContractMatrix get() = width in listOf(320, 360) && fontScale in listOf(1f, 1.3f)
    }

    private val cardTime = 1_700_000_000_000L

    private fun localizedContext(case: CardScenario): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(case.language))
        config.fontScale = case.fontScale
        return context.createConfigurationContext(config)
    }

    @Composable
    private fun CatalogCards(
        case: CardScenario,
        destinations: List<String>,
    ) {
        val resources = remember(case) { localizedContext(case) }
        val density = LocalDensity.current.density
        CompositionLocalProvider(
            LocalContext provides resources,
            LocalConfiguration provides resources.resources.configuration,
            LocalDensity provides Density(density, case.fontScale),
        ) {
            BusDonostiaTheme {
                Box(Modifier.requiredWidth(case.width.dp).padding(horizontal = DesignTokens.spacingLg)) {
                    // Cada tarjeta recibe las mismas restricciones que en la lista de producción.
                    for (destination in destinations) {
                        val arrival = Arrival("28", "32", destination, 12, null, ArrivalSource.LIVE, cardTime, null)
                        val rule = AlertRule("a1", "1", "Boulevard 9", "28", destination, 5, true, cardTime)
                        AlertSummaryCard(
                            item = AlertItem(
                                rule, ComputedAlertStatus.ACTIVE, AlertDetail.NONE,
                                arrival.takeIf { case.eta }, 12.takeIf { case.eta },
                            ),
                            stopView = null,
                            onEdit = {},
                            onActiveChange = {},
                            badgeModifier = Modifier.testTag("catalog-badge"),
                            onOpenStop = if (case.home) ({}) else null,
                            highlightNextAlert = case.home,
                            notMonitored = case.notMonitored,
                            triggerPreview = if (case.eta) AlertTriggerPreview.Scheduled(cardTime, 7, 12)
                            else AlertTriggerPreview.NoEta,
                        )
                    }
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun boulevardUsaElAnchoCompletoA280ConFuenteGrande() {
        compose.setContent { CatalogCards(CardScenario("es", 1.5f, 280), listOf("Boulevard")) }
        val title = compose.onNodeWithTag("alert-card-title", useUnmergedTree = true)
        val badge = compose.onNodeWithTag("catalog-badge", useUnmergedTree = true).fetchSemanticsNode()
        val bounds = title.fetchSemanticsNode().boundsInRoot
        assertEquals(badge.boundsInRoot.left, bounds.left)
        assertTrue(bounds.bottom <= badge.boundsInRoot.top)
        title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            val results = mutableListOf<TextLayoutResult>()
            it(results)
            assertEquals(1, results.single().lineCount)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun elDestinoCortoConservaSuColumnaEntreLaLineaYElInterruptor() {
        compose.setContent { CatalogCards(CardScenario("es", 1.5f, 280), listOf("Altza")) }
        val title = compose.onNodeWithTag("alert-card-title", true).fetchSemanticsNode().boundsInRoot
        val badge = compose.onNodeWithTag("catalog-badge", true).fetchSemanticsNode().boundsInRoot
        val toggle = compose.onNodeWithTag("alert-card-switch", true).fetchSemanticsNode().boundsInRoot
        assertTrue(badge.right <= title.left && title.right <= toggle.left)
    }

    private fun assertTitleBreaks(case: CardScenario, result: TextLayoutResult) {
        val input = result.layoutInput
        val text = input.text.text
        fun attachedSeparator(c: Char) = c in "-–—/"
        fun boundary(c: Char) = c.isWhitespace() || c == '\u200B' || attachedSeparator(c)
        for (line in 1 until result.lineCount) {
            val start = result.getLineStart(line)
            val previous = text[start - 1]
            val next = text[start]
            val message = "$case: ${text.take(start)} | ${text.drop(start)}"
            assertTrue("Separador separado de su palabra: $message", !attachedSeparator(next) || boundary(previous))
            if (boundary(previous) || next.isWhitespace() || next == '\u200B') continue
            // Fuera de la matriz se permite partir solo una palabra mayor que toda la tarjeta.
            val word = text.take(start).takeLastWhile { !boundary(it) } +
                text.drop(start).takeWhile { !boundary(it) }
            val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
            val wordWidth = measurer.measure(word, style = input.style, softWrap = false).size.width
            val cardWidth = with(input.density) { (case.width.dp - DesignTokens.spacingLg * 4).roundToPx() }
            assertTrue("Corte dentro de palabra: $message", !case.inContractMatrix && wordWidth > cardWidth)
        }
    }

    private fun checkDestination(case: CardScenario, destination: String, expectFullWidth: Boolean) {
        val title = compose.onNodeWithTag("alert-card-title", true)
        val local = localizedContext(case)
        val resume = compose.onNodeWithText(local.getString(R.string.alert_resume), useUnmergedTree = true)
        if (case.notMonitored) resume.assertExists() else resume.assertDoesNotExist()
        title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            val layouts = mutableListOf<TextLayoutResult>()
            it(layouts)
            assertTitleBreaks(case, layouts.single())
        }
        val node = title.fetchSemanticsNode()
        val badge = compose.onNodeWithTag("catalog-badge", true).fetchSemanticsNode()
        assertEquals("$case: $destination", expectFullWidth, node.boundsInRoot.left == badge.boundsInRoot.left)
    }

    private fun checkAmaraConReanudar(eta: Boolean) {
        val destination = "Amara-Intxaurrondo-Altza"
        val case = CardScenario("es", 1f, 320, eta = eta, notMonitored = true)
        compose.setContent { CatalogCards(case, listOf(destination)) }
        checkDestination(case, destination, expectFullWidth = true)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun amaraIntxaurrondoAltzaConReanudarSinLlegadaConservaElGuion() = checkAmaraConReanudar(eta = false)

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun amaraIntxaurrondoAltzaConReanudarConLlegadaConservaElGuion() = checkAmaraConReanudar(eta = true)

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun trintxerpeAzkueneConResumeConservaElGuionEnIngles() {
        val destination = "Trintxerpe-Azkuene"
        val case = CardScenario("en", 1.3f, 320, notMonitored = true)
        compose.setContent { CatalogCards(case, listOf(destination)) }
        checkDestination(case, destination, expectFullWidth = true)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun grosConGuionEntreEspaciosConservaSuColumnaConReanudar() {
        val destination = "Gros - Intxaurrondo"
        val case = CardScenario("es", 1f, 320, notMonitored = true)
        compose.setContent { CatalogCards(case, listOf(destination)) }
        checkDestination(case, destination, expectFullWidth = false)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun destinosConGuionSinReanudarConservanSuColumna() {
        val cases = listOf(
            CardScenario("es", 1f, 320) to "Amara-Intxaurrondo-Altza",
            CardScenario("es", 1f, 320) to "Gros - Intxaurrondo",
            CardScenario("en", 1.3f, 320) to "Trintxerpe-Azkuene",
        )
        val selected = mutableStateOf(cases.first())
        compose.setContent { CatalogCards(selected.value.first, listOf(selected.value.second)) }
        for ((case, destination) in cases) {
            compose.runOnIdle { selected.value = case to destination }
            checkDestination(case, destination, expectFullWidth = false)
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun textoYDescripcionAccesiblesConservanElDestinoConYSinReanudar() {
        val destination = "Amara-Intxaurrondo-Altza"
        val case = mutableStateOf(CardScenario("es", 1f, 320))
        compose.setContent { CatalogCards(case.value, listOf(destination)) }
        for (interrupted in listOf(false, true)) {
            compose.runOnIdle { case.value = case.value.copy(notMonitored = interrupted) }
            val title = compose.onNodeWithTag("alert-card-title", true).fetchSemanticsNode()
            val toggle = compose.onNodeWithTag("alert-card-switch", true).fetchSemanticsNode()
            assertEquals(destination, title.config[SemanticsProperties.Text].single().text)
            assertEquals(
                localizedContext(case.value).getString(R.string.alert_active_switch_for, "Boulevard 9", "28", destination),
                toggle.config[SemanticsProperties.ContentDescription].single(),
            )
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun tarjetasDeInicioYMisAvisosMantienenPalabrasEnteras() {
        val scenarios = listOf("es", "eu", "en").flatMap { language ->
            listOf(280, 320, 360).flatMap { width ->
                listOf(1f, 1.3f, 1.5f, 2f).flatMap { fontScale ->
                    listOf(false, true).flatMap { home ->
                        listOf(false, true).map { eta -> CardScenario(language, fontScale, width, home, eta) }
                    }
                }
            }
        }
        val interrupted = scenarios.filter { it.inContractMatrix && !it.home }.map { it.copy(notMonitored = true) }
        val scenario = mutableStateOf(scenarios.first())
        val destinations = TestData.catalog.itineraries.map { it.destination }.distinct()
        assertTrue(destinations.isNotEmpty())
        // E1: la tarjeta pinta el nombre normalizado (`BIdebieta` → `Bidebieta`); el aviso conserva el crudo.
        val shown = destinations.map(::displayDestination)
        assertTrue("el catálogo trae destinos que cambian al mostrarlos", shown != destinations)
        compose.setContent { CatalogCards(scenario.value, destinations) }

        val fullWidthDestinations = mutableSetOf<String>()
        var contractLayouts = 0
        var measuredLayouts = 0
        var interruptedLayouts = 0
        for (case in interrupted + scenarios) {
            compose.runOnIdle { scenario.value = case }
            val tags = if (case.home && case.eta) listOf("alert-card-title", "alert-card-bus")
            else listOf("alert-card-title")
            val switches = compose.onAllNodesWithTag("alert-card-switch", useUnmergedTree = true).fetchSemanticsNodes()
            val etas = compose.onAllNodesWithTag("alert-card-eta", useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(destinations.size, switches.size)
            assertEquals(if (case.eta && !case.notMonitored) destinations.size else 0, etas.size)
            val badges = compose.onAllNodesWithTag("catalog-badge", true).fetchSemanticsNodes()
            assertEquals(destinations.size, badges.size)
            val local = localizedContext(case)
            val resumeButtons = compose.onAllNodesWithText(local.getString(R.string.alert_resume), useUnmergedTree = true)
            assertEquals(if (case.notMonitored) destinations.size else 0, resumeButtons.fetchSemanticsNodes().size)
            for (tag in tags) {
                val nodes = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()
                assertEquals(destinations.size, nodes.size)
                for ((index, node) in nodes.withIndex()) {
                    val bounds = node.boundsInRoot
                    val badge = badges[index].boundsInRoot
                    val toggle = switches[index].boundsInRoot
                    val fullWidth = bounds.left == badge.left
                    if (fullWidth) {
                        assertTrue("$case: título solapa los controles", bounds.bottom <= minOf(badge.top, toggle.top))
                        if (case.inContractMatrix) fullWidthDestinations += destinations[index]
                    } else {
                        assertTrue("$case: título fuera de columna", badge.right <= bounds.left && bounds.right <= toggle.left)
                    }
                    val eta = etas.getOrNull(index)?.boundsInRoot
                    if (eta != null) {
                        assertTrue("$case: ETA fuera de la columna del interruptor", eta.right == toggle.right && eta.bottom <= toggle.top)
                        assertTrue("$case: ETA sin espacio", eta.width > 0f && eta.height > 0f)
                        assertTrue("$case: título solapa la ETA", bounds.right <= eta.left || bounds.bottom <= eta.top)
                    }
                    assertEquals(
                        local.getString(R.string.alert_active_switch_for, "Boulevard 9", "28", shown[index]),
                        switches[index].config[SemanticsProperties.ContentDescription].single(),
                    )
                }
                val layouts = compose.runOnIdle {
                    nodes.map { node ->
                        val results = mutableListOf<TextLayoutResult>()
                        checkNotNull(node.config[SemanticsActions.GetTextLayoutResult].action)(results)
                        val result = results.single()
                        assertEquals(
                            result.layoutInput.text.text.replace("\u200B", ""),
                            node.config[SemanticsProperties.Text].single().text,
                        )
                        result
                    }
                }
                val expectedFontSize = if (tag == "alert-card-bus") 12 else 16
                for ((result, destination) in layouts.zip(shown)) {
                    measuredLayouts++
                    if (case.notMonitored) interruptedLayouts++
                    if (case.inContractMatrix) contractLayouts++
                    val text = result.layoutInput.text.text
                    assertEquals("$case: $text", expectedFontSize.toFloat(), result.layoutInput.style.fontSize.value)
                    assertEquals(case.fontScale, result.layoutInput.density.fontScale)
                    val spokenText = text.replace("\u200B", "")
                    val expected = when {
                        tag == "alert-card-bus" -> destination
                        case.home && case.eta -> local.getString(R.string.alert_next_in_clock, 7, clockOf(cardTime))
                        else -> destination
                    }
                    assertEquals(expected, spokenText)
                    assertTrue(
                        "$case: texto desbordado: $text, tamaño=${result.size}, límites=${result.layoutInput.constraints}, " +
                            "párrafo=${result.multiParagraph.width}×${result.multiParagraph.height}",
                        !result.hasVisualOverflow,
                    )
                    assertTitleBreaks(case, result)
                    val lastLine = result.lineCount - 1
                    assertEquals("$case: texto truncado: $text", text.length, result.getLineEnd(lastLine))
                    assertTrue("$case: elipsis en $text", (0..lastLine).none(result::isLineEllipsized))
                }
            }
        }
        println(
            "${destinations.size} destinos, $measuredLayouts layouts, $contractLayouts en la matriz del contrato, " +
                "${fullWidthDestinations.size} destinos en fila completa en esa matriz, $interruptedLayouts layouts con Reanudar",
        )
    }

    @Test
    fun hojaModalExponeTagEnSuPropiaVentanaParaCapturas() {
        val showModal = mutableStateOf(true)
        compose.setContent {
            BusDonostiaTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    if (showModal.value) {
                        AlertEditorSheet(
                            request = AlertEditorRequest.New(),
                            onDismiss = { showModal.value = false },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val nodes = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("La hoja modal debe montar su árbol en ventana propia", nodes.isNotEmpty())
        compose.onNodeWithTag("alert-editor-sheet").assertExists()
    }
}
