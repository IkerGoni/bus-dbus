package eus.busdonostia.app.domain.inapp

/** Instantánea de metadatos de instalación de la app, leída fuera del hilo principal. */
data class InstallMetadataSnapshot(
    val versionCode: Int,
    val firstInstallTimeMs: Long?,
    val lastUpdateTimeMs: Long?,
)

/** Lector de metadatos de instalación desacoplado de Android. */
fun interface InstallMetadataReader {
    suspend fun read(): InstallMetadataSnapshot
}

/**
 * Almacén durable de estado in-app. Todas las escrituras deben ejecutarse de forma síncrona/durable
 * antes de devolver `true`; ante error o fallo de escritura devuelve `false` para suprimir mensajes
 * automáticos sin reintentar en bucle.
 */
interface InAppMessageStore {
    suspend fun read(): InAppPersistedState?

    suspend fun recordInstallMetadata(
        lastSeenVersionCode: Int,
        lastWhatsNewVersionCode: Int?,
        pendingWhatsNewVersionCode: Int?,
    ): Boolean

    suspend fun reserveAnnouncement(marker: ConsumedAnnouncementMarker): Boolean

    suspend fun reserveWhatsNew(versionCode: Int): Boolean

    suspend fun recordArrivalDay(localDateKey: String): Boolean

    suspend fun reserveReviewAttempt(attemptEpochMs: Long): Boolean

    suspend fun commitReviewAttempt(attemptEpochMs: Long): Boolean

    suspend fun clearPendingReviewAttempt(): Boolean
}
