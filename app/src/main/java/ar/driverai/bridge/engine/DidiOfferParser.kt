package ar.driverai.bridge.engine

/**
 * Parser beta de DiDi Conductor.
 *
 * Hipótesis tomadas de fuentes públicas (ayuda DiDi, tutoriales). **NO VALIDADAS**
 * con dumps de accesibilidad ni capturas reales. `RidePlatform.DIDI.verified` sigue en false.
 *
 * Reescribe rótulos típicos al vocabulario que ya entiende [OfferTextParser] y falla
 * a REVISAR si hay negociación con varios importes.
 */
object DidiOfferParser : OfferParser {
    override val platform: RidePlatform = RidePlatform.DIDI

    private val surgeOnly = Regex("""^\s*[1-4](?:[.,]\d{1,2})?\s*[x×]\s*$""", RegexOption.IGNORE_CASE)
    private val negotiation = Regex("""(?i)pon[eé]\s+tu\s+precio|contraofert""")
    private val money = Regex("""(?:ARS|\$)\s*\d|\d[\d.,]*\s*ARS""", RegexOption.IGNORE_CASE)

    override fun parse(fragments: List<String>, source: DataSource): OfferTextParser.ParseResult {
        val cleaned = fragments.filterNot { surgeOnly.matches(it.trim()) }
        val rewritten = cleaned.map(::rewrite)
        val base = OfferTextParser.parse(rewritten, source)
        val notes = base.notes.toMutableList()
        notes += "DiDi beta: reglas sintéticas NO VALIDADAS con pantallas reales."
        paymentOf(fragments)?.let { notes += "Pago visible: $it. No entra al cálculo." }

        val joined = fragments.joinToString(" ")
        val distinctAmounts = fragments.count { money.containsMatchIn(it) }
        if (negotiation.containsMatchIn(joined) && distinctAmounts > 1) {
            return base.copy(
                isLikelyOffer = false,
                recognition = OfferTextParser.Recognition.INCOMPLETA,
                notes = notes + "Hay negociación o varios importes: revisá la oferta a mano.",
                missing = (base.missing + "varios importes en una pantalla de negociación").distinct(),
                rule = "didi_negociacion_ambigua",
            )
        }
        return base.copy(notes = notes)
    }

    internal fun rewrite(raw: String): String {
        var t = raw
        t = t.replace(Regex("""(?i)punto de encuentro"""), "recogida")
        t = t.replace(Regex("""(?i)alerta de viaje"""), "solicitud")
        t = t.replace(Regex("""(?i)tiempo (?:de llegada|hasta el pasajero)"""), "recogida")
        return t
    }

    internal fun paymentOf(fragments: List<String>): String? {
        val text = fragments.joinToString(" ").lowercase()
        return when {
            "mercado pago" in text -> "Mercado Pago"
            Regex("""(?i)(?<![\p{L}])efectivo(?![\p{L}])""").containsMatchIn(text) -> "efectivo"
            Regex("""(?i)(?<![\p{L}])tarjeta(?![\p{L}])""").containsMatchIn(text) -> "tarjeta"
            else -> null
        }
    }
}
