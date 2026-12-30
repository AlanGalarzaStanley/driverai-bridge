package ar.driverai.bridge.copilot

/**
 * Frases cortas para manejar. Lo que cambiaría un dato no se guarda: se pide confirmación
 * en la tarjeta o en Plata.
 */
object VoiceGrammar {
    fun mutationRefusal(query: String): String? {
        val q = CopilotEngine.fold(query)
        if (TAKE.any { q.contains(it) }) {
            return "Para marcar que la tomaste, usá el botón de la tarjeta. No guardo eso solo por voz."
        }
        if (COLLECT.containsMatchIn(q)) {
            return "Para anotar un cobro, confirmalo en Plata. No guardo importes solo por voz."
        }
        return null
    }

    fun expand(query: String): String {
        val q = CopilotEngine.fold(query).trim().trim('¿', '?', '¡', '!', '.', ' ')
        return when (q) {
            "conviene", "me conviene", "la tomo", "este viaje" -> "¿me conviene la oferta?"
            "donde me paro", "donde paro", "donde espero", "donde me quedo" -> "¿dónde espero?"
            "cuanto llevo", "como voy", "cuanto hice" -> "¿cuánto llevo?"
            else -> query
        }
    }

    fun speakable(answer: String): String {
        val first = answer.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val sentence = first.split(Regex("(?<=[.!?])\\s+")).firstOrNull().orEmpty().ifBlank { first }
        return sentence.take(160)
    }

    private val TAKE = listOf("la tome", "la acepte", "tome el viaje", "acepte el viaje", "marque tomada")
    private val COLLECT = Regex("""\bcobre\b""")
}
