package ar.driverai.bridge.copilot

import ar.driverai.bridge.engine.Evaluation
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.intel.DestinationOutlook
import ar.driverai.bridge.intel.ZoneWindow

/** Orquesta motores existentes sin reemplazar su autoridad ni inventar datos ausentes. */
data class UnifiedCopilotInput(
    val evaluation: Evaluation? = null,
    val destination: DestinationOutlook? = null,
    val currentZone: ZoneWindow? = null,
    val alternatives: List<ZoneWindow> = emptyList(),
    /** Estimaciones aportadas por el conductor o por una fuente de rutas. */
    val relocationMinutes: Double? = null,
    val relocationCostArs: Double? = null,
    val minimumDemandAdvantage: Int = DEFAULT_MINIMUM_DEMAND_ADVANTAGE,
    val minimumConfidence: Double = DEFAULT_MINIMUM_CONFIDENCE,
) {
    companion object {
        const val DEFAULT_MINIMUM_DEMAND_ADVANTAGE = 15
        const val DEFAULT_MINIMUM_CONFIDENCE = 0.45
    }
}

enum class PositioningAction {
    NO_BASELINE, STAY, INSUFFICIENT_EVIDENCE, COMPARE_BEFORE_MOVING, CANDIDATE_TO_COMPARE
}

data class PositioningAdvice(
    val action: PositioningAction,
    val currentZoneId: String? = null,
    val currentZoneName: String? = null,
    val candidateZoneId: String? = null,
    val candidateZoneName: String? = null,
    val currentIndex: Int? = null,
    val candidateIndex: Int? = null,
    val indexAdvantage: Int? = null,
    val confidence: Double? = null,
    val relocationMinutes: Double? = null,
    val relocationCostArs: Double? = null,
    val explanation: String,
)

data class UnifiedCopilotBrief(
    /** El Radar no puede cambiar el veredicto del motor económico. */
    val offerVerdict: Verdict?,
    val offerReason: String?,
    val destinationZoneName: String?,
    val destinationDemandIndex: Int?,
    val destinationConfidence: Double?,
    val positioning: PositioningAdvice,
    val warnings: List<String>,
)

/**
 * Une evaluación económica, perspectiva del destino y posicionamiento en un resumen explicable.
 * El índice del Radar es relativo, no una predicción de ingresos. Esta capa puede proponer una
 * zona para comparar, pero no afirma que moverse sea más rentable sin una predicción calibrada.
 * No accede a red, GPS, pantalla ni servicios externos.
 */
object UnifiedCopilotEngine {
    fun build(input: UnifiedCopilotInput): UnifiedCopilotBrief {
        val positioning = positioning(input)
        val warnings = mutableListOf<String>()
        val evaluation = input.evaluation
        if (evaluation?.verdict == Verdict.REVISAR) {
            warnings += "La oferta requiere revisión: no la conviertas en una decisión automática."
        }
        if (input.destination != null && input.destination.matchConfidence < 0.7) {
            warnings += "La zona de destino es dudosa; verificá la dirección antes de usar ese pronóstico."
        }
        if (positioning.action == PositioningAction.INSUFFICIENT_EVIDENCE) {
            warnings += "El Radar no tiene confianza suficiente para justificar un cambio de zona."
        }
        if (positioning.action == PositioningAction.COMPARE_BEFORE_MOVING) {
            warnings += "El índice relativo no equivale a ingresos: faltan datos de traslado para comparar."
        }
        if (positioning.action == PositioningAction.CANDIDATE_TO_COMPARE) {
            warnings += "Zona candidata, no garantía de viajes ni de ganancia."
        }
        return UnifiedCopilotBrief(
            offerVerdict = evaluation?.verdict,
            offerReason = evaluation?.headline?.takeIf { it.isNotBlank() },
            destinationZoneName = input.destination?.zoneName,
            destinationDemandIndex = input.destination?.index,
            destinationConfidence = input.destination?.confidence,
            positioning = positioning,
            warnings = warnings.distinct(),
        )
    }

    private fun positioning(input: UnifiedCopilotInput): PositioningAdvice {
        val current = input.currentZone ?: return PositioningAdvice(
            action = PositioningAction.NO_BASELINE,
            explanation = "Definí una zona de referencia para comparar oportunidades.",
        )
        if (!current.isSane()) return PositioningAdvice(
            action = PositioningAction.INSUFFICIENT_EVIDENCE,
            currentZoneId = current.zoneId,
            currentZoneName = current.zoneName,
            currentIndex = current.index,
            confidence = current.confidence.takeIf { it.isFinite() },
            explanation = "Los datos de la zona actual no son válidos; no recomiendo moverte.",
        )
        val candidate = input.alternatives.asSequence()
            .filter { it.zoneId != current.zoneId && it.isSane() }
            .maxWithOrNull(compareBy<ZoneWindow> { it.index }.thenBy { it.confidence })
            ?: return stay(current, "No hay una zona alternativa comparable con datos válidos.")

        val advantage = candidate.index - current.index
        if (advantage < input.minimumDemandAdvantage.coerceAtLeast(1)) {
            return stay(current, "La ventaja relativa no alcanza el umbral para sugerir un cambio.")
        }
        val minConfidence = input.minimumConfidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
            ?: UnifiedCopilotInput.DEFAULT_MINIMUM_CONFIDENCE
        val confidence = minOf(current.confidence, candidate.confidence)
        if (confidence < minConfidence) return PositioningAdvice(
            action = PositioningAction.INSUFFICIENT_EVIDENCE,
            currentZoneId = current.zoneId,
            currentZoneName = current.zoneName,
            candidateZoneId = candidate.zoneId,
            candidateZoneName = candidate.zoneName,
            currentIndex = current.index,
            candidateIndex = candidate.index,
            indexAdvantage = advantage,
            confidence = confidence,
            explanation = "La zona ${candidate.zoneName} tiene un índice mayor, pero la confianza no alcanza.",
        )
        val minutes = input.relocationMinutes?.takeIf { it.isFinite() && it >= 0.0 }
        val cost = input.relocationCostArs?.takeIf { it.isFinite() && it >= 0.0 }
        if (minutes == null || cost == null) return PositioningAdvice(
            action = PositioningAction.COMPARE_BEFORE_MOVING,
            currentZoneId = current.zoneId,
            currentZoneName = current.zoneName,
            candidateZoneId = candidate.zoneId,
            candidateZoneName = candidate.zoneName,
            currentIndex = current.index,
            candidateIndex = candidate.index,
            indexAdvantage = advantage,
            confidence = confidence,
            relocationMinutes = minutes,
            relocationCostArs = cost,
            explanation = "Candidata ${candidate.zoneName} (+$advantage puntos relativos); falta estimar tiempo y costo de traslado.",
        )
        return PositioningAdvice(
            action = PositioningAction.CANDIDATE_TO_COMPARE,
            currentZoneId = current.zoneId,
            currentZoneName = current.zoneName,
            candidateZoneId = candidate.zoneId,
            candidateZoneName = candidate.zoneName,
            currentIndex = current.index,
            candidateIndex = candidate.index,
            indexAdvantage = advantage,
            confidence = confidence,
            relocationMinutes = minutes,
            relocationCostArs = cost,
            explanation = "Compará ${candidate.zoneName} (+$advantage puntos relativos; traslado estimado ${minutes} min y ARS $cost) contra quedarte. El índice no predice ingresos.",
        )
    }

    private fun stay(current: ZoneWindow, reason: String) = PositioningAdvice(
        action = PositioningAction.STAY,
        currentZoneId = current.zoneId,
        currentZoneName = current.zoneName,
        currentIndex = current.index,
        confidence = current.confidence,
        explanation = reason,
    )

    private fun ZoneWindow.isSane(): Boolean =
        zoneId.isNotBlank() && zoneName.isNotBlank() && index in 0..100 &&
            confidence.isFinite() && confidence in 0.0..1.0 && slotEnd > slotStart
}
