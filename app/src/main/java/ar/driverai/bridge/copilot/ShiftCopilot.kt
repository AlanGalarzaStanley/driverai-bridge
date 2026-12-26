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
    SIN_REFERENCIA("¿DÓNDE ESTÁS?"),
    POCA_EVIDENCIA("SEGUÍ DONDE ESTÁS"),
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
    /** true si pesó el pulso observado (ofertas que llegaron de verdad al teléfono en este turno). */
    val observed: Boolean = false,
    /** true si pesó tu historial en esa zona y franja. */
    val personal: Boolean = false,
) {
    /** Clave estable para detectar un cambio de recomendación (alertas y bitácora). */
    val key: String get() = "${action.name}:${targetZoneId ?: "-"}"
}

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
    /** Peso del pulso observado sobre la zona actual: entra trabajo (+25 %) o lleva un rato seco (−30 %). */
    const val HOT_MULT = 1.25
    const val DRY_MULT = 0.7
    const val DRY_MIN_CONFIDENCE = 0.35
    const val OBSERVED_CONFIDENCE = 0.7
    const val ROAD_FACTOR = 1.35
    private const val MINUTE = 60_000L

    fun build(
        forecast: RadarForecast,
        city: CityPack,
        currentZoneId: String?,
        now: Long,
        costPerKm: Double? = null,
        referenceGrossPerHour: Double? = null,
        pulse: OfferPulse? = null,
        learning: Map<String, ZoneLearning> = emptyMap(),
        fmt: (Long) -> String,
    ): ShiftBrief {
        val tz = runCatching { ZoneId.of(city.timeZone) }.getOrDefault(ZoneId.of("America/Argentina/Buenos_Aires"))
        val current = city.zone(currentZoneId)
        val bestNow = rankingAt(forecast, now)
        val move = decide(forecast, city, current?.id, current?.name, now, tz, costPerKm, referenceGrossPerHour, bestNow, pulse, learning, fmt)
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
        pulse: OfferPulse?,
        learning: Map<String, ZoneLearning>,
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
                    "Elegí dónde estás para que calcule si conviene el traslado y aprenda de tus ofertas.",
                ),
                targetZoneId = top.zoneId, targetZoneName = top.zoneName,
                confidence = top.confidence, concrete = isConcrete(top),
            )
        }
        val factor = learningFactors(learning)
        val fCur = factor[curId] ?: 1.0
        val pulseMult = when {
            pulse == null -> 1.0
            pulse.hot -> HOT_MULT
            pulse.dry -> DRY_MULT
            else -> 1.0
        }
        val pulseLine = pulse?.let { pulseText(it, curName, now) }
        val curLearn = learning[curId]?.let { learningText(it, curName) }
        val dry = pulse?.dry == true
        val minAdvantage = if (dry) MIN_INDEX_ADVANTAGE / 2 else MIN_INDEX_ADVANTAGE
        val minConfidence = if (dry) DRY_MIN_CONFIDENCE else MIN_CONFIDENCE

        val horizonEnd = now + HORIZON_MIN * MINUTE
        val stay = opportunity(f, curId, now, horizonEnd)
        val stayIdx = (stay?.first ?: 0.0) * fCur * pulseMult
        val stayConf = stay?.second ?: 0.0
        val stayScore = stayIdx * HORIZON_MIN

        // 1) ¿Conviene moverse ya? Oportunidad × minutos productivos (sin viaje vacío ni costo del traslado).
        data class Cand(val w: ZoneWindow, val t: TravelEstimate, val score: Double, val idx: Double, val conf: Double)
        val cands = city.zones.asSequence().filter { it.id != curId }.mapNotNull { z ->
            val t = travel(curId, z.id, now, tz, costPerKm) ?: return@mapNotNull null
            if (t.minutes >= HORIZON_MIN - 15) return@mapNotNull null
            val opp = opportunity(f, z.id, now + t.minutes * MINUTE, horizonEnd) ?: return@mapNotNull null
            val costMin = costMinutes(t.costArs, refGph)
            val productive = (HORIZON_MIN - t.minutes - costMin).coerceAtLeast(0.0)
            val w = bestNow.firstOrNull { it.zoneId == z.id } ?: f.at(z.id, now) ?: return@mapNotNull null
            val idx = opp.first * (factor[z.id] ?: 1.0)
            Cand(w, t, idx * productive, idx, opp.second)
        }.toList()
        val best = cands.maxByOrNull { it.score }
        // El pulso observado manda: si está entrando trabajo (o hay dinámica), no se recomienda irse.
        val hotNow = pulse?.hot == true
        if (!hotNow && best != null && stayScore > 0) {
            val gain = best.score / stayScore - 1.0
            val conf = minOf(best.conf, stayConf)
            if (gain >= MIN_NET_GAIN && best.idx - stayIdx >= minAdvantage && conf >= minConfidence) {
                val arrive = now + best.t.minutes * MINUTE
                return ShiftMove(
                    ShiftAction.MOVERSE, "Movete a ${best.w.zoneName}",
                    listOfNotNull(
                        pulseLine.takeIf { dry },
                        reasonOf(best.w),
                        learning[best.w.zoneId]?.let { learningText(it, best.w.zoneName) },
                        travelText(best.t),
                        "Índice de oportunidad ~${pct(gain)} % mayor que quedarte en $curName en los próximos ${HORIZON_MIN} min, ya descontado el viaje vacío. No es ganancia asegurada.",
                    ).take(4),
                    targetZoneId = best.w.zoneId, targetZoneName = best.w.zoneName,
                    arriveAt = arrive, travel = best.t, netGainPct = pct(gain), confidence = conf,
                    concrete = isConcrete(best.w), observed = dry, personal = learning.containsKey(best.w.zoneId),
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
        var peakNote: String? = null
        if (prepare != null && hotNow && prepare.first.zoneId != curId &&
            prepare.first.slotStart - ((prepare.second?.minutes ?: 0) + BUFFER_MIN) * MINUTE <= now
        ) {
            peakNote = "A las ${fmt(prepare.first.slotStart)} hay pico en ${prepare.first.zoneName}; con trabajo entrando acá, no conviene salir ahora."
        } else if (prepare != null) {
            val (p, t, _) = prepare
            val leave = p.slotStart - ((t?.minutes ?: 0) + BUFFER_MIN) * MINUTE
            val stayLine = pulseLine ?: stayLine(curName, stay?.first ?: 0.0)
            if (p.zoneId == curId) {
                return ShiftMove(
                    ShiftAction.PREPARARSE, "Quedate en $curName: se viene un pico a las ${fmt(p.slotStart)}",
                    listOfNotNull(reasonOf(p), stayLine),
                    targetZoneId = p.zoneId, targetZoneName = p.zoneName, leaveAt = null, arriveAt = p.slotStart,
                    confidence = p.confidence, concrete = true, observed = pulseLine != null,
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
                travel = t, confidence = p.confidence, concrete = true, observed = pulseLine != null,
            )
        }

        // 3) Quedarse. El pulso observado manda sobre el patrón: si está entrando trabajo, no te muevas.
        val curWin = f.at(curId, now)
        if (pulse?.hot == true) {
            return ShiftMove(
                ShiftAction.QUEDARSE,
                when {
                    pulse.visibleSurge != null -> "Quedate en $curName: hay dinámica cerca tuyo"
                    pulse.extraOnOffers && !pulse.ritmo -> "Quedate en $curName: están pagando extra"
                    else -> "Quedate en $curName: está entrando trabajo"
                },
                listOfNotNull(pulseLine, peakNote, curLearn, best?.let { "Moverte a ${it.w.zoneName} no compensa el viaje vacío con este ritmo." }).take(3),
                targetZoneId = curId, targetZoneName = curName,
                confidence = maxOf(curWin?.confidence ?: 0.0, OBSERVED_CONFIDENCE), observed = true, personal = curLearn != null,
            )
        }
        val anyConcrete = bestNow.any(::isConcrete)
        if (!anyConcrete && (curWin?.confidence ?: 0.0) < MIN_CONFIDENCE) {
            return ShiftMove(
                ShiftAction.POCA_EVIDENCIA, "Sin señal fuerte: trabajá donde estás",
                listOfNotNull(
                    pulseLine,
                    "Ninguna señal de esta franja justifica gastar en un traslado vacío.",
                    best?.let { "Si querés comparar: ${it.w.zoneName} (${it.w.index}) contra $curName (${curWin?.index ?: "-"})." },
                ).take(3),
                targetZoneId = curId, targetZoneName = curName, confidence = curWin?.confidence ?: 0.0,
                observed = pulseLine != null,
            )
        }
        val why = when {
            best == null -> "No hay otra zona cercana con pronóstico comparable."
            best.idx - stayIdx < minAdvantage -> "Ninguna zona cercana está claramente mejor (${best.w.zoneName}: ${best.w.index})."
            else -> "${best.w.zoneName} está más alta, pero el viaje vacío (${best.t.minutes} min) se come la ventaja."
        }
        return ShiftMove(
            ShiftAction.QUEDARSE, "Quedate en $curName",
            listOfNotNull(pulseLine, curWin?.let(::reasonOf), curLearn, why).take(3),
            targetZoneId = curId, targetZoneName = curName, confidence = curWin?.confidence ?: stayConf,
            concrete = curWin?.let(::isConcrete) ?: false, observed = pulseLine != null, personal = curLearn != null,
        )
    }

    /**
     * Factor por zona según tu historial en esta franja: compara la tasa de ofertas que te convinieron en cada
     * zona contra tu promedio. Acotado a 0,85–1,20 para que corrija el pronóstico sin reemplazarlo.
     */
    fun learningFactors(learning: Map<String, ZoneLearning>): Map<String, Double> {
        // Con una sola zona no hay contra qué comparar: no se corrige nada (evita que la zona conocida quede «pegajosa»).
        if (learning.size < 2) return emptyMap()
        val total = learning.values.sumOf { it.samples }
        if (total <= 0) return emptyMap()
        val overall = learning.values.sumOf { it.convieneRate * it.samples } / total
        return learning.mapValues { (_, l) -> (1.0 + (l.convieneRate - overall) * 0.8).coerceIn(0.85, 1.2) }
    }

    private fun pulseText(p: OfferPulse, zone: String?, now: Long): String? {
        val z = zone ?: "tu zona"
        val surge = p.visibleSurge?.let { s ->
            val h = s.headline(::arsShort) ?: return@let null
            val app = s.platform?.let { platformLabel(it) } ?: "La app de viajes"
            "Observado: $app marca dinámica de hasta $h en tu pantalla (hace ${s.minutesAgo(now)} min). " +
                "DriverAI no ve en qué punto del mapa: si no estás dentro del área marcada, acercate."
        }
        val extra = if (p.extraOnOffers) "Observado: ${p.withExtra} de ${p.offers} ofertas en ${p.windowMin} min traían extra incluido" +
            (p.maxExtraArs?.let { " (hasta +${arsShort(it)})" } ?: "") + ": la plataforma está pagando más en $z." else null
        return when {
            surge != null -> surge
            extra != null -> extra
            p.ritmo -> "Observado: ${p.offers} ofertas en ${p.windowMin} min en $z (${p.convienen} te convienen)."
            p.dry -> "Observado: llevás ${p.minutesSinceLast} min sin ofertas en $z."
            p.offers > 0 -> "Observado: ${p.offers} ofertas en ${p.windowMin} min (${p.convienen} te convienen)."
            else -> null
        }
    }

    private fun platformLabel(name: String): String =
        runCatching { ar.driverai.bridge.engine.RidePlatform.valueOf(name).label }.getOrDefault(name)

    private fun arsShort(v: Double): String = "$" + String.format(java.util.Locale.US, "%,.0f", v).replace(',', '.')

    private fun learningText(l: ZoneLearning, zone: String?): String =
        "Tu historial a esta hora en ${zone ?: "esa zona"}: el ${(l.convieneRate * 100).roundToInt()} % de ${l.samples} ofertas pasó tus umbrales" +
            (l.avgGrossPerHour?.let { " · ${"$"}${String.format(java.util.Locale.US, "%,.0f", it).replace(',', '.')}/h estimado de esas ofertas" } ?: "") + "."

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
        curName?.let { "Mientras tanto, seguí atento a las ofertas en $it (índice ${idx.roundToInt()})." }

    private fun travelText(t: TravelEstimate): String = buildString {
        append("Traslado ≈ ${t.minutes} min (${String.format(java.util.Locale.US, "%.1f", t.km).replace('.', ',')} km")
        t.costArs?.let { append(", ≈ \$${String.format(java.util.Locale.US, "%,.0f", it).replace(',', '.')} de costo") }
        append(", estimado)")
    }

    private fun pct(g: Double): Int = (g * 100).roundToInt()
}
