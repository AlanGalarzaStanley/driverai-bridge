package ar.driverai.bridge.engine

/**
 * Parser beta de Cabify Driver.
 *
 * Hipótesis de fuentes públicas (ayuda «Aceptar Viaje», blog 2019 de la pantalla de oferta).
 * **NO VALIDADAS** con dumps ni capturas reales. `RidePlatform.CABIFY.verified` sigue en false.
 */
object CabifyOfferParser : OfferParser {
    override val platform: RidePlatform = RidePlatform.CABIFY

    override fun parse(fragments: List<String>, source: DataSource): OfferTextParser.ParseResult {
        val rewritten = fragments.map(::rewrite)
        val base = OfferTextParser.parse(rewritten, source)
        val notes = base.notes.toMutableList()
        notes += "Cabify beta: reglas sintéticas NO VALIDADAS con pantallas reales."
        DidiOfferParser.paymentOf(fragments)?.let { notes += "Pago visible: $it. No entra al cálculo." }
        if (fragments.any { it.contains("alta demanda", ignoreCase = true) || it.contains("suplemento", ignoreCase = true) }) {
            notes += "Cabify marcó alta demanda o suplemento. El importe leído es el que muestra la tarjeta."
        }
        val joined = fragments.joinToString(" ")
        val looksReservation = Regex("""(?i)reserva""").containsMatchIn(joined)
        if (looksReservation && !base.isLikelyOffer) {
            return base.copy(
                recognition = OfferTextParser.Recognition.INCOMPLETA,
                isLikelyOffer = false,
                notes = notes + "Parece una reserva: revisá hora y datos a mano.",
                missing = (base.missing + "reserva sin datos completos de viaje").distinct(),
                rule = "cabify_reserva_incompleta",
            )
        }
        return base.copy(notes = notes)
    }

    internal fun rewrite(raw: String): String {
        var t = raw
        t = t.replace(Regex("""(?i)aceptar viaje"""), "aceptar")
        t = t.replace(Regex("""(?i)punto de recogida"""), "recogida")
        t = t.replace(Regex("""(?i)pago electr[oó]nico"""), "tarjeta")
        t = t.replace(Regex("""(?i)pago a bordo"""), "tarjeta")
        return t
    }
}
