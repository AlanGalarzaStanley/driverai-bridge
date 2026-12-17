package ar.driverai.bridge.copilot

import ar.driverai.bridge.data.HistoryEntry
import ar.driverai.bridge.engine.DataSource
import java.time.Instant
import java.time.ZoneId

/**
 * Pulso observado: lo que el lector vio realmente en la zona actual durante el turno.
 * Es el único dato de demanda medido (no estimado) que tiene la app: ofertas que llegaron al teléfono.
 * No dice nada de otras zonas ni de otros conductores.
 */
data class OfferPulse(
    val windowMin: Int,
    val offers: Int,
    val convienen: Int,
    /** Minutos desde la última oferta (o desde el inicio del turno si no hubo ninguna). */
    val minutesSinceLast: Int,
    val medianGrossPerHour: Double?,
    /** Ofertas de la ventana que traían «+X incluido» (dinámica o promoción). */
    val withExtra: Int = 0,
    val maxExtraArs: Double? = null,
    /** Dinámica visible en el mapa de la app en los últimos minutos (sin ubicación precisa). */
    val visibleSurge: VisibleSurge? = null,
) {
    /** La plataforma está pagando extra en tu zona ahora: lo dicen las propias tarjetas. */
    val extraOnOffers: Boolean get() = withExtra >= EXTRA_OFFERS
    val ritmo: Boolean get() = offers >= HOT_OFFERS && convienen >= HOT_CONVIENEN
    val hot: Boolean get() = ritmo || extraOnOffers || visibleSurge != null
    val dry: Boolean get() = !hot && minutesSinceLast >= DRY_MINUTES

    companion object {
        const val WINDOW_MIN = 30
        const val HOT_OFFERS = 3
        const val HOT_CONVIENEN = 2
        const val DRY_MINUTES = 20
        const val EXTRA_OFFERS = 2
    }
}

/** Lo que tu propio historial dice de una zona en esta franja horaria (±1 h, últimos 60 días). */
data class ZoneLearning(val zoneId: String, val samples: Int, val convieneRate: Double, val avgGrossPerHour: Double?)

object OfferPulseCalc {
    const val MIN_LEARNING_SAMPLES = 6
    private const val MINUTE = 60_000L

    private val BUSY = setOf(ar.driverai.bridge.data.TripStatus.ACCEPTED, ar.driverai.bridge.data.TripStatus.COMPLETED, ar.driverai.bridge.data.TripStatus.PAID)
    private fun observed(e: HistoryEntry) = e.source != DataSource.MANUAL
    private fun conviene(e: HistoryEntry) = e.verdict.equals("CONVIENE", ignoreCase = true)

    /**
     * Pulso de la zona actual. Solo cuenta ofertas leídas automáticamente (no cargadas a mano) desde que
     * empezó el turno. Si una oferta antigua no tiene zona de origen, se toma como de la zona actual solo
     * si llegó dentro del turno (el conductor eligió la zona al trabajar).
     */
    fun pulse(
        entries: List<HistoryEntry>,
        now: Long,
        shiftStart: Long?,
        zoneId: String?,
        surge: VisibleSurge? = null,
        /** Cuándo eligió la zona actual: recién llegado a una zona no está «seco». */
        zoneSetAt: Long? = null,
    ): OfferPulse? {
        if (shiftStart == null || shiftStart > now) return null
        val inShift = entries.filter { observed(it) && it.at in shiftStart..now }
            .filter { zoneId == null || it.originZoneId == null || it.originZoneId == zoneId }
        val from = maxOf(shiftStart, now - OfferPulse.WINDOW_MIN * MINUTE)
        val recent = inShift.filter { it.at >= from }
        // Mientras hace un viaje aceptado no llegan ofertas: eso no es zona seca. Se toma como fin estimado
        // del viaje la hora de aceptación más su duración leída.
        val busyUntil = entries.asSequence()
            .filter { it.at in shiftStart..now && it.tripStatus in BUSY }
            .map { (it.tripStatusUpdatedAt ?: it.at) + ((it.totalMin ?: 0.0).coerceIn(0.0, 240.0) * MINUTE).toLong() }
            .maxOrNull() ?: 0L
        val baseline = maxOf(shiftStart, zoneSetAt?.takeIf { it <= now } ?: 0L, busyUntil.coerceAtMost(now))
        val last = maxOf(inShift.maxOfOrNull { it.at } ?: shiftStart, baseline)
        val gph = recent.mapNotNull { it.grossPerHour?.takeIf { v -> v.isFinite() && v > 0 } }.sorted()
        return OfferPulse(
            windowMin = ((now - from) / MINUTE).toInt().coerceAtLeast(1),
            offers = recent.size,
            convienen = recent.count(::conviene),
            minutesSinceLast = ((now - last) / MINUTE).toInt().coerceAtLeast(0),
            medianGrossPerHour = gph.takeIf { it.isNotEmpty() }?.get(gph.size / 2),
            withExtra = recent.count { (it.includedExtraArs ?: 0.0) > 0.0 },
            maxExtraArs = recent.mapNotNull { it.includedExtraArs?.takeIf { v -> v > 0.0 } }.maxOrNull(),
            visibleSurge = VisibleSurge.relevant(surge, now, zoneId),
        )
    }

    /** Aprendizaje por zona para la hora actual. Requiere ofertas registradas con zona de origen. */
    fun learning(entries: List<HistoryEntry>, now: Long, tz: ZoneId, days: Int = 60): Map<String, ZoneLearning> {
        val since = now - days * 86_400_000L
        val hour = Instant.ofEpochMilli(now).atZone(tz).hour
        fun near(at: Long): Boolean {
            val h = Instant.ofEpochMilli(at).atZone(tz).hour
            val d = Math.floorMod(h - hour, 24)
            return d <= 1 || d >= 23
        }
        return entries.asSequence()
            .filter { observed(it) && it.originZoneId != null && it.at in since..now && near(it.at) }
            .groupBy { it.originZoneId!! }
            .filterValues { it.size >= MIN_LEARNING_SAMPLES }
            .mapValues { (z, list) ->
                val g = list.mapNotNull { it.grossPerHour?.takeIf { v -> v.isFinite() && v > 0 } }
                ZoneLearning(z, list.size, list.count(::conviene).toDouble() / list.size, g.takeIf { it.isNotEmpty() }?.average())
            }
    }
}
