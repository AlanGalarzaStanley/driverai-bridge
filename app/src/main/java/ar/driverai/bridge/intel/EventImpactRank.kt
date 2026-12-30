package ar.driverai.bridge.intel

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ranking explicable de eventos por impacto probable para el conductor.
 * No es probabilidad de viaje ni demanda medida: ordena por escala, hora de salida,
 * cercanía a la zona elegida y confianza de la señal.
 */
object EventImpactRank {
    const val NEAR_KM = 4.0
    const val FAR_KM = 18.0

    data class Ranked(
        val signal: DemandSignal,
        val score: Double,
        val label: String,
        val reason: String,
        val waitHint: String?,
        val endsAt: Long,
        val impactFrom: Long,
        val impactTo: Long,
    )

    fun rank(
        signals: List<DemandSignal>,
        city: CityPack,
        now: Long,
        driverZoneId: String?,
    ): List<Ranked> = signals.map { of(it, city, now, driverZoneId) }
        .sortedWith(compareByDescending<Ranked> { it.score }.thenBy { it.impactFrom }.thenBy { it.signal.startAt })

    fun of(signal: DemandSignal, city: CityPack, now: Long, driverZoneId: String?): Ranked {
        val (from, to) = DemandRadar.impactWindow(signal)
        val endsAt = signal.endAt ?: (signal.startAt + DemandRadar.typicalDurationMin(signal.kind) * 60_000L)
        val scale = scaleOf(signal)
        val time = timeFactor(now, from, to)
        val proximity = proximityFactor(signal, city, driverZoneId)
        val soldOutBump = if (signal.ticketStatus == "agotadas_confirmadas") 1.08 else 1.0
        val score = (scale * time * proximity * (0.45 + 0.55 * signal.confidence.coerceIn(0.0, 1.0)) * soldOutBump)
            .coerceIn(0.0, 1.0)
        val venue = city.venue(signal.venueId) ?: city.matchVenue(signal.title, null)
        val waitHint = waitHint(venue?.kind, signal.kind)
        return Ranked(
            signal = signal,
            score = score,
            label = labelOf(score),
            reason = reasonOf(signal, time, proximity, driverZoneId, city),
            waitHint = waitHint,
            endsAt = endsAt,
            impactFrom = from,
            impactTo = to,
        )
    }

    fun labelOf(score: Double): String = when {
        score >= 0.62 -> "Prioridad crítica"
        score >= 0.45 -> "Prioridad alta"
        score >= 0.28 -> "Prioridad media"
        else -> "Prioridad baja"
    }

    /**
     * Escala 0..1. Prefiere asistencia publicada; si no hay, usa aforo como techo de escala,
     * nunca como asistencia confirmada. Entradas agotadas no se convierten en un número.
     */
    internal fun scaleOf(s: DemandSignal): Double {
        val published = s.expectedAttendance ?: s.reportedAttendance
        if (published != null && published > 0) {
            return (0.25 + 0.75 * sqrt((published / 85_000.0).coerceIn(0.0, 1.0))).coerceIn(0.0, 1.0)
        }
        val cap = (s.reportedCapacity ?: s.capacity)?.takeIf { it > 0 }
        if (cap != null) {
            return (0.20 + 0.70 * sqrt((cap / 85_000.0).coerceIn(0.0, 1.0))).coerceIn(0.0, 1.0)
        }
        return when (s.kind) {
            SignalKind.EVENTO_DEPORTIVO -> 0.55
            SignalKind.EVENTO_SHOW -> 0.48
            SignalKind.PARO_TRANSPORTE -> 0.62
            SignalKind.VUELOS -> 0.50
            SignalKind.CRUCERO -> 0.46
            SignalKind.CLIMA -> 0.40
            SignalKind.OTRO -> 0.32
            SignalKind.FERIADO -> 0.20
        } * (0.5 + 0.5 * s.intensity.coerceIn(0.0, 1.0))
    }

    /** 1 dentro de la ventana de salida; baja antes; 0 cuando la ventana ya cerró. */
    internal fun timeFactor(now: Long, from: Long, to: Long): Double {
        if (now > to) return 0.0
        if (now >= from) return 1.0
        val hoursUntil = (from - now) / 3_600_000.0
        return when {
            hoursUntil <= 1.0 -> 0.92
            hoursUntil <= 3.0 -> 0.72
            hoursUntil <= 6.0 -> 0.48
            else -> 0.22
        }
    }

    internal fun proximityFactor(signal: DemandSignal, city: CityPack, driverZoneId: String?): Double {
        if (driverZoneId.isNullOrBlank()) return 0.70
        if (signal.zoneId == null) return 0.85
        if (signal.zoneId == driverZoneId) return 1.0
        val from = RadarMapGeo.zonePoint(driverZoneId) ?: return 0.70
        val to = RadarMapGeo.venuePoint(signal.venueId, signal.zoneId) ?: RadarMapGeo.zonePoint(signal.zoneId) ?: return 0.70
        val km = haversineKm(from, to)
        return when {
            km <= NEAR_KM -> 0.95
            km >= FAR_KM -> 0.35
            else -> 0.95 - 0.60 * ((km - NEAR_KM) / (FAR_KM - NEAR_KM))
        }
    }

    /**
     * Consejo de espera por tipo de sede. No es una esquina relevada en calle:
     * es una regla operativa aproximada, marcada como tal.
     */
    fun waitHint(kind: VenueKind?, signalKind: SignalKind): String? = when {
        kind == VenueKind.AEROPUERTO || signalKind == SignalKind.VUELOS ->
            "Esperá en arribos, zona habilitada para apps. No en partidas. Dato aproximado, no es una dársena asignada."
        kind == VenueKind.PUERTO || signalKind == SignalKind.CRUCERO ->
            "Esperá cerca de la salida de pasajeros de la terminal de cruceros, no en el acceso de colectivos. Aproximado."
        kind == VenueKind.ESTADIO_FUTBOL || kind == VenueKind.ARENA || kind == VenueKind.PREDIO ->
            "Parate a 2–3 cuadras, del lado de la avenida con salida rápida. No esperes en la puerta. Aproximado."
        kind == VenueKind.TEATRO ->
            "Parate en la avenida más cercana con salida, no en la puerta del teatro. Aproximado."
        kind == VenueKind.ESTACION ->
            "Parate en la salida de taxis y apps, no en el andén. Aproximado."
        else -> null
    }

    private fun reasonOf(
        s: DemandSignal,
        time: Double,
        proximity: Double,
        driverZoneId: String?,
        city: CityPack,
    ): String {
        val scaleTxt = when {
            s.expectedAttendance != null -> "asistencia esperada ${s.expectedAttendance} (fuente)"
            s.reportedAttendance != null -> "asistencia reportada ${s.reportedAttendance} (fuente)"
            (s.reportedCapacity ?: s.capacity ?: 0) > 0 -> "aforo de referencia, no asistencia"
            else -> "escala estimada por tipo"
        }
        val timeTxt = when {
            time <= 0.0 -> "la ventana de salida ya cerró"
            time >= 1.0 -> "salida en curso o inminente"
            else -> "salida todavía lejos"
        }
        val nearTxt = when {
            driverZoneId.isNullOrBlank() -> "sin zona tuya elegida"
            s.zoneId == driverZoneId -> "en tu zona"
            proximity >= 0.9 -> "cerca de tu zona"
            else -> "lejos de tu zona"
        }
        val zoneName = city.zone(s.zoneId)?.name ?: "toda la ciudad"
        return "$scaleTxt · $timeTxt · $nearTxt · $zoneName"
    }

    internal fun haversineKm(a: RadarGeoPoint, b: RadarGeoPoint): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(min(1.0, sqrt(h)))
    }
}
