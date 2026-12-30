package ar.driverai.bridge.engine

/**
 * Parser beta de inDrive.
 *
 * El pasajero propone un precio; el conductor puede aceptarlo o contraofertar.
 * Hipótesis de fuentes públicas. **NO VALIDADAS** con pantallas reales.
 * `RidePlatform.INDRIVE.verified` sigue en false.
 *
 * Nunca toca los botones de contraoferta: solo lee el precio propuesto.
 */
object IndriveOfferParser : OfferParser {
    override val platform: RidePlatform = RidePlatform.INDRIVE

    private val money = Regex(
        """(?:(?:ARS|\$)\s*(\d[\d.,]*)|(\d[\d.,]*)\s*ARS)""",
        RegexOption.IGNORE_CASE,
    )
    private val counterHint = Regex("""(?i)contraofert|\+\s*10\s*%|\+\s*20\s*%|\+\s*30\s*%|ofrec[eé]\s+tu\s+(?:tarifa|precio)""")
    private val listHint = Regex("""(?i)solicitudes de viaje|lista de pedidos|pedidos cercanos""")

    override fun parse(fragments: List<String>, source: DataSource): OfferTextParser.ParseResult {
        val rewritten = fragments.map(::rewrite)
        val base = OfferTextParser.parse(rewritten, source)
        val notes = base.notes.toMutableList()
        notes += "inDrive beta: reglas sintéticas NO VALIDADAS con pantallas reales."
        DidiOfferParser.paymentOf(fragments)?.let { notes += "Pago visible: $it. No entra al cálculo." }

        val amounts = amountsOf(fragments)
        val joined = fragments.joinToString(" ")
        val counterOffers = amounts.drop(1)
        if (counterHint.containsMatchIn(joined) && amounts.size > 1) {
            notes += "Precio propuesto por el pasajero: ${amounts.first()}. Contraofertas visibles: ${counterOffers.joinToString(", ")}. DriverAI no las toca."
        }

        if (listHint.containsMatchIn(joined) && amounts.size > 1) {
            return base.copy(
                isLikelyOffer = false,
                recognition = OfferTextParser.Recognition.INCOMPLETA,
                notes = notes + "Hay varios pedidos en lista: abrí uno y revisalo a mano.",
                missing = (base.missing + "lista de pedidos con varios importes").distinct(),
                rule = "indrive_lista_ambigua",
            )
        }

        val chosen = base.offer.fare.value
        if (counterHint.containsMatchIn(joined) && amounts.size > 1 && chosen != null) {
            val passenger = amounts.minOrNull()
            if (passenger != null && chosen > passenger + 0.5) {
                val fare = base.offer.fare.copy(value = passenger, raw = passenger.toString(), confidence = (base.offer.fare.confidence * 0.8).coerceAtMost(0.8))
                return base.copy(
                    offer = base.offer.copy(fare = fare),
                    notes = notes + "Se tomó el importe más bajo como precio del pasajero; las contraofertas no se evalúan.",
                    rule = if (base.isLikelyOffer) "indrive_precio_pasajero" else base.rule,
                )
            }
        }
        return base.copy(notes = notes)
    }

    internal fun rewrite(raw: String): String {
        var t = raw
        t = t.replace(Regex("""(?i)ofrec[eé]\s+tu\s+(?:tarifa|precio)"""), "solicitud")
        t = t.replace(Regex("""(?i)para buscar"""), "recogida")
        t = t.replace(Regex("""(?i)con pasajero"""), "viaje")
        return t
    }

    internal fun amountsOf(fragments: List<String>): List<Double> {
        val joined = fragments.joinToString(" ")
        val fromJoined = money.findAll(joined).mapNotNull { m ->
            OfferTextParser.parseArsAmount(m.groupValues[1].ifEmpty { m.groupValues[2] })?.value
        }.toList()
        val split = fragments.zipWithNext().mapNotNull { (a, b) ->
            if (a.trim() == "$" || a.equals("ARS", true)) OfferTextParser.parseArsAmount(b)?.value else null
        }
        return (fromJoined + split).distinct()
    }
}
