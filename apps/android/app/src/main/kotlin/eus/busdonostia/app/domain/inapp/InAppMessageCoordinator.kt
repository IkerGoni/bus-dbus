package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.InAppMessagingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
    private var pendingReviewCommitMs: Long? = null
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
        val persisted = ensureInitializedLocked() ?: return@withLock false
        recoverPendingReviewLocked(persisted)
        true
    }

    /**
     * Operación atómica serializada: leer -> evaluar elegibilidad -> reservar durablemente ->
     * revalidar UI/vigencia -> emitir diálogo o intentar valoración.
     */
    suspend fun evaluateAutomatic(
        currentHostUi: () -> HostUiContext,
        launchReview: suspend () -> ReviewLaunchResult,
    ) {
        var reviewAttemptToRun = false
        var reviewCandidateGeneration = 0L
        mutex.withLock {
            if (reviewInFlight) return@withLock
            currentCoroutineContext().ensureActive()
            val basePersisted = ensureInitializedLocked() ?: return@withLock
            val persisted = recoverPendingReviewLocked(basePersisted)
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

            when (candidate) {
                is AutomaticCandidate.Announcement -> {
                    val reserved = safeStoreWrite {
                        store.reserveAnnouncement(
                            marker = ConsumedAnnouncementMarker(
                                id = candidate.config.id,
                                revision = candidate.config.revision,
                                endEpochMs = candidate.config.endEpochMs,
                            ),
                        )
                    }
                    if (!reserved) return@withLock

                    val revalidatedHostUi = currentHostUi()
                    val revalidatedConfig = configProvider()
                    val revalidatedNow = nowMs()
                    if (revalidatedHostUi.blocksAutomaticInApp() || _activePresentation.value != null) {
                        return@withLock
                    }
                    val presentation = InAppPresentation.Announcement(candidate.config)
                    if (!isPresentationStillValid(presentation, revalidatedConfig, cachedVersionCode, revalidatedNow)) {
                        return@withLock
                    }
                    confirmedImpression.compareAndSet(presentation, null)
                    if (!_activePresentation.compareAndSet(null, presentation)) {
                        return@withLock
                    }
                    lastAutomaticShownGeneration = generation
                }
                is AutomaticCandidate.WhatsNew -> {
                    val reserved = safeStoreWrite { store.reserveWhatsNew(candidate.versionCode) }
                    if (!reserved) return@withLock

                    val revalidatedHostUi = currentHostUi()
                    val revalidatedConfig = configProvider()
                    val revalidatedNow = nowMs()
                    if (revalidatedHostUi.blocksAutomaticInApp() || _activePresentation.value != null) {
                        return@withLock
                    }
                    val presentation = InAppPresentation.WhatsNew(candidate.versionCode, manual = false)
                    if (!isPresentationStillValid(presentation, revalidatedConfig, cachedVersionCode, revalidatedNow)) {
                        return@withLock
                    }
                    confirmedImpression.compareAndSet(presentation, null)
                    if (!_activePresentation.compareAndSet(null, presentation)) {
                        return@withLock
                    }
                    lastAutomaticShownGeneration = generation
                }
                AutomaticCandidate.Review -> {
                    reviewInFlight = true
                    reviewCandidateGeneration = generation
                    reviewAttemptToRun = true
                }
            }
        }
        if (!reviewAttemptToRun) return

        var reservationAttempted = false
        var launched = false
        try {
            currentCoroutineContext().ensureActive()
            val preReserveHostUi = currentHostUi()
            val preReserveConfig = configProvider()
            if (
                preReserveHostUi.blocksAutomaticInApp() ||
                _activePresentation.value != null ||
                !preReserveConfig.review.enabled ||
                !isReviewAvailable()
            ) {
                return
            }

            val reserveNow = nowMs()
            reservationAttempted = true
            val reserved = mutex.withLock {
                safeStoreWrite { store.reserveReviewAttempt(reserveNow) }
            }
            if (!reserved) return

            currentCoroutineContext().ensureActive()
            val revalidatedHostUi = currentHostUi()
            val revalidatedConfig = configProvider()
            if (
                revalidatedHostUi.blocksAutomaticInApp() ||
                _activePresentation.value != null ||
                !revalidatedConfig.review.enabled ||
                !isReviewAvailable()
            ) {
                return
            }

            val outcome = try {
                launchReview()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ReviewLaunchResult.Failed()
            }

            if (outcome is ReviewLaunchResult.Launched) {
                launched = true
                withContext(NonCancellable) {
                    mutex.withLock {
                        lastAutomaticShownGeneration = reviewCandidateGeneration
                        val committed = safeStoreWrite { store.commitReviewAttempt(reserveNow) }
                        pendingReviewCommitMs = if (committed) null else reserveNow
                        onEvent(InAppTelemetryEvent.REVIEW_ATTEMPTED)
                    }
                }
            }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    try {
                        if (reservationAttempted && !launched) {
                            runCatching { store.clearPendingReviewAttempt() }
                        }
                    } finally {
                        reviewInFlight = false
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

    /**
     * Valida vigencia e identidad exacta de la presentación antes de ejecutar su CTA.
     * Rechaza callbacks duplicados o obsoletos tras reemplazo o cierre externo.
     */
    fun tryConfirmAction(presentation: InAppPresentation): Boolean {
        if (_activePresentation.value != presentation) {
            return false
        }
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
        if (!_activePresentation.compareAndSet(presentation, null)) {
            return false
        }
        confirmedImpression.compareAndSet(presentation, null)
        onEvent(InAppTelemetryEvent.IN_APP_DISMISSED)
        return true
    }

    /** Cierra únicamente si la presentación activa sigue siendo exactamente [presentation]. */
    fun dismiss(presentation: InAppPresentation): Boolean {
        if (!_activePresentation.compareAndSet(presentation, null)) {
            return false
        }
        confirmedImpression.compareAndSet(presentation, null)
        onEvent(InAppTelemetryEvent.IN_APP_DISMISSED)
        return true
    }

    /** Cierra la presentación activa consumiéndola y registrando su descarte. */
    fun dismissActive() {
        val removed = _activePresentation.getAndUpdate { null }
        if (removed != null) {
            confirmedImpression.compareAndSet(removed, null)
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

    private suspend fun recoverPendingReviewLocked(persisted: InAppPersistedState): InAppPersistedState {
        if (reviewInFlight) return persisted
        val uncommittedMs = pendingReviewCommitMs
        if (uncommittedMs != null) {
            currentCoroutineContext().ensureActive()
            val committed = withContext(NonCancellable) {
                safeStoreWrite { store.commitReviewAttempt(uncommittedMs) }
            }
            if (committed) {
                pendingReviewCommitMs = null
                return runCatchingNonCancel { store.read() }
                    ?: persisted.copy(lastReviewAttemptMs = uncommittedMs, pendingReviewAttemptMs = null)
            }
            val effectiveLastAttemptMs = persisted.lastReviewAttemptMs?.let { maxOf(it, uncommittedMs) } ?: uncommittedMs
            return persisted.copy(lastReviewAttemptMs = effectiveLastAttemptMs)
        }
        if (persisted.pendingReviewAttemptMs != null) {
            currentCoroutineContext().ensureActive()
            val cleared = withContext(NonCancellable) {
                safeStoreWrite { store.clearPendingReviewAttempt() }
            }
            if (cleared) {
                return runCatchingNonCancel { store.read() }
                    ?: persisted.copy(pendingReviewAttemptMs = null)
            }
        }
        return persisted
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
