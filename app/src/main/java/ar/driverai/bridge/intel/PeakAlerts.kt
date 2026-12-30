package ar.driverai.bridge.intel

import java.time.Instant
import java.time.ZoneId

/**
 * Decide qué pico avisar antes de que empiece. Solo picos con una señal concreta (partido, show,
 * paro, informe IA, carga propia): el patrón general o el historial no generan alertas.
 *
 * Presupuesto: como máximo 1 aviso cada 20 min y 3 por hora. No repite la misma zona si el
 * índice no cambió de forma material. Caduca al cerrar la ventana de impacto. Silencio,
 * horario de no molestar y oferta en pantalla cortan el aviso.
 */
object PeakAlerts {
    const val LEAD_MS = 40 * 60_000L
    const val MIN_INDEX = 60
    const val MIN_GAP_MS = 20 * 60_000L
    const val MAX_PER_HOUR = 3
    const val MATERIAL_INDEX_DELTA = 8
    const val QUIET_START_HOUR = 0
    const val QUIET_END_HOUR = 6
    private val TZ = ZoneId.of("America/Argentina/Buenos_Aires")

    data class Alert(
        val key: String,
        val zoneId: String,
        val zoneName: String,
        val reason: String,
        val slotStart: Long,
        val index: Int,
        val unverified: Boolean,
        val confidence: Double = 0.0,
        val expiresAt: Long = slotStart + 70 * 60_000L,
        val sourceName: String? = null,
        val waitHint: String? = null,
        val action: String = "Evaluá acercarte solo si el tiempo de viaje y el tránsito lo justifican",
    ) {
        fun expired(now: Long): Boolean = now >= expiresAt

        fun text(now: Long): String {
            if (expired(now)) return "Aviso vencido en $zoneName: $reason. Ya no aplica."
            val min = ((slotStart - now) / 60_000L).coerceAtLeast(0)
            val whenTxt = if (min <= 5) "ahora" else "en $min min"
            val confidenceText = when {
                confidence >= 0.65 -> "confianza alta"
                confidence >= 0.45 -> "confianza media"
                else -> "confianza baja"
            }
            val wait = waitHint?.let { " $it" }.orEmpty()
            val source = sourceName?.let { " Fuente: $it." }.orEmpty()
            val untilMin = ((expiresAt - now) / 60_000L).coerceAtLeast(0)
            val verifyText = if (unverified) " · informe IA: verificá la fuente" else ""
            return "Pico $whenTxt en $zoneName: $reason. $action.$wait $confidenceText.$source Caduca en $untilMin min$verifyText."
        }
    }

    data class Budget(
        val sentKeys: Set<String> = emptySet(),
        val sentAtMs: List<Long> = emptyList(),
        val lastZoneId: String? = null,
        val lastIndex: Int? = null,
    )

    data class Context(
        val silenced: Boolean = false,
        val offerOnScreen: Boolean = false,
        val driverZoneId: String? = null,
        val city: CityPack? = null,
        val quietHours: Boolean = true,
    )

    fun due(forecast: RadarForecast, now: Long, alreadySent: Set<String>, leadMs: Long = LEAD_MS, minIndex: Int = MIN_INDEX): Alert? =
        due(forecast, now, Budget(sentKeys = alreadySent), Context(quietHours = false), leadMs, minIndex)

    fun due(
        forecast: RadarForecast,
        now: Long,
        budget: Budget,
        context: Context,
        leadMs: Long = LEAD_MS,
        minIndex: Int = MIN_INDEX,
    ): Alert? {
        if (context.silenced || context.offerOnScreen) return null
        if (context.quietHours && isQuietHour(now)) return null
        if (!budgetAllows(budget, now)) return null

        val candidate = forecast.windows.asSequence()
            .filter { it.index >= minIndex }
            .mapNotNull { w -> w.topReason?.takeIf { it.signalId != null && it.origin != SignalOrigin.PATRON_GENERAL && it.origin != SignalOrigin.TU_HISTORIAL }?.let { w to it } }
            .groupBy { (w, r) -> "${r.signalId}@${w.zoneId}" }
            .mapNotNull { (key, list) -> list.minByOrNull { it.first.slotStart }?.let { key to it } }
            .filter { (key, pair) -> key !in budget.sentKeys && pair.first.slotStart - now in -forecast.slotMinutes * 60_000L..leadMs }
            .filter { (_, pair) ->
                val signal = forecast.signalsUsed.firstOrNull { it.id == pair.second.signalId }
                val expires = signal?.let { DemandRadar.impactWindow(it).second } ?: (pair.first.slotEnd + 40 * 60_000L)
                now < expires
            }
            .filter { (_, pair) -> withinReach(pair.first.zoneId, context) }
            .maxByOrNull { (_, pair) -> pair.first.index }
            ?: return null

        val (key, pair) = candidate
        val (w, r) = pair
        if (!materialChange(budget, w.zoneId, w.index)) return null
        val signal = forecast.signalsUsed.firstOrNull { it.id == r.signalId }
        val expiresAt = signal?.let { DemandRadar.impactWindow(it).second } ?: (w.slotEnd + 40 * 60_000L)
        if (now >= expiresAt) return null
        val wait = context.city?.let { city ->
            val venue = city.venue(signal?.venueId)
            EventImpactRank.waitHint(venue?.kind, signal?.kind ?: SignalKind.OTRO)
        }
        return Alert(
            key = key,
            zoneId = w.zoneId,
            zoneName = w.zoneName,
            reason = r.label,
            slotStart = w.slotStart,
            index = w.index,
            unverified = r.origin == SignalOrigin.IA_EXTERNA,
            confidence = w.confidence,
            expiresAt = expiresAt,
            sourceName = r.sourceName ?: signal?.sourceName,
            waitHint = wait,
        )
    }

    fun record(budget: Budget, alert: Alert, now: Long): Budget = budget.copy(
        sentKeys = budget.sentKeys + alert.key,
        sentAtMs = (budget.sentAtMs + now).filter { now - it <= 60 * 60_000L },
        lastZoneId = alert.zoneId,
        lastIndex = alert.index,
    )

    internal fun budgetAllows(budget: Budget, now: Long): Boolean {
        val recent = budget.sentAtMs.filter { now - it < 60 * 60_000L }
        if (recent.size >= MAX_PER_HOUR) return false
        val last = recent.maxOrNull() ?: return true
        return now - last >= MIN_GAP_MS
    }

    internal fun materialChange(budget: Budget, zoneId: String, index: Int): Boolean {
        if (budget.lastZoneId == null) return true
        if (budget.lastZoneId != zoneId) return true
        val prev = budget.lastIndex ?: return true
        return kotlin.math.abs(index - prev) >= MATERIAL_INDEX_DELTA
    }

    internal fun isQuietHour(now: Long): Boolean {
        val hour = Instant.ofEpochMilli(now).atZone(TZ).hour
        return hour in QUIET_START_HOUR until QUIET_END_HOUR
    }

    private fun withinReach(zoneId: String, context: Context): Boolean {
        val driver = context.driverZoneId ?: return true
        if (driver == zoneId) return true
        val from = RadarMapGeo.zonePoint(driver) ?: return true
        val to = RadarMapGeo.zonePoint(zoneId) ?: return true
        return EventImpactRank.haversineKm(from, to) <= EventImpactRank.FAR_KM
    }
}
