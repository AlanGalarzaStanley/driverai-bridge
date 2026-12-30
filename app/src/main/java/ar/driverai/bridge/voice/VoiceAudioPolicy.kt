package ar.driverai.bridge.voice

/**
 * Reglas de audio para hablarle al conductor sin cortar la música ni el GPS.
 * Los números coinciden con [android.media.AudioManager] y [android.media.AudioAttributes]
 * para poder probarlos en la JVM, sin teléfono.
 */
object VoiceAudioPolicy {
    const val MODE_NORMAL = 0
    const val MODE_RINGTONE = 1
    const val MODE_IN_CALL = 2
    const val MODE_IN_COMMUNICATION = 3

    /** Baja el volumen de lo demás un rato y lo devuelve al terminar. */
    const val FOCUS_GAIN_TRANSIENT_MAY_DUCK = 3

    /** Guía de navegación: el sistema la trata como indicación de manejo, no como música. */
    const val USAGE_ASSISTANCE_NAVIGATION_GUIDANCE = 12
    const val CONTENT_TYPE_SPEECH = 1

    fun maySpeak(audioMode: Int): Boolean = when (audioMode) {
        MODE_IN_CALL, MODE_IN_COMMUNICATION, MODE_RINGTONE -> false
        else -> true
    }
}
