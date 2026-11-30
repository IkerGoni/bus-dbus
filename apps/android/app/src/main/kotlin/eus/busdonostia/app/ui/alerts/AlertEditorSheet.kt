package eus.busdonostia.app.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import eus.busdonostia.app.R
import eus.busdonostia.app.ui.appViewModel
import eus.busdonostia.app.ui.components.ArrivalDisplayFormatter
import eus.busdonostia.app.ui.components.LineBadge
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.clockOf
import eus.busdonostia.app.ui.theme.DesignTokens
import java.time.Duration

/** Editor contextual que conserva el scroll y el sondeo de la pantalla que lo abre. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertEditorSheet(
    stopId: String,
    lineId: String,
    destination: String?,
    arrivalAtMs: Long,
    arrivalMinutes: Int,
    onDismiss: () -> Unit,
    earliestArrivalAtMs: Long? = null,
) {
    val parent = checkNotNull(LocalViewModelStoreOwner.current)
    val factoryOwner = parent as HasDefaultViewModelProviderFactory
    val owner = remember(parent, stopId, lineId, destination, arrivalAtMs, earliestArrivalAtMs) {
        object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory by factoryOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose(owner.viewModelStore::clear) }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        AlertEditorSheetContent(stopId, lineId, destination, arrivalAtMs, arrivalMinutes, onDismiss, earliestArrivalAtMs)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlertEditorSheetContent(
    stopId: String,
    lineId: String,
    destination: String?,
    arrivalAtMs: Long,
    arrivalMinutes: Int,
    onDismiss: () -> Unit,
    earliestArrivalAtMs: Long?,
) {
    val vm = appViewModel {
        AlertEditViewModel(
            it,
            stopId,
            lineId,
            destination,
            ArrivalDisplayFormatter.initialAlertAdvance(arrivalMinutes),
            earliestArrivalAtMs,
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val onSave = rememberAlertSaveAction(vm)
    LaunchedEffect(state.saved) { if (state.saved) onDismiss() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (!state.saving) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = DesignTokens.modalScrimAlpha),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(
                start = DesignTokens.spacingLg,
                end = DesignTokens.spacingLg,
                bottom = DesignTokens.spacingLg,
            ),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            Text(stringResource(R.string.alert_new_title), style = MaterialTheme.typography.titleLarge)
            when {
                state.loading -> SkeletonList(rows = 1)
                state.catalogError -> Text(stringResource(R.string.catalog_error_title))
                else -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineBadge(lineId)
                        Column {
                            Text(
                                state.stopName ?: stringResource(R.string.stop_unnamed),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (!destination.isNullOrBlank()) {
                                Text(destination, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text(stringResource(R.string.alert_step_minutes), style = MaterialTheme.typography.labelLarge)
                    AlertAdvancePresets(state.draft.minutesAhead, state.minutesRange, vm::setMinutes)
                    AlertModeControl(state.draft.mode, vm::setMode)
                    if (state.saveFailed) AlertSaveFailure()
                    val notifyAtMs = arrivalAtMs - Duration.ofMinutes(state.draft.minutesAhead.toLong()).toMillis()
                    val saveLabel = if (notifyAtMs > System.currentTimeMillis()) {
                        stringResource(R.string.alert_quick_save_clock, clockOf(notifyAtMs))
                    } else {
                        stringResource(R.string.alert_quick_save_now)
                    }
                    Button(
                        onClick = onSave,
                        enabled = state.canSave,
                        modifier = Modifier.fillMaxWidth().heightIn(min = DesignTokens.touchTargetMin),
                    ) {
                        Text(saveLabel)
                    }
                }
            }
        }
    }
    state.conflict?.let { conflict ->
        AlertConflictDialog(conflict, { vm.save(confirmed = true) }, vm::dismissConflict)
    }
}
