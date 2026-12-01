package eus.busdonostia.app.ui.settings

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.data.settings.AppLanguage
import eus.busdonostia.app.data.settings.ThemeMode
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogCoordinatesMeta
import eus.busdonostia.app.domain.CatalogLine
import eus.busdonostia.app.domain.CatalogStop
import eus.busdonostia.app.domain.ClockDriftDiagnostic
import eus.busdonostia.app.ui.components.LocalReducedMotion
import eus.busdonostia.app.ui.theme.BusDonostiaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsMatrixUiTest(
    private val dark: Boolean,
    private val language: String,
    private val fontScale: Float,
) {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val failures = ErrorCollector()

    @Test
    fun settingsContentConEstadoFijoSinSolapesNiCortesYConAcercaDeCompleto() {
        val baseApp = ApplicationProvider.getApplicationContext<Context>()
        val context = localizedContext(baseApp)
        val locale = Locale.forLanguageTag(language)
        val catalog = sampleCatalog()
        val lastFetchMs = 1_796_070_300_000L // 2026-11-30T20:25:00Z (tarde: verifica formato 24 h)
        val state = SettingsUiState(
            theme = ThemeMode.SYSTEM,
            language = AppLanguage.entries.single { it.tag == language },
            status = SystemStatus(
                notificationsEnabled = false,
                batteryUnrestricted = false,
                arrivalsChannelEnabled = false,
                alarmChannelEnabled = true,
            ),
            batteryLateTrigger = true,
            clockDrift = ClockDriftDiagnostic(
                driftMinutes = 14,
                thresholdMinutes = 5,
                observedAtMs = lastFetchMs,
            ),
            catalog = Result.success(catalog),
            lastFetchMs = lastFetchMs,
            versionName = "1.2.0",
        )

        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalResources provides context.resources,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(context),
            ) {
                BusDonostiaTheme(darkTheme = dark) {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        Surface(
                            modifier = Modifier.requiredSize(360.dp, 640.dp).testTag("settings-viewport"),
                            color = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.onBackground,
                        ) {
                            SettingsContent(state = state)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        // 1. Cabecera y secciones superiores (Apariencia e Idioma)
        checkUi { assertTextFits(context.getString(R.string.settings_title), scrollable = false) }
        checkUi { assertTextFits(context.getString(R.string.settings_section_appearance).uppercase()) }
        val themeLabels = listOf(
            context.getString(R.string.settings_theme_system),
            context.getString(R.string.settings_theme_light),
            context.getString(R.string.settings_theme_dark),
        )
        themeLabels.forEach { label -> checkUi { assertTextFits(label) } }
        checkUi { assertHorizontalOrderNoOverlap(themeLabels) }

        checkUi { assertTextFits(context.getString(R.string.settings_section_language).uppercase()) }
        val languageLabels = listOf(
            context.getString(R.string.settings_language_es),
            context.getString(R.string.settings_language_eu),
            context.getString(R.string.settings_language_en),
        )
        languageLabels.forEach { label -> checkUi { assertTextFits(label) } }
        checkUi { assertHorizontalOrderNoOverlap(languageLabels) }

        // 2. Filas ListItem de Notificaciones y Batería (con punto y aviso de retraso de C)
        listOf(
            context.getString(R.string.settings_section_notifications),
            context.getString(R.string.settings_notifications_off),
            context.getString(R.string.settings_notifications_off_hint),
            context.getString(R.string.settings_open_system),
            context.getString(R.string.settings_battery),
            context.getString(R.string.settings_battery_restricted),
            context.getString(R.string.settings_battery_late_trigger_hint),
            context.getString(R.string.settings_battery_change),
        ).forEach { label -> checkUi { assertTextFits(label) } }

        compose.onNodeWithTag("settings-notifications-item").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings-battery-item").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings-notifications-dot", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("settings-battery-dot", useUnmergedTree = true).assertExists()
        checkUi {
            val notifBounds = compose.onNodeWithTag("settings-notifications-item").getUnclippedBoundsInRoot()
            val batteryBounds = compose.onNodeWithTag("settings-battery-item").getUnclippedBoundsInRoot()
            assertTrue(
                "Las filas ListItem de notificaciones y batería no deben solaparse ($notifBounds vs $batteryBounds)",
                notifBounds.bottom <= batteryBounds.top,
            )
        }

        // 3. Sección secundaria «Acerca de»: aviso no oficial, versión, catálogo, deriva de reloj, OSM + contribuidores, licencias y privacidad
        val disclaimer = context.getString(R.string.settings_disclaimer)
        val osmCredit = context.getString(R.string.settings_credit_osm)
        val expectedCounts = context.getString(
            R.string.settings_counts_join,
            context.resources.getQuantityString(R.plurals.stops_count, catalog.stops.size, catalog.stops.size),
            context.resources.getQuantityString(R.plurals.lines_count, catalog.lines.size, catalog.lines.size),
        )
        val expectedCatalogDate = catalogDate(catalog, locale)
        assertNotNull("La fecha del catálogo debe formatearse", expectedCatalogDate)
        val expectedLiveDate = liveDate(lastFetchMs, locale)
        assertFalse("Última consulta debe usar 24 h sin AM/PM: $expectedLiveDate", expectedLiveDate.contains("PM", ignoreCase = true))
        assertFalse("Última consulta debe usar 24 h sin AM/PM: $expectedLiveDate", expectedLiveDate.contains("AM", ignoreCase = true))

        val expectedUnofficialToken = when (language) {
            "eu" -> "ez-ofiziala"
            "en" -> "Unofficial"
            else -> "no oficial"
        }
        val expectedContributorsToken = when (language) {
            "eu" -> "kolaboratzaileak"
            "en" -> "contributors"
            else -> "contribuidores"
        }
        assertTrue("El aviso debe mantener que la app es no oficial: $disclaimer", disclaimer.contains(expectedUnofficialToken, ignoreCase = true))
        assertTrue("El crédito OSM debe mencionar OpenStreetMap: $osmCredit", osmCredit.contains("OpenStreetMap"))
        assertTrue("El crédito OSM debe mencionar sus contribuidores: $osmCredit", osmCredit.contains(expectedContributorsToken))
        assertTrue("El crédito OSM debe conservar ODbL: $osmCredit", osmCredit.contains("ODbL"))

        listOf(
            context.getString(R.string.settings_section_about).uppercase(),
            disclaimer,
            context.getString(R.string.settings_version),
            "1.2.0",
            context.getString(R.string.settings_section_data),
            expectedCounts,
            context.getString(R.string.settings_catalog_date),
            expectedCatalogDate!!,
            context.getString(R.string.settings_live_last),
            expectedLiveDate,
            context.getString(R.string.settings_clock_drift_banner, context.getString(R.string.minutes_short, 14)),
            osmCredit,
            context.getString(R.string.settings_licenses),
            context.getString(R.string.settings_privacy_policy),
        ).forEach { label -> checkUi { assertTextFits(label) } }

        checkUi {
            val licensesNode = compose.onNodeWithText(context.getString(R.string.settings_licenses))
            val privacyNode = compose.onNodeWithText(context.getString(R.string.settings_privacy_policy))
            licensesNode.performScrollTo()
            privacyNode.performScrollTo()
            val licensesBounds = licensesNode.getUnclippedBoundsInRoot()
            val privacyBounds = privacyNode.getUnclippedBoundsInRoot()
            assertTrue(
                "Licencias y privacidad no deben solaparse ($licensesBounds vs $privacyBounds)",
                licensesBounds.bottom <= privacyBounds.top,
            )
        }

        checkUi(::assertTouchTargets)
    }

    private fun assertHorizontalOrderNoOverlap(labels: List<String>) {
        val bounds = labels.map { label ->
            val node = compose.onNodeWithText(label, useUnmergedTree = true)
            node.performScrollTo()
            node.getUnclippedBoundsInRoot()
        }
        for (i in 0 until bounds.lastIndex) {
            assertTrue(
                "Opciones solapadas horizontalmente: ${labels[i]} (${bounds[i]}) y ${labels[i + 1]} (${bounds[i + 1]})",
                bounds[i].right <= bounds[i + 1].left,
            )
        }
    }

    private fun assertTouchTargets() {
        val actions = hasClickAction() or SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        val nodes = compose.onAllNodes(actions, useUnmergedTree = true).fetchSemanticsNodes()
        for (node in nodes.filter { !it.boundsInRoot.isEmpty }) {
            val touch = if (
                node.touchBoundsInRoot.height < 48f &&
                node.boundsInRoot.height < node.size.height &&
                generateSequence(node.parent) { it.parent }.any {
                    it.config.contains(SemanticsProperties.VerticalScrollAxisRange)
                }
            ) {
                compose.onNode(SemanticsMatcher("node ${node.id}") { it.id == node.id }, useUnmergedTree = true)
                    .performScrollTo().fetchSemanticsNode().touchBoundsInRoot
            } else {
                node.touchBoundsInRoot
            }
            assertTrue(
                "Objetivo menor que 48×48 dp: ${node.config}, ${touch.width}×${touch.height}",
                touch.width >= 48f && touch.height >= 48f,
            )
        }
    }

    private fun assertTextFits(label: String, scrollable: Boolean = true) {
        val text = compose.onNodeWithText(label, useUnmergedTree = true)
        if (scrollable) text.performScrollTo()
        text.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("$label sin TextLayoutResult", layouts.isNotEmpty())
        layouts.forEach { layout ->
            val input = layout.layoutInput
            assertFalse("$label desborda en vertical", layout.didOverflowHeight)
            val lastLine = layout.lineCount - 1
            assertEquals("$label se corta", input.text.length, layout.getLineEnd(lastLine))
            for (line in 0..lastLine) {
                assertFalse("$label termina en puntos suspensivos", layout.isLineEllipsized(line))
                assertTrue(
                    "$label sale del ancho dibujado",
                    layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f,
                )
            }
            val measured = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                .measure(
                    text = input.text,
                    style = input.style,
                    overflow = input.overflow,
                    softWrap = input.softWrap,
                    maxLines = input.maxLines,
                    placeholders = input.placeholders,
                    constraints = Constraints(maxWidth = layout.size.width, maxHeight = layout.size.height),
                )
            assertFalse("$label desborda ${layout.size}", measured.hasVisualOverflow)
        }
    }

    private fun checkUi(assertion: () -> Unit) {
        try {
            assertion()
        } catch (error: AssertionError) {
            failures.addError(error)
        }
    }

    private fun localizedContext(app: Context): Context = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply {
            setLocales(LocaleList(Locale.forLanguageTag(language)))
            fontScale = this@SettingsMatrixUiTest.fontScale
        },
    )

    companion object {
        @JvmStatic
        @Parameters(name = "dark={0} locale={1} fontScale={2}")
        fun configurations(): List<Array<Any>> = buildList {
            for (dark in listOf(false, true)) {
                for (language in listOf("es", "eu", "en")) {
                    for (fontScale in listOf(1f, 1.3f)) {
                        add(arrayOf(dark, language, fontScale))
                    }
                }
            }
        }

        internal fun sampleCatalog(): Catalog = Catalog(
            schemaVersion = 1,
            generatedAt = "2026-11-22T06:00:00Z",
            source = "http://app.dbus.eus/SSIIMovilWSv2/ws/cons",
            attribution = "Dbus Donostia",
            coordinates = CatalogCoordinatesMeta(
                generatedAt = "2026-11-22T06:05:00Z",
                source = "OpenStreetMap Overpass",
                attribution = "© OpenStreetMap contributors, ODbL",
            ),
            lines = (1..39).map { idx ->
                CatalogLine(
                    id = idx.toString(),
                    cod = if (idx == 39) "B4" else idx.toString(),
                    destinations = listOf("Boulevard", "Ospitaleak"),
                    stops = listOf("1281"),
                )
            },
            itineraries = emptyList(),
            stops = (1..548).map { idx ->
                CatalogStop(
                    cod = (1000 + idx).toString(),
                    desc = "Boulevard $idx",
                    lines = listOf("28"),
                    destinations = listOf("Ospitaleak"),
                    lat = 43.321,
                    lon = -1.985,
                )
            },
        )
    }
}
