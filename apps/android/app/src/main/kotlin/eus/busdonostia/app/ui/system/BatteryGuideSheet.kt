package eus.busdonostia.app.ui.system

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.LocaleListCompat
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.theme.DesignTokens
import java.util.Locale

internal data class BatteryGuideSteps(
    val selectStep: String,
    val guidanceStep: String,
)

/**
 * Resuelve `app_launcher_name` con los idiomas del sistema (ignorando el idioma por app)
 * para coincidir con el nombre que muestra Ajustes del sistema operativo.
 */
internal fun resolveOsAppLauncherLabel(
    context: Context,
    systemLocales: LocaleListCompat = LocaleManagerCompat.getSystemLocales(context),
): String {
    val effectiveLocales = when {
        !systemLocales.isEmpty -> (systemLocales.unwrap() as? LocaleList)
            ?: LocaleList.forLanguageTags(systemLocales.toLanguageTags())
        else -> Resources.getSystem().configuration.locales
    }
    if (effectiveLocales.isEmpty) {
        return context.getString(R.string.app_launcher_name)
    }
    val config = Configuration(context.resources.configuration).apply {
        setLocales(effectiveLocales)
    }
    return context.createConfigurationContext(config).getString(R.string.app_launcher_name)
}

internal fun resolveBatteryGuideSteps(
    context: Context,
    appResources: Resources = context.resources,
    systemLocales: LocaleListCompat = LocaleManagerCompat.getSystemLocales(context),
    manufacturer: String = Build.MANUFACTURER,
): BatteryGuideSteps {
    val osAppLabel = resolveOsAppLauncherLabel(context, systemLocales)
    val selectStep = appResources.getString(R.string.battery_guide_step_select, osAppLabel)
    val guidanceStep = when (manufacturer.lowercase(Locale.ROOT)) {
        "samsung" -> appResources.getString(R.string.battery_guide_step_samsung)
        "xiaomi", "redmi", "poco" -> appResources.getString(R.string.battery_guide_step_xiaomi)
        else -> appResources.getString(R.string.battery_guide_step_unrestricted, osAppLabel)
    }
    return BatteryGuideSteps(selectStep = selectStep, guidanceStep = guidanceStep)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryGuideSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val steps = resolveBatteryGuideSteps(
        context = context,
        appResources = LocalResources.current,
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = DesignTokens.modalScrimAlpha),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = DesignTokens.spacingLg,
                    end = DesignTokens.spacingLg,
                    bottom = DesignTokens.spacingLg,
                ),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            Text(stringResource(R.string.battery_guide_title), style = MaterialTheme.typography.titleLarge)
            Text(steps.selectStep)
            Text(steps.guidanceStep)
            Button(
                onClick = {
                    context.openSettings(batterySettingsIntent())
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.battery_guide_open))
            }
        }
    }
}
