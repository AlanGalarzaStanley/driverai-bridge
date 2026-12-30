package ar.driverai.bridge.voice

import android.content.Intent
import android.speech.RecognizerIntent

/**
 * Dictado del sistema. Pide español argentino y reconocimiento offline cuando el teléfono lo tiene.
 * Sigue sin pedir permiso de micrófono propio: lo usa la app de voz de Android.
 */
object SpeechAsk {
    const val LANGUAGE = "es-AR"
    const val PROMPT = "¿Qué querés consultar?"
    const val PREFER_OFFLINE = true
    const val MAX_RESULTS = 3

    fun intent(preferOffline: Boolean = PREFER_OFFLINE): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, PROMPT)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RESULTS)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
}
