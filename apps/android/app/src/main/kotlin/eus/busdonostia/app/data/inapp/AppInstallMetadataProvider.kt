package eus.busdonostia.app.data.inapp

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import eus.busdonostia.app.BuildConfig
import eus.busdonostia.app.domain.inapp.InstallMetadataReader
import eus.busdonostia.app.domain.inapp.InstallMetadataSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lee `PackageInfo` en `Dispatchers.IO` para distinguir instalación limpia vs actualización
 * previa (p. ej. v1.3 -> v1.4 sin historial previo en `InAppMessageStore`).
 */
class AndroidAppInstallMetadataProvider(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : InstallMetadataReader {

    override suspend fun read(): InstallMetadataSnapshot = withContext(ioDispatcher) {
        try {
            val info = readPackageInfo(context)
            InstallMetadataSnapshot(
                versionCode = PackageInfoCompat.getLongVersionCode(info).toInt(),
                firstInstallTimeMs = info.firstInstallTime.takeIf { it > 0L },
                lastUpdateTimeMs = info.lastUpdateTime.takeIf { it > 0L },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            InstallMetadataSnapshot(
                versionCode = BuildConfig.VERSION_CODE,
                firstInstallTimeMs = null,
                lastUpdateTimeMs = null,
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun readPackageInfo(context: Context): PackageInfo {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            pm.getPackageInfo(context.packageName, 0)
        }
    }
}
