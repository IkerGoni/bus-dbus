package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.InAppMessagingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinador en proceso de mensajería in-app (KMP puro). Serializa lectura, evaluación, reserva
 * durable y revalidación antes de presentar cualquier diálogo o lanzar valoración.
 */
class InAppMessageCoordinator(
    private val store: InAppMessageStore,
    private val installMetadataReader: InstallMetadataReader,
    private val currentVersionCodeProvider: () -> Int,
    private val configProvider: () -> InAppMessagingConfig,
    private val nowMs: () -> Long,
    private val isReviewAvailable: () -> Boolean,
    private val onEvent: (InAppTelemetryEvent) -> Unit = {},
) {
    private val mutex = Mutex()
    private val _activePresentation = MutableStateFlow<InAppPresentation?>(null)
    private val confirmedImpression = MutableStateFlow<InAppPresentation?>(null)
    private val _stateVersion = MutableStateFlow(0L)
    private val _sessionGeneration = MutableStateFlow(1L)

    private var lastAutomaticShownGeneration: Long = 0L
    private var reviewInFlight: Boolean = false
    private var initialized: Boolean = false
    private var cachedInstallOrigin: InstallOrigin = InstallOrigin.CLEAN_OR_AMBIGUOUS
    private var cachedVersionCode: Int = currentVersionCodeProvider()

    val stateVersion: StateFlow<Long> = _stateVersion.asStateFlow()
    val sessionGeneration: StateFlow<Long> = _sessionGeneration.asStateFlow()
    val activePresentation: StateFlow<InAppPresentation?> = _activePresentation.asStateFlow()

    /** Inicia una nueva sesión real de primer plano (background -> foreground) sin bloquear Main. */
    fun onNewForegroundSession() {
        _sessionGeneration.update { it + 1L }
    }

    /** Garantiza la inicialización durable del estado de instalación/actualización una sola vez. */
    suspend fun ensureInitialized(): Boolean = mutex.withLock {
        ensureInitializedLocked() != null
    }

    /**
     * Operación atómica serializada: leer -> evaluar elegibilidad -> reservar durablemente ->
     * revalidar UI/vigencia -> emitir diálogo o intentar valoración.
     */
    suspend fun evaluateAutomatic(
        currentHostUi: () -> HostUiContext,
        launchReview: suspend () -> ReviewLaunchResult,
    ) {
        var reviewAttemptToLaunch = false
        var previousReviewAttemptMs: Long? = null
        var previousShownGeneration = 0L
        var candidateGeneration = 0L
        mutex.withLock {
            if (reviewInFlight) return@withLock
            val persisted = ensureInitializedLocked() ?: return@withLock
            val generation = _sessionGeneration.value
            val initialHostUi = currentHostUi()
            val candidate = selectAutomaticCandidate(
                InAppEvaluationInput(
                    config = configProvider(),
                    persisted = persisted,
                    installOrigin = cachedInstallOrigin,
                    currentVersionCode = cachedVersionCode,
                    nowMs = nowMs(),
                    hostUi = initialHostUi,
                    automaticShownInSession = lastAutomaticShownGeneration == generation,
                    activePresentation = _activePresentation.value,
                    reviewGatewayAvailable = isReviewAvailable(),
                ),
            ) ?: return@withLock

            val reserveNow = nowMs()
            if (candidate is AutomaticCandidate.Review) {
                previousReviewAttemptMs = persisted.lastReviewAttemptMs
                previousShownGeneration = lastAutomaticShownGeneration
            }
            val reserved = safeStoreWrite {
                when (candidate) {
                    is AutomaticCandidate.Announcement -> store.reserveAnnouncement(
                        marker = ConsumedAnnouncementMarker(
                            id = candidate.config.id,
                            revision = candidate.config.revision,
                            endEpochMs = candidate.config.endEpochMs,
                        ),
                    )
                    is AutomaticCandidate.WhatsNew -> store.reserveWhatsNew(candidate.versionCode)
                    AutomaticCandidate.Review -> store.reserveReviewAttempt(reserveNow)
                }
            }
            if (!reserved) return@withLock

            val revalidatedHostUi = currentHostUi()
            val revalidatedConfig = configProvider()
            val revalidatedNow = nowMs()
            if (revalidatedHostUi.blocksAutomaticInApp() || _activePresentation.value != null) {
                if (candidate is AutomaticCandidate.Review) {
                    safeStoreWrite { store.restoreReviewAttempt(previousReviewAttemptMs) }
                }
                return@withLock
            }
            when (candidate) {
                is AutomaticCandidate.Announcement -> {
                    val presentation = InAppPresentation.Announcement(candidate.config)
                    if (!isPresentationStillValid(presentation, revalidatedConfig, cachedVersionCode, revalidatedNow)) {
                        return@withLock
                    }
                    confirmedImpression.value = null
                    if (!_activePresentation.compareAndSet(null, presentation)) {
                        return@withLock
                    }
                    lastAutomaticShownGeneration = generation
                }
                is AutomaticCandidate.WhatsNew -> {
                    val presentation = InAppPresentation.WhatsNew(candidate.versionCode, manual = false)
                    if (!isPresentationStillValid(presentation, revalidatedConfig, cachedVersionCode, revalidatedNow)) {
                        return@withLock
                    }
                    confirmedImpression.value = null
                    if (!_activePresentation.compareAndSet(null, presentation)) {
                        return@withLock
                    }
                    lastAutomaticShownGeneration = generation
                }
                AutomaticCandidate.Review -> {
                    if (!revalidatedConfig.review.enabled || !isReviewAvailable()) {
                        safeStoreWrite { store.restoreReviewAttempt(previousReviewAttemptMs) }
                        return@withLock
                    }
                    reviewInFlight = true
                    candidateGeneration = generation
                    reviewAttemptToLaunch = true
                }
            }
        }
        if (!reviewAttemptToLaunch) return
        var outcome: ReviewLaunchResult? = null
        try {
            outcome = try {
                launchReview()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ReviewLaunchResult.Failed()
            }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    reviewInFlight = false
                    val result = outcome
                    if (result is ReviewLaunchResult.Launched || result is ReviewLaunchResult.QuotaSkipped) {
                        lastAutomaticShownGeneration = candidateGeneration
                        onEvent(InAppTelemetryEvent.REVIEW_ATTEMPTED)
                    } else {
                        lastAutomaticShownGeneration = previousShownGeneration
                        safeStoreWrite { store.restoreReviewAttempt(previousReviewAttemptMs) }
                    }
                }
            }
        }
    }

    /** Confirma la impresión una única vez mientras la presentación siga vigente y visible. */
    fun confirmImpression(presentation: InAppPresentation) {
        val valid = isPresentationStillValid(
            presentation = presentation,
            config = configProvider(),
            currentVersionCode = currentVersionCodeProvider(),
            nowMs = nowMs(),
        )
        if (!valid) {
            clearIfMatching(presentation)
            return
        }
        while (true) {
            if (_activePresentation.value != presentation) return
            val currentConfirmed = confirmedImpression.value
            if (currentConfirmed == presentation) return
            if (confirmedImpression.compareAndSet(currentConfirmed, presentation)) {
                if (_activePresentation.value == presentation) {
                    onEvent(InAppTelemetryEvent.IN_APP_SHOWN)
                }
                return
            }
        }
    }

    /** Revalida cualquier diálogo activo si cambia la configuración, el reloj o los bloqueadores UI. */
    fun revalidateActive(hostUi: HostUiContext? = null) {
        val current = _activePresentation.value ?: return
        if (!current.isManual && hostUi?.shouldDiscardActiveAutomaticInApp() == true) {
            clearIfMatching(current)
            return
        }
        val valid = isPresentationStillValid(
            presentation = current,
            config = configProvider(),
            currentVersionCode = currentVersionCodeProvider(),
            nowMs = nowMs(),
        )
        if (!valid) {
            clearIfMatching(current)
        }
    }

    /** Descarta cualquier diálogo automático abierto si el host entra en estado suprimido. */
    fun dismissAutomaticIfSuppressed(hostUi: HostUiContext) {
        if (!hostUi.shouldDiscardActiveAutomaticInApp()) return
        val current = _activePresentation.value ?: return
        if (!current.isManual) {
            clearIfMatching(current)
        }
    }

    /** Descarta cualquier diálogo automático en curso ante una entrada externa por notificación o deep link. */
    fun dismissAutomaticIfExternalEntry() {
        val current = _activePresentation.value ?: return
        if (!current.isManual) {
            clearIfMatching(current)
        }
    }

    /** Valida vigencia antes de ejecutar el CTA; si caducó, cierra sin navegar. */
    fun tryConfirmAction(presentation: InAppPresentation): Boolean {
        val valid = isPresentationStillValid(
            presentation = presentation,
            config = configProvider(),
            currentVersionCode = currentVersionCodeProvider(),
            nowMs = nowMs(),
        )
        if (!valid) {
            clearIfMatching(presentation)
            return false
        }
        dismissActive()
        return true
    }

    /** Cierra la presentación activa consumiéndola y registrando su descarte. */
    fun dismissActive() {
        confirmedImpression.value = null
        val removed = _activePresentation.getAndUpdate { null }
        if (removed != null) {
            onEvent(InAppTelemetryEvent.IN_APP_DISMISSED)
        }
    }

    /** Abre una presentación manual desde Ajustes sin gastar cupo automático ni tocar Review. */
    fun requestManual(request: ManualInAppRequest) {
        val presentation = when (request) {
            ManualInAppRequest.WhatsNew -> InAppPresentation.WhatsNew(
                versionCode = currentVersionCodeProvider(),
                manual = true,
            )
            ManualInAppRequest.RecommendPrompt -> InAppPresentation.RecommendPrompt
        }
        confirmedImpression.value = null
        _activePresentation.value = presentation
    }

    /** Registra señales tipadas de uso sin abrir diálogos directamente. */
    suspend fun onSignal(signal: InAppUserSignal) {
        when (signal) {
            is InAppUserSignal.ArrivalsVisible -> {
                onEvent(InAppTelemetryEvent.ARRIVALS_LOADED)
                mutex.withLock {
                    val existing = ensureInitializedLocked()
                    val alreadyTracked = existing?.activeArrivalDayKeys?.contains(signal.localDateKey) == true
                    if (!alreadyTracked) {
                        val saved = safeStoreWrite { store.recordArrivalDay(signal.localDateKey) }
                        if (saved) {
                            _stateVersion.update { it + 1L }
                        }
                    }
                }
            }
            InAppUserSignal.FavoriteSaved -> onEvent(InAppTelemetryEvent.FAVORITE_SAVED)
            InAppUserSignal.AlertSaved -> onEvent(InAppTelemetryEvent.ALERT_SAVED)
        }
    }

    /** Registra la apertura real del selector de compartir del sistema. */
    fun onShareSheetOpened() {
        onEvent(InAppTelemetryEvent.SHARE_SHEET_OPENED)
    }

    private fun clearIfMatching(presentation: InAppPresentation) {
        _activePresentation.compareAndSet(presentation, null)
        confirmedImpression.compareAndSet(presentation, null)
    }

    private suspend fun ensureInitializedLocked(): InAppPersistedState? {
        val currentMeta = try {
            installMetadataReader.read()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        cachedVersionCode = currentMeta.versionCode
        val persisted = try {
            store.read()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } ?: return null

        if (initialized) return persisted

        val origin = resolveInstallOrigin(
            currentVersionCode = currentMeta.versionCode,
            lastSeenVersionCode = persisted.lastSeenVersionCode,
            firstInstallTimeMs = currentMeta.firstInstallTimeMs,
            lastUpdateTimeMs = currentMeta.lastUpdateTimeMs,
        )
        cachedInstallOrigin = origin
        val resolvedState = when (origin) {
            InstallOrigin.UPGRADE -> {
                val pending = currentMeta.versionCode.takeIf {
                    persisted.lastWhatsNewVersionCode != currentMeta.versionCode
                }
                val saved = safeStoreWrite {
                    store.recordInstallMetadata(
                        lastSeenVersionCode = currentMeta.versionCode,
                        lastWhatsNewVersionCode = persisted.lastWhatsNewVersionCode,
                        pendingWhatsNewVersionCode = pending,
                    )
                }
                if (!saved) return null
                runCatchingNonCancel { store.read() } ?: return null
            }
            InstallOrigin.CLEAN_OR_AMBIGUOUS -> {
                val saved = safeStoreWrite {
                    store.recordInstallMetadata(
                        lastSeenVersionCode = currentMeta.versionCode,
                        lastWhatsNewVersionCode = persisted.lastWhatsNewVersionCode ?: currentMeta.versionCode,
                        pendingWhatsNewVersionCode = null,
                    )
                }
                if (!saved) return null
                runCatchingNonCancel { store.read() } ?: return null
            }
            InstallOrigin.DOWNGRADE -> {
                val saved = safeStoreWrite {
                    store.recordInstallMetadata(
                        lastSeenVersionCode = currentMeta.versionCode,
                        lastWhatsNewVersionCode = persisted.lastWhatsNewVersionCode,
                        pendingWhatsNewVersionCode = null,
                    )
                }
                if (!saved) return null
                runCatchingNonCancel { store.read() } ?: return null
            }
            InstallOrigin.SAME -> persisted
        }
        initialized = true
        _stateVersion.update { it + 1L }
        return resolvedState
    }

    private suspend inline fun safeStoreWrite(crossinline write: suspend () -> Boolean): Boolean = try {
        write()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend inline fun <T> runCatchingNonCancel(crossinline block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
