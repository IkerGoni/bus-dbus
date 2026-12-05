package eus.busdonostia.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eus.busdonostia.app.BuildConfig
import eus.busdonostia.app.BusDonostiaApp
import eus.busdonostia.app.R
import eus.busdonostia.app.data.settings.AppLanguage
import eus.busdonostia.app.data.settings.ThemeMode
import eus.busdonostia.app.data.settings.currentAppLanguage
import eus.busdonostia.app.data.settings.setAppLanguage
import eus.busdonostia.app.data.system.SystemStatus
import eus.busdonostia.app.data.system.readSystemStatus
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.ClockDriftDiagnostic
import eus.busdonostia.app.domain.inapp.ManualInAppRequest
import eus.busdonostia.app.ui.ScreenChrome
import eus.busdonostia.app.ui.components.BorderedCard
import eus.busdonostia.app.ui.components.InfoBanner
import eus.busdonostia.app.ui.components.ScreenHeader
import eus.busdonostia.app.ui.components.SectionLabel
import eus.busdonostia.app.ui.components.SkeletonList
import eus.busdonostia.app.ui.components.TransitSegmentedControl
import eus.busdonostia.app.ui.components.arrivalMinutesText
import eus.busdonostia.app.ui.components.formatCatalogDate
import eus.busdonostia.app.ui.components.formatMediumDateTime24h
import eus.busdonostia.app.ui.inapp.DisposableBlockerEffect
import eus.busdonostia.app.ui.inapp.HostUiBlockerController
import eus.busdonostia.app.ui.system.BatteryGuideSheet
import eus.busdonostia.app.ui.system.feedbackIntent
import eus.busdonostia.app.ui.system.notificationSettingsIntent
import eus.busdonostia.app.ui.system.openExternalUrl
import eus.busdonostia.app.ui.system.openSettings
import eus.busdonostia.app.ui.system.playStoreIntent
import eus.busdonostia.app.ui.system.privacyPolicyIntent
import eus.busdonostia.app.ui.theme.DesignTokens
import eus.busdonostia.app.ui.theme.LocalStatusColors
import eus.busdonostia.app.ui.theme.MonoClock
import java.util.Locale

/** A07 · Ajustes. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as BusDonostiaApp).container }
    val appLanguage = currentAppLanguage(LocalConfiguration.current.locales[0].language)
    val theme by container.settings.theme.collectAsStateWithLifecycle()
    val lastFetchMs by container.settings.lastLiveFetchMs.collectAsStateWithLifecycle()
    val batteryLateTrigger by container.settings.batteryLateTriggerDetected.collectAsStateWithLifecycle()
    val clockDrift by container.clockDrift.collectAsStateWithLifecycle()
    val catalog by container.catalog.collectAsStateWithLifecycle()

    var status by remember { mutableStateOf(readSystemStatus(context)) }
    var showBatteryGuide by rememberSaveable { mutableStateOf(false) }
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    DisposableBlockerEffect("sheet:settings_battery", showBatteryGuide, HostUiBlockerController::setModalSheetActive)
    DisposableBlockerEffect("sheet:settings_licenses", showLicenses, HostUiBlockerController::setModalSheetActive)
    LifecycleResumeEffect(Unit) {
        status = readSystemStatus(context)
        onPauseOrDispose { }
    }

    SettingsContent(
        state = SettingsUiState(
            theme = theme,
            language = appLanguage,
            status = status,
            batteryLateTrigger = batteryLateTrigger,
            clockDrift = clockDrift,
            catalog = catalog,
            lastFetchMs = lastFetchMs,
        ),
        onBack = onBack,
        onThemeChange = container.settings::setTheme,
        onLanguageChange = ::setAppLanguage,
        onNotificationSettings = { context.openSettings(notificationSettingsIntent(context)) },
        onBatteryGuide = { showBatteryGuide = true },
        onLicenses = { showLicenses = true },
        onPrivacy = { context.openExternalUrl(privacyPolicyIntent(appLanguage)) },
        onWhatsNew = { container.inAppCoordinator.requestManual(ManualInAppRequest.WhatsNew) },
        onRecommend = { container.inAppCoordinator.requestManual(ManualInAppRequest.RecommendPrompt) },
        onRateOnPlay = { context.openExternalUrl(playStoreIntent(BuildConfig.APPLICATION_ID)) },
        onFeedback = { context.openExternalUrl(feedbackIntent()) },
    )
    if (showBatteryGuide) BatteryGuideSheet(onDismiss = { showBatteryGuide = false })
    if (showLicenses) LicenciasSheet(onDismiss = { showLicenses = false })
}

internal data class SettingsUiState(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.ES,
    val status: SystemStatus = SystemStatus(notificationsEnabled = true, batteryUnrestricted = true),
    val batteryLateTrigger: Boolean = false,
    val clockDrift: ClockDriftDiagnostic? = null,
    val catalog: Result<Catalog>? = null,
    val lastFetchMs: Long? = null,
    val versionName: String = BuildConfig.VERSION_NAME,
)

@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onThemeChange: (ThemeMode) -> Unit = {},
    onLanguageChange: (AppLanguage) -> Unit = {},
    onNotificationSettings: () -> Unit = {},
    onBatteryGuide: () -> Unit = {},
    onLicenses: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    onWhatsNew: () -> Unit = {},
    onRecommend: () -> Unit = {},
    onRateOnPlay: () -> Unit = {},
    onFeedback: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current

    Column(modifier.fillMaxSize()) {
        ScreenChrome {
            ScreenHeader(
                title = stringResource(R.string.settings_title),
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
        ) {
            SectionRow(Icons.Outlined.Palette, stringResource(R.string.settings_section_appearance))
            BorderedCard(Modifier.padding(horizontal = DesignTokens.spacingLg)) {
                CardColumn {
                    val modes = listOf(
                        ThemeMode.SYSTEM to R.string.settings_theme_system,
                        ThemeMode.LIGHT to R.string.settings_theme_light,
                        ThemeMode.DARK to R.string.settings_theme_dark,
                    )
                    Segmented(
                        labels = modes.map { stringResource(it.second) },
                        selected = modes.indexOfFirst { it.first == state.theme },
                    ) { idx ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onThemeChange(modes[idx].first)
                    }
                }
            }

            SectionRow(Icons.Outlined.Translate, stringResource(R.string.settings_section_language))
            BorderedCard(Modifier.padding(horizontal = DesignTokens.spacingLg)) {
                CardColumn {
                    val langs = listOf(
                        AppLanguage.ES to R.string.settings_language_es,
                        AppLanguage.EU to R.string.settings_language_eu,
                        AppLanguage.EN to R.string.settings_language_en,
                    )
                    Segmented(
                        labels = langs.map { stringResource(it.second) },
                        selected = langs.indexOfFirst { it.first == state.language },
                    ) { idx ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLanguageChange(langs[idx].first)
                    }
                }
            }

            Spacer(Modifier.height(DesignTokens.spacingLg))
            BorderedCard(Modifier.padding(horizontal = DesignTokens.spacingLg)) {
                NotificationRow(state.status, onNotificationSettings)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                BatteryRow(state.status.batteryUnrestricted, state.batteryLateTrigger, onBatteryGuide)
            }

            SectionRow(Icons.Outlined.Info, stringResource(R.string.settings_section_about))
            BorderedCard(Modifier.padding(horizontal = DesignTokens.spacingLg)) {
                CardColumn {
                    Hint(stringResource(R.string.settings_disclaimer))
                    ValueRow(stringResource(R.string.settings_version), state.versionName)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = stringResource(R.string.settings_section_data),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    CatalogData(state)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ActionButton(stringResource(R.string.settings_whats_new), onWhatsNew)
                    ActionButton(stringResource(R.string.settings_recommend_app), onRecommend)
                    ActionButton(stringResource(R.string.settings_rate_play), onRateOnPlay)
                    ActionButton(stringResource(R.string.settings_feedback), onFeedback)
                    Hint(stringResource(R.string.settings_feedback_public_hint))
                    ActionButton(stringResource(R.string.settings_licenses), onLicenses)
                    ActionButton(stringResource(R.string.settings_privacy_policy), onPrivacy)
                }
            }
            Spacer(Modifier.height(DesignTokens.spacingXl))
        }
    }
}

@Composable
private fun NotificationRow(status: SystemStatus, onOpen: () -> Unit) {
    val (summary, hint) = when {
        !status.notificationsEnabled ->
            R.string.settings_notifications_off to R.string.settings_notifications_off_hint
        !status.arrivalsChannelEnabled || !status.alarmChannelEnabled ->
            R.string.settings_notifications_channels_blocked to R.string.settings_notifications_channels_blocked_hint
        else -> R.string.settings_notifications_on to null
    }
    val action = stringResource(R.string.settings_open_system)
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.touchTargetMin)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onOpen)
            .testTag("settings-notifications-item"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            AttentionIcon(
                icon = Icons.Outlined.Notifications,
                showDot = hint != null,
                dotTag = "settings-notifications-dot",
            )
        },
        headlineContent = {
            Text(stringResource(R.string.settings_section_notifications))
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                Text(stringResource(summary))
                if (hint != null) Hint(stringResource(hint))
                Text(action, color = MaterialTheme.colorScheme.primary)
            }
        },
    )
}

@Composable
private fun BatteryRow(unrestricted: Boolean, lateTrigger: Boolean, onOpen: () -> Unit) {
    val action = stringResource(R.string.settings_battery_change)
    val clickModifier = if (unrestricted) {
        Modifier
    } else {
        Modifier.clickable(role = Role.Button, onClickLabel = action, onClick = onOpen)
    }
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesignTokens.touchTargetMin)
            .then(clickModifier)
            .testTag("settings-battery-item"),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            AttentionIcon(
                icon = Icons.Outlined.BatteryChargingFull,
                showDot = !unrestricted,
                dotTag = "settings-battery-dot",
            )
        },
        headlineContent = {
            Text(stringResource(R.string.settings_battery))
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
                Text(
                    stringResource(
                        if (unrestricted) R.string.settings_battery_ok else R.string.settings_battery_restricted,
                    ),
                )
                if (!unrestricted) {
                    if (lateTrigger) Hint(stringResource(R.string.settings_battery_late_trigger_hint))
                    Text(action, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
    )
}

/** Icono de fila con punto de atención; el texto de apoyo ya explica el problema a TalkBack. */
@Composable
private fun AttentionIcon(icon: ImageVector, showDot: Boolean, dotTag: String) {
    BadgedBox(
        badge = {
            if (showDot) {
                Badge(
                    containerColor = LocalStatusColors.current.warning,
                    modifier = Modifier.testTag(dotTag),
                )
            }
        },
    ) {
        Icon(icon, contentDescription = null)
    }
}

@Composable
private fun CatalogData(state: SettingsUiState) {
    val catalog = state.catalog?.getOrNull()
    when {
        state.catalog == null -> SkeletonList(rows = 1)
        catalog == null -> Hint(stringResource(R.string.catalog_error_title))
        else -> {
            val locale = Locale.forLanguageTag(state.language.tag)
            Text(
                text = stringResource(
                    R.string.settings_counts_join,
                    pluralStringResource(R.plurals.stops_count, catalog.stops.size, catalog.stops.size),
                    pluralStringResource(R.plurals.lines_count, catalog.lines.size, catalog.lines.size),
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            catalogDate(catalog, locale)?.let { ValueRow(stringResource(R.string.settings_catalog_date), it) }
            ValueRow(
                label = stringResource(R.string.settings_live_last),
                value = state.lastFetchMs?.let { liveDate(it, locale) } ?: stringResource(R.string.settings_live_never),
                mono = state.lastFetchMs != null,
            )
        }
    }
    ClockDriftNotice(state.clockDrift)
    Hint(stringResource(R.string.settings_credit_osm))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LicenciasSheet(onDismiss: () -> Unit) {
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
                    bottom = DesignTokens.spacingXl,
                ),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingMd),
        ) {
            Text(stringResource(R.string.settings_licenses), style = MaterialTheme.typography.titleLarge)
            Hint(stringResource(R.string.settings_credit_times))
            Hint(stringResource(R.string.settings_credit_stops))
            Hint(stringResource(R.string.settings_credit_fonts))
        }
    }
}

@Composable
private fun SectionRow(icon: ImageVector, title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = DesignTokens.spacingLg, end = DesignTokens.spacingLg, top = DesignTokens.spacingMd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(DesignTokens.iconSmall),
        )
        SectionLabel(title, modifier = Modifier.semantics { heading() }, horizontalPadding = DesignTokens.spacingXs)
    }
}

@Composable
internal fun ClockDriftNotice(clockDrift: ClockDriftDiagnostic?) {
    if (clockDrift == null) return
    InfoBanner(
        visible = true,
        text = stringResource(
            R.string.settings_clock_drift_banner,
            arrivalMinutesText(clockDrift.driftMinutes),
        ),
        warning = true,
    )
}

internal fun catalogDate(catalog: Catalog, locale: Locale): String? =
    formatCatalogDate(catalog.generatedAt, locale)

internal fun liveDate(ms: Long, locale: Locale): String =
    formatMediumDateTime24h(ms, locale)

@Composable
private fun CardColumn(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(DesignTokens.spacingLg),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingSm),
    ) { content() }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Etiqueta en prosa y valor numérico en mono con `tnum`. */
@Composable
private fun ValueRow(label: String, value: String, mono: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.spacingXs)) {
        Hint(label)
        Text(
            text = value,
            style = if (mono) MonoClock else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = DesignTokens.touchTargetMin),
    ) {
        Text(label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    TransitSegmentedControl(labels, selected, onSelect)
}
