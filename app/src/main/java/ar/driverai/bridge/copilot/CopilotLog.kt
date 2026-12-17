package ar.driverai.bridge.copilot

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ar.driverai.bridge.data.HistoryEntry
import ar.driverai.bridge.engine.DataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Respuesta del conductor a una recomendación. */
enum class CopilotFeedback(val label: String) { VOY("Voy"), ME_QUEDO("Me quedo"), YA_ESTOY("Ya estoy") }

/**
 * Bitácora local del copiloto: cada cambio de recomendación durante el turno y la respuesta del conductor.
 * Solo zonas del catálogo, horas y números; nunca direcciones, nombres ni GPS. Se comparte a mano para el piloto.
 */
@Serializable
data class CopilotLogEntry(
    val id: String,
    val at: Long,
    val action: String,
    val title: String,
    val fromZoneId: String?,
    val targetZoneId: String?,
    val netGainPct: Int?,
    val confidence: Double,
    val concrete: Boolean,
    val observed: Boolean,
    val personal: Boolean,
    val feedback: String? = null,
    val feedbackAt: Long? = null,
) {
    val key: String get() = "$action:${targetZoneId ?: "-"}"
}

class CopilotLogRepository(private val store: DataStore<Preferences>) {
    private val key = stringPreferencesKey("copilot_log_v1")
    val entries: Flow<List<CopilotLogEntry>> = store.data.map { decode(it[key]) }

    /** Agrega solo si la recomendación cambió respecto de la última registrada. Devuelve la entrada vigente. */
    suspend fun record(brief: ShiftBrief, now: Long): CopilotLogEntry? {
        var current: CopilotLogEntry? = null
        store.edit { p ->
            val list = decode(p[key])
            val last = list.firstOrNull()
            if (last != null && last.key == brief.move.key && now - last.at < SAME_KEY_REFRESH_MS) { current = last; return@edit }
            val m = brief.move
            val e = CopilotLogEntry(
                id = UUID.randomUUID().toString(), at = now, action = m.action.name, title = m.title,
                fromZoneId = brief.currentZoneId, targetZoneId = m.targetZoneId, netGainPct = m.netGainPct,
                confidence = m.confidence, concrete = m.concrete, observed = m.observed, personal = m.personal,
            )
            p[key] = encode((listOf(e) + list).take(MAX))
            current = e
        }
        return current
    }

    suspend fun feedback(id: String, f: CopilotFeedback, now: Long) {
        store.edit { p ->
            p[key] = encode(decode(p[key]).map { if (it.id == id) it.copy(feedback = f.name, feedbackAt = now) else it })
        }
    }

    suspend fun clear() { store.edit { it.remove(key) } }

    companion object {
        const val MAX = 400
        /** Una misma recomendación se vuelve a registrar recién a la hora, para no inflar la bitácora. */
        const val SAME_KEY_REFRESH_MS = 60 * 60_000L
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun decode(raw: String?): List<CopilotLogEntry> =
            if (raw.isNullOrBlank()) emptyList() else runCatching { json.decodeFromString(ListSerializer(CopilotLogEntry.serializer()), raw) }.getOrDefault(emptyList())
        fun encode(list: List<CopilotLogEntry>): String = json.encodeToString(ListSerializer(CopilotLogEntry.serializer()), list)
    }
}

/** Resultado observado después de cada recomendación: ofertas que llegaron en los 30 min siguientes. */
data class CopilotOutcome(
    val entry: CopilotLogEntry,
    val offers30: Int,
    val convienen30: Int,
    val firstOfferMin: Int?,
    /** false si el historial ya se recortó y no cubre la ventana: no se usa en las estadísticas. */
    val covered: Boolean = true,
)

data class CopilotStats(
    val recommendations: Int,
    val withFeedback: Int,
    val followedMoves: Int,
    val declinedMoves: Int,
    /** Promedio de ofertas que convienen en 30 min tras aceptar moverse vs tras quedarse. Null si no hay muestras. */
    val convienenAfterFollowedMove: Double?,
    val convienenAfterStay: Double?,
)

object CopilotLogStats {
    private const val MINUTE = 60_000L

    fun outcomes(log: List<CopilotLogEntry>, history: List<HistoryEntry>, historyTruncated: Boolean = false): List<CopilotOutcome> {
        val observed = history.filter { it.source != DataSource.MANUAL }.sortedBy { it.at }
        val coveredFrom = if (historyTruncated) history.minOfOrNull { it.at } ?: Long.MAX_VALUE else Long.MIN_VALUE
        return log.map { e ->
            val window = observed.filter { it.at >= e.at && it.at < e.at + 30 * MINUTE }
            CopilotOutcome(
                e, window.size, window.count { it.verdict.equals("CONVIENE", true) },
                window.firstOrNull()?.let { ((it.at - e.at) / MINUTE).toInt() },
                covered = e.at >= coveredFrom,
            )
        }
    }

    fun stats(outcomes: List<CopilotOutcome>, now: Long): CopilotStats {
        // Solo cuentan recomendaciones cuya ventana de 30 min ya terminó.
        val closed = outcomes.filter { it.covered && it.entry.at + 30 * MINUTE <= now }
        // Un «Quedate en X: se viene un pico» (destino = zona actual) no es un movimiento.
        val moves = closed.filter {
            (it.entry.action == ShiftAction.MOVERSE.name || it.entry.action == ShiftAction.PREPARARSE.name) &&
                it.entry.targetZoneId != null && it.entry.targetZoneId != it.entry.fromZoneId
        }
        val followed = moves.filter { it.entry.feedback == CopilotFeedback.VOY.name }
        val stays = closed.filter { it.entry.action == ShiftAction.QUEDARSE.name || it.entry.feedback == CopilotFeedback.ME_QUEDO.name }
        return CopilotStats(
            recommendations = outcomes.size,
            withFeedback = outcomes.count { it.entry.feedback != null },
            followedMoves = followed.size,
            declinedMoves = moves.count { it.entry.feedback == CopilotFeedback.ME_QUEDO.name },
            convienenAfterFollowedMove = followed.takeIf { it.isNotEmpty() }?.map { it.convienen30 }?.average(),
            convienenAfterStay = stays.takeIf { it.isNotEmpty() }?.map { it.convienen30 }?.average(),
        )
    }

    fun csv(outcomes: List<CopilotOutcome>, tz: ZoneId, driverAlias: String?): String = buildString {
        appendLine("conductor,hora,accion,desde_zona,hacia_zona,ventaja_pct,confianza,hecho_con_fuente,observado,historial,respuesta,ofertas_30min,convienen_30min,min_primera_oferta")
        outcomes.sortedBy { it.entry.at }.forEach { o ->
            val e = o.entry
            appendLine(listOf(
                (driverAlias ?: "").replace(",", " "),
                Instant.ofEpochMilli(e.at).atZone(tz).toLocalDateTime().toString(),
                e.action, e.fromZoneId ?: "", e.targetZoneId ?: "", e.netGainPct?.toString() ?: "",
                String.format(java.util.Locale.US, "%.2f", e.confidence),
                e.concrete, e.observed, e.personal, e.feedback ?: "",
                o.offers30, o.convienen30, o.firstOfferMin?.toString() ?: "",
            ).joinToString(","))
        }
    }
}
