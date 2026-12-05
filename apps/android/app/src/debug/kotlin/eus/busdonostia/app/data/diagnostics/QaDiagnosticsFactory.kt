package eus.busdonostia.app.data.diagnostics

import java.util.EnumMap
import java.util.concurrent.atomic.AtomicInteger

/** Acumulador en memoria thread-safe habilitado únicamente en compilaciones `debug`. */
internal class DebugQaDiagnosticsTracker : QaDiagnosticsTracker {
    private val counters = EnumMap<QaMilestone, AtomicInteger>(QaMilestone::class.java).apply {
        QaMilestone.entries.forEach { put(it, AtomicInteger(0)) }
    }

    override fun record(milestone: QaMilestone) {
        counters.getValue(milestone).incrementAndGet()
    }

    override fun snapshot(): Map<QaMilestone, Int> = buildMap {
        QaMilestone.entries.forEach { milestone ->
            val value = counters.getValue(milestone).get()
            if (value > 0) put(milestone, value)
        }
    }

    override fun reset() {
        counters.values.forEach { it.set(0) }
    }
}

fun createQaDiagnosticsTracker(): QaDiagnosticsTracker = DebugQaDiagnosticsTracker()
