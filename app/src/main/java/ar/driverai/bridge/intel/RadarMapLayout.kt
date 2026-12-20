package ar.driverai.bridge.intel

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Diseño puro (sin Android) del mapa esquemático del Radar. El lienzo de Compose solo dibuja lo que
 * calcula este módulo, y el toque usa exactamente las mismas coordenadas transformadas. Así el
 * mapa se puede probar en JVM: proyección, agua, orden de dibujo, separación de eventos,
 * etiquetas sin solapes y hit-testing.
 */
object RadarMapLayout {
    const val MIN_TOUCH_DP = 26f
    const val MIN_EVENT_SEPARATION_DP = 14f
    const val MAX_ZONE_LABELS = 6
    const val PINNED_INSET_DP = 18f

    /** Corrección de longitud por latitud media del encuadre núcleo (proyección equirectangular). */
    private val lonScale = cos(Math.toRadians((RadarMapGeo.CORE_NORTH + RadarMapGeo.CORE_SOUTH) / 2))

    data class Frame(val width: Float, val height: Float, val dp: Float, val padding: Float = 10f * dp) {
        private val coreW = (RadarMapGeo.CORE_EAST - RadarMapGeo.CORE_WEST) * lonScale
        private val coreH = RadarMapGeo.CORE_NORTH - RadarMapGeo.CORE_SOUTH
        val scale: Double = min((width - 2 * padding) / coreW, (height - 2 * padding) / coreH)
        private val offX = (width - coreW * scale) / 2
        private val offY = (height - coreH * scale) / 2

        fun project(p: RadarGeoPoint): Pt = Pt(
            (offX + (p.lon - RadarMapGeo.CORE_WEST) * lonScale * scale).toFloat(),
            (offY + (RadarMapGeo.CORE_NORTH - p.lat) * scale).toFloat(),
        )

        fun unproject(pt: Pt): RadarGeoPoint = RadarGeoPoint(
            RadarMapGeo.CORE_NORTH - (pt.y - offY) / scale,
            RadarMapGeo.CORE_WEST + (pt.x - offX) / (lonScale * scale),
        )

        fun contains(pt: Pt, margin: Float = 0f): Boolean =
            pt.x >= margin && pt.y >= margin && pt.x <= width - margin && pt.y <= height - margin

        val center: Pt get() = Pt(width / 2, height / 2)
    }

    data class Pt(val x: Float, val y: Float) {
        fun dist(o: Pt): Float = hypot(x - o.x, y - o.y)
    }

    data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun intersects(o: Rect): Boolean = left < o.right && o.left < right && top < o.bottom && o.top < bottom
        fun intersectsCircle(c: Pt, r: Float): Boolean {
            val nx = c.x.coerceIn(left, right); val ny = c.y.coerceIn(top, bottom)
            return hypot(c.x - nx, c.y - ny) < r
        }
        fun inside(w: Float, h: Float, m: Float = 0f): Boolean = left >= m && top >= m && right <= w - m && bottom <= h - m
        val width get() = right - left
        val height get() = bottom - top
    }

    enum class Placement { EXACTA, APROXIMADA_ZONA }

    data class ZoneMark(
        val window: ZoneWindow,
        val pos: Pt,
        val dotRadius: Float,
        val haloRadius: Float,
        /** Zona fuera del encuadre núcleo: se dibuja en el borde con flecha de dirección. */
        val pinned: Boolean,
        val arrow: String,
        val isDriverZone: Boolean,
    )

    data class EventMark(
        val signal: DemandSignal,
        val pos: Pt,
        val anchor: Pt,
        val size: Float,
        val placement: Placement,
        val pinned: Boolean,
        val arrow: String,
    )

    data class Label(val text: String, val rect: Rect, val anchor: Pt, val leader: Boolean, val kind: LabelKind, val key: String)
    enum class LabelKind { SELECCIONADO, TU_ZONA, EVENTO, ZONA, BORDE }

    sealed interface Hit {
        data class Zone(val zoneId: String) : Hit
        data class Event(val signalId: String) : Hit
    }

    data class Layout(
        val frame: Frame,
        /** En orden de dibujo: de menor a mayor índice. */
        val zones: List<ZoneMark>,
        /** Se dibujan después de las zonas. */
        val events: List<EventMark>,
        val labels: List<Label>,
        val unmapped: List<DemandSignal>,
        val cityWide: List<DemandSignal>,
        val water: List<Pt>,
        val coast: List<Pt>,
        val fixedObstacles: List<Rect>,
    ) {
        fun hitTest(tap: Pt): Hit? {
            val minR = MIN_TOUCH_DP / 2 * frame.dp
            // Los eventos tienen preferencia: son pequeños y quedan encima de las zonas.
            events.map { it to it.pos.dist(tap) }
                .filter { (e, d) -> d <= max(minR, e.size) }
                .minByOrNull { it.second }
                ?.let { return Hit.Event(it.first.signal.id) }
            zones.map { it to it.pos.dist(tap) }
                .filter { (z, d) -> d <= max(minR, if (z.pinned) minR + 6 * frame.dp else z.haloRadius) }
                .minByOrNull { it.second }
                ?.let { return Hit.Zone(it.first.window.zoneId) }
            return null
        }
    }

    /** Señales que no tienen un lugar físico: no son “sin ubicación”, afectan a toda la ciudad. */
    fun isCityWide(s: DemandSignal): Boolean =
        s.zoneId == null && s.venueId == null &&
            s.kind in setOf(SignalKind.PARO_TRANSPORTE, SignalKind.CLIMA, SignalKind.FERIADO)

    fun arrowFor(from: Pt, to: Pt): String {
        val ang = Math.toDegrees(atan2((from.y - to.y).toDouble(), (to.x - from.x).toDouble())) // 0 = este, 90 = norte
        val a = ((ang % 360) + 360) % 360
        return when {
            a < 22.5 || a >= 337.5 -> "→"
            a < 67.5 -> "↗"
            a < 112.5 -> "↑"
            a < 157.5 -> "↖"
            a < 202.5 -> "←"
            a < 247.5 -> "↙"
            a < 292.5 -> "↓"
            else -> "↘"
        }
    }

    /** Lleva un punto exterior al borde del lienzo siguiendo la dirección desde el centro. */
    fun pinToEdge(frame: Frame, p: Pt): Pt {
        val inset = PINNED_INSET_DP * frame.dp
        val c = frame.center
        val dx = p.x - c.x; val dy = p.y - c.y
        if (abs(dx) < 1e-3 && abs(dy) < 1e-3) return c
        val halfW = frame.width / 2 - inset; val halfH = frame.height / 2 - inset
        val t = min(if (abs(dx) > 1e-3) halfW / abs(dx) else Float.MAX_VALUE, if (abs(dy) > 1e-3) halfH / abs(dy) else Float.MAX_VALUE)
        return Pt(c.x + dx * min(t, 1f), c.y + dy * min(t, 1f))
    }

    fun abbreviate(title: String, maxChars: Int = 16): String {
        val t = title.trim()
        if (t.length <= maxChars) return t
        val cut = t.take(maxChars - 1).trimEnd()
        val sp = cut.lastIndexOf(' ')
        return (if (sp >= maxChars / 2) cut.take(sp) else cut).trimEnd(' ', ',', '·', '-') + "…"
    }

    fun build(
        frame: Frame,
        windows: List<ZoneWindow>,
        activeSignals: List<DemandSignal>,
        city: CityPack,
        driverZoneId: String?,
        selected: Hit?,
        measure: (text: String, sizeDp: Float) -> Float,
    ): Layout {
        val dp = frame.dp
        val c = frame.center
        val zones = windows.mapNotNull { w ->
            val geo = RadarMapGeo.zonePoint(w.zoneId) ?: return@mapNotNull null
            val raw = frame.project(geo)
            val outside = !RadarMapGeo.isInCore(geo) || !frame.contains(raw, PINNED_INSET_DP * dp)
            val pos = if (outside) pinToEdge(frame, raw) else raw
            ZoneMark(
                window = w,
                pos = pos,
                dotRadius = 4.5f * dp,
                haloRadius = (9f + w.index.coerceIn(0, 100) * 0.10f) * dp,
                pinned = outside,
                arrow = if (outside) arrowFor(c, raw) else "",
                isDriverZone = driverZoneId != null && w.zoneId == driverZoneId,
            )
        }.sortedWith(compareBy<ZoneMark> { it.window.index }.thenBy { it.window.zoneId })

        val unmapped = mutableListOf<DemandSignal>()
        val cityWide = mutableListOf<DemandSignal>()
        val rawEvents = mutableListOf<EventMark>()
        activeSignals.sortedBy { it.id }.forEach { s ->
            if (isCityWide(s)) { cityWide += s; return@forEach }
            val zoneId = s.zoneId ?: city.venue(s.venueId)?.zoneId
            val own = RadarMapGeo.ownVenuePoint(s.venueId)
            val geo = own ?: RadarMapGeo.zonePoint(zoneId)
            if (geo == null) { unmapped += s; return@forEach }
            val raw = frame.project(geo)
            val outside = !RadarMapGeo.isInCore(geo) || !frame.contains(raw, PINNED_INSET_DP * dp)
            val anchor = if (outside) pinToEdge(frame, raw) else raw
            rawEvents += EventMark(
                signal = s, pos = anchor, anchor = anchor, size = 7f * dp,
                placement = if (own != null) Placement.EXACTA else Placement.APROXIMADA_ZONA,
                pinned = outside, arrow = if (outside) arrowFor(c, raw) else "",
            )
        }
        val events = separate(frame, rawEvents)

        val waterPts = RadarMapGeo.water.map(frame::project)
        val coastPts = RadarMapGeo.coast.map(frame::project)

        // Obstáculos fijos: rótulo “Mapa esquemático” (abajo a la izquierda) y nombre del río.
        val small = 9f
        val tagText = "Mapa esquemático"
        val tagW = measure(tagText, small) + 10 * dp
        val tagRect = Rect(4 * dp, frame.height - 20 * dp, 4 * dp + tagW, frame.height - 4 * dp)
        val riverPos = riverLabelPos(frame)
        val riverW = measure(RIVER_LABEL, small)
        val riverRect = Rect(riverPos.x - 2 * dp, riverPos.y - 11 * dp, riverPos.x + riverW + 2 * dp, riverPos.y + 3 * dp)
        val fixed = listOf(tagRect, riverRect)

        val labels = placeLabels(frame, zones, events, selected, fixed, measure)
        return Layout(frame, zones, events, labels, unmapped, cityWide, waterPts, coastPts, fixed)
    }

    const val RIVER_LABEL = "Río de la Plata"

    fun riverLabelPos(frame: Frame): Pt {
        // Frente a Núñez/Aeroparque, sobre el agua.
        val p = frame.project(RadarGeoPoint(-34.535, -58.395))
        return Pt(p.x.coerceIn(4 * frame.dp, frame.width - 90 * frame.dp), p.y.coerceIn(14 * frame.dp, frame.height - 30 * frame.dp))
    }

    /** Separa eventos co-ubicados hasta la distancia mínima, sin sacarlos del lienzo. */
    fun separate(frame: Frame, input: List<EventMark>): List<EventMark> {
        if (input.size < 2) return input
        val minSep = (MIN_EVENT_SEPARATION_DP + 2f) * frame.dp
        val margin = PINNED_INSET_DP * frame.dp * 0.6f
        val pos = input.map { it.pos }.toMutableList()
        // Grupos con la misma posición: se reparten en círculo alrededor del ancla.
        val groups = pos.indices.groupBy { i -> pos.indices.first { j -> pos[j].dist(pos[i]) < 0.5f } }
        groups.values.filter { it.size > 1 }.forEach { g ->
            val r = (minSep / (2 * sin(Math.PI / g.size))).toFloat().coerceAtLeast(minSep / 2)
            g.forEachIndexed { k, i ->
                val a = 2 * Math.PI * k / g.size - Math.PI / 2
                pos[i] = Pt(pos[i].x + (r * cos(a)).toFloat(), pos[i].y + (r * sin(a)).toFloat())
            }
        }
        repeat(60) {
            var moved = false
            for (i in pos.indices) for (j in i + 1 until pos.size) {
                val d = pos[i].dist(pos[j])
                if (d < minSep) {
                    moved = true
                    val ux: Float; val uy: Float
                    if (d < 1e-3f) { ux = 1f; uy = 0f } else { ux = (pos[j].x - pos[i].x) / d; uy = (pos[j].y - pos[i].y) / d }
                    val push = (minSep - d) / 2 + 0.5f
                    pos[i] = Pt(pos[i].x - ux * push, pos[i].y - uy * push)
                    pos[j] = Pt(pos[j].x + ux * push, pos[j].y + uy * push)
                }
            }
            for (i in pos.indices) pos[i] = Pt(pos[i].x.coerceIn(margin, frame.width - margin), pos[i].y.coerceIn(margin, frame.height - margin))
            if (!moved) return@repeat
        }
        return input.mapIndexed { i, e -> e.copy(pos = pos[i]) }
    }

    fun zoneLabelText(z: ZoneMark): String = buildString {
        if (z.pinned) append(z.arrow).append(' ')
        append(z.window.zoneName)
        if (z.pinned) append(" ").append(z.window.index)
        if (z.isDriverZone) append(" · tu zona")
    }

    private fun placeLabels(
        frame: Frame,
        zones: List<ZoneMark>,
        events: List<EventMark>,
        selected: Hit?,
        fixed: List<Rect>,
        measure: (String, Float) -> Float,
    ): List<Label> {
        val dp = frame.dp
        val textDp = 10f
        val padX = 5 * dp
        val h = textDp * dp + 8 * dp
        val placed = mutableListOf<Label>()
        val markers: List<Pair<String, Pair<Pt, Float>>> =
            zones.map { "z:${it.window.zoneId}" to (it.pos to it.dotRadius + 1 * dp) } +
                events.map { "e:${it.signal.id}" to (it.pos to it.size) }

        data class Cand(val key: String, val text: String, val anchor: Pt, val kind: LabelKind, val ownR: Float)
        val cands = mutableListOf<Cand>()
        when (selected) {
            is Hit.Zone -> zones.firstOrNull { it.window.zoneId == selected.zoneId }?.let {
                cands += Cand("z:${it.window.zoneId}", zoneLabelText(it), it.pos, LabelKind.SELECCIONADO, it.dotRadius)
            }
            is Hit.Event -> events.firstOrNull { it.signal.id == selected.signalId }?.let {
                cands += Cand("e:${it.signal.id}", abbreviate(it.signal.title), it.pos, LabelKind.SELECCIONADO, it.size)
            }
            null -> Unit
        }
        zones.filter { it.isDriverZone }.forEach { cands += Cand("z:${it.window.zoneId}", zoneLabelText(it), it.pos, LabelKind.TU_ZONA, it.dotRadius) }
        events.sortedByDescending { it.signal.operationalPriority }.forEach {
            cands += Cand("e:${it.signal.id}", (if (it.pinned) it.arrow + " " else "") + abbreviate(it.signal.title), it.pos, LabelKind.EVENTO, it.size)
        }
        zones.filter { it.pinned }.forEach { cands += Cand("z:${it.window.zoneId}", zoneLabelText(it), it.pos, LabelKind.BORDE, it.dotRadius) }
        zones.filter { !it.pinned }.sortedByDescending { it.window.index }.take(MAX_ZONE_LABELS).forEach {
            cands += Cand("z:${it.window.zoneId}", zoneLabelText(it), it.pos, LabelKind.ZONA, it.dotRadius)
        }
        val seen = mutableSetOf<String>()
        for (cand in cands) {
            if (!seen.add(cand.key)) continue
            val w = measure(cand.text, textDp) + 2 * padX
            val g = cand.ownR + 3 * dp
            val far = cand.ownR + 16 * dp
            val options = listOf(
                Pt(cand.anchor.x + g, cand.anchor.y - h / 2) to false,
                Pt(cand.anchor.x - g - w, cand.anchor.y - h / 2) to false,
                Pt(cand.anchor.x - w / 2, cand.anchor.y - g - h) to false,
                Pt(cand.anchor.x - w / 2, cand.anchor.y + g) to false,
                Pt(cand.anchor.x + g, cand.anchor.y - g - h) to false,
                Pt(cand.anchor.x + g, cand.anchor.y + g) to false,
                Pt(cand.anchor.x - g - w, cand.anchor.y - g - h) to false,
                Pt(cand.anchor.x - g - w, cand.anchor.y + g) to false,
                Pt(cand.anchor.x + far, cand.anchor.y - h / 2) to true,
                Pt(cand.anchor.x - far - w, cand.anchor.y - h / 2) to true,
                Pt(cand.anchor.x - w / 2, cand.anchor.y - far - h) to true,
                Pt(cand.anchor.x - w / 2, cand.anchor.y + far) to true,
            )
            val strictMarkers = cand.kind != LabelKind.SELECCIONADO && cand.kind != LabelKind.TU_ZONA
            val chosen = options.map { (o, leader) -> Rect(o.x, o.y, o.x + w, o.y + h) to leader }.firstOrNull { (r, _) ->
                r.inside(frame.width, frame.height, 2 * dp) &&
                    placed.none { it.rect.intersects(r) } &&
                    fixed.none { it.intersects(r) } &&
                    (!strictMarkers || markers.none { (k, m) -> k != cand.key && r.intersectsCircle(m.first, m.second) })
            }
            if (chosen != null) placed += Label(cand.text, chosen.first, cand.anchor, chosen.second, cand.kind, cand.key)
        }
        return placed
    }
}

/** Opciones del selector de franja: Ahora / En 1 h / Después, con hora real. */
object RadarTimeChoices {
    data class Choice(val key: String, val title: String, val time: String?, val slotStart: Long?) {
        val label: String get() = if (time == null) title else "$title · $time"
    }

    fun from(slots: List<Long>, format: (Long) -> String): List<Choice> {
        val sorted = slots.distinct().sorted()
        val first = sorted.firstOrNull()
        fun atLeast(min: Long): Long? = first?.let { f -> sorted.firstOrNull { it >= f + min } }
        val next = atLeast(60 * 60_000L)
        val later = atLeast(3 * 60 * 60_000L) ?: sorted.lastOrNull()?.takeIf { next != null && it > next }
        return listOf(
            Choice("ahora", "Ahora", first?.let(format), first),
            Choice("proxima", "En 1 h", next?.let(format), next),
            Choice("mas_tarde", "Después", later?.let(format), later),
        )
    }
}

/** Estados explícitos del mapa. Se muestran como texto, nunca se infieren por el color. */
object RadarMapStatus {
    const val SIN_DATOS = "Todavía no hay datos para esta franja"
    const val SIN_EVENTOS = "Sin eventos en esta franja: se usa el patrón de cada hora"
    const val SENALES_VIEJAS = "Hay eventos cargados hace más de 24 h"
    const val CONFIANZA_BAJA = "Confianza baja"
    fun sinUbicacion(n: Int) = if (n == 1) "1 evento sin ubicación" else "$n eventos sin ubicación"

    fun messages(windows: List<ZoneWindow>, activeSignals: List<DemandSignal>, unmappedCount: Int, now: Long): List<String> {
        if (windows.isEmpty()) return listOf(SIN_DATOS)
        val out = mutableListOf<String>()
        val located = activeSignals.filterNot(RadarMapLayout::isCityWide)
        if (located.isEmpty()) out += SIN_EVENTOS
        if (activeSignals.any { now - it.fetchedAt > 24 * 60 * 60_000L }) out += SENALES_VIEJAS
        val top = windows.sortedByDescending { it.index }.take(6)
        if (top.isNotEmpty() && top.map { it.confidence }.average() < 0.45) out += CONFIANZA_BAJA
        if (unmappedCount > 0) out += sinUbicacion(unmappedCount)
        return out
    }
}

/** Textos de las fichas de zona y evento. Todo es estimación; ninguna frase promete viajes. */
object RadarSheetText {
    const val CAPACIDAD_AVISO = "Indica la escala del lugar; no es asistencia confirmada ni cantidad de viajes."
    const val RECOMENDACION_EVENTO =
        "Posible aumento de demanda después de la finalización estimada. Evaluá posicionarte cerca, considerando tráfico y acceso."
    const val INDICE_AVISO = "Índice relativo 0–100 entre zonas; no es demanda medida."

    fun zoneRecommendation(w: ZoneWindow): String {
        val base = when (w.level) {
            DemandLevel.MUY_ALTA, DemandLevel.ALTA ->
                "Puede convenir acercarte si estás cerca. Es una estimación: revisá tráfico y distancia antes de moverte."
            DemandLevel.MEDIA -> "Actividad moderada estimada. Si ya estás cerca puede servir esperar; no justifica un viaje largo vacío."
            DemandLevel.BAJA -> "Baja actividad estimada para esta franja."
        }
        return if (w.confidence < 0.45) "Confianza baja: tomalo solo como orientación. $base" else base
    }

    fun levelThreshold(l: DemandLevel): String = when (l) {
        DemandLevel.MUY_ALTA -> "≥80"
        DemandLevel.ALTA -> "60–79"
        DemandLevel.MEDIA -> "35–59"
        DemandLevel.BAJA -> "<35"
    }

    /**
     * Capacidad del catálogo local y aforo publicado por la fuente, siempre en líneas separadas.
     * Ninguna de las dos es asistencia ni demanda de viajes; si coinciden se muestra una sola vez
     * aclarando que ambas lo informan.
     */
    fun capacityLines(catalogCapacity: Int?, reportedCapacity: Int?, format: (Int) -> String): List<String> {
        val catalog = catalogCapacity?.takeIf { it > 0 }
        val reported = reportedCapacity?.takeIf { it > 0 }
        if (catalog == null && reported == null) return emptyList()
        val out = mutableListOf<String>()
        if (catalog != null && catalog == reported) {
            out += "Capacidad del recinto: ${format(catalog)} personas (catálogo y fuente coinciden)"
        } else {
            catalog?.let { out += "Capacidad del recinto (catálogo DriverAI): ${format(it)} personas" }
            reported?.let { out += "Aforo publicado por la fuente: ${format(it)} personas" }
        }
        out += CAPACIDAD_AVISO
        return out
    }

    /** Fin del hecho y de dónde sale ese dato. */
    fun endInfo(s: DemandSignal): Pair<Long, String> {
        val informed = s.endAt
        return if (informed != null) {
            informed to if (s.origin == SignalOrigin.IA_EXTERNA) "según informe IA (verificar)" else "informada por la fuente"
        } else {
            (s.startAt + DemandRadar.typicalDurationMin(s.kind) * 60_000L) to "estimada por duración típica"
        }
    }
}
