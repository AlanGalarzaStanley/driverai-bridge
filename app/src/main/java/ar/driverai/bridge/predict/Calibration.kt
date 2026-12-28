package ar.driverai.bridge.predict

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Relación aprendida entre el índice relativo del radar (0–100) y la tasa de ofertas buenas:
 * log λ = a + slope·(índice−50)/50. El multiplicador se atenúa por la confianza de la señal.
 * Mientras no haya datos suficientes se usa un prior declarado (supuesto, no medición).
 */
data class IndexCalibration(val slope: Double, val learned: Boolean, val windows: Int, val hours: Double) {
    fun multiplier(index: Int?, confidence: Double?): Double {
        if (index == null) return 1.0
        val x = (index.coerceIn(0, 100) - 50) / 50.0
        val c = (confidence ?: 0.0).coerceIn(0.0, 1.0)
        return exp(slope * c * x).coerceIn(0.4, 2.5)
    }

    companion object { val PRIOR = IndexCalibration(IndexCalibrator.PRIOR_SLOPE, false, 0, 0.0) }
}

/** Una ventana disponible: índice del radar vigente al momento, horas disponibles y ofertas buenas que llegaron. */
data class IndexObs(val index: Int, val idleHours: Double, val goodOffers: Int)

object IndexCalibrator {
    const val PRIOR_SLOPE = 0.5
    const val PRIOR_SD = 0.35
    const val MIN_WINDOWS = 20
    const val MIN_HOURS = 8.0

    /** Regresión de Poisson con exposición, ridge hacia [PRIOR_SLOPE] (Newton, 2 parámetros). */
    fun fit(obs: List<IndexObs>): IndexCalibration {
        val valid = obs.filter { it.idleHours > 0.0 && it.idleHours.isFinite() && it.index in 0..100 && it.goodOffers >= 0 }
        val hours = valid.sumOf { it.idleHours }
        if (valid.size < MIN_WINDOWS || hours < MIN_HOURS) return IndexCalibration(PRIOR_SLOPE, false, valid.size, hours)
        val precision = 1.0 / (PRIOR_SD * PRIOR_SD)
        var a = ln(max(0.05, valid.sumOf { it.goodOffers } / hours))
        var b = PRIOR_SLOPE
        for (iter in 0 until 40) {
            var ga = 0.0
            var gb = -(b - PRIOR_SLOPE) * precision
            var haa = 0.0
            var hab = 0.0
            var hbb = -precision
            for (o in valid) {
                val x = (o.index - 50) / 50.0
                val mu = o.idleHours * exp(a + b * x)
                val r = o.goodOffers - mu
                ga += r; gb += r * x
                haa -= mu; hab -= mu * x; hbb -= mu * x * x
            }
            val det = haa * hbb - hab * hab
            if (abs(det) < 1e-12) break
            val da = -(hbb * ga - hab * gb) / det
            val db = -(-hab * ga + haa * gb) / det
            a += da.coerceIn(-1.0, 1.0)
            b += db.coerceIn(-1.0, 1.0)
            if (abs(da) < 1e-9 && abs(db) < 1e-9) break
        }
        return IndexCalibration(b.coerceIn(-1.0, 2.0), true, valid.size, hours)
    }
}

/** Una predicción ya resuelta: tasa que predijo el modelo, tasa del modelo de referencia, y lo que ocurrió. */
data class Scored(val predictedRate: Double, val baselineRate: Double, val hours: Double, val offers: Int)

data class SkillReport(val n: Int, val meanGain: Double, val z: Double, val proven: Boolean) {
    companion object { val NONE = SkillReport(0, 0.0, 0.0, false) }
}

/**
 * Acierto fuera de muestra: ganancia media de log-verosimilitud de Poisson del modelo sobre la tasa global del
 * conductor. Solo se considera DEMOSTRADO con al menos [MIN_WINDOWS] ventanas y z ≥ [Z_PROVEN] (95 % unilateral).
 */
object Skill {
    const val MIN_WINDOWS = 30
    const val Z_PROVEN = 1.64

    private fun ll(n: Int, mu: Double): Double = n * ln(mu) - mu

    fun evaluate(scored: List<Scored>): SkillReport {
        val gains = scored.filter { it.hours > 0.0 && it.predictedRate > 0.0 && it.baselineRate > 0.0 }
            .map { ll(it.offers, it.predictedRate * it.hours) - ll(it.offers, it.baselineRate * it.hours) }
        val n = gains.size
        if (n < 2) return SkillReport(n, 0.0, 0.0, false)
        val mean = gains.average()
        val sd = sqrt(gains.sumOf { (it - mean) * (it - mean) } / (n - 1))
        val z = if (sd <= 1e-12) 0.0 else mean / (sd / sqrt(n.toDouble()))
        return SkillReport(n, mean, z, n >= MIN_WINDOWS && mean > 0.0 && z >= Z_PROVEN)
    }
}

/** Una ventana disponible ya asignada a una zona y franja, en orden cronológico. */
data class IdleWindow(
    val at: Long,
    val zoneId: String,
    val slot: Int,
    val hours: Double,
    val goodOffers: Int,
    /** Índice del radar vigente para la zona cuando llegó la oferta que cerró la ventana; null si no se guardó. */
    val radarIndex: Int? = null,
)

object Backtest {
    /** Predice cada ventana solo con lo anterior (sin mirar el futuro) y la compara con la tasa global previa. */
    fun walkForward(windows: List<IdleWindow>): List<Scored> {
        val cells = HashMap<String, CellEvidence>()
        val zones = HashMap<String, CellEvidence>()
        var globalEv = CellEvidence.EMPTY
        val out = ArrayList<Scored>(windows.size)
        for (w in windows.sortedBy { it.at }) {
            val g = WaitModel.global(globalEv)
            val ev = Slots.pooled(w.slot).fold(CellEvidence.EMPTY) { acc, s -> acc + (cells["${w.zoneId}|$s"] ?: CellEvidence.EMPTY) }
            val post = WaitModel.cell(WaitModel.zone(g, zones[w.zoneId] ?: CellEvidence.EMPTY), ev, 1.0)
            out += Scored(post.meanRate, g.meanRate, w.hours, w.goodOffers)
            val add = CellEvidence(w.goodOffers.toDouble(), w.hours)
            val key = "${w.zoneId}|${w.slot}"
            cells[key] = (cells[key] ?: CellEvidence.EMPTY) + add
            zones[w.zoneId] = (zones[w.zoneId] ?: CellEvidence.EMPTY) + add
            globalEv += add
        }
        return out
    }
}
