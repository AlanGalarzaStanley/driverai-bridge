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

    /** El motivo que decide, en una línea: "$813/km bruto · tu mínimo $500" o "$140/km neto · tu mínimo $−160 neto". */
    fun decisiveLine(e: Evaluation, s: DriverSettings): String {
        val m = e.metrics
        val useNet = showsNet(e)
        val perKm = if (useNet) m.netPerKm else m.grossPerKm
        val perHour = if (useNet) m.netPerHour else m.grossPerHour
        val minKm = if (useNet) ar.driverai.bridge.engine.NetThresholds.minNetPerKm(s) else s.minGrossPerKm
        val minHour = if (useNet) ar.driverai.bridge.engine.NetThresholds.minNetPerHour(s, m.totalKm, m.totalMin) else s.minGrossPerHour
        val unit = if (useNet) "neto" else "bruto"
        val pickupMin = e.offer.pickupMin.value
        val pickupKm = e.offer.pickupKm.value
        val rating = e.offer.passengerRating.value
        fun km() = minKm?.let { min -> perKm?.let { "${Fmt.ars(it)}/km $unit · tu mínimo ${Fmt.ars(min)}" } }
        fun hour() = minHour?.let { min -> perHour?.let { "${Fmt.ars(it)}/h $unit · tu mínimo ${Fmt.ars(min)}" } }
        return when (e.verdict) {
            Verdict.NO_CONVIENE -> when {
                minKm != null && perKm != null && perKm < minKm -> km()
                minHour != null && perHour != null && perHour < minHour -> hour()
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
        ?.replace("Bruto por km", "\$/km bruto")
        ?.replace("Bruto por hora", "\$/h bruto")
        ?.replace("Neto por km", "\$/km neto")
        ?.replace("Neto por hora", "\$/h neto")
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

    /** Etiqueta de app para chips: agrega «beta» si esa plataforma todavía no está verificada. */
    fun platformChip(platform: ar.driverai.bridge.engine.RidePlatform?): String? {
        if (platform == null) return null
        return if (platform.verified) platform.label else "${platform.label} · beta"
    }
}
