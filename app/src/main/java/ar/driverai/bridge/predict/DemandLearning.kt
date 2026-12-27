package ar.driverai.bridge.predict

import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/** Una oferta leída automáticamente: cuándo, en qué zona estaba el conductor y si fue «buena» (CONVIENE o tomada). */
data class OfferObs(val at: Long, val zoneId: String?, val good: Boolean, val radarIndex: Int? = null)

/** Tramo en que el conductor estuvo con un viaje aceptado: no cuenta como tiempo disponible. */
data class BusySpan(val from: Long, val to: Long)

object Exposure {
    /** Un hueco más largo que esto se censura: aporta solo estos minutos de espera, sin oferta. */
    const val MAX_GAP_MS = 45L * 60_000L
    /** Un hueco más largo que esto se descarta entero: probablemente el conductor no estaba trabajando. */
    const val DROP_GAP_MS = 90L * 60_000L
    private const val MIN_IDLE_MS = 30_000L
    private const val HOUR_MS = 3_600_000.0

    /**
     * Convierte el historial en ventanas disponibles. Cada hueco entre dos ofertas consecutivas aporta su tiempo
     * disponible (sin viajes aceptados) a la zona de la oferta que lo cierra, con 1 evento si esa oferta fue buena.
     * Es el estimador de máxima verosimilitud de una tasa de Poisson con exposición.
     * Los huecos de 45 a 90 min se tratan como datos censurados (45 min de espera sin oferta); los de más de 90 min
     * se descartan. Sesgo conocido: las esperas que terminaron sin oferta (el conductor se fue) no quedan
     * registradas, así que la tasa tiende a ser algo optimista.
     */
    fun windows(offers: List<OfferObs>, busy: List<BusySpan>, zone: ZoneId = Slots.BUENOS_AIRES): List<IdleWindow> {
        val sorted = offers.sortedBy { it.at }
        val out = ArrayList<IdleWindow>()
        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val cur = sorted[i]
            val gap = cur.at - prev.at
            val zoneId = cur.zoneId
            if (zoneId == null || gap <= 0L || gap > DROP_GAP_MS) continue
            // Hueco largo pero plausible: se cuentan solo los primeros MAX_GAP_MS de espera y sin oferta (dato censurado),
            // para no tirar justo las esperas largas de las horas flojas y sesgar la tasa hacia arriba.
            val censored = gap > MAX_GAP_MS
            val end = if (censored) prev.at + MAX_GAP_MS else cur.at
            val overlap = busy.sumOf { max(0L, min(it.to, end) - max(it.from, prev.at)) }
            val idle = (end - prev.at) - overlap
            if (idle < MIN_IDLE_MS) continue
            val good = if (!censored && cur.good) 1 else 0
            out += IdleWindow(cur.at, zoneId, Slots.slotOf(cur.at, zone), idle / HOUR_MS, good, cur.radarIndex)
        }
        return out
    }
}

/** Lo que el conductor ya aprendió de sí mismo: tasa global, evidencia por celda y acierto fuera de muestra. */
class DemandLearning private constructor(
    val global: RatePosterior,
    private val cells: Map<String, CellEvidence>,
    private val zones: Map<String, CellEvidence>,
    val skill: SkillReport,
    val calibration: IndexCalibration,
    val windows: Int,
    val idleHours: Double,
) {
    fun evidence(zoneId: String, slot: Int): CellEvidence =
        Slots.pooled(slot).fold(CellEvidence.EMPTY) { acc, s -> acc + (cells["$zoneId|$s"] ?: CellEvidence.EMPTY) }

    fun zoneEvidence(zoneId: String): CellEvidence = zones[zoneId] ?: CellEvidence.EMPTY

    companion object {
        fun build(
            offers: List<OfferObs>,
            busy: List<BusySpan>,
            calibration: IndexCalibration? = null,
            zone: ZoneId = Slots.BUENOS_AIRES,
        ): DemandLearning {
            val w = Exposure.windows(offers, busy, zone)
            val cells = HashMap<String, CellEvidence>()
            val zones = HashMap<String, CellEvidence>()
            var all = CellEvidence.EMPTY
            for (x in w) {
                val add = CellEvidence(x.goodOffers.toDouble(), x.hours)
                val key = "${x.zoneId}|${x.slot}"
                cells[key] = (cells[key] ?: CellEvidence.EMPTY) + add
                zones[x.zoneId] = (zones[x.zoneId] ?: CellEvidence.EMPTY) + add
                all += add
            }
            return DemandLearning(
                global = WaitModel.global(all),
                cells = cells,
                zones = zones,
                skill = Skill.evaluate(Backtest.walkForward(w)),
                // Sin una calibración dada, se aprende de las ventanas que tienen índice guardado; con pocos datos queda el prior.
                calibration = calibration ?: IndexCalibrator.fit(w.mapNotNull { x -> x.radarIndex?.let { IndexObs(it, x.hours, x.goodOffers) } }),
                windows = w.size,
                idleHours = all.idleHours,
            )
        }
    }
}
