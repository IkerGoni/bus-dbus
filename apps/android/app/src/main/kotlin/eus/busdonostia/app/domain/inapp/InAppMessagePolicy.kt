package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.InAppMessagingConfig

const val MILLIS_PER_DAY = 86_400_000L

/** Entrada completa para evaluar un candidato automático de mensajería in-app. */
data class InAppEvaluationInput(
    val config: InAppMessagingConfig,
    val persisted: InAppPersistedState,
    val installOrigin: InstallOrigin,
    val currentVersionCode: Int,
    val nowMs: Long,
    val hostUi: HostUiContext,
    val automaticShownInSession: Boolean,
    val activePresentation: InAppPresentation?,
    val reviewGatewayAvailable: Boolean,
)

/**
 * Conserva todos los marcadores de comunicados cuya ventana sigue vigente (`endEpochMs > nowMs`)
 * y poda únicamente los ya caducados.
 */
fun pruneExpiredConsumed(
    markers: List<ConsumedAnnouncementMarker>,
    nowMs: Long,
): List<ConsumedAnnouncementMarker> = markers.filter { it.endEpochMs > nowMs }

/**
 * Determina el origen de la ejecución actual a partir de la versión persistida y de los
 * metadatos de instalación del sistema cuando aún no existe historial en el almacén.
 */
fun resolveInstallOrigin(
    currentVersionCode: Int,
    lastSeenVersionCode: Int?,
    firstInstallTimeMs: Long?,
    lastUpdateTimeMs: Long?,
): InstallOrigin {
    if (lastSeenVersionCode != null) {
        return when {
            currentVersionCode > lastSeenVersionCode -> InstallOrigin.UPGRADE
            currentVersionCode < lastSeenVersionCode -> InstallOrigin.DOWNGRADE
            else -> InstallOrigin.SAME
        }
    }
    return if (
        firstInstallTimeMs != null &&
        lastUpdateTimeMs != null &&
        firstInstallTimeMs > 0L &&
        lastUpdateTimeMs > firstInstallTimeMs
    ) {
        InstallOrigin.UPGRADE
    } else {
        InstallOrigin.CLEAN_OR_AMBIGUOUS
    }
}

/** Comprueba si un comunicado está habilitado, dentro del rango de versión y en `[start, end)`. */
fun isAnnouncementActive(
    announcement: AnnouncementConfig,
    currentVersionCode: Int,
    nowMs: Long,
): Boolean {
    if (!announcement.enabled) return false
    if (currentVersionCode < announcement.minVersionCode) return false
    val maxVersion = announcement.maxVersionCode
    if (maxVersion != null && currentVersionCode > maxVersion) return false
    return nowMs >= announcement.startEpochMs && nowMs < announcement.endEpochMs
}

/**
 * Marca de obtención para señalizar llegadas reales visibles en primer plano.
 * Solo emite con `ArrivalsView.Live` y filas visibles; excluye carga, vacío, error y degradado.
 */
fun liveAvailableFetchedAtMs(view: eus.busdonostia.app.domain.ArrivalsView?, hasVisibleRows: Boolean): Long? {
    if (!hasVisibleRows) return null
    return (view as? eus.busdonostia.app.domain.ArrivalsView.Live)?.fetchedAtMs
}

/** Comunicados activos no consumidos para `(id, revision)`, ordenados de forma determinista. */
fun eligibleAnnouncements(
    config: InAppMessagingConfig,
    persisted: InAppPersistedState,
    currentVersionCode: Int,
    nowMs: Long,
): List<AnnouncementConfig> {
    val consumedKeys = persisted.consumedAnnouncements.mapTo(HashSet()) { it.id to it.revision }
    return config.allAnnouncements()
        .asSequence()
        .filter { isAnnouncementActive(it, currentVersionCode, nowMs) }
        .filter { (it.id to it.revision) !in consumedKeys }
        .distinctBy { it.id to it.revision }
        .sortedWith(compareBy<AnnouncementConfig> { it.id }.thenByDescending { it.revision })
        .toList()
}

/** Novedades automáticas: habilitadas, origen actualización (o pendiente) y versión aún no vista. */
fun isWhatsNewEligible(
    config: InAppMessagingConfig,
    persisted: InAppPersistedState,
    installOrigin: InstallOrigin,
    currentVersionCode: Int,
): Boolean {
    if (!config.whatsNew.enabled) return false
    val upgradeOrPending =
        installOrigin == InstallOrigin.UPGRADE || persisted.pendingWhatsNewVersionCode == currentVersionCode
    return upgradeOrPending && persisted.lastWhatsNewVersionCode != currentVersionCode
}

/**
 * Elegibilidad del prompt de valoración: requiere pasarela disponible antes de consumir cuota,
 * configuración habilitada, al menos `minDistinctDays` días distintos y cooldown cumplido.
 */
fun isReviewEligible(
    config: InAppMessagingConfig,
    persisted: InAppPersistedState,
    nowMs: Long,
    reviewGatewayAvailable: Boolean,
): Boolean {
    if (!reviewGatewayAvailable || !config.review.enabled) return false
    if (persisted.activeArrivalDayKeys.size < config.review.minDistinctDays) return false
    val lastAttempt = persisted.lastReviewAttemptMs ?: return true
    if (nowMs < lastAttempt) return false
    val cooldownMs = config.review.cooldownDays * MILLIS_PER_DAY
    return nowMs - lastAttempt >= cooldownMs
}

/**
 * Selecciona el único candidato automático de la sesión aplicando exclusión mutua y prioridad
 * `ANNOUNCEMENT > WHATS_NEW > REVIEW`.
 */
fun selectAutomaticCandidate(input: InAppEvaluationInput): AutomaticCandidate? {
    if (input.hostUi.blocksAutomaticInApp()) return null
    if (input.automaticShownInSession || input.activePresentation != null) return null

    eligibleAnnouncements(
        config = input.config,
        persisted = input.persisted,
        currentVersionCode = input.currentVersionCode,
        nowMs = input.nowMs,
    ).firstOrNull()?.let { return AutomaticCandidate.Announcement(it) }

    if (
        isWhatsNewEligible(
            config = input.config,
            persisted = input.persisted,
            installOrigin = input.installOrigin,
            currentVersionCode = input.currentVersionCode,
        )
    ) {
        return AutomaticCandidate.WhatsNew(input.currentVersionCode)
    }

    if (
        isReviewEligible(
            config = input.config,
            persisted = input.persisted,
            nowMs = input.nowMs,
            reviewGatewayAvailable = input.reviewGatewayAvailable,
        )
    ) {
        return AutomaticCandidate.Review
    }

    return null
}

/** Revalida que una presentación pendiente o visible siga vigente con la configuración y reloj actuales. */
fun isPresentationStillValid(
    presentation: InAppPresentation,
    config: InAppMessagingConfig,
    currentVersionCode: Int,
    nowMs: Long,
): Boolean = when (presentation) {
    is InAppPresentation.Announcement -> config.allAnnouncements().any { candidate ->
        candidate.id == presentation.config.id &&
            candidate.revision == presentation.config.revision &&
            isAnnouncementActive(candidate, currentVersionCode, nowMs)
    }
    is InAppPresentation.WhatsNew -> presentation.manual || config.whatsNew.enabled
    InAppPresentation.RecommendPrompt -> true
}
