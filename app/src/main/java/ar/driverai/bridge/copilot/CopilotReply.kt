package ar.driverai.bridge.copilot

/**
 * Qué se muestra y qué se dice cuando el conductor pregunta.
 * La respuesta local sale al toque; la IA remota solo mejora el texto en pantalla si llega a tiempo.
 */
object CopilotReply {
    /** Presupuesto para esperar a la IA en una consulta. Pasado eso, queda la respuesta local. */
    const val REMOTE_BUDGET_MS = 4_000L

    fun spoken(local: String): String = VoiceGrammar.speakable(local)

    fun onScreen(local: String, remote: RemoteCopilotResult?, remoteEnabled: Boolean): String {
        if (!remoteEnabled || remote == null) return local
        return when (remote) {
            is RemoteCopilotResult.Ok -> RemoteCopilotContract.render(remote.answer)
            is RemoteCopilotResult.Unavailable -> "IA no disponible (${remote.reason}). Respuesta local: $local"
        }
    }
}
