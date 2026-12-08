package eus.busdonostia.app.data.inapp

import android.app.Activity
import eus.busdonostia.app.domain.inapp.ReviewLaunchResult

/**
 * Pasarela para valoración in-app sin añadir dependencias externas al corte actual.
 */
interface InAppReviewGateway {
    fun isAvailable(): Boolean
    suspend fun requestAndLaunch(activity: Activity): ReviewLaunchResult
}

/** Implementación por defecto mientras no haya SDK de Play Review en Gradle. */
class UnavailableInAppReviewGateway : InAppReviewGateway {
    override fun isAvailable(): Boolean = false

    override suspend fun requestAndLaunch(activity: Activity): ReviewLaunchResult =
        ReviewLaunchResult.Unavailable
}
