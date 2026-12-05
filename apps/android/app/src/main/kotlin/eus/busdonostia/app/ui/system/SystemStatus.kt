package eus.busdonostia.app.ui.system

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import eus.busdonostia.app.data.settings.AppLanguage
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.data.system.SystemStatus

/*
 * Estado real de permisos y ajustes del sistema que afectan a los avisos (A06, A07, A08).
 * Se relee en cada ON_RESUME: el usuario puede cambiarlos en Ajustes y volver.
 */

private const val PRIVACY_BASE_URL = "https://ikergoni.github.io/bus-dbus/privacy"
const val FEEDBACK_ISSUE_URL = "https://github.com/IkerGoni/bus-dbus/issues/new?template=feedback.yml"

/** URL pública de la política de privacidad en GitHub Pages para el idioma activo de la app. */
fun privacyPolicyUrl(language: AppLanguage): String =
    "$PRIVACY_BASE_URL/privacy-policy-${language.tag}.html"

/** Intent para abrir la política de privacidad en el navegador externo. */
fun privacyPolicyIntent(language: AppLanguage): Intent =
    Intent(Intent.ACTION_VIEW, privacyPolicyUrl(language).toUri())

/** URL pública de la ficha en Google Play para [applicationId]. */
fun playStoreUrl(applicationId: String): String =
    "https://play.google.com/store/apps/details?id=${Uri.encode(applicationId)}"

/** Intent para abrir directamente la ficha de Google Play. */
fun playStoreIntent(applicationId: String): Intent =
    Intent(Intent.ACTION_VIEW, playStoreUrl(applicationId).toUri())

/** Intent para abrir la plantilla pública de comentarios sin parámetros de diagnóstico. */
fun feedbackIntent(): Intent =
    Intent(Intent.ACTION_VIEW, FEEDBACK_ISSUE_URL.toUri())

/** Selector estándar de compartir de Android con texto y URL pública. */
fun shareAppChooserIntent(chooserTitle: String, shareMessage: String): Intent {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, shareMessage)
    return Intent.createChooser(send, chooserTitle)
}

/** Abre un enlace o selector externo devolviendo `true` solo si se pudo iniciar la actividad. */
fun Context.openExternalUrlResult(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: RuntimeException) {
    false
}

/** Abre un enlace externo en el navegador del sistema sin fallar si no hay visor instalado. */
fun Context.openExternalUrl(intent: Intent) {
    openExternalUrlResult(intent)
}

enum class BlockedChannelNotice { NONE, BOTH, ARRIVALS, ALARM }

fun blockedChannelNoticeForAlerts(
    status: SystemStatus,
    activeModes: Collection<AlertMode>,
): BlockedChannelNotice {
    if (!status.notificationsEnabled) return BlockedChannelNotice.NONE
    val blockedArrivals = !status.arrivalsChannelEnabled
    val blockedAlarm = !status.alarmChannelEnabled
    return when {
        blockedArrivals && blockedAlarm -> BlockedChannelNotice.BOTH
        blockedArrivals && AlertMode.NOTIFICATION in activeModes -> BlockedChannelNotice.ARRIVALS
        blockedAlarm && AlertMode.ALARM in activeModes -> BlockedChannelNotice.ALARM
        else -> BlockedChannelNotice.NONE
    }
}

fun blockedChannelNoticeForMode(
    status: SystemStatus,
    mode: AlertMode,
): BlockedChannelNotice {
    if (!status.notificationsEnabled) return BlockedChannelNotice.NONE
    return when (mode) {
        AlertMode.NOTIFICATION -> if (!status.arrivalsChannelEnabled) BlockedChannelNotice.ARRIVALS else BlockedChannelNotice.NONE
        AlertMode.ALARM -> if (!status.alarmChannelEnabled) BlockedChannelNotice.ALARM else BlockedChannelNotice.NONE
    }
}

/** Indica si el icono de Ajustes debe mostrar un punto de atención por batería o deriva de reloj (P1-7 / P2-1). */
fun shouldShowSettingsIndicator(
    status: SystemStatus,
    clockDriftDetected: Boolean = false,
): Boolean = !status.batteryUnrestricted || clockDriftDetected

/** `POST_NOTIFICATIONS` existe desde Android 13; antes no hay nada que pedir. */
fun needsNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

/** Ajustes de notificaciones de la app. */
fun notificationSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/** Ajustes de un canal de notificación específico de la app. */
fun channelSettingsIntent(context: Context, channelId: String): Intent =
    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)

/** Lista de optimización de batería (sin `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: el usuario decide). */
fun batterySettingsIntent(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

/**
 * Abre [intent]; si el fabricante no tiene esa pantalla, abre la ficha de la app en Ajustes.
 * (No se usa `resolveActivity`: con la visibilidad de paquetes de Android 11 da falsos negativos.)
 */
fun Context.openSettings(intent: Intent?) {
    try {
        startActivity(checkNotNull(intent))
    } catch (_: RuntimeException) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
    }
}
