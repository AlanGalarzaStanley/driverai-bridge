package ar.driverai.bridge.voice

import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.copilot.CopilotAsk
import ar.driverai.bridge.copilot.CopilotReply
import kotlinx.coroutines.launch

/**
 * Pregunta por voz sin abrir Preguntar. Arranca el dictado del sistema, responde por reglas
 * y habla la respuesta. No guarda nada: solo consulta.
 */
class VoiceAskActivity : ComponentActivity() {
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val recognized = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode != Activity.RESULT_OK || recognized.isNullOrBlank()) {
            speakAndFinish("No te escuché. Probá de nuevo.")
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            val answer = try {
                CopilotAsk.localAnswer(DriverAiApp.graph, recognized)
            } catch (_: Exception) {
                "No pude completar esa consulta. La evaluación de una oferta sigue disponible."
            }
            speakAndFinish(CopilotReply.spoken(answer))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            speech.launch(SpeechAsk.intent())
        } catch (_: ActivityNotFoundException) {
            speakAndFinish("El reconocimiento de voz no está disponible en este teléfono.")
        }
    }

    private fun speakAndFinish(text: String) {
        val s = DriverAiApp.graph.settings.value
        if (s.voiceEnabled) DriverAiApp.graph.tts.speak(text, s.voiceVolume)
        finish()
    }
}
