package eus.busdonostia.app.data.diagnostics

import eus.busdonostia.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class QaDiagnosticsTest {
    @Test
    fun debugCuentaHitosYReseteaMientrasReleaseEsNoOp() {
        val tracker = createQaDiagnosticsTracker()
        tracker.reset()
        assertEquals(emptyMap<QaMilestone, Int>(), tracker.snapshot())

        tracker.record(QaMilestone.ARRIVALS_LOADED)
        tracker.record(QaMilestone.ARRIVALS_LOADED)
        tracker.record(QaMilestone.FAVORITE_SAVED)
        tracker.record(QaMilestone.ALERT_SAVED)
        tracker.record(QaMilestone.IN_APP_SHOWN)
        tracker.record(QaMilestone.IN_APP_DISMISSED)
        tracker.record(QaMilestone.REVIEW_ATTEMPTED)
        tracker.record(QaMilestone.SHARE_SHEET_OPENED)

        if (BuildConfig.DEBUG) {
            val snap = tracker.snapshot()
            assertEquals(2, snap[QaMilestone.ARRIVALS_LOADED])
            assertEquals(1, snap[QaMilestone.FAVORITE_SAVED])
            assertEquals(1, snap[QaMilestone.ALERT_SAVED])
            assertEquals(1, snap[QaMilestone.IN_APP_SHOWN])
            assertEquals(1, snap[QaMilestone.IN_APP_DISMISSED])
            assertEquals(1, snap[QaMilestone.REVIEW_ATTEMPTED])
            assertEquals(1, snap[QaMilestone.SHARE_SHEET_OPENED])

            tracker.reset()
            assertEquals(emptyMap<QaMilestone, Int>(), tracker.snapshot())
        } else {
            assertEquals(emptyMap<QaMilestone, Int>(), tracker.snapshot())
        }
    }

    @Test
    fun debugEsThreadSafeSinIdsNiPii() {
        val tracker = createQaDiagnosticsTracker()
        tracker.reset()
        val threads = 4
        val iterations = 50
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)
        repeat(threads) {
            pool.execute {
                try {
                    repeat(iterations) {
                        tracker.record(QaMilestone.IN_APP_SHOWN)
                    }
                } finally {
                    latch.countDown()
                }
            }
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        pool.shutdown()

        if (BuildConfig.DEBUG) {
            assertEquals(threads * iterations, tracker.snapshot()[QaMilestone.IN_APP_SHOWN])
        } else {
            assertTrue(tracker.snapshot().isEmpty())
        }
    }
}
