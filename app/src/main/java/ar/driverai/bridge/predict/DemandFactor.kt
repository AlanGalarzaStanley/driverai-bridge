package ar.driverai.bridge.predict

import ar.driverai.bridge.engine.Evaluation
import ar.driverai.bridge.engine.Reason
import ar.driverai.bridge.engine.ReasonKind
import ar.driverai.bridge.engine.Verdict
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class FactorMode {
    /** El predictor ya demostró acertar con tus datos: puede bajar un CONVIENE a REVISAR. */
    ACTIVO,
    /** Se muestra el número, pero todavía no pesa en el veredicto. */
    INFORMATIVO,
}

/**
 * Demanda del destino convertida a la unidad de la tarjeta: minutos de espera esperados al llegar y pesos por
 * hora CON esa espera, comparados con tu espera típica. Es una estimación con rango, no una promesa.
 */
data class DemandFactor(
    val zoneName: String,
    val mode: FactorMode,
    val waitMin: Double,
    val waitLowMin: Double,
    val waitHighMin: Double,
    val refWaitMin: Double,
    val effectiveArsPerHour: Double,
    val refArsPerHour: Double,
    val deltaPct: Double,
    val confidence: Double,
    val calibrated: Boolean,
) {
    fun line(): String {
        val sign = if (deltaPct >= 0) "+" else "−"
        val pct = abs(deltaPct * 100.0).roundToInt()
        val core = "Espera al llegar a $zoneName: ~${waitMin.roundToInt()} min (${waitLowMin.roundToInt()}–${waitHighMin.roundToInt()}), " +
            "tu típica ~${refWaitMin.roundToInt()} · \$${effectiveArsPerHour.roundToInt()}/h con espera ($sign$pct%)"
        val tail = when (mode) {
            FactorMode.ACTIVO -> " · pesa en el veredicto"
            FactorMode.INFORMATIVO -> " · informativo: falta probar que acierta con tus datos"
        }
        return core + tail + if (confidence < 0.5) " · confianza baja" else ""
    }
}

object DemandFactorCalc {
    /** Un CONVIENE baja a REVISAR solo si el destino rinde al menos esto menos por hora que con tu espera típica. */
    const val DOWNGRADE_DELTA = -0.25
    const val MIN_IDLE_HOURS = 3.0
    const val MIN_CONFIDENCE_ACTIVE = 0.5

    fun compute(
        learning: DemandLearning?,
        fare: Double?,
        totalMin: Double?,
        zoneId: String,
        zoneName: String,
        arrivalAt: Long,
        radarIndex: Int?,
        radarConfidence: Double?,
        matchConfidence: Double,
        zone: ZoneId = Slots.BUENOS_AIRES,
    ): DemandFactor? {
        if (learning == null || learning.idleHours < MIN_IDLE_HOURS) return null
        if (fare == null || !fare.isFinite() || fare <= 0.0) return null
        if (totalMin == null || !totalMin.isFinite() || totalMin <= 0.0) return null
        val ev = learning.evidence(zoneId, Slots.slotOf(arrivalAt, zone))
        val mult = learning.calibration.multiplier(radarIndex, radarConfidence)
        val zoneEv = learning.zoneEvidence(zoneId)
        val post = WaitModel.cell(WaitModel.zone(learning.global, zoneEv), ev, mult)
        val wait = post.expectedWaitMin()
        val (lo, hi) = post.waitRangeMin()
        val ref = learning.global.expectedWaitMin()
        val eff = fare / ((totalMin + wait) / 60.0)
        val base = fare / ((totalMin + ref) / 60.0)
        val cellWeight = ev.idleHours / (ev.idleHours + WaitModel.PRIOR_STRENGTH_H)
        val zoneWeight = zoneEv.idleHours / (zoneEv.idleHours + WaitModel.ZONE_STRENGTH_H)
        val dataWeight = max(cellWeight, 0.7 * zoneWeight)
        val signal = 0.7 * (radarConfidence ?: 0.0).coerceIn(0.0, 1.0)
        val conf = (matchConfidence.coerceIn(0.0, 1.0) * max(dataWeight, signal)).coerceAtMost(0.9)
        val mode = if (learning.skill.proven && conf >= MIN_CONFIDENCE_ACTIVE) FactorMode.ACTIVO else FactorMode.INFORMATIVO
        return DemandFactor(
            zoneName = zoneName, mode = mode, waitMin = wait, waitLowMin = lo, waitHighMin = hi, refWaitMin = ref,
            effectiveArsPerHour = eff, refArsPerHour = base, deltaPct = eff / base - 1.0, confidence = conf,
            calibrated = learning.calibration.learned,
        )
    }

    /** Solo puede BAJAR un CONVIENE a REVISAR (nunca sube ni toca un NO CONVIENE) y solo en modo ACTIVO. */
    fun apply(e: Evaluation, f: DemandFactor?): Evaluation {
        if (f == null || f.mode != FactorMode.ACTIVO || e.verdict != Verdict.CONVIENE) return e
        if (f.deltaPct > DOWNGRADE_DELTA) return e
        val pct = abs(f.deltaPct * 100.0).roundToInt()
        val text = "Destino lento: esperarías ~${f.waitMin.roundToInt()} min hasta el próximo viaje bueno " +
            "(tu típica ~${f.refWaitMin.roundToInt()}); rinde ~$pct% menos por hora."
        return e.copy(verdict = Verdict.REVISAR, reasons = e.reasons + Reason(ReasonKind.AVISO, text))
    }
}
