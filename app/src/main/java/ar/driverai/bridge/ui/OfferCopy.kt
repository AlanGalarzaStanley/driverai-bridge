package ar.driverai.bridge.ui

import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.Evaluation
import ar.driverai.bridge.engine.Fmt
import ar.driverai.bridge.engine.ReasonKind
import ar.driverai.bridge.engine.Verdict

/**
 * Textos de una oferta con la misma gramática en la tarjeta flotante y en Ahora:
 * un número clave y un único motivo, el mínimo que decidió.
 */
object OfferCopy {
    /**
     * Número héroe: neto $/h si hay costos y minutos; si no, neto $/km.
     * Sin costos configurados sigue el bruto, para no inventar un neto.
     */
    fun heroNumber(e: Evaluation): String {
        val m = e.metrics
        m.netPerHour?.let { return "${Fmt.ars(it)}/h neto" }
        m.netPerKm?.let { return "${Fmt.ars(it)}/km neto" }
        return m.grossPerHour?.let { "${Fmt.ars(it)}/h" }
            ?: m.grossPerKm?.let { "${Fmt.ars(it)}/km" }
            ?: "—"
    }

    fun showsNet(e: Evaluation): Boolean = e.metrics.netPerHour != null || e.metrics.netPerKm != null

    fun fare(e: Evaluation): String = e.metrics.fare?.let(Fmt::ars) ?: "sin tarifa"

    /** El motivo que decide, en una línea: "$813/km · tu mínimo $500". */
    fun decisiveLine(e: Evaluation, s: DriverSettings): String {
        val m = e.metrics
        val perKm = m.grossPerKm
        val perHour = m.grossPerHour
        val pickupMin = e.offer.pickupMin.value
        val pickupKm = e.offer.pickupKm.value
        val rating = e.offer.passengerRating.value
        fun km() = s.minGrossPerKm?.let { min -> perKm?.let { "${Fmt.ars(it)}/km · tu mínimo ${Fmt.ars(min)}" } }
        fun hour() = s.minGrossPerHour?.let { min -> perHour?.let { "${Fmt.ars(it)}/h · tu mínimo ${Fmt.ars(min)}" } }
        return when (e.verdict) {
            Verdict.NO_CONVIENE -> when {
                s.minGrossPerKm != null && perKm != null && perKm < s.minGrossPerKm -> km()
                s.minGrossPerHour != null && perHour != null && perHour < s.minGrossPerHour -> hour()
                s.maxPickupMin != null && pickupMin != null && pickupMin > s.maxPickupMin ->
                    "Recogida ${Fmt.num(pickupMin, 0)} min · tu máximo ${Fmt.num(s.maxPickupMin, 0)}"
                s.maxPickupKm != null && pickupKm != null && pickupKm > s.maxPickupKm ->
                    "Recogida ${Fmt.num(pickupKm)} km · tu máximo ${Fmt.num(s.maxPickupKm)}"
                s.minPassengerRating != null && rating != null && rating < s.minPassengerRating ->
                    "Pasajero ${Fmt.num(rating, 2)} · tu mínimo ${Fmt.num(s.minPassengerRating, 2)}"
                s.minFare != null && m.fare != null && m.fare < s.minFare ->
                    "Tarifa ${Fmt.ars(m.fare)} · tu mínimo ${Fmt.ars(s.minFare)}"
                else -> null
            } ?: shortReason(e, ReasonKind.FALLA) ?: "No llega a uno de tus mínimos"
            Verdict.CONVIENE -> km() ?: hour() ?: shortReason(e, ReasonKind.PASA) ?: "Pasa tus mínimos"
            Verdict.REVISAR -> shortReason(e, ReasonKind.AVISO) ?: "Faltan datos para decidir"
        }
    }

    /** Recorta el motivo del motor a una frase corta, sin la jerga "Bruto por". */
    private fun shortReason(e: Evaluation, kind: ReasonKind): String? = e.reasons.firstOrNull { it.kind == kind }?.text
        ?.replace("Bruto por km", "\$/km")
        ?.replace("Bruto por hora", "\$/h")
        ?.replace(" ≥ mínimo ", " · tu mínimo ")
        ?.replace(" < mínimo ", " · tu mínimo ")
        ?.replace(" > máximo ", " · tu máximo ")
        ?.replace(" ≤ máximo ", " · tu máximo ")
        ?.trimEnd('.')

    /** Procedencia de la oferta: leída de la app o cargada a mano. */
    fun sourceLabel(sourceName: String, platformLabel: String?): String {
        val how = when (sourceName) { "ACCESSIBILITY" -> "leída"; "OCR" -> "leída por captura"; else -> "a mano" }
        return listOfNotNull(platformLabel, how).joinToString(" · ")
    }
}
