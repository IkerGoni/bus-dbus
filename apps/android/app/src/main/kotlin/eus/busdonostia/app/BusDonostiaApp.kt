package eus.busdonostia.app

import android.app.Application
import android.content.Context
import android.os.StrictMode
import androidx.appcompat.app.AppCompatDelegate
import eus.busdonostia.app.data.api.DbusClient
import eus.busdonostia.app.data.catalog.loadCatalog
import eus.busdonostia.app.data.config.ApiConfig
import eus.busdonostia.app.data.config.ConfigRepository
import eus.busdonostia.app.data.db.AppDatabase
import eus.busdonostia.app.data.db.toDomain
import eus.busdonostia.app.data.db.toggle
import eus.busdonostia.app.data.diagnostics.QaDiagnosticsTracker
import eus.busdonostia.app.data.diagnostics.createQaDiagnosticsTracker
import eus.busdonostia.app.data.diagnostics.toQaMilestone
import eus.busdonostia.app.data.inapp.AndroidAppInstallMetadataProvider
import eus.busdonostia.app.data.inapp.DonostiaCalendar
import eus.busdonostia.app.data.inapp.ForegroundSessionTracker
import eus.busdonostia.app.data.inapp.InAppReviewGateway
import eus.busdonostia.app.data.inapp.SharedPreferencesInAppMessageStore
import eus.busdonostia.app.data.inapp.UnavailableInAppReviewGateway
import eus.busdonostia.app.data.live.LiveRepository
import eus.busdonostia.app.data.location.LocationProvider
import eus.busdonostia.app.data.settings.SettingsStore
import eus.busdonostia.app.data.settings.currentAppLanguage
import eus.busdonostia.app.data.system.offsetAtMs
import eus.busdonostia.app.data.system.resolveClockZone
import eus.busdonostia.app.domain.AlertRule
import eus.busdonostia.app.domain.Catalog
import eus.busdonostia.app.domain.CatalogIndex
import eus.busdonostia.app.domain.ClockDriftDiagnostic
import eus.busdonostia.app.domain.Favorite
import eus.busdonostia.app.domain.FavoriteType
import eus.busdonostia.app.domain.Ticker
import eus.busdonostia.app.domain.detectClockDrift
import eus.busdonostia.app.domain.inapp.InAppMessageCoordinator
import eus.busdonostia.app.domain.inapp.InAppMessageStore
import eus.busdonostia.app.domain.inapp.InAppTelemetryEvent
import eus.busdonostia.app.domain.inapp.InAppUserSignal
import eus.busdonostia.app.domain.inapp.InstallMetadataReader
import eus.busdonostia.app.domain.seasonal.SeasonalPlaybackTracker
import eus.busdonostia.app.engine.MonitoringStarter
import eus.busdonostia.app.engine.MonitoringStore
import eus.busdonostia.app.engine.createNotificationChannels
import eus.busdonostia.app.ui.theme.LineColorRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Contenedor de dependencias sin framework de DI (ADR 009). Uno por proceso. */
class AppContainer internal constructor(
    private val app: Application,
    httpClient: OkHttpClient? = null,
    private val nowMs: () -> Long = System::currentTimeMillis,
    val reviewGateway: InAppReviewGateway = UnavailableInAppReviewGateway(),
    inAppStore: InAppMessageStore? = null,
    installMetadataReader: InstallMetadataReader? = null,
    onInAppTelemetry: (InAppTelemetryEvent) -> Unit = {},
) {
    constructor(app: Application) : this(app, httpClient = null, nowMs = System::currentTimeMillis)

    /** Vive lo que el proceso: carga del catálogo, config remota y escrituras que no deben cancelarse. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val defaultConfig = ApiConfig.default()

    /** Dbus responde en < 0,3 s; timeouts configurados desde el esquema v2 (H7). */
    val http: OkHttpClient = httpClient ?: OkHttpClient.Builder()
        .connectTimeout(defaultConfig.connectTimeoutSec.toLong(), TimeUnit.SECONDS)
        .callTimeout(defaultConfig.callTimeoutSec.toLong(), TimeUnit.SECONDS)
        .build()

    val database: AppDatabase = AppDatabase.build(app)

    val configRepository = ConfigRepository(
        bundled = defaultConfig,
        cacheFileProvider = { File(app.filesDir, "remote-config.json") },
        remoteUrl = ConfigRepository.remoteConfigUrl(BuildConfig.REMOTE_CONFIG_URL),
        http = http,
        nowMs = nowMs,
    )

    val dbusClient = DbusClient(http, config = { configRepository.config.value }, nowMs = nowMs)

    private data class PreparedCatalog(val index: CatalogIndex, val lineColorRegistry: LineColorRegistry)

    @Volatile
    private var preparedCatalog: PreparedCatalog? = null

    val catalogIndex: CatalogIndex? get() = preparedCatalog?.index
    val lineColorRegistry: LineColorRegistry? get() = preparedCatalog?.lineColorRegistry

    /** El índice y la paleta se preparan en IO antes de publicar el catálogo a las pantallas. */
    val catalog: StateFlow<Result<Catalog>?> = flow {
        emit(runCatching {
            app.assets.loadCatalog().also {
                preparedCatalog = PreparedCatalog(CatalogIndex(it), LineColorRegistry.from(it))
            }
        })
    }
        .flowOn(Dispatchers.IO)
        .stateIn(appScope, SharingStarted.Eagerly, null)

    val location = LocationProvider(app) { configRepository.config.value.geo }

    /** Favoritos de los 3 tipos, compartidos por todas las pantallas. */
    val favorites: StateFlow<List<Favorite>> = database.favorites().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(appScope, SharingStarted.Eagerly, emptyList())

    /** Avisos guardados; null mientras Room no ha respondido (estado `loading`). */
    val alerts: StateFlow<List<AlertRule>?> = database.alerts().observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(appScope, SharingStarted.Eagerly, null)

    val settings = SettingsStore({ app.getSharedPreferences("settings", Context.MODE_PRIVATE) }, appScope)

    /** Idioma de la app para `tiemposParada` (`es` | `eu`): el elegido en A07 o el del sistema. */
    private val resources = app.resources

    fun apiLanguage(): String = currentAppLanguage(resources.configuration.locales[0].language).tag

    /** Llegadas en vivo: única puerta a `tiemposParada` (UI y motor), con un único proveedor de config activa. */
    val live = LiveRepository(
        client = dbusClient,
        language = ::apiLanguage,
        config = { configRepository.config.value },
        onLiveFetch = settings::recordLiveFetch,
        scope = appScope,
        nowMs = nowMs,
    )

    /** Diagnóstico de deriva de reloj entre el dispositivo y Dbus (P2-1), consumible desde Ajustes y cabeceras. */
    val clockDrift: StateFlow<ClockDriftDiagnostic?> = combine(
        live.feeds,
        configRepository.freshnessConfig,
    ) { feeds, freshness ->
        val zone = resolveClockZone(freshness.clockTimeZoneId)
        detectClockDrift(feeds.values.mapNotNull { it.lastValid }, freshness, zone::offsetAtMs)
    }.distinctUntilChanged().stateIn(appScope, SharingStarted.Eagerly, null)

    val ticker = Ticker(
        scope = appScope,
        nowMs = nowMs,
        periodMs = { configRepository.config.value.polling.uiTickerSec * 1_000L },
    )

    val monitoringStore = MonitoringStore(
        preferences = { app.getSharedPreferences("alert_monitoring", Context.MODE_PRIVATE) },
        scope = appScope,
    )

    /** Arranca el motor de avisos con cada cambio de avisos y al abrir la app. */
    val monitoring = MonitoringStarter(
        context = app,
        alerts = alerts,
        store = monitoringStore,
        scope = appScope,
        alertsConfig = { configRepository.config.value.alerts },
    )

    private val resolvedInAppStore: InAppMessageStore = inAppStore ?: SharedPreferencesInAppMessageStore(
        prefsProvider = { app.getSharedPreferences("in_app_messaging", Context.MODE_PRIVATE) },
    )

    private val resolvedInstallMetadata: InstallMetadataReader =
        installMetadataReader ?: AndroidAppInstallMetadataProvider(app)

    val qaDiagnostics: QaDiagnosticsTracker = createQaDiagnosticsTracker()

    val seasonalPlaybackTracker = SeasonalPlaybackTracker()

    fun currentTimeMs(): Long = nowMs()

    val inAppCoordinator = InAppMessageCoordinator(
        store = resolvedInAppStore,
        installMetadataReader = resolvedInstallMetadata,
        currentVersionCodeProvider = { BuildConfig.VERSION_CODE },
        configProvider = { configRepository.inAppMessagingConfig.value },
        nowMs = nowMs,
        isReviewAvailable = { reviewGateway.isAvailable() },
        onEvent = { event ->
            qaDiagnostics.record(event.toQaMilestone())
            onInAppTelemetry(event)
        },
    )

    val sessionTracker = ForegroundSessionTracker(
        onNewSession = { inAppCoordinator.onNewForegroundSession() },
    )

    private val arrivalFetchLock = Any()
    private val recordedArrivalFetches = LinkedHashSet<Long>()

    /** Registra llegadas visibles en primer plano sin duplicar respuestas cacheadas ni exponer IDs. */
    fun recordVisibleArrivals(fetchedAtMs: Long) {
        val isNewFetch = synchronized(arrivalFetchLock) {
            if (!recordedArrivalFetches.add(fetchedAtMs)) {
                false
            } else {
                if (recordedArrivalFetches.size > MAX_RECORDED_ARRIVAL_FETCHES) {
                    val oldest = recordedArrivalFetches.iterator().next()
                    recordedArrivalFetches.remove(oldest)
                }
                true
            }
        }
        if (!isNewFetch) return
        val dayKey = DonostiaCalendar.localDateKey(
            epochMs = nowMs(),
            timeZoneId = configRepository.freshnessConfig.value.clockTimeZoneId,
        )
        appScope.launch {
            inAppCoordinator.onSignal(InAppUserSignal.ArrivalsVisible(dayKey))
        }
    }

    /** Alterna un favorito y emite la señal solo tras una inserción real en BD. */
    suspend fun toggleFavorite(
        type: FavoriteType,
        stopId: String?,
        lineId: String?,
        atMs: Long,
    ): Boolean {
        val inserted = try {
            database.favorites().toggle(type, stopId, lineId, atMs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        if (inserted) {
            inAppCoordinator.onSignal(InAppUserSignal.FavoriteSaved)
        }
        return inserted
    }

    init {
        // Cero I/O en Main Thread: carga assets/config.json y remote-config.json en Dispatchers.IO.
        appScope.launch(Dispatchers.IO) {
            configRepository.initializeFromDisk { ConfigRepository.loadBundled(app.assets) }
            configRepository.refreshIfDue()
        }
    }

    private companion object {
        const val MAX_RECORDED_ARRIVAL_FETCHES = 64
    }
}

class BusDonostiaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Antes de crear el contenedor: así StrictMode audita también el arranque (config y catálogo fuera del Main Thread).
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build(),
            )
        }
        createNotificationChannels(this)
        container = AppContainer(this)
        registerActivityLifecycleCallbacks(container.sessionTracker)
        // Apariencia elegida en A07 (AppCompat no la guarda): se aplica en cuanto SettingsStore
        // la lee de disco en IO (A5-13, cero I/O en Main). MainActivity espera a `settings.ready`.
        container.appScope.launch(Dispatchers.Main) {
            container.settings.theme.collect { AppCompatDelegate.setDefaultNightMode(it.nightMode) }
        }
    }
}
