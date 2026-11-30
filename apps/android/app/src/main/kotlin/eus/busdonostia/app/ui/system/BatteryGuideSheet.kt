package eus.busdonostia.app.ui.system

import android.os.Build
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
import androidx.compose.ui.res.stringResource
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.theme.DesignTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryGuideSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val guidance = when (Build.MANUFACTURER.lowercase()) {
        "samsung" -> R.string.battery_guide_step_samsung
        "xiaomi", "redmi", "poco" -> R.string.battery_guide_step_xiaomi
        else -> R.string.battery_guide_step_unrestricted
    }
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
            Text(stringResource(R.string.battery_guide_step_select))
            Text(stringResource(guidance))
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
