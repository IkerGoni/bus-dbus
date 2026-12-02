package eus.busdonostia.app.ui.system

import android.app.Application
import android.app.LocaleManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.MainActivity
import eus.busdonostia.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BatteryGuideLabelTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val locales = listOf("values", "values-eu", "values-en")
    private val placeholder = Regex("%\\d+\\$[sd]")

    private fun loadDiagnosticsStrings(dir: String): Map<String, String> {
        val file = File("src/main/res/$dir/strings_diagnostics.xml")
        assertTrue("Falta strings_diagnostics.xml en $dir", file.exists())
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val node = nodes.item(i)
            node.attributes.getNamedItem("name").nodeValue to node.textContent.trim()
        }
    }

    private fun localizedContext(languageTag: String): Context {
        val config = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        }
        return context.createConfigurationContext(config)
    }

    @Test
    fun manifestYOsSettingsUsanAppLauncherNameSinOverrideEnMainActivity() {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val application = manifest.getElementsByTagName("application").item(0)
        assertEquals(
            "@string/app_launcher_name",
            application.attributes.getNamedItem("android:label")?.nodeValue,
        )

        val activities = manifest.getElementsByTagName("activity")
        var mainActivityFound = false
        for (i in 0 until activities.length) {
            val activity = activities.item(i)
            if (activity.attributes.getNamedItem("android:name")?.nodeValue == ".MainActivity") {
                mainActivityFound = true
                assertNull(
                    "MainActivity no debe sobreescribir android:label",
                    activity.attributes.getNamedItem("android:label"),
                )
            }
        }
        assertTrue("Debe existir .MainActivity en AndroidManifest.xml", mainActivityFound)

        val pm = context.packageManager
        val appInfo = pm.getApplicationInfo(context.packageName, 0)
        assertEquals(R.string.app_launcher_name, appInfo.labelRes)
        val activityInfo = pm.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertEquals(0, activityInfo.labelRes)
        assertEquals(
            context.getString(R.string.app_launcher_name),
            activityInfo.loadLabel(pm).toString(),
        )
    }

    @Test
    fun recursosDeGuiaDeBateriaTienenParidadPlaceholdersYSinBadator() {
        val (es, eu, en) = locales.map(::loadDiagnosticsStrings)
        val esBattery = es.filterKeys { it.startsWith("battery_guide_") }
        val euBattery = eu.filterKeys { it.startsWith("battery_guide_") }
        val enBattery = en.filterKeys { it.startsWith("battery_guide_") }

        assertEquals(esBattery.keys.sorted(), euBattery.keys.sorted())
        assertEquals(esBattery.keys.sorted(), enBattery.keys.sorted())

        val expectedPlaceholders = mapOf(
            "battery_guide_title" to emptySet(),
            "battery_guide_step_select" to setOf("%1\$s"),
            "battery_guide_step_unrestricted" to setOf("%1\$s"),
            "battery_guide_step_xiaomi" to emptySet(),
            "battery_guide_step_samsung" to emptySet(),
            "battery_guide_open" to emptySet(),
        )
        assertEquals(expectedPlaceholders.keys, esBattery.keys)

        locales.zip(listOf(es, eu, en)).forEach { (dir, strings) ->
            strings.forEach { (key, value) ->
                assertFalse("$dir:$key no debe mencionar Badator: $value", value.contains("badator", ignoreCase = true))
            }
            expectedPlaceholders.forEach { (key, expected) ->
                val text = strings.getValue(key)
                assertTrue("Texto vacío en $dir:$key", text.isNotEmpty())
                val actual = placeholder.findAll(text).map { it.value }.toSet()
                assertEquals("Placeholders en $dir:$key", expected, actual)
            }
        }
    }

    @Test
    fun pasosInterpolanEtiquetaOficialDelSistemaEnEsEuEnParaFabricanteGenerico() {
        data class LocaleExpectation(
            val tag: String,
            val launcherLabel: String,
            val selectStep: String,
            val unrestrictedStep: String,
        )

        val cases = listOf(
            LocaleExpectation(
                tag = "es",
                launcherLabel = "Bus Donostia (no oficial)",
                selectStep = "1. Abre los ajustes de batería y busca Bus Donostia (no oficial) en la lista de aplicaciones.",
                unrestrictedStep = "2. Elige «Sin restricciones» o desactiva la optimización para Bus Donostia (no oficial).",
            ),
            LocaleExpectation(
                tag = "eu",
                launcherLabel = "Bus Donostia (ez-ofiziala)",
                selectStep = "1. Ireki bateriaren ezarpenak eta bilatu Bus Donostia (ez-ofiziala) aplikazioen zerrendan.",
                unrestrictedStep = "2. Aukeratu «Murrizketarik gabe» edo desgaitu Bus Donostia (ez-ofiziala) aplikazioaren optimizazioa.",
            ),
            LocaleExpectation(
                tag = "en",
                launcherLabel = "Bus Donostia (unofficial)",
                selectStep = "1. Open battery settings and find Bus Donostia (unofficial) in the list of apps.",
                unrestrictedStep = "2. Choose “Unrestricted” or turn off battery optimization for Bus Donostia (unofficial).",
            ),
        )

        cases.forEach { expected ->
            val localized = localizedContext(expected.tag)
            val appLauncherName = localized.getString(R.string.app_launcher_name)
            val appHeaderName = localized.getString(R.string.app_name)
            assertEquals("app_launcher_name (${expected.tag})", expected.launcherLabel, appLauncherName)
            assertNotEquals("Debe usar app_launcher_name y no app_name (${expected.tag})", appHeaderName, appLauncherName)

            val steps = resolveBatteryGuideSteps(
                context = localized,
                appResources = localized.resources,
                systemLocales = LocaleListCompat.forLanguageTags(expected.tag),
                manufacturer = "Google",
            )
            assertEquals("Paso 1 (${expected.tag})", expected.selectStep, steps.selectStep)
            assertEquals("Paso 2 genérico (${expected.tag})", expected.unrestrictedStep, steps.guidanceStep)
            assertFalse(steps.selectStep.contains("badator", ignoreCase = true))
            assertFalse(steps.guidanceStep.contains("badator", ignoreCase = true))
        }
    }

    @Test
    fun fabricantesEspecificosInterpolanPasoUnoYConservanPasoDos() {
        val esContext = localizedContext("es")
        val esSystem = LocaleListCompat.forLanguageTags("es")
        val samsung = resolveBatteryGuideSteps(
            context = esContext,
            appResources = esContext.resources,
            systemLocales = esSystem,
            manufacturer = "Samsung",
        )
        assertEquals(
            "1. Abre los ajustes de batería y busca Bus Donostia (no oficial) en la lista de aplicaciones.",
            samsung.selectStep,
        )
        assertEquals(esContext.getString(R.string.battery_guide_step_samsung), samsung.guidanceStep)

        listOf("Xiaomi", "Redmi", "POCO").forEach { oem ->
            val xiaomi = resolveBatteryGuideSteps(
                context = esContext,
                appResources = esContext.resources,
                systemLocales = esSystem,
                manufacturer = oem,
            )
            assertEquals(
                "1. Abre los ajustes de batería y busca Bus Donostia (no oficial) en la lista de aplicaciones.",
                xiaomi.selectStep,
            )
            assertEquals(esContext.getString(R.string.battery_guide_step_xiaomi), xiaomi.guidanceStep)
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "es", application = Application::class)
    fun idiomaDeAppEuConSistemaEsUsaFraseEnEuYNombreDelSistemaEnEs() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                LocaleList.forLanguageTags("eu")
        }
        val appEu = localizedContext("eu")

        val steps = resolveBatteryGuideSteps(
            context = appEu,
            appResources = appEu.resources,
            manufacturer = "Google",
        )

        assertEquals(
            "1. Ireki bateriaren ezarpenak eta bilatu Bus Donostia (no oficial) aplikazioen zerrendan.",
            steps.selectStep,
        )
        assertEquals(
            "2. Aukeratu «Murrizketarik gabe» edo desgaitu Bus Donostia (no oficial) aplikazioaren optimizazioa.",
            steps.guidanceStep,
        )
        assertFalse(steps.selectStep.contains("ez-ofiziala"))
        assertFalse(steps.guidanceStep.contains("ez-ofiziala"))
    }

    @Test
    @Config(sdk = [31], qualifiers = "es", application = Application::class)
    fun idiomaDeAppEuConSistemaEsEnApiInferiorA33UsaNombreDelSistema() {
        val appEu = localizedContext("eu")

        val steps = resolveBatteryGuideSteps(
            context = appEu,
            appResources = appEu.resources,
            manufacturer = "Google",
        )

        assertEquals(
            "1. Ireki bateriaren ezarpenak eta bilatu Bus Donostia (no oficial) aplikazioen zerrendan.",
            steps.selectStep,
        )
        assertEquals(
            "2. Aukeratu «Murrizketarik gabe» edo desgaitu Bus Donostia (no oficial) aplikazioaren optimizazioa.",
            steps.guidanceStep,
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "fr", application = Application::class)
    fun sistemaNoSoportadoCaeAlRecursoPorDefectoSinUsarOverrideDeApp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                LocaleList.forLanguageTags("eu")
        }
        val appEu = localizedContext("eu")

        val unsupportedSystem = resolveBatteryGuideSteps(
            context = appEu,
            appResources = appEu.resources,
            manufacturer = "Google",
        )
        assertEquals(
            "1. Ireki bateriaren ezarpenak eta bilatu Bus Donostia (no oficial) aplikazioen zerrendan.",
            unsupportedSystem.selectStep,
        )
        assertEquals(
            "2. Aukeratu «Murrizketarik gabe» edo desgaitu Bus Donostia (no oficial) aplikazioaren optimizazioa.",
            unsupportedSystem.guidanceStep,
        )

        val multiLocaleFallback = resolveBatteryGuideSteps(
            context = appEu,
            appResources = appEu.resources,
            systemLocales = LocaleListCompat.forLanguageTags("fr-FR,en-US"),
            manufacturer = "Google",
        )
        assertEquals(
            "1. Ireki bateriaren ezarpenak eta bilatu Bus Donostia (unofficial) aplikazioen zerrendan.",
            multiLocaleFallback.selectStep,
        )
        assertEquals(
            "2. Aukeratu «Murrizketarik gabe» edo desgaitu Bus Donostia (unofficial) aplikazioaren optimizazioa.",
            multiLocaleFallback.guidanceStep,
        )

        val appEsSystemEu = resolveBatteryGuideSteps(
            context = localizedContext("es"),
            systemLocales = LocaleListCompat.forLanguageTags("eu-ES"),
            manufacturer = "Google",
        )
        assertEquals(
            "1. Abre los ajustes de batería y busca Bus Donostia (ez-ofiziala) en la lista de aplicaciones.",
            appEsSystemEu.selectStep,
        )
        assertEquals(
            "2. Elige «Sin restricciones» o desactiva la optimización para Bus Donostia (ez-ofiziala).",
            appEsSystemEu.guidanceStep,
        )
    }
}
