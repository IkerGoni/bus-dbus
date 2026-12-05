package eus.busdonostia.app.ui.inapp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Registro explícito de bloqueadores de UI crítica para supresión de mensajería in-app
 * automática y animaciones estacionales en primer plano.
 */
@Stable
class HostUiBlockerController {
    private var permissionKeys by mutableStateOf(emptySet<String>())
    private var modalSheetKeys by mutableStateOf(emptySet<String>())
    private var searchKeys by mutableStateOf(emptySet<String>())

    val permissionDialogActive: Boolean get() = permissionKeys.isNotEmpty()
    val modalSheetOpen: Boolean get() = modalSheetKeys.isNotEmpty()
    val homeSearchActive: Boolean get() = searchKeys.isNotEmpty()

    fun setPermissionActive(key: String, active: Boolean) {
        permissionKeys = updateKey(permissionKeys, key, active)
    }

    fun setModalSheetActive(key: String, active: Boolean) {
        modalSheetKeys = updateKey(modalSheetKeys, key, active)
    }

    fun setSearchActive(key: String, active: Boolean) {
        searchKeys = updateKey(searchKeys, key, active)
    }

    private fun updateKey(current: Set<String>, key: String, active: Boolean): Set<String> = when {
        active && key in current -> current
        active -> current + key
        key !in current -> current
        else -> current - key
    }
}

val LocalHostUiBlocker = staticCompositionLocalOf<HostUiBlockerController?> { null }
val LocalSeasonalSuppressed = staticCompositionLocalOf { false }

/** Registra un bloqueador en [LocalHostUiBlocker] y garantiza su limpieza al salir de composición. */
@Composable
internal fun DisposableBlockerEffect(
    key: String,
    active: Boolean,
    update: HostUiBlockerController.(String, Boolean) -> Unit,
) {
    val blocker = LocalHostUiBlocker.current ?: return
    val currentUpdate by rememberUpdatedState(update)
    DisposableEffect(blocker, key, active) {
        blocker.currentUpdate(key, active)
        onDispose { blocker.currentUpdate(key, false) }
    }
}
