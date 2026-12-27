package ar.driverai.bridge.predict

import kotlin.math.min

/**
 * Cuánto creerle a cada tipo de fuente (informe de IA, evento oficial, patrón histórico…): aciertos y fallos
 * pasados como posterior Beta, con prior Beta(2,2) para no fiarse de una racha corta.
 * Un «acierto» es una predicción de demanda alta/baja que la tasa observada después confirmó.
 */
data class SourceRecord(val hits: Int, val misses: Int) {
    val reliability: Double get() = (2.0 + hits) / (4.0 + hits + misses)
    fun record(hit: Boolean) = if (hit) copy(hits = hits + 1) else copy(misses = misses + 1)
}

object EvidenceTrust {
    const val MAX_COMBINED = 0.9

    /**
     * Combina confianzas de fuentes DISTINTAS que coinciden (OR ruidoso: 1 − Π(1 − p)). Fuentes de la misma clase
     * cuentan una sola vez (la mejor): repetir lo mismo no suma evidencia. Tope en [MAX_COMBINED].
     */
    fun combine(bySource: Map<String, Double>): Double {
        if (bySource.isEmpty()) return 0.0
        var miss = 1.0
        for (p in bySource.values) miss *= 1.0 - p.coerceIn(0.0, 1.0)
        return min(MAX_COMBINED, 1.0 - miss)
    }

    /** Confianza declarada por la fuente atenuada por su historial de aciertos (0,5 = sin información propia). */
    fun weighted(declared: Double, record: SourceRecord): Double = declared.coerceIn(0.0, 1.0) * (record.reliability * 2.0).coerceAtMost(1.0)
}
