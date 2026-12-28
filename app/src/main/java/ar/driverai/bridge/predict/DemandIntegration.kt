package ar.driverai.bridge.predict

import ar.driverai.bridge.data.HistoryEntry
import ar.driverai.bridge.data.TripStatus
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.Evaluation
import ar.driverai.bridge.intel.DestinationOutlook

/** Resultado de enchufar el factor de demanda a una oferta ya evaluada. */
data class Decorated(val evaluation: Evaluation, val destination: DestinationOutlook?, val factor: DemandFactor?)

object DemandIntegration {
    /**
     * Calcula el factor para el destino de la oferta. Si hay factor, agrega su línea a la zona de destino y, solo en
     * modo ACTIVO, puede bajar un CONVIENE a REVISAR. Sin destino, sin historial suficiente o sin tarifa/tiempo,
     * devuelve la oferta tal cual.
     */
    fun decorate(learning: DemandLearning?, eval: Evaluation, destination: DestinationOutlook?): Decorated {
        if (destination == null) return Decorated(eval, null, null)
        val factor = DemandFactorCalc.compute(
            learning = learning,
            fare = eval.metrics.fare,
            totalMin = eval.metrics.totalMin,
            zoneId = destination.zoneId,
            zoneName = destination.zoneName,
            arrivalAt = destination.arrivalAt,
            radarIndex = destination.index,
            radarConfidence = destination.confidence,
            matchConfidence = destination.matchConfidence,
        ) ?: return Decorated(eval, destination, null)
        return Decorated(DemandFactorCalc.apply(eval, factor), destination.copy(factorLine = factor.line()), factor)
    }
}

/** Traduce el historial guardado a las observaciones simples que usa el predictor. */
object HistoryAdapter {
    private val BUSY = setOf(TripStatus.ACCEPTED, TripStatus.COMPLETED, TripStatus.PAID)
    private const val MINUTE = 60_000L

    /** Una oferta es «buena» si convenía o si el conductor la tomó. Solo lecturas automáticas, no cargas a mano. */
    fun offers(entries: List<HistoryEntry>): List<OfferObs> =
        entries.filter { it.source != DataSource.MANUAL }
            .map { OfferObs(it.at, it.originZoneId, it.verdict.equals("CONVIENE", ignoreCase = true) || it.tripStatus in BUSY, it.radarIndex) }

    fun busy(entries: List<HistoryEntry>): List<BusySpan> =
        entries.filter { it.tripStatus in BUSY }.map {
            val from = it.at
            BusySpan(from, from + ((it.totalMin ?: 0.0).coerceIn(0.0, 240.0) * MINUTE).toLong())
        }
}
