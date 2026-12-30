package ar.driverai.bridge.copilot

import ar.driverai.bridge.data.AppJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Contrato v1 del copiloto con IA (función Edge `driverai-copiloto`).
 * La app nunca tiene claves del proveedor: solo llama a la función, que elige el modelo en el servidor.
 * Se envían únicamente datos agregados (sin capturas, sin datos de pasajeros, sin ubicación exacta).
 */
@Serializable
data class CopilotRemoteRequest(
    val version: Int = 1,
    val pregunta: String,
    /** Datos leídos o anotados por el conductor (clave → valor legible). */
    val observados: Map<String, String> = emptyMap(),
    /** Cálculos locales de Driver AI (clave → valor legible). */
    val calculos: Map<String, String> = emptyMap(),
    /** Respuesta del copiloto local, para que el modelo no la contradiga sin motivo. */
    val respuestaLocal: String? = null,
)

@Serializable
data class CopilotRemoteAnswer(
    val observados: List<String> = emptyList(),
    val calculos: List<String> = emptyList(),
    val inferencias: List<String> = emptyList(),
    val recomendacion: String = "",
    /** alta | media | baja */
    val confianza: String = "",
    val fuentes: List<String> = emptyList(),
)

@Serializable
data class CopilotRemoteResponse(
    val ok: Boolean = false,
    val respuesta: CopilotRemoteAnswer? = null,
    val proveedor: String? = null,
    val modelo: String? = null,
    val error: String? = null,
)

sealed class RemoteCopilotResult {
    data class Ok(val answer: CopilotRemoteAnswer, val provider: String?, val model: String?) : RemoteCopilotResult()
    data class Unavailable(val reason: String) : RemoteCopilotResult()
}

object RemoteCopilotContract {
    val CONFIDENCE = setOf("alta", "media", "baja")

    /** Devuelve null si la respuesta cumple el contrato; si no, el motivo. */
    fun violation(r: CopilotRemoteResponse): String? {
        if (!r.ok) return r.error?.take(120) ?: "El servidor respondió ok=false"
        val a = r.respuesta ?: return "Respuesta sin contenido"
        if (a.recomendacion.isBlank()) return "Respuesta sin recomendación"
        if (a.confianza.lowercase() !in CONFIDENCE) return "Confianza inválida"
        if (a.recomendacion.length > 600) return "Recomendación demasiado larga"
        return null
    }

    /** Texto breve para la conversación: recomendación primero, luego qué es dato y qué es inferencia. */
    fun render(a: CopilotRemoteAnswer): String = buildString {
        append(a.recomendacion.trim())
        append(" (confianza ").append(a.confianza.lowercase()).append(")")
        if (a.observados.isNotEmpty()) append("\nDatos: ").append(a.observados.take(3).joinToString("; "))
        if (a.calculos.isNotEmpty()) append("\nCálculos: ").append(a.calculos.take(3).joinToString("; "))
        if (a.inferencias.isNotEmpty()) append("\nSupuestos: ").append(a.inferencias.take(3).joinToString("; "))
        if (a.fuentes.isNotEmpty()) append("\nFuentes: ").append(a.fuentes.take(3).joinToString(", "))
        append("\nDriver AI recomienda; vos decidís.")
    }

    fun fromContext(question: String, ctx: CopilotContext, localAnswer: String?): CopilotRemoteRequest {
        val obs = linkedMapOf<String, String>()
        val calc = linkedMapOf<String, String>()
        ctx.settings.currentZone?.let { obs["zona_actual"] = it }
        ctx.lastEvaluation?.let { e ->
            e.offer.fare.value?.let { obs["ultima_oferta_tarifa_ars"] = "%.0f".format(it) }
            e.offer.tripKm.value?.let { obs["ultima_oferta_km"] = "%.1f".format(it) }
            calc["ultima_oferta_veredicto"] = e.verdict.name
        }
        ctx.moneyToday?.let {
            obs["ingresos_anotados_hoy_ars"] = "%.0f".format(it.incomeArs)
            obs["gastos_anotados_hoy_ars"] = "%.0f".format(it.expensesArs)
        }
        ctx.settings.dailyTargetArs?.let { obs["objetivo_diario_ars"] = "%.0f".format(it) }
        ctx.radar?.let { f ->
            f.now().take(3).forEachIndexed { i, z -> calc["radar_top${i + 1}"] = "${z.zoneName}: ${z.index}/100 (índice relativo)" }
        }
        return CopilotRemoteRequest(
            pregunta = redact(question).take(300), observados = obs, calculos = calc,
            respuestaLocal = localAnswer?.let(::redact)?.take(600),
        )
    }

    private val phoneLike = Regex("""\+?\d[\d\s().-]{6,}\d""")
    private val addressLike = Regex(
        """(?i)\b(?:calle|av\.?|avda\.?|avenida|pasaje|pje\.?|diagonal|boulevard|bv\.?|ruta)\s+[\p{L}\d .]{2,40}?\s\d{1,5}\b""",
    )
    private val streetNumber = Regex("""\b\p{Lu}[\p{L}.]+(?:\s\p{Lu}[\p{L}.]+){0,3}\s(?:al\s)?\d{2,5}\b(?!\s*(?i:km|min|%|ars|\$|pesos|hs?\b|hrs\b|horas|viajes|ofertas))""")
    private val email = Regex("""[\w.+-]+@[\w-]+\.[\w.]+""")

    /**
     * La pregunta es texto libre (a veces dictado): antes de salir del teléfono se tapan teléfonos, mails y
     * cosas con forma de dirección. Importes, km y minutos quedan.
     */
    fun redact(text: String): String = text
        .replace(email, "[mail]")
        .replace(addressLike, "[dirección]")
        .replace(phoneLike) { m -> if (m.value.count(Char::isDigit) >= 8) "[número]" else m.value }
        .replace(streetNumber, "[dirección]")
}

class RemoteCopilotClient(
    private val baseUrl: String,
    /** Id anónimo de instalación (límite de uso por conductor en el servidor). Nunca el teléfono ni el nombre. */
    private val installId: () -> String? = { null },
    private val client: OkHttpClient = defaultClient(),
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** Espera como máximo [budgetMs]. Si vence, la pantalla se queda con la respuesta local. */
    suspend fun askWithin(req: CopilotRemoteRequest, budgetMs: Long = CopilotReply.REMOTE_BUDGET_MS): RemoteCopilotResult =
        try {
            withTimeout(budgetMs) { ask(req) }
        } catch (_: TimeoutCancellationException) {
            RemoteCopilotResult.Unavailable("La IA tardó demasiado")
        }

    suspend fun ask(req: CopilotRemoteRequest): RemoteCopilotResult = withContext(Dispatchers.IO) {
        val body = AppJson.encodeToString(CopilotRemoteRequest.serializer(), req)
        val http = Request.Builder().url(baseUrl.trimEnd('/') + "/driverai-copiloto")
            .post(body.toRequestBody(jsonType)).header("Accept", "application/json")
            .apply { installId()?.take(64)?.let { header("X-DriverAI-Install", it) } }
            .build()
        val call = client.newCall(http)
        try {
            suspendCancellableCoroutine<RemoteCopilotResult> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resume(RemoteCopilotResult.Unavailable("Sin conexión con el servidor"))
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { resp ->
                            val result = parse(resp)
                            if (cont.isActive) cont.resume(result)
                        }
                    }
                })
            }
        } catch (_: IOException) {
            RemoteCopilotResult.Unavailable("Sin conexión con el servidor")
        }
    }

    private fun parse(resp: Response): RemoteCopilotResult {
        if (resp.code == 404) return RemoteCopilotResult.Unavailable("El copiloto con IA no está activado en el servidor")
        if (!resp.isSuccessful) return RemoteCopilotResult.Unavailable("El servidor respondió ${resp.code}")
        val parsed = try {
            AppJson.decodeFromString(CopilotRemoteResponse.serializer(), resp.body?.string().orEmpty())
        } catch (_: Exception) {
            return RemoteCopilotResult.Unavailable("Respuesta inesperada del servidor")
        }
        RemoteCopilotContract.violation(parsed)?.let { return RemoteCopilotResult.Unavailable(it) }
        return RemoteCopilotResult.Ok(parsed.respuesta!!, parsed.proveedor, parsed.modelo)
    }

    companion object {
        fun defaultClient(callTimeoutSec: Long = 4): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(callTimeoutSec, TimeUnit.SECONDS)
            .build()
    }
}
