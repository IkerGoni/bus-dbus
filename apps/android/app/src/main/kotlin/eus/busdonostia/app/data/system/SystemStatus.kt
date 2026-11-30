package eus.busdonostia.app.data.system

import android.content.Context
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import eus.busdonostia.app.engine.CHANNEL_ALARM
import eus.busdonostia.app.engine.CHANNEL_ARRIVALS

data class SystemStatus(
    /** Notificaciones de la app activadas (permiso en 13+ y switch del sistema). */
    val notificationsEnabled: Boolean,
    /** La app está fuera de la optimización de batería. */
    val batteryUnrestricted: Boolean,
    val arrivalsChannelEnabled: Boolean = true,
    val alarmChannelEnabled: Boolean = true,
)

fun readSystemStatus(context: Context): SystemStatus {
    val power = context.getSystemService(PowerManager::class.java)
    val manager = NotificationManagerCompat.from(context)
    return SystemStatus(
        notificationsEnabled = manager.areNotificationsEnabled(),
        batteryUnrestricted = power?.isIgnoringBatteryOptimizations(context.packageName) == true,
        arrivalsChannelEnabled = manager.getNotificationChannelCompat(CHANNEL_ARRIVALS)?.importance != NotificationManagerCompat.IMPORTANCE_NONE,
        alarmChannelEnabled = manager.getNotificationChannelCompat(CHANNEL_ALARM)?.importance != NotificationManagerCompat.IMPORTANCE_NONE,
    )
}
