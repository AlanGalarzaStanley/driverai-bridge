package ar.driverai.bridge.intel

/** Un hecho concreto del día (evento, vuelo, paro, lluvia...) traducido a qué hacer y cuándo. */
data class PlanItem(
    val signal: DemandSignal,
    /** "Estadio · Zona", "Zona" o "Toda la ciudad". */
    val placeName: String,
    /** Fin del evento; null si el hecho no tiene un fin que importe. */
    val endAt: Long?,
    /** true si el horario de fin no vino de la fuente sino de la duración típica del tipo de evento. */
    val endEstimated: Boolean,
    /** true si el fin lo informó una IA externa (es una estimación de ella, no un dato oficial). */
    val endFromAi: Boolean,
    /** Desde cuándo conviene estar posicionado. */
    val positionFrom: Long,
    val impactTo: Long,
    /** Franja de mayor índice dentro de la ventana de impacto (en la zona del hecho, o la mejor de la ciudad). */
    val peak: ZoneWindow?,
    /** Otras zonas que también están altas a la hora del pico. */
    val alsoRising: List<ZoneWindow>,
    val citywide: Boolean,
)

sealed interface PlanEntry {
    val from: Long

    data class Event(val item: PlanItem) : PlanEntry {
        override val from: Long get() = item.positionFrom
    }

    /** Tiempo libre entre hechos: dónde conviene estar según el patrón y el historial. */
    data class Gap(override val from: Long, val to: Long, val best: ZoneWindow?) : PlanEntry
}

/**
 * Arma el esquema del día a partir del pronóstico del radar. No inventa nada: cada bloque sale de una señal
 * con fuente y de los índices ya calculados; lo que no se puede saber (calle exacta, tiempo de traslado)
 * no se afirma.
 */
object DayPlanner {
    const val MIN_GAP_MS = 60 * 60_000L
    const val MAX_EVENTS = 12
    private const val MINUTE = 60_000L

    fun build(forecast: RadarForecast, city: CityPack, now: Long): List<PlanEntry> {
        val items = dedupe(
            forecast.signalsUsed
                .filter { it.kind != SignalKind.FERIADO }
                .filter { DemandRadar.impactWindow(it).second >= now },
        ).map { toItem(it, forecast, city) }
            .sortedBy { it.positionFrom }
            .take(MAX_EVENTS)

        val out = mutableListOf<PlanEntry>()
        var coveredUntil = now
        for (item in items) {
            val gapFrom = maxOf(coveredUntil, now)
            if (item.positionFrom - gapFrom >= MIN_GAP_MS) {
                out += PlanEntry.Gap(gapFrom, item.positionFrom, bestAt(forecast, (gapFrom + item.positionFrom) / 2))
            }
            out += PlanEntry.Event(item)
            coveredUntil = maxOf(coveredUntil, item.impactTo)
        }
        return out
    }

    private fun dedupe(signals: List<DemandSignal>): List<DemandSignal> =
        signals.groupBy { Triple(it.kind, it.venueId ?: it.zoneId, it.startAt / (30 * MINUTE)) }
            .values.mapNotNull { group -> group.maxByOrNull { it.confidence } }

    private fun bestAt(f: RadarForecast, time: Long): ZoneWindow? {
        val slot = f.slotStarts().lastOrNull { it <= time } ?: return null
        val w = f.ranking(slot).firstOrNull() ?: return null
        return if (time < w.slotEnd) w else null
    }

    private fun toItem(s: DemandSignal, f: RadarForecast, city: CityPack): PlanItem {
        val (from, to) = DemandRadar.impactWindow(s)
        val venue = city.venue(s.venueId)
        val zone = city.zone(s.zoneId ?: venue?.zoneId)
        val place = when {
            venue != null && zone != null -> "${venue.name} · ${zone.name}"
            venue != null -> venue.name
            zone != null -> zone.name
            else -> "Toda la ciudad"
        }
        val isEvent = s.kind == SignalKind.EVENTO_DEPORTIVO || s.kind == SignalKind.EVENTO_SHOW
        val end = if (isEvent) s.endAt ?: (s.startAt + DemandRadar.typicalDurationMin(s.kind) * MINUTE) else s.endAt
        val candidates = f.windows.filter { w ->
            w.slotEnd > from && w.slotStart <= to && (zone == null || w.zoneId == zone.id)
        }
        val peak = candidates.maxWithOrNull(compareBy<ZoneWindow> { it.index }.thenBy { -it.slotStart })
        val also = peak?.let { p ->
            f.ranking(p.slotStart).filter { it.zoneId != p.zoneId && it.index >= 45 }.take(2)
        }.orEmpty()
        return PlanItem(
            signal = s,
            placeName = place,
            endAt = end,
            endEstimated = isEvent && s.endAt == null,
            endFromAi = end != null && s.endAt != null && s.origin == SignalOrigin.IA_EXTERNA,
            positionFrom = from,
            impactTo = to,
            peak = peak,
            alsoRising = also,
            citywide = zone == null,
        )
    }
}

/** Textos del plan, separados de la pantalla para poder probarlos. Español rioplatense, cortos. */
object PlanText {
    fun title(i: PlanItem): String = "${i.signal.kind.label}: ${i.signal.title}"

    fun where(i: PlanItem): String = "Dónde: ${i.placeName}"

    fun timing(i: PlanItem, fmt: (Long) -> String): String {
        val end = i.endAt
        return when {
            end != null && i.endEstimated -> "Termina ~${fmt(end)} (horario estimado)"
            end != null && i.endFromAi -> "Termina ~${fmt(end)} (según informe IA)"
            end != null -> "Termina ${fmt(end)}"
            else -> "Desde ${fmt(i.signal.startAt)}"
        }
    }

    fun action(i: PlanItem, fmt: (Long) -> String): String = buildString {
        append("Estar posicionado desde ${fmt(i.positionFrom)}. ")
        val p = i.peak
        if (p != null) {
            append("Pico ${fmt(p.slotStart)}–${fmt(p.slotEnd)}: demanda ${p.level.label.lowercase()} (${p.index}).")
            if (i.citywide) append(" Mejor zona: ${p.zoneName}.")
        } else {
            append("Sin pronóstico de pico para esa hora.")
        }
        append(" Efecto hasta ~${fmt(i.impactTo)}.")
    }

    fun also(i: PlanItem): String? =
        i.alsoRising.takeIf { it.isNotEmpty() }?.joinToString(prefix = "A esa hora también sube: ", separator = ", ") { "${it.zoneName} (${it.index})" }

    fun confidence(i: PlanItem): String {
        val c = i.signal.confidence
        val label = when {
            c >= 0.65 -> "confianza alta"
            c >= 0.45 -> "confianza media"
            else -> "confianza baja"
        }
        return "$label · fuente: ${i.signal.sourceName}"
    }

    fun gap(g: PlanEntry.Gap, fmt: (Long) -> String): String {
        val best = g.best
        return if (best != null) {
            "Entre ${fmt(g.from)} y ${fmt(g.to)}: mejor zona ${best.zoneName} (${best.level.label.lowercase()}, ${best.index})."
        } else {
            "Entre ${fmt(g.from)} y ${fmt(g.to)}: sin pronóstico para esa franja."
        }
    }
}
