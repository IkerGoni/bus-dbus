package eus.busdonostia.app.data.diagnostics

/** Implementación sin estado ni sobrecoste para compilaciones `release`. */
internal object NoOpQaDiagnosticsTracker : QaDiagnosticsTracker {
    override fun record(milestone: QaMilestone) = Unit

    override fun snapshot(): Map<QaMilestone, Int> = emptyMap()

    override fun reset() = Unit
}

fun createQaDiagnosticsTracker(): QaDiagnosticsTracker = NoOpQaDiagnosticsTracker
