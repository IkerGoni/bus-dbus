package eus.busdonostia.app.ui.system

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.data.system.readSystemStatus
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.engine.CHANNEL_ALARM
import eus.busdonostia.app.engine.CHANNEL_ARRIVALS
import eus.busdonostia.app.engine.createNotificationChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SystemStatusTest {
    private lateinit var context: Context
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    @Test
    fun `canales no creados aun se consideran habilitados`() {
        val status = readSystemStatus(context)
        assertTrue(status.arrivalsChannelEnabled)
        assertTrue(status.alarmChannelEnabled)
    }

    @Test
    fun `ambos canales activos`() {
        createNotificationChannels(context)
        val status = readSystemStatus(context)
        assertTrue(status.notificationsEnabled)
        assertTrue(status.arrivalsChannelEnabled)
        assertTrue(status.alarmChannelEnabled)
    }

    @Test
    fun `canal de alarma en IMPORTANCE_NONE`() {
        createNotificationChannels(context)
        notificationManager.getNotificationChannel(CHANNEL_ALARM).importance = NotificationManager.IMPORTANCE_NONE

        val status = readSystemStatus(context)
        assertTrue(status.notificationsEnabled)
        assertTrue(status.arrivalsChannelEnabled)
        assertFalse(status.alarmChannelEnabled)
    }

    @Test
    fun `canal de llegadas en IMPORTANCE_NONE`() {
        createNotificationChannels(context)
        notificationManager.getNotificationChannel(CHANNEL_ARRIVALS).importance = NotificationManager.IMPORTANCE_NONE

        val status = readSystemStatus(context)
        assertTrue(status.notificationsEnabled)
        assertFalse(status.arrivalsChannelEnabled)
        assertTrue(status.alarmChannelEnabled)
    }

    @Test
    fun `notificaciones globales desactivadas`() {
        createNotificationChannels(context)
        shadowOf(notificationManager).setNotificationsEnabled(false)

        val status = readSystemStatus(context)
        assertFalse(status.notificationsEnabled)
    }

    @Test
    fun `ambos canales en IMPORTANCE_NONE`() {
        createNotificationChannels(context)
        notificationManager.getNotificationChannel(CHANNEL_ARRIVALS).importance = NotificationManager.IMPORTANCE_NONE
        notificationManager.getNotificationChannel(CHANNEL_ALARM).importance = NotificationManager.IMPORTANCE_NONE

        val status = readSystemStatus(context)
        assertTrue(status.notificationsEnabled)
        assertFalse(status.arrivalsChannelEnabled)
        assertFalse(status.alarmChannelEnabled)
    }

    @Test
    fun `channelSettingsIntent apunta a los ajustes del canal indicado`() {
        val arrivalsIntent = channelSettingsIntent(context, CHANNEL_ARRIVALS)
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, arrivalsIntent.action)
        assertEquals(context.packageName, arrivalsIntent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals(CHANNEL_ARRIVALS, arrivalsIntent.getStringExtra(Settings.EXTRA_CHANNEL_ID))

        val alarmIntent = channelSettingsIntent(context, CHANNEL_ALARM)
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, alarmIntent.action)
        assertEquals(context.packageName, alarmIntent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals(CHANNEL_ALARM, alarmIntent.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }

    @Test
    fun `blockedChannelNoticeForAlerts resuelve aviso de canales segun estado y modos activos`() {
        val disabledGlobally = SystemStatus(
            notificationsEnabled = false,
            batteryUnrestricted = true,
            arrivalsChannelEnabled = false,
            alarmChannelEnabled = false,
        )
        assertEquals(
            BlockedChannelNotice.NONE,
            blockedChannelNoticeForAlerts(disabledGlobally, listOf(AlertMode.NOTIFICATION, AlertMode.ALARM)),
        )

        val allEnabled = SystemStatus(
            notificationsEnabled = true,
            batteryUnrestricted = true,
            arrivalsChannelEnabled = true,
            alarmChannelEnabled = true,
        )
        assertEquals(
            BlockedChannelNotice.NONE,
            blockedChannelNoticeForAlerts(allEnabled, listOf(AlertMode.NOTIFICATION, AlertMode.ALARM)),
        )

        val bothBlocked = SystemStatus(
            notificationsEnabled = true,
            batteryUnrestricted = true,
            arrivalsChannelEnabled = false,
            alarmChannelEnabled = false,
        )
        assertEquals(BlockedChannelNotice.BOTH, blockedChannelNoticeForAlerts(bothBlocked, emptyList()))

        val onlyArrivalsBlocked = SystemStatus(
            notificationsEnabled = true,
            batteryUnrestricted = true,
            arrivalsChannelEnabled = false,
            alarmChannelEnabled = true,
        )
        assertEquals(
            BlockedChannelNotice.NONE,
            blockedChannelNoticeForAlerts(onlyArrivalsBlocked, listOf(AlertMode.ALARM)),
        )
        assertEquals(
            BlockedChannelNotice.ARRIVALS,
            blockedChannelNoticeForAlerts(onlyArrivalsBlocked, listOf(AlertMode.NOTIFICATION)),
        )

        val onlyAlarmBlocked = SystemStatus(
            notificationsEnabled = true,
            batteryUnrestricted = true,
            arrivalsChannelEnabled = true,
            alarmChannelEnabled = false,
        )
        assertEquals(
            BlockedChannelNotice.NONE,
            blockedChannelNoticeForAlerts(onlyAlarmBlocked, listOf(AlertMode.NOTIFICATION)),
        )
        assertEquals(
            BlockedChannelNotice.ALARM,
            blockedChannelNoticeForAlerts(onlyAlarmBlocked, listOf(AlertMode.ALARM)),
        )
    }

    @Test
    fun `blockedChannelNoticeForMode resuelve aviso por modo seleccionado`() {
        val globalOff = SystemStatus(
            notificationsEnabled = false,
            batteryUnrestricted = true,
            arrivalsChannelEnabled = false,
            alarmChannelEnabled = false,
        )
        assertEquals(BlockedChannelNotice.NONE, blockedChannelNoticeForMode(globalOff, AlertMode.NOTIFICATION))
        assertEquals(BlockedChannelNotice.NONE, blockedChannelNoticeForMode(globalOff, AlertMode.ALARM))

        val bothOk = SystemStatus(
            notificationsEnabled = true,
            batteryUnrestricted = true,
            arrivalsChannelEnabled = true,
            alarmChannelEnabled = true,
        )
        assertEquals(BlockedChannelNotice.NONE, blockedChannelNoticeForMode(bothOk, AlertMode.NOTIFICATION))
        assertEquals(BlockedChannelNotice.NONE, blockedChannelNoticeForMode(bothOk, AlertMode.ALARM))

        val alarmBlocked = bothOk.copy(alarmChannelEnabled = false)
        assertEquals(BlockedChannelNotice.NONE, blockedChannelNoticeForMode(alarmBlocked, AlertMode.NOTIFICATION))
        assertEquals(BlockedChannelNotice.ALARM, blockedChannelNoticeForMode(alarmBlocked, AlertMode.ALARM))

        val arrivalsBlocked = bothOk.copy(arrivalsChannelEnabled = false)
        assertEquals(BlockedChannelNotice.ARRIVALS, blockedChannelNoticeForMode(arrivalsBlocked, AlertMode.NOTIFICATION))
        assertEquals(BlockedChannelNotice.NONE, blockedChannelNoticeForMode(arrivalsBlocked, AlertMode.ALARM))
    }

    @Test
    fun `shouldShowSettingsIndicator marca bateria restringida o deriva de reloj`() {
        val ok = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true)
        val restricted = ok.copy(batteryUnrestricted = false)
        assertFalse(shouldShowSettingsIndicator(ok, clockDriftDetected = false))
        assertTrue(shouldShowSettingsIndicator(ok, clockDriftDetected = true))
        assertTrue(shouldShowSettingsIndicator(restricted, clockDriftDetected = false))
        assertTrue(shouldShowSettingsIndicator(restricted, clockDriftDetected = true))
    }
}
