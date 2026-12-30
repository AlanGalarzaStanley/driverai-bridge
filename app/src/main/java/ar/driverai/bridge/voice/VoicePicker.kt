package ar.driverai.bridge.voice

/**
 * Elige la voz en español más adecuada para un conductor en AMBA.
 * Función pura: no depende del motor TTS, así se puede probar sin teléfono.
 */
data class VoiceCandidate(
    val name: String,
    val language: String,
    val country: String,
    val quality: Int,
    val latency: Int,
    val networkRequired: Boolean,
    val notInstalled: Boolean,
)

object VoicePicker {
    fun pick(voices: List<VoiceCandidate>): VoiceCandidate? =
        voices.filter { usable(it) }.maxWithOrNull(compareBy<VoiceCandidate> { score(it) }.thenBy { it.name })

    fun usable(v: VoiceCandidate): Boolean =
        v.language.equals("es", ignoreCase = true) && !v.notInstalled

    fun score(v: VoiceCandidate): Int {
        if (!usable(v)) return Int.MIN_VALUE
        var s = localeScore(v.country)
        if (!v.networkRequired) s += 40
        s += v.quality.coerceIn(0, 500) / 10
        s -= v.latency.coerceIn(0, 500) / 20
        return s
    }

    /** es-AR primero; después Latinoamérica (419); el resto del español queda atrás. */
    fun localeScore(country: String): Int = when (country.uppercase()) {
        "AR" -> 500
        "419" -> 400
        "US" -> 280
        "MX", "CO", "CL", "UY", "PY" -> 260
        "ES" -> 180
        "" -> 120
        else -> 80
    }
}
