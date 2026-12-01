package eus.busdonostia.app.engine

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.AlertsConfig
import eus.busdonostia.app.domain.Arrival
import eus.busdonostia.app.domain.ArrivalSource
import eus.busdonostia.app.domain.Firing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AlertNotificationsTest {
    private lateinit var context: Context
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    private fun sampleFiring(mode: AlertMode): Firing = Firing(
        rule = AlertRule(
            id = "rule-1",
            stopId = "340",
            stopName = "Pío Baroja 10",
            lineId = "28",
            destination = "Amara",
            minutesAhead = 5,
            createdAtMs = 1_000L,
            mode = mode,
        ),
        arrival = Arrival(
            lineId = "28",
            internalLineId = "32",
            destination = "Amara",
            minutesAtFetch = 5,
            clockTime = null,
            source = ArrivalSource.LIVE,
            fetchedAtMs = 50_000L,
            colorArgb = null,
        ),
    )

    @Test
    fun `nombres sucios se ven normalizados en titulo, cuerpo y vigilancia sin tocar el aviso`() {
        val base = sampleFiring(AlertMode.NOTIFICATION)
        val rule = base.rule.copy(
            id = "rule-dirty",
            stopName = "Estaciones- Renfe- Bus- Geltokiak",
            destination = "BentaBerri-Berio-Añorga-Belartza",
        )
        val shownStop = "Estaciones - Renfe - Bus - Geltokiak"
        val live = context.getString(R.string.source_live)
        val shadow = shadowOf(notificationManager)

        // Título con el destino de la llegada (API) y cuerpo con la parada.
        notifyArrival(context, Firing(rule, base.arrival.copy(destination = "BIdebieta")), 50_000L, AlertsConfig())
        val fromApi = shadow.getNotification(rule.id, 3)
        val title = fromApi.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        assertTrue(title, title.contains("Bidebieta"))
        assertFalse(title, title.contains("BIdebieta"))
        assertEquals(
            context.getString(R.string.notif_body, shownStop, live),
            fromApi.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )

        // Sin destino en la llegada: el del aviso, también normalizado solo al pintarlo.
        val fallbackRule = rule.copy(id = "rule-dirty-2")
        notifyArrival(context, Firing(fallbackRule, base.arrival.copy(destination = " ")), 50_000L, AlertsConfig())
        val fallbackTitle = shadow.getNotification(fallbackRule.id, 3).extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertTrue(fallbackTitle, fallbackTitle.contains("Benta Berri-Berio-Añorga-Belartza"))

        // Vigilancia de un solo aviso.
        val monitoring = monitoringNotification(context, listOf(rule), 30)
        assertEquals(
            context.getString(R.string.notif_monitoring_one, "28", shownStop),
            monitoring.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )

        // El aviso no cambia: el cotejo sigue con el texto crudo.
        assertEquals("Estaciones- Renfe- Bus- Geltokiak", rule.stopName)
        assertEquals("BentaBerri-Berio-Añorga-Belartza", rule.destination)
    }

    @Test
    fun `notificacion normal - canal dbus_arrivals_high, sin FLAG_INSISTENT, timeout 0`() {
        val firing = sampleFiring(AlertMode.NOTIFICATION)
        val nowMs = 50_000L
        val cfg = AlertsConfig(alarmTimeoutSec = 45)

        notifyArrival(context, firing, nowMs, cfg)

        val shadow = shadowOf(notificationManager)
        val notification = shadow.getNotification(firing.rule.id, 3) // ARRIVAL_NOTIFICATION_ID = 3
        assertNotNull("Notificación no publicada", notification)
        assertEquals(CHANNEL_ARRIVALS, notification.channelId)
        assertEquals(0, notification.flags and Notification.FLAG_INSISTENT)
        assertEquals(0L, notification.timeoutAfter)
        @Suppress("DEPRECATION")
        assertEquals(NotificationCompat.PRIORITY_HIGH, notification.priority)
        assertEquals(NotificationCompat.CATEGORY_REMINDER, notification.category)
    }

    @Test
    fun `modo alarma - canal dbus_arrivals_alarm, FLAG_INSISTENT activo, timeout alarmTimeoutSec x 1000`() {
        val firing = sampleFiring(AlertMode.ALARM)
        val nowMs = 50_000L
        val cfg = AlertsConfig(alarmTimeoutSec = 75)

        notifyArrival(context, firing, nowMs, cfg)

        val shadow = shadowOf(notificationManager)
        val notification = shadow.getNotification(firing.rule.id, 3)
        assertNotNull("Alarma no publicada", notification)
        assertEquals(CHANNEL_ALARM, notification.channelId)
        assertTrue("FLAG_INSISTENT no activo", (notification.flags and Notification.FLAG_INSISTENT) != 0)
        assertTrue("FLAG_AUTO_CANCEL no activo", (notification.flags and Notification.FLAG_AUTO_CANCEL) != 0)
        assertEquals(NotificationCompat.VISIBILITY_PUBLIC, notification.visibility)
        assertEquals(75_000L, notification.timeoutAfter)
        @Suppress("DEPRECATION")
        assertEquals(NotificationCompat.PRIORITY_MAX, notification.priority)
        assertEquals(NotificationCompat.CATEGORY_ALARM, notification.category)
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertFalse("El título no debe mostrar el stopId", title.contains("340"))
        assertFalse("El texto no debe mostrar el stopId", text.contains("340"))
    }

    @Test
    fun `canNotifyAlert para cada modo cuando su canal esta bloqueado`() {
        createNotificationChannels(context)

        assertTrue(canNotifyAlert(context, AlertMode.NOTIFICATION))
        assertTrue(canNotifyAlert(context, AlertMode.ALARM))

        // Bloquear solo canal de alarma
        notificationManager.getNotificationChannel(CHANNEL_ALARM).importance = NotificationManager.IMPORTANCE_NONE
        assertTrue("Modo notificación debe seguir activo", canNotifyAlert(context, AlertMode.NOTIFICATION))
        assertFalse("Modo alarma debe estar deshabilitado", canNotifyAlert(context, AlertMode.ALARM))

        // Restaurar alarma y bloquear notificaciones normales
        notificationManager.getNotificationChannel(CHANNEL_ALARM).importance = NotificationManager.IMPORTANCE_HIGH
        notificationManager.getNotificationChannel(CHANNEL_ARRIVALS).importance = NotificationManager.IMPORTANCE_NONE
        assertFalse("Modo notificación debe estar deshabilitado", canNotifyAlert(context, AlertMode.NOTIFICATION))
        assertTrue("Modo alarma debe seguir activo", canNotifyAlert(context, AlertMode.ALARM))

        // Desactivar notificaciones a nivel de app
        shadowOf(notificationManager).setNotificationsEnabled(false)
        assertFalse(canNotifyAlert(context, AlertMode.NOTIFICATION))
        assertFalse(canNotifyAlert(context, AlertMode.ALARM))
    }

    @Test
    fun `createNotificationChannels crea 3 canales`() {
        createNotificationChannels(context)

        val channels = notificationManager.notificationChannels
        val channelIds = channels.map { it.id }.toSet()
        assertEquals(3, channels.size)
        assertTrue(channelIds.contains(CHANNEL_MONITORING))
        assertTrue(channelIds.contains(CHANNEL_ARRIVALS))
        assertTrue(channelIds.contains(CHANNEL_ALARM))

        val alarmChannel = notificationManager.getNotificationChannel(CHANNEL_ALARM)
        assertNotNull(alarmChannel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alarmChannel.importance)
        assertTrue(alarmChannel.shouldVibrate())
        assertNotNull("El canal de alarma debe tener sonido asignado", alarmChannel.sound)
        assertEquals(AudioAttributes.USAGE_ALARM, alarmChannel.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, alarmChannel.audioAttributes.contentType)
    }

    @Test
    fun `notificaciones simultaneas con distinto rule id usan PendingIntent distintos con deep links intactos`() {
        val firing1 = sampleFiring(AlertMode.NOTIFICATION)
        val firing2 = Firing(
            rule = AlertRule(
                id = "rule-2",
                stopId = "125",
                stopName = "Benta Berri",
                lineId = "5",
                destination = "Benta Berri",
                minutesAhead = 3,
                createdAtMs = 2_000L,
                mode = AlertMode.ALARM,
            ),
            arrival = Arrival(
                lineId = "5",
                internalLineId = "5",
                destination = "Benta Berri",
                minutesAtFetch = 3,
                clockTime = null,
                source = ArrivalSource.LIVE,
                fetchedAtMs = 50_000L,
                colorArgb = null,
            ),
        )

        val nowMs = 50_000L
        notifyArrival(context, firing1, nowMs)
        notifyArrival(context, firing2, nowMs)

        val shadow = shadowOf(notificationManager)
        val notif1 = shadow.getNotification("rule-1", 3)
        val notif2 = shadow.getNotification("rule-2", 3)
        assertNotNull("Notificación 1 no publicada", notif1)
        assertNotNull("Notificación 2 no publicada", notif2)

        val pi1 = notif1.contentIntent
        val pi2 = notif2.contentIntent
        assertNotNull("PendingIntent 1 nulo", pi1)
        assertNotNull("PendingIntent 2 nulo", pi2)

        val shadowPi1 = shadowOf(pi1)
        val shadowPi2 = shadowOf(pi2)
        assertEquals("rule-1".hashCode(), shadowPi1.requestCode)
        assertEquals("rule-2".hashCode(), shadowPi2.requestCode)
        assertNotEquals("requestCode debe ser distinto", shadowPi1.requestCode, shadowPi2.requestCode)

        assertEquals(stopDeepLink("340", "28"), shadowPi1.savedIntent.dataString)
        assertEquals(stopDeepLink("125", "5"), shadowPi2.savedIntent.dataString)
    }

    @Test
    fun `alarma usa triggerBufferSec para los minutos mostrados en el titulo`() {
        val fetchedAtMs = 50_000L
        val nowMs = fetchedAtMs + 30_000L
        val firing = Firing(
            rule = sampleFiring(AlertMode.ALARM).rule,
            arrival = sampleFiring(AlertMode.ALARM).arrival.copy(
                minutesAtFetch = 6,
                fetchedAtMs = fetchedAtMs,
            ),
        )

        notifyArrival(context, firing, nowMs, AlertsConfig(triggerBufferSec = 0))
        val shadow = shadowOf(notificationManager)
        val titleNoBuffer = shadow.getNotification(firing.rule.id, 3)
            .extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        assertTrue("Con triggerBufferSec=0 debe mostrar 6 min: $titleNoBuffer", titleNoBuffer.contains("6 min"))

        notifyArrival(context, firing, nowMs, AlertsConfig(triggerBufferSec = 30))
        val titleWithBuffer = shadow.getNotification(firing.rule.id, 3)
            .extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        assertTrue("Con triggerBufferSec=30 debe mostrar 5 min: $titleWithBuffer", titleWithBuffer.contains("5 min"))
    }
}
