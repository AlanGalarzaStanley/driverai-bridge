package ar.driverai.bridge.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/** Síntesis de voz en español argentino con alternativas (es-419, es) si el dispositivo no la tiene. */
class TtsManager(context: Context) : TextToSpeech.OnInitListener {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val tts = TextToSpeech(app, this)
    @Volatile var ready = false; private set
    @Volatile var localeUsed: Locale? = null; private set
    @Volatile var voiceName: String? = null; private set
    @Volatile var initError: String? = null; private set

    private val speechAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(speechAttrs)
        .setOnAudioFocusChangeListener { /* El aviso es corto: no pausamos ni reanudamos solos. */ }
        .build()

    @Volatile private var holdingFocus = false

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) { initError = "Motor de voz no disponible"; return }
        tts.setAudioAttributes(speechAttrs)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { releaseFocus() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { releaseFocus() }
            override fun onError(utteranceId: String?, errorCode: Int) { releaseFocus() }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { releaseFocus() }
        })
        val installed = tts.voices.orEmpty().map { voice ->
            VoiceCandidate(
                name = voice.name,
                language = voice.locale.language,
                country = voice.locale.country.ifBlank { voice.locale.toLanguageTag().substringAfter('-', "") },
                quality = voice.quality,
                latency = voice.latency,
                networkRequired = voice.isNetworkConnectionRequired,
                notInstalled = voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true,
            )
        }
        val picked = VoicePicker.pick(installed)
        if (picked != null) {
            val match = tts.voices?.firstOrNull { it.name == picked.name }
            if (match != null && tts.setVoice(match) == TextToSpeech.SUCCESS) {
                localeUsed = match.locale
                voiceName = match.name
                ready = true
                Log.i(TAG, "Voz elegida: ${match.name} ${match.locale.toLanguageTag()} red=${picked.networkRequired} calidad=${picked.quality}")
                return
            }
        }
        val candidates = listOf(Locale("es", "AR"), Locale("es", "419"), Locale("es", "US"), Locale("es", "ES"), Locale("es"))
        val chosen = candidates.firstOrNull { tts.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }
        if (chosen == null) { initError = "No hay voz en español instalada"; return }
        tts.language = chosen
        localeUsed = chosen
        voiceName = tts.voice?.name
        ready = true
        Log.i(TAG, "Voz por idioma: ${chosen.toLanguageTag()} (${voiceName ?: "predeterminada"})")
    }

    fun speak(text: String, volume: Float) {
        if (!ready || text.isBlank()) return
        if (!VoiceAudioPolicy.maySpeak(audio.mode)) {
            Log.i(TAG, "Voz omitida: hay una llamada o el teléfono está sonando")
            return
        }
        if (!requestFocus()) {
            Log.i(TAG, "Voz omitida: no se pudo pedir foco de audio")
            return
        }
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f)) }
        val result = tts.speak(text.take(220), TextToSpeech.QUEUE_FLUSH, params, "driverai-${System.nanoTime()}")
        if (result != TextToSpeech.SUCCESS) releaseFocus()
    }

    fun stop() {
        tts.stop()
        releaseFocus()
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }

    private fun requestFocus(): Boolean {
        val granted = audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        holdingFocus = granted
        return granted
    }

    private fun releaseFocus() {
        if (!holdingFocus) return
        holdingFocus = false
        audio.abandonAudioFocusRequest(focusRequest)
    }

    companion object {
        private const val TAG = "DriverAiVoice"
    }
}
