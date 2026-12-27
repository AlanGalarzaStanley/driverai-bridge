package ar.driverai.bridge.predict

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** z del percentil 90 de la normal; se usa para el rango de espera (10 %–90 %). */
private const val Z90 = 1.2816

/**
 * Tasa λ de ofertas que CONVIENEN (o que el conductor tomó) por hora disponible, con su incertidumbre:
 * posterior Gamma(alpha, beta), con beta en horas. Con tasa λ la espera hasta la próxima oferta buena
 * es exponencial; integrando la incertidumbre de λ la espera esperada es 60·beta/(alpha−1) minutos
 * (distribución predictiva de Lomax). Con poca evidencia (alpha ≤ 1) la espera esperada no está
 * acotada, así que se topa en [WaitModel.WAIT_CAP_MIN].
 */
data class RatePosterior(val alpha: Double, val beta: Double) {
    init { require(alpha > 0.0 && beta > 0.0) { "alpha y beta deben ser positivos" } }

    val meanRate: Double get() = alpha / beta

    fun expectedWaitMin(capMin: Double = WaitModel.WAIT_CAP_MIN): Double =
        if (alpha <= 1.0) capMin else min(capMin, 60.0 * beta / (alpha - 1.0))

    /** Cuantil de λ por la aproximación de Wilson–Hilferty; z>0 da una tasa alta, z<0 una baja. */
    fun rateQuantile(z: Double): Double {
        val c = 1.0 / (9.0 * alpha)
        val t = 1.0 - c + z * sqrt(c)
        return max(1e-6, meanRate * t * t * t)
    }

    /** Rango de espera (minutos) entre el percentil 10 y 90 de λ; siempre contiene a la espera esperada. */
    fun waitRangeMin(capMin: Double = WaitModel.WAIT_CAP_MIN): Pair<Double, Double> {
        val mean = expectedWaitMin(capMin)
        val lo = min(mean, min(capMin, 60.0 / rateQuantile(Z90)))
        val hi = max(mean, min(capMin, 60.0 / rateQuantile(-Z90)))
        return lo to hi
    }
}

/** Evidencia propia: ofertas buenas observadas y horas disponibles (sin viaje en curso) en una celda zona×franja. */
data class CellEvidence(val goodOffers: Double, val idleHours: Double) {
    operator fun plus(o: CellEvidence) = CellEvidence(goodOffers + o.goodOffers, idleHours + o.idleHours)

    companion object { val EMPTY = CellEvidence(0.0, 0.0) }
}

object WaitModel {
    /** Tope de la espera esperada: pasado esto el conductor se reposiciona en vez de esperar. */
    const val WAIT_CAP_MIN = 90.0
    /** Pseudo-horas con las que el prior (global × multiplicador del radar) pesa frente a la evidencia de la celda. */
    const val PRIOR_STRENGTH_H = 2.0
    /** Prior débil del conductor sin datos: 1 oferta buena por hora, con peso de 1 hora. */
    const val DEFAULT_RATE = 1.0
    const val DEFAULT_PRIOR_H = 1.0

    fun global(ev: CellEvidence): RatePosterior =
        RatePosterior(DEFAULT_RATE * DEFAULT_PRIOR_H + ev.goodOffers, DEFAULT_PRIOR_H + ev.idleHours)

    /** Pseudo-horas con las que la tasa global pesa frente a la evidencia de toda una zona. */
    const val ZONE_STRENGTH_H = 3.0

    /** Nivel zona: tasa global del conductor actualizada con todo lo observado en la zona (todas las franjas). */
    fun zone(global: RatePosterior, zoneEv: CellEvidence): RatePosterior =
        RatePosterior(ZONE_STRENGTH_H * global.meanRate + zoneEv.goodOffers, ZONE_STRENGTH_H + zoneEv.idleHours)

    /**
     * Nivel celda (zona × franja ±1 h): prior = tasa de la zona × multiplicador del radar, actualizado con la
     * evidencia de la celda (conjugado Gamma–Poisson). Sin evidencia de la celda devuelve el prior.
     */
    fun cell(zone: RatePosterior, ev: CellEvidence, multiplier: Double, strengthH: Double = PRIOR_STRENGTH_H): RatePosterior {
        val prior = zone.meanRate * multiplier
        return RatePosterior(strengthH * prior + ev.goodOffers, strengthH + ev.idleHours)
    }
}

/** Franja = tipo de día (0 lunes–viernes, 1 sábado, 2 domingo) × hora, en hora de Buenos Aires: 72 franjas. */
object Slots {
    val BUENOS_AIRES: ZoneId = ZoneId.of("America/Argentina/Buenos_Aires")

    fun slotOf(epochMs: Long, zone: ZoneId = BUENOS_AIRES): Int {
        val t = Instant.ofEpochMilli(epochMs).atZone(zone)
        val dayClass = when (t.dayOfWeek) {
            DayOfWeek.SATURDAY -> 1
            DayOfWeek.SUNDAY -> 2
            else -> 0
        }
        return dayClass * 24 + t.hour
    }

    /** La franja y sus dos vecinas (±1 h) dentro del mismo tipo de día, para juntar más evidencia. */
    fun pooled(slot: Int): List<Int> {
        val base = (slot / 24) * 24
        val h = slot % 24
        return listOf(base + (h + 23) % 24, slot, base + (h + 1) % 24)
    }
}
