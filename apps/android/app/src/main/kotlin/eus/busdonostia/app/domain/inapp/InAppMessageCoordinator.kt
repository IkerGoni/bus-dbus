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
import kotlinx.coroutines.flow.updateAndGet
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
    private val showingSequence = MutableStateFlow(0L)

    /**
     * Única fuente de verdad de la apertura activa: identidad e impresión confirmada viajan juntas y
     * solo cambian mediante transiciones atómicas (asignación o CAS) sobre este estado.
     */
    private val activeState = MutableStateFlow<ActiveInAppState?>(null)

    /** Proyección pública de [activeState]; solo se publica tras confirmar la transición unificada. */
    private val _activeShowing = MutableStateFlow<InAppShowing?>(null)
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
    val activeShowing: StateFlow<InAppShowing?> = _activeShowing.asStateFlow()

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
                    activePresentation = activeState.value?.showing?.presentation,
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
                    if (revalidatedHostUi.blocksAutomaticInApp() || activeState.value != null) {
                        return@withLock
                    }
                    val presentation = InAppPresentation.Announcement(candidate.config)
                    if (!isPresentationStillValid(presentation, revalidatedConfig, cachedVersionCode, revalidatedNow)) {
                        return@withLock
                    }
                    tryActivateAutomatic(presentation, generation)
                }
                is AutomaticCandidate.WhatsNew -> {
                    val reserved = safeStoreWrite { store.reserveWhatsNew(candidate.versionCode) }
                    if (!reserved) return@withLock

                    val revalidatedHostUi = currentHostUi()
                    val revalidatedConfig = configProvider()
                    val revalidatedNow = nowMs()
                    if (revalidatedHostUi.blocksAutomaticInApp() || activeState.value != null) {
                        return@withLock
                    }
                    val presentation = InAppPresentation.WhatsNew(candidate.versionCode, manual = false)
                    if (!isPresentationStillValid(presentation, revalidatedConfig, cachedVersionCode, revalidatedNow)) {
                        return@withLock
                    }
                    tryActivateAutomatic(presentation, generation)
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
                activeState.value != null ||
                !preReserveConfig.review.enabled ||
                !isReviewAvailable()
            ) {
                return
            }

            currentCoroutineContext().ensureActive()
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
                activeState.value != null ||
                !revalidatedConfig.review.enabled ||
                !isReviewAvailable()
            ) {
                return
            }

            currentCoroutineContext().ensureActive()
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

    /**
     * Confirma la impresión una única vez mientras la apertura siga vigente y visible. La comprobación
     * de identidad y el marcado `impressionConfirmed` son un único CAS sobre el estado unificado: un
     * callback obsoleto nunca puede alterar la impresión de la apertura que lo reemplazó.
     */
    fun confirmImpression(showing: InAppShowing) {
        if (!isActive(showing)) return
        val valid = isPresentationStillValid(
            presentation = showing.presentation,
            config = configProvider(),
            currentVersionCode = currentVersionCodeProvider(),
            nowMs = nowMs(),
        )
        if (!valid) {
            clearIfMatching(showing)
            return
        }
        while (true) {
            val current = activeState.value ?: return
            if (current.showing != showing || current.impressionConfirmed) return
            if (activeState.compareAndSet(current, current.copy(impressionConfirmed = true))) {
                onEvent(InAppTelemetryEvent.IN_APP_SHOWN)
                return
            }
        }
    }

    /** Revalida cualquier diálogo activo si cambia la configuración, el reloj o los bloqueadores UI. */
    fun revalidateActive(hostUi: HostUiContext? = null) {
        val current = activeState.value?.showing ?: return
        if (!current.presentation.isManual && hostUi?.shouldDiscardActiveAutomaticInApp() == true) {
            clearIfMatching(current)
            return
        }
        val valid = isPresentationStillValid(
            presentation = current.presentation,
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
        val current = activeState.value?.showing ?: return
        if (!current.presentation.isManual) {
            clearIfMatching(current)
        }
    }

    /** Descarta cualquier diálogo automático en curso ante una entrada externa por notificación o deep link. */
    fun dismissAutomaticIfExternalEntry() {
        val current = activeState.value?.showing ?: return
        if (!current.presentation.isManual) {
            clearIfMatching(current)
        }
    }

    /**
     * Valida vigencia e identidad única de apertura antes de ejecutar su CTA.
     * Rechaza callbacks duplicados u obsoletos tras reemplazo, reapertura o cierre externo.
     */
    fun tryConfirmAction(showing: InAppShowing): Boolean {
        if (!isActive(showing)) {
            return false
        }
        val valid = isPresentationStillValid(
            presentation = showing.presentation,
            config = configProvider(),
            currentVersionCode = currentVersionCodeProvider(),
            nowMs = nowMs(),
        )
        if (!valid) {
            dismiss(showing)
            return false
        }
        return dismiss(showing)
    }

    /** Cierra únicamente si la apertura activa sigue siendo exactamente [showing]. */
    fun dismiss(showing: InAppShowing): Boolean {
        if (!clearIfMatching(showing)) {
            return false
        }
        onEvent(InAppTelemetryEvent.IN_APP_DISMISSED)
        return true
    }

    /** Cierra la apertura activa consumiéndola y registrando su descarte. */
    fun dismissActive() {
        val removed = activeState.getAndUpdate { null }
        if (removed != null) {
            publishActiveShowing()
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
        activeState.value = ActiveInAppState(
            showing = InAppShowing(id = nextShowingId(), presentation = presentation),
            impressionConfirmed = false,
        )
        publishActiveShowing()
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

    private fun nextShowingId(): Long = showingSequence.updateAndGet { it + 1L }

    private fun tryActivateAutomatic(presentation: InAppPresentation, generation: Long): Boolean {
        val showing = InAppShowing(id = nextShowingId(), presentation = presentation)
        if (!activeState.compareAndSet(null, ActiveInAppState(showing = showing, impressionConfirmed = false))) {
            return false
        }
        lastAutomaticShownGeneration = generation
        publishActiveShowing()
        return true
    }

    private fun isActive(showing: InAppShowing): Boolean = activeState.value?.showing == showing

    /** Retira la apertura solo si sigue siendo exactamente [showing], en un único CAS sobre el estado. */
    private fun clearIfMatching(showing: InAppShowing): Boolean {
        while (true) {
            val current = activeState.value ?: return false
            if (current.showing != showing) return false
            if (activeState.compareAndSet(current, null)) {
                publishActiveShowing()
                return true
            }
        }
    }

    /**
     * Proyecta el estado unificado ya confirmado sobre [activeShowing]. Se relee tras publicar para
     * converger aunque otra transición (o un colector síncrono reentrante) cambie el estado entre medias;
     * confirmar la impresión no altera la apertura y por tanto nunca reemite.
     */
    private fun publishActiveShowing() {
        while (true) {
            val committed = activeState.value?.showing
            _activeShowing.value = committed
            if (activeState.value?.showing == committed) return
        }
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

    /** Apertura activa e impresión confirmada como un único valor inmutable. */
    private data class ActiveInAppState(
        val showing: InAppShowing,
        val impressionConfirmed: Boolean,
    )
}
