package eus.busdonostia.app.ui.alerts

import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.engine.MonitoringStopReason
import eus.busdonostia.app.ui.system.BlockedChannelNotice
import eus.busdonostia.app.data.system.SystemStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlertsDiagnosticTest {
    @Test
    fun `prioriza permiso canal servicio bateria y red en ese orden`() {
        val disabled = SystemStatus(
            notificationsEnabled = false,
            batteryUnrestricted = false,
            arrivalsChannelEnabled = false,
        )
        val withPermission = disabled.copy(notificationsEnabled = true)
        val withChannel = withPermission.copy(arrivalsChannelEnabled = true)
        val unrestricted = withChannel.copy(batteryUnrestricted = true)
        val modes = listOf(AlertMode.NOTIFICATION)
        val reason = MonitoringStopReason.TIME_LIMIT
        assertEquals(AlertsDiagnostic.NotificationsOff, alertsDiagnostic(disabled, modes, reason, true))
        assertEquals(
            AlertsDiagnostic.ChannelBlocked(BlockedChannelNotice.ARRIVALS),
            alertsDiagnostic(withPermission, modes, reason, true),
        )
        assertEquals(AlertsDiagnostic.ServiceStopped(reason), alertsDiagnostic(withChannel, modes, reason, true))
        assertEquals(AlertsDiagnostic.BatteryRestricted, alertsDiagnostic(withChannel, modes, null, true))
        assertEquals(AlertsDiagnostic.PollWarning, alertsDiagnostic(unrestricted, modes, null, true))
        assertNull(alertsDiagnostic(unrestricted, modes, null, false))
        assertNull(alertsDiagnostic(withChannel, emptyList(), reason, false))
    }

    @Test
    fun `descartar el banner de bateria lo oculta hasta su reactivacion`() {
        val restricted = SystemStatus(
            notificationsEnabled = true,
            batteryUnrestricted = false,
            arrivalsChannelEnabled = true,
            alarmChannelEnabled = true,
        )
        val modes = listOf(AlertMode.NOTIFICATION)
        assertEquals(
            AlertsDiagnostic.BatteryRestricted,
            alertsDiagnostic(restricted, modes, null, pollWarning = false, batteryBannerDismissed = false),
        )
        assertNull(
            alertsDiagnostic(restricted, modes, null, pollWarning = false, batteryBannerDismissed = true),
        )
        assertEquals(
            AlertsDiagnostic.PollWarning,
            alertsDiagnostic(restricted, modes, null, pollWarning = true, batteryBannerDismissed = true),
        )
    }
}
