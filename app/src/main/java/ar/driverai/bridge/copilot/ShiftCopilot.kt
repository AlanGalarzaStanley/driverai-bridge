package ar.driverai.bridge.copilot

import ar.driverai.bridge.intel.CityPack
import ar.driverai.bridge.intel.DayPlanner
import ar.driverai.bridge.intel.PlanEntry
import ar.driverai.bridge.intel.RadarForecast
import ar.driverai.bridge.intel.RadarMapGeo
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.ZoneWindow
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Qué le propone el copiloto al conductor en este momento. */
enum class ShiftAction(val label: String) {
    QUEDARSE("QUEDATE"),
    MOVERSE("MOVETE"),
    PREPARARSE("PREPARATE"),
    SIN_REFERENCIA("ELEGÍ TU ZONA"),
    POCA_EVIDENCIA("SIN SEÑAL FUERTE"),
}

/** Traslado estimado entre centros de zona. Es aproximado: no es navegación ni tránsito en vivo. */
data class TravelEstimate(val km: Double, val minutes: Int, val costArs: Double?)

data class ShiftMove(
    val action: ShiftAction,
    /** Frase principal, p. ej. "Movete a Palermo". */
    val title: String,
    /** Hasta tres motivos cortos, en lenguaje de conductor. */
    val reasons: List<String>,
    val targetZoneId: String? = null,
    val targetZoneName: String? = null,
    /** Cuándo salir (PREPARARSE) o null si es ahora. */
    val leaveAt: Long? = null,
    val arriveAt: Long? = null,
    val travel: TravelEstimate? = null,
    /** Ventaja de oportunidad relativa neta del traslado, en %. No es ganancia en pesos. */
    val netGainPct: Int? = null,
    val confidence: Double = 0.0,
    /** true si la recomendación se apoya en un hecho concreto (evento, vuelo, paro, lluvia, informe IA). */
    val concrete: Boolean = false,
)

/** Momento próximo del turno (absorbe el antiguo Plan del día). */
data class ShiftMoment(
    val at: Long,
    val until: Long?,
    val zoneName: String,
    val title: String,
    val detail: String,
    val confidence: Double,
    val concrete: Boolean,
)

data class ShiftBrief(
    val generatedAt: Long,
    val currentZoneId: String?,
    val currentZoneName: String?,
    val move: ShiftMove,
    val moments: List<ShiftMoment>,
    val bestNow: List<ZoneWindow>,
)

/**
 * Copiloto de turno: une Radar y Plan del día en una sola recomendación accionable.
 *
 * Decide por eficiencia: compara la oportunidad relativa de quedarse en la zona actual contra la de
 * moverse a otra, descontando el tiempo de viaje vacío y, si hay costo por km y un $/h de referencia,
 * el costo del traslado convertido en minutos. El índice es relativo (0–100); la ventaja que devuelve
 * no es ganancia en pesos ni cantidad de viajes. Puro: sin red, GPS ni pantalla.
 */
object ShiftCopilot {
    const val HORIZON_MIN = 90
    const val MIN_NET_GAIN = 0.15
    const val MIN_INDEX_ADVANTAGE = 8
    const val MIN_CONFIDENCE = 0.45
    const val PREPARE_LOOKAHEAD_MIN = 240
    const val PREPARE_MIN_INDEX = 55
    const val BUFFER_MIN = 10
    const val MAX_PREPARE_TRAVEL_MIN = 60
    const val ROAD_FACTOR = 1.35
    private const val MINUTE = 60_000L

    fun build(
        forecast: RadarForecast,
        city: CityPack,
        currentZoneId: String?,
        now: Long,
        costPerKm: Double? = null,
        referenceGrossPerHour: Double? = null,
        fmt: (Long) -> String,
    ): ShiftBrief {
        val tz = runCatching { ZoneId.of(city.timeZone) }.getOrDefault(ZoneId.of("America/Argentina/Buenos_Aires"))
        val current = city.zone(currentZoneId)
        val bestNow = rankingAt(forecast, now)
        val move = decide(forecast, city, current?.id, current?.name, now, tz, costPerKm, referenceGrossPerHour, bestNow, fmt)
        return ShiftBrief(
            generatedAt = now,
            currentZoneId = current?.id,
            currentZoneName = current?.name,
            move = move,
            moments = moments(forecast, city, now, fmt),
            bestNow = bestNow.take(3),
        )
    }

    // ---------- decisión ----------

    private fun decide(
        f: RadarForecast,
        city: CityPack,
        curId: String?,
        curName: String?,
        now: Long,
        tz: ZoneId,
        costPerKm: Double?,
        refGph: Double?,
        bestNow: List<ZoneWindow>,
        fmt: (Long) -> String,
    ): ShiftMove {
        val top = bestNow.firstOrNull() ?: return ShiftMove(
            ShiftAction.POCA_EVIDENCIA, "Todavía no hay pronóstico",
            listOf("El radar está calculando. Mientras tanto, decidí con la tarjeta de cada oferta."),
        )
        if (curId == null) {
            return ShiftMove(
                ShiftAction.SIN_REFERENCIA, "Mejor zona ahora: ${top.zoneName}",
                listOfNotNull(
                    reasonOf(top),
                    "Elegí dónde estás para que calcule si conviene el traslado.",
                ),
                targetZoneId = top.zoneId, targetZoneName = top.zoneName,
                confidence = top.confidence, concrete = isConcrete(top),
            )
        }
        val horizonEnd = now + HORIZON_MIN * MINUTE
        val stay = opportunity(f, curId, now, horizonEnd)
        val stayScore = (stay?.first ?: 0.0) * HORIZON_MIN

        // 1) ¿Conviene moverse ya?
        data class Cand(val w: ZoneWindow, val t: TravelEstimate, val score: Double, val idx: Double, val conf: Double)
        val cands = city.zones.asSequence().filter { it.id != curId }.mapNotNull { z ->
            val t = travel(curId, z.id, now, tz, costPerKm) ?: return@mapNotNull null
            if (t.minutes >= HORIZON_MIN - 15) return@mapNotNull null
            val opp = opportunity(f, z.id, now + t.minutes * MINUTE, horizonEnd) ?: return@mapNotNull null
            val costMin = costMinutes(t.costArs, refGph)
            val productive = (HORIZON_MIN - t.minutes - costMin).coerceAtLeast(0.0)
            val w = bestNow.firstOrNull { it.zoneId == z.id } ?: f.at(z.id, now) ?: return@mapNotNull null
            Cand(w, t, opp.first * productive, opp.first, opp.second)
        }.toList()
        val best = cands.maxByOrNull { it.score }
        val stayIdx = stay?.first ?: 0.0
        val stayConf = stay?.second ?: 0.0
        if (best != null && stayScore > 0) {
            val gain = best.score / stayScore - 1.0
            val conf = minOf(best.conf, stayConf)
            if (gain >= MIN_NET_GAIN && best.idx - stayIdx >= MIN_INDEX_ADVANTAGE && conf >= MIN_CONFIDENCE) {
                val arrive = now + best.t.minutes * MINUTE
                return ShiftMove(
                    ShiftAction.MOVERSE, "Movete a ${best.w.zoneName}",
                    listOfNotNull(
                        reasonOf(best.w),
                        travelText(best.t),
                        "Aun descontando el viaje vacío, rinde +${pct(gain)}% de oportunidad que quedarte en $curName (próx. ${HORIZON_MIN} min).",
                    ),
                    targetZoneId = best.w.zoneId, targetZoneName = best.w.zoneName,
                    arriveAt = arrive, travel = best.t, netGainPct = pct(gain), confidence = conf,
                    concrete = isConcrete(best.w),
                )
            }
        }

        // 2) ¿Hay un pico concreto más adelante para el que haya que salir a tiempo?
        val prepare = f.upcomingPeaks(PREPARE_MIN_INDEX).asSequence()
            .filter { it.slotStart > now + 15 * MINUTE && it.slotStart <= now + PREPARE_LOOKAHEAD_MIN * MINUTE }
            .filter { it.confidence >= MIN_CONFIDENCE }
            .mapNotNull { p ->
                val curThen = f.at(curId, p.slotStart)?.index ?: 0
                if (p.zoneId != curId && p.index - curThen < MIN_INDEX_ADVANTAGE) return@mapNotNull null
                // Tiene que ser un pico que se viene (sube contra ahora), no una zona que ya está alta.
                val zoneNow = f.at(p.zoneId, now)?.index ?: 0
                if (p.index - zoneNow < MIN_INDEX_ADVANTAGE) return@mapNotNull null
                val t = if (p.zoneId == curId) null else travel(curId, p.zoneId, p.slotStart, tz, costPerKm)
                if (p.zoneId != curId && (t == null || t.minutes > MAX_PREPARE_TRAVEL_MIN)) return@mapNotNull null
                Triple(p, t, p.index * p.confidence)
            }
            .maxByOrNull { it.third }
        if (prepare != null) {
            val (p, t, _) = prepare
            val leave = p.slotStart - ((t?.minutes ?: 0) + BUFFER_MIN) * MINUTE
            val stayLine = stayLine(curName, stayIdx)
            if (p.zoneId == curId) {
                return ShiftMove(
                    ShiftAction.PREPARARSE, "Quedate en $curName: se viene un pico a las ${fmt(p.slotStart)}",
                    listOfNotNull(reasonOf(p), stayLine),
                    targetZoneId = p.zoneId, targetZoneName = p.zoneName, leaveAt = null, arriveAt = p.slotStart,
                    confidence = p.confidence, concrete = true,
                )
            }
            return if (leave <= now) ShiftMove(
                ShiftAction.MOVERSE, "Salí ya hacia ${p.zoneName}",
                listOfNotNull(reasonOf(p), t?.let(::travelText), "Para llegar antes del pico de las ${fmt(p.slotStart)} hay que salir ahora."),
                targetZoneId = p.zoneId, targetZoneName = p.zoneName, arriveAt = now + (t?.minutes ?: 0) * MINUTE,
                travel = t, confidence = p.confidence, concrete = true,
            ) else ShiftMove(
                ShiftAction.PREPARARSE, "Quedate en $curName. A las ${fmt(leave)} salí a ${p.zoneName}",
                listOfNotNull(reasonOf(p), t?.let(::travelText), stayLine),
                targetZoneId = p.zoneId, targetZoneName = p.zoneName, leaveAt = leave, arriveAt = p.slotStart,
                travel = t, confidence = p.confidence, concrete = true,
            )
        }

        // 3) Quedarse, con o sin evidencia fuerte.
        val curWin = f.at(curId, now)
        val anyConcrete = bestNow.any(::isConcrete)
        if (!anyConcrete && (curWin?.confidence ?: 0.0) < MIN_CONFIDENCE) {
            return ShiftMove(
                ShiftAction.POCA_EVIDENCIA, "Sin señal fuerte: trabajá donde estás",
                listOfNotNull(
                    "No hay eventos ni señales que justifiquen gastar en un traslado vacío.",
                    best?.let { "Si querés comparar: ${it.w.zoneName} (${it.w.index}) contra $curName (${curWin?.index ?: "-"})." },
                ),
                targetZoneId = curId, targetZoneName = curName, confidence = curWin?.confidence ?: 0.0,
            )
        }
        val why = when {
            best == null -> "No hay otra zona cercana con pronóstico comparable."
            best.idx - stayIdx < MIN_INDEX_ADVANTAGE -> "Ninguna zona cercana está claramente mejor (${best.w.zoneName}: ${best.w.index})."
            else -> "${best.w.zoneName} está más alta, pero el viaje vacío (${best.t.minutes} min) se come la ventaja."
        }
        return ShiftMove(
            ShiftAction.QUEDARSE, "Quedate en $curName",
            listOfNotNull(curWin?.let(::reasonOf), why),
            targetZoneId = curId, targetZoneName = curName, confidence = curWin?.confidence ?: stayConf,
            concrete = curWin?.let(::isConcrete) ?: false,
        )
    }

    // ---------- próximos momentos ----------

    private fun moments(f: RadarForecast, city: CityPack, now: Long, fmt: (Long) -> String): List<ShiftMoment> =
        DayPlanner.build(f, city, now).mapNotNull { e ->
            when (e) {
                is PlanEntry.Event -> {
                    val i = e.item
                    ShiftMoment(
                        at = i.positionFrom, until = i.impactTo,
                        zoneName = i.peak?.takeIf { i.citywide }?.zoneName ?: i.placeName,
                        title = "${i.signal.kind.label}: ${i.signal.title}",
                        detail = buildString {
                            append("Estar desde ${fmt(i.positionFrom)}")
                            i.peak?.let { append(" · pico ${fmt(it.slotStart)} (${it.index})") }
                            i.endAt?.let { append(if (i.endEstimated) " · termina ~${fmt(it)} (estimado)" else " · termina ${fmt(it)}") }
                            append(" · fuente: ${i.signal.sourceName}")
                        },
                        confidence = i.signal.confidence, concrete = true,
                    )
                }
                is PlanEntry.Gap -> e.best?.let { b ->
                    ShiftMoment(
                        at = e.from, until = e.to, zoneName = b.zoneName,
                        title = "Hueco sin eventos",
                        detail = "Mejor zona por patrón e historial: ${b.zoneName} (${b.index}).",
                        confidence = b.confidence, concrete = false,
                    )
                }
            }
        }.take(6)

    // ---------- piezas ----------

    /** Promedio de índice y confianza de la zona en [from, to), ponderado por solapamiento. */
    fun opportunity(f: RadarForecast, zoneId: String, from: Long, to: Long): Pair<Double, Double>? {
        if (to <= from) return null
        var w = 0.0; var idx = 0.0; var conf = 0.0
        f.windows.forEach { z ->
            if (z.zoneId != zoneId) return@forEach
            val ov = (minOf(z.slotEnd, to) - maxOf(z.slotStart, from)).toDouble()
            if (ov <= 0) return@forEach
            w += ov; idx += z.index * ov; conf += z.confidence * ov
        }
        return if (w <= 0) null else idx / w to conf / w
    }

    fun travel(fromZoneId: String, toZoneId: String, at: Long, tz: ZoneId, costPerKm: Double?): TravelEstimate? {
        val a = RadarMapGeo.zonePoint(fromZoneId) ?: return null
        val b = RadarMapGeo.zonePoint(toZoneId) ?: return null
        val km = haversineKm(a.lat, a.lon, b.lat, b.lon) * ROAD_FACTOR
        val minutes = (km / speedKmh(at, tz) * 60.0).roundToInt().coerceAtLeast(3)
        val cost = costPerKm?.takeIf { it.isFinite() && it > 0 }?.let { it * km }
        return TravelEstimate(km, minutes, cost)
    }

    /** Velocidad media urbana supuesta (no es tránsito en vivo): hora pico laboral más lenta, noche más rápida. */
    fun speedKmh(at: Long, tz: ZoneId): Double {
        val t = Instant.ofEpochMilli(at).atZone(tz)
        val h = t.hour
        val weekday = t.dayOfWeek != DayOfWeek.SATURDAY && t.dayOfWeek != DayOfWeek.SUNDAY
        return when {
            h >= 23 || h < 6 -> 32.0
            weekday && (h in 7..9 || h in 17..19) -> 18.0
            else -> 24.0
        }
    }

    private fun costMinutes(cost: Double?, refGph: Double?): Double =
        if (cost != null && refGph != null && refGph > 0) cost / (refGph / 60.0) else 0.0

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    private fun rankingAt(f: RadarForecast, now: Long): List<ZoneWindow> {
        val slot = f.slotStarts().lastOrNull { it <= now } ?: f.slotStarts().firstOrNull() ?: return emptyList()
        return f.ranking(slot)
    }

    fun isConcrete(w: ZoneWindow): Boolean =
        w.contributions.any { it.origin != SignalOrigin.PATRON_GENERAL && it.points >= 10 }

    private fun reasonOf(w: ZoneWindow): String? {
        val r = w.topReason ?: return null
        return if (isConcrete(w)) "${r.label} (${w.zoneName}, índice ${w.index})" else "Patrón de la hora en ${w.zoneName} (índice ${w.index})"
    }

    private fun stayLine(curName: String?, idx: Double): String? =
        curName?.let { "Mientras tanto, seguí tomando viajes en $it (índice ${idx.roundToInt()})." }

    private fun travelText(t: TravelEstimate): String = buildString {
        append("Traslado ≈ ${t.minutes} min (${String.format(java.util.Locale.US, "%.1f", t.km).replace('.', ',')} km")
        t.costArs?.let { append(", ≈ \$${String.format(java.util.Locale.US, "%,.0f", it).replace(',', '.')} de costo") }
        append(", estimado)")
    }

    private fun pct(g: Double): Int = (g * 100).roundToInt()
}
