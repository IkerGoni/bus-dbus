package eus.busdonostia.app.ui.inapp

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.BuildConfig
import eus.busdonostia.app.R
import eus.busdonostia.app.data.inapp.InAppReviewGateway
import eus.busdonostia.app.data.inapp.UnavailableInAppReviewGateway
import eus.busdonostia.app.data.settings.AppLanguage
import eus.busdonostia.app.data.settings.currentAppLanguage
import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.InAppActionDestination
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.inapp.HostUiContext
import eus.busdonostia.app.domain.inapp.InAppMessageCoordinator
import eus.busdonostia.app.domain.inapp.InAppPresentation
import eus.busdonostia.app.domain.inapp.ReviewLaunchResult
import eus.busdonostia.app.ui.system.openExternalUrlResult
import eus.busdonostia.app.ui.system.playStoreUrl
import eus.busdonostia.app.ui.system.shareAppChooserIntent
import eus.busdonostia.app.ui.theme.DesignTokens
import kotlinx.coroutines.delay

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

/**
 * Host único en `AppShell` para mensajes in-app automáticos (comunicados, novedades, review)
 * y peticiones manuales desde Ajustes.
 */
@Composable
fun InAppMessageHost(
    coordinator: InAppMessageCoordinator,
    sessionId: Long,
    hostUi: HostUiContext,
    inAppConfig: InAppMessagingConfig,
    onNavigate: (InAppActionDestination) -> Unit,
    reviewGateway: InAppReviewGateway = UnavailableInAppReviewGateway(),
    openExternalIntent: ((Intent) -> Boolean)? = null,
    nowMs: () -> Long = System::currentTimeMillis,
    waitUntilExpiry: suspend (Long) -> Unit = { delay(it) },
) {
    val currentHostUi by rememberUpdatedState(hostUi)
    val currentOnNavigate by rememberUpdatedState(onNavigate)
    val currentNowMs by rememberUpdatedState(nowMs)
    val stateVersion by coordinator.stateVersion.collectAsStateWithLifecycle()
    val sessionGeneration by coordinator.sessionGeneration.collectAsStateWithLifecycle()
    val presentation by coordinator.activePresentation.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity by rememberUpdatedState(LocalActivity.current ?: context.findActivityOrNull())
    val currentOpenExternal by rememberUpdatedState(
        openExternalIntent ?: { intent -> context.openExternalUrlResult(intent) },
    )

    LaunchedEffect(coordinator) {
        coordinator.ensureInitialized()
    }

    LaunchedEffect(inAppConfig, presentation) {
        if (presentation != null) {
            coordinator.revalidateActive(currentHostUi)
        }
    }

    val currentPresentation = presentation
    LaunchedEffect(currentPresentation, hostUi) {
        if (currentPresentation != null && !currentPresentation.isManual && hostUi.shouldDiscardActiveAutomaticInApp()) {
            coordinator.dismissAutomaticIfSuppressed(hostUi)
        }
    }

    val activeAnnouncement = presentation as? InAppPresentation.Announcement
    val effectiveAnnouncementEndMs = if (activeAnnouncement != null) {
        inAppConfig.allAnnouncements()
            .firstOrNull {
                it.id == activeAnnouncement.config.id && it.revision == activeAnnouncement.config.revision
            }?.endEpochMs ?: activeAnnouncement.config.endEpochMs
    } else {
        null
    }

    LaunchedEffect(activeAnnouncement, effectiveAnnouncementEndMs) {
        val endMs = effectiveAnnouncementEndMs ?: return@LaunchedEffect
        val remainingMs = endMs - currentNowMs()
        if (remainingMs <= 0L) {
            coordinator.revalidateActive(currentHostUi)
            return@LaunchedEffect
        }
        waitUntilExpiry(remainingMs)
        coordinator.revalidateActive(currentHostUi)
    }

    LaunchedEffect(hostUi, sessionId, sessionGeneration, stateVersion, inAppConfig, reviewGateway) {
        if (!hostUi.blocksAutomaticInApp()) {
            coordinator.evaluateAutomatic(
                currentHostUi = { currentHostUi },
                launchReview = {
                    val hostActivity = activity
                    if (
                        currentHostUi.blocksAutomaticInApp() ||
                        hostActivity == null ||
                        hostActivity.isFinishing ||
                        hostActivity.isDestroyed
                    ) {
                        ReviewLaunchResult.Unavailable
                    } else {
                        reviewGateway.requestAndLaunch(hostActivity)
                    }
                },
            )
        }
    }

    val visiblePresentation = currentPresentation?.takeIf {
        it.isManual || !hostUi.suppressesActiveAutomaticInApp()
    }
    if (visiblePresentation != null && hostUi.isActivityResumed && hostUi.isWindowFocused) {
        LaunchedEffect(visiblePresentation) {
            coordinator.confirmImpression(visiblePresentation)
        }
    }

    if (visiblePresentation != null) {
        InAppPresentationDialog(
            presentation = visiblePresentation,
            onDismiss = { coordinator.dismiss(visiblePresentation) },
            onAction = { destination ->
                if (coordinator.tryConfirmAction(visiblePresentation)) {
                    currentOnNavigate(destination)
                }
            },
            onShare = { title, message ->
                if (coordinator.dismiss(visiblePresentation)) {
                    val opened = currentOpenExternal(shareAppChooserIntent(title, message))
                    if (opened) {
                        coordinator.onShareSheetOpened()
                    }
                }
            },
        )
    }
}

@Composable
internal fun InAppPresentationDialog(
    presentation: InAppPresentation,
    onDismiss: () -> Unit,
    onAction: (InAppActionDestination) -> Unit,
    onShare: (chooserTitle: String, shareMessage: String) -> Unit,
) {
    when (presentation) {
        is InAppPresentation.Announcement -> AnnouncementDialog(
            config = presentation.config,
            onDismiss = onDismiss,
            onAction = onAction,
        )
        is InAppPresentation.WhatsNew -> WhatsNewDialog(onDismiss = onDismiss)
        InAppPresentation.RecommendPrompt -> RecommendPromptDialog(
            onDismiss = onDismiss,
            onShare = onShare,
        )
    }
}

@Composable
private fun AnnouncementDialog(
    config: AnnouncementConfig,
    onDismiss: () -> Unit,
    onAction: (InAppActionDestination) -> Unit,
) {
    val language = currentAppLanguage(LocalConfiguration.current.locales[0].language)
    val resolvedCopy = resolveAnnouncementCopy(config, language)
    val actionLabel = when (config.actionDestination) {
        InAppActionDestination.NONE -> null
        InAppActionDestination.HOME -> stringResource(R.string.inapp_action_home)
        InAppActionDestination.ALERTS -> stringResource(R.string.inapp_action_alerts)
        InAppActionDestination.SETTINGS -> stringResource(R.string.inapp_action_settings)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(resolvedCopy.title) },
        text = { Text(resolvedCopy.body) },
        confirmButton = {
            if (actionLabel != null) {
                Button(
                    onClick = { onAction(config.actionDestination) },
                    modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                ) {
                    Text(actionLabel)
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                ) {
                    Text(stringResource(R.string.inapp_close))
                }
            }
        },
        dismissButton = if (actionLabel != null) {
            {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
                ) {
                    Text(stringResource(R.string.inapp_close))
                }
            }
        } else {
            null
        },
        modifier = Modifier.testTag("inapp-announcement-dialog"),
    )
}

@Composable
private fun WhatsNewDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inapp_whats_new_title)) },
        text = { Text(stringResource(R.string.inapp_whats_new_body)) },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.inapp_close))
            }
        },
        modifier = Modifier.testTag("inapp-whats-new-dialog"),
    )
}

@Composable
private fun RecommendPromptDialog(
    onDismiss: () -> Unit,
    onShare: (chooserTitle: String, shareMessage: String) -> Unit,
) {
    val chooserTitle = stringResource(R.string.settings_recommend_app)
    val shareMessage = stringResource(
        R.string.settings_share_app_message,
        playStoreUrl(BuildConfig.APPLICATION_ID),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inapp_recommend_title)) },
        text = { Text(stringResource(R.string.inapp_recommend_body)) },
        confirmButton = {
            Button(
                onClick = { onShare(chooserTitle, shareMessage) },
                modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.inapp_recommend_share))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = DesignTokens.touchTargetMin),
            ) {
                Text(stringResource(R.string.inapp_recommend_not_now))
            }
        },
        modifier = Modifier.testTag("inapp-recommend-dialog"),
    )
}

@Composable
private fun resolveAnnouncementCopy(
    config: AnnouncementConfig,
    language: AppLanguage,
): LocalizedCopyEntry {
    val copy = config.localizedCopy
    if (copy != null) {
        val entry = when (language) {
            AppLanguage.ES -> copy.es
            AppLanguage.EU -> copy.eu
            AppLanguage.EN -> copy.en
        }
        return LocalizedCopyEntry(title = entry.title.trim(), body = entry.body.trim())
    }
    return when (config.templateId) {
        "service_notice" -> LocalizedCopyEntry(
            title = stringResource(R.string.inapp_template_service_notice_title),
            body = stringResource(R.string.inapp_template_service_notice_body),
        )
        else -> LocalizedCopyEntry(
            title = stringResource(R.string.inapp_template_general_notice_title),
            body = stringResource(R.string.inapp_template_general_notice_body),
        )
    }
}
