package ar.driverai.bridge.copilot

import ar.driverai.bridge.engine.Evaluation
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.intel.ZoneWindow

/** Separa el veredicto económico del posible valor de reposicionamiento. No infiere pedidos ni ganancias. */
data class StrategicOfferInput(
    val evaluation: Evaluation,
    val personalPickupLimitMinutes: Double? = null,
    val currentZone: ZoneWindow? = null,
    val destinationZone: ZoneWindow? = null,
    /** true solo cuando el llamador confirma que la señal está vigente. */
    val destinationSignalFresh: Boolean? = null,
    /** true solo si hay una ventana de evento verificada y vigente. */
    val relevantEventWindowVerified: Boolean = false,
    val needsFuelStop: Boolean = false,
    val minimumIndexAdvantage: Int = 15,
    val minimumConfidence: Double = 0.45,
)

enum class StrategicOfferStatus {
    NO_EXCEPTION_NEEDED,
    PICKUP_LIMIT_WARNING,
    STRATEGIC_EXCEPTION_TO_CONSIDER,
    INSUFFICIENT_EVIDENCE,
}

data class StrategicOfferAdvice(
    /** Se conserva sin cambios: el contexto estratégico nunca reescribe el veredicto económico. */
    val economicVerdict: Verdict,
    val pickupMinutes: Double?,
    val pickupLimitMinutes: Double?,
    val pickupOverLimit: Boolean,
    val status: StrategicOfferStatus,
    val destinationName: String?,
    val indexAdvantage: Int?,
    val explanation: String,
    val operationalNotes: List<String>,
)

object StrategicOfferAdvisor {
    fun advise(input: StrategicOfferInput): StrategicOfferAdvice {
        val pickup = input.evaluation.offer.pickupMin.value?.takeIf { it.isFinite() && it >= 0.0 }
        val limit = input.personalPickupLimitMinutes?.takeIf { it.isFinite() && it >= 0.0 }
        val over = pickup != null && limit != null && pickup > limit
        val current = input.currentZone
        val destination = input.destinationZone
        val sameSlot = current != null && destination != null &&
            current.slotStart == destination.slotStart && current.slotEnd == destination.slotEnd
        val advantage = if (sameSlot) destination!!.index - current!!.index else null
        val confidence = if (current != null && destination != null) minOf(current.confidence, destination.confidence) else null
        val validZones = sameSlot && current!!.zoneId.isNotBlank() && destination!!.zoneId.isNotBlank() &&
            current.zoneId != destination.zoneId && current.index in 0..100 && destination.index in 0..100 &&
            current.confidence.isFinite() && current.confidence in 0.0..1.0 &&
            destination.confidence.isFinite() && destination.confidence in 0.0..1.0 &&
            current.slotEnd > current.slotStart && destination.slotEnd > destination.slotStart
        val advantageThreshold = input.minimumIndexAdvantage.coerceAtLeast(1)
        val confidenceThreshold = input.minimumConfidence.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.45
        val positioningSupported = validZones && advantage != null && advantage >= advantageThreshold &&
            confidence != null && confidence >= confidenceThreshold
        val verifiedSignal = input.destinationSignalFresh == true || input.relevantEventWindowVerified
        val status = when {
            pickup == null || limit == null -> StrategicOfferStatus.INSUFFICIENT_EVIDENCE
            !over -> StrategicOfferStatus.NO_EXCEPTION_NEEDED
            positioningSupported && verifiedSignal -> StrategicOfferStatus.STRATEGIC_EXCEPTION_TO_CONSIDER
            !positioningSupported -> StrategicOfferStatus.INSUFFICIENT_EVIDENCE
            else -> StrategicOfferStatus.PICKUP_LIMIT_WARNING
        }
        val explanation = when (status) {
            StrategicOfferStatus.NO_EXCEPTION_NEEDED ->
                if (pickup == null || limit == null) "No se pudo comparar la recogida con tu límite personal."
                else "La recogida está dentro de tu límite personal; evaluá la economía del viaje por separado."
            StrategicOfferStatus.PICKUP_LIMIT_WARNING ->
                "La recogida supera tu límite de ${limit} min. Hay ventaja relativa de destino, pero no hay señal vigente verificada para justificar una excepción."
            StrategicOfferStatus.STRATEGIC_EXCEPTION_TO_CONSIDER ->
                "La recogida supera tu límite de ${limit} min, pero ${destination?.zoneName} tiene ventaja relativa de +${advantage} puntos y hay una señal estratégica vigente. Consideralo como reposicionamiento, no como garantía."
            StrategicOfferStatus.INSUFFICIENT_EVIDENCE ->
                if (pickup == null || limit == null) "Falta el tiempo de recogida o tu límite personal; no puedo evaluar una excepción estratégica."
                else "La recogida supera tu límite de ${limit} min. No hay evidencia suficiente para justificar una excepción estratégica; el veredicto económico se mantiene separado."
        }
        val notes = buildList {
            add("Veredicto económico: ${input.evaluation.verdict.label}. No fue alterado por el Radar.")
            if (advantage != null && current != null && destination != null) {
                add("Índice relativo: ${current.zoneName} ${current.index} → ${destination.zoneName} ${destination.index} (${if (advantage >= 0) "+" else ""}$advantage). No representa cantidad de viajes.")
            }
            if (input.destinationSignalFresh == null && !input.relevantEventWindowVerified) {
                add("Vigencia de señal estratégica no confirmada; no se usa para justificar una excepción.")
            }
            if (input.needsFuelStop) add("Tenés pendiente una parada de combustible/GNC: considerala en el próximo movimiento.")
        }
        return StrategicOfferAdvice(
            economicVerdict = input.evaluation.verdict,
            pickupMinutes = pickup,
            pickupLimitMinutes = limit,
            pickupOverLimit = over,
            status = status,
            destinationName = destination?.zoneName,
            indexAdvantage = advantage,
            explanation = explanation,
            operationalNotes = notes,
        )
    }
}
