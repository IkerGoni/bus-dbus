package eus.busdonostia.app.ui.alerts

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import eus.busdonostia.app.R
import eus.busdonostia.app.domain.AlertMode
import eus.busdonostia.app.engine.MonitoringStopReason
import eus.busdonostia.app.ui.components.InfoBanner
import eus.busdonostia.app.ui.system.BlockedChannelNotice
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.ui.system.blockedChannelNoticeForAlerts
import eus.busdonostia.app.ui.theme.DesignTokens

internal sealed interface AlertsDiagnostic {
    data object NotificationsOff : AlertsDiagnostic
    data class ChannelBlocked(val channel: BlockedChannelNotice) : AlertsDiagnostic
    data class ServiceStopped(val reason: MonitoringStopReason) : AlertsDiagnostic
    data object BatteryRestricted : AlertsDiagnostic
    data object PollWarning : AlertsDiagnostic
}

internal fun alertsDiagnostic(
    system: SystemStatus,
    activeModes: Collection<AlertMode>,
    stopReason: MonitoringStopReason?,
    pollWarning: Boolean,
    batteryBannerDismissed: Boolean = false,
): AlertsDiagnostic? {
    if (!system.notificationsEnabled) return AlertsDiagnostic.NotificationsOff
    val channel = blockedChannelNoticeForAlerts(system, activeModes)
    return when {
        channel != BlockedChannelNotice.NONE -> AlertsDiagnostic.ChannelBlocked(channel)
        activeModes.isNotEmpty() && stopReason != null -> AlertsDiagnostic.ServiceStopped(stopReason)
        activeModes.isNotEmpty() && !system.batteryUnrestricted && !batteryBannerDismissed -> AlertsDiagnostic.BatteryRestricted
        pollWarning -> AlertsDiagnostic.PollWarning
        else -> null
    }
}

@Composable
internal fun AlertsDiagnosticSlot(
    diagnostic: AlertsDiagnostic,
    onNotificationSettings: () -> Unit,
    onChannelSettings: (BlockedChannelNotice) -> Unit,
    onBatteryGuide: () -> Unit,
    onDismissBattery: () -> Unit = {},
    onRetry: () -> Unit,
) {
    val text: Int
    val action: Pair<Int, () -> Unit>?
    when (diagnostic) {
        AlertsDiagnostic.NotificationsOff -> {
            text = R.string.alerts_notifications_off
            action = R.string.alerts_notifications_enable to onNotificationSettings
        }
        is AlertsDiagnostic.ChannelBlocked -> {
            text = when (diagnostic.channel) {
                BlockedChannelNotice.BOTH -> R.string.alerts_channels_blocked
                BlockedChannelNotice.ARRIVALS -> R.string.alerts_channel_arrivals_blocked
                BlockedChannelNotice.ALARM, BlockedChannelNotice.NONE -> R.string.alerts_channel_alarm_blocked
            }
            action = R.string.alerts_notifications_enable to { onChannelSettings(diagnostic.channel) }
        }
        is AlertsDiagnostic.ServiceStopped -> {
            text = when (diagnostic.reason) {
                MonitoringStopReason.TIME_LIMIT -> R.string.alerts_monitoring_time_limit
                MonitoringStopReason.SERVICE_LOST -> R.string.alerts_monitoring_lost
                MonitoringStopReason.NO_SERVICE -> R.string.alerts_monitoring_no_service
            }
            action = null
        }
        AlertsDiagnostic.BatteryRestricted -> {
            text = R.string.alerts_battery_restricted
            action = R.string.alerts_battery_guide to onBatteryGuide
        }
        AlertsDiagnostic.PollWarning -> {
            text = R.string.alerts_error_banner
            action = R.string.retry to onRetry
        }
    }
    InfoBanner(
        text = stringResource(text),
        warning = true,
        action = when {
            diagnostic == AlertsDiagnostic.BatteryRestricted && action != null -> {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = action.second,
                            modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                        ) {
                            Text(stringResource(action.first))
                        }
                        IconButton(
                            onClick = onDismissBattery,
                            modifier = Modifier.size(DesignTokens.touchTargetMin),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.alerts_battery_dismiss),
                            )
                        }
                    }
                }
            }
            action != null -> {
                {
                    TextButton(onClick = action.second, modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin)) {
                        Text(stringResource(action.first))
                    }
                }
            }
            else -> null
        },
    )
}
