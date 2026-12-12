package ar.driverai.bridge.intel

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Evento masivo cercano al destino de un viaje. [minutesFromArrival] > 0: termina después de llegar. */
data class NearbyEvent(
    val title: String,
    val kind: SignalKind,
    val distanceKm: Double,
    val endsAt: Long?,
    val minutesFromArrival: Int?,
)

object DestinationEvents {
    const val MAX_KM = 2.5
    private const val MINUTE = 60_000L

    fun distanceKm(a: RadarGeoPoint, b: RadarGeoPoint): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(h))
    }

    /** Eventos, vuelos y cruceros cuya ventana de impacto incluye la llegada (con 30 min de margen) y están cerca. */
    fun near(zoneId: String?, arrivalAt: Long, signals: List<DemandSignal>, maxKm: Double = MAX_KM): List<NearbyEvent> {
        val dest = RadarMapGeo.zonePoint(zoneId) ?: return emptyList()
        return signals.mapNotNull { s ->
            if (s.kind == SignalKind.FERIADO || s.kind == SignalKind.CLIMA || s.kind == SignalKind.PARO_TRANSPORTE || s.kind == SignalKind.OTRO) return@mapNotNull null
            val p = RadarMapGeo.venuePoint(s.venueId, s.zoneId) ?: return@mapNotNull null
            val km = distanceKm(dest, p)
            if (km > maxKm) return@mapNotNull null
            val (from, to) = DemandRadar.impactWindow(s)
            if (arrivalAt < from - 30 * MINUTE || arrivalAt > to) return@mapNotNull null
            val isEvent = s.kind == SignalKind.EVENTO_DEPORTIVO || s.kind == SignalKind.EVENTO_SHOW
            val end = if (isEvent) s.endAt ?: (s.startAt + DemandRadar.typicalDurationMin(s.kind) * MINUTE) else s.endAt
            NearbyEvent(s.title, s.kind, km, end, end?.let { ((it - arrivalAt) / MINUTE).toInt() })
        }.sortedBy { it.distanceKm }
    }

    /** Texto corto para la tarjeta; null si no hay nada cerca (la tarjeta queda igual que hoy). */
    fun line(events: List<NearbyEvent>, fmt: (Long) -> String): String? {
        val e = events.firstOrNull() ?: return null
        val km = String.format(java.util.Locale("es", "AR"), "%.1f", e.distanceKm)
        val timing = e.endsAt?.let { " termina ~${fmt(it)}" } ?: ""
        return "Cerca: ${e.title} (a $km km)$timing"
    }
}
