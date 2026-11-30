package eus.busdonostia.app.domain

/** Frescura de una respuesta según `freshness` de la config: FRESH ≤ `freshMaxSec`, STALE ≤ `staleMaxSec`, si no EXPIRED. */
fun computeFreshness(
    fetchedAtMs: Long,
    nowMs: Long,
    config: FreshnessConfig = FreshnessConfig(),
): FreshnessLevel {
    val freshMaxSec = config.freshMaxSec.coerceAtLeast(0)
    val staleMaxSec = maxOf(freshMaxSec, config.staleMaxSec)
    val ageSec = maxOf(0L, (nowMs - fetchedAtMs) / 1_000L)
    return when {
        ageSec <= freshMaxSec -> FreshnessLevel.FRESH
        ageSec <= staleMaxSec -> FreshnessLevel.STALE
        else -> FreshnessLevel.EXPIRED
    }
}
