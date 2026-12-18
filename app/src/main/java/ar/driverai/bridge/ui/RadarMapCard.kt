package ar.driverai.bridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.intel.CityPack
import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.RadarForecast
import ar.driverai.bridge.intel.RadarMapLayout
import ar.driverai.bridge.intel.RadarMapStatus
import ar.driverai.bridge.intel.RadarSheetText
import ar.driverai.bridge.intel.RadarTimeChoices
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.ZoneWindow
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val esAR = Locale("es", "AR")
private val mapClock = SimpleDateFormat("HH:mm", esAR)
private val mapDayClock = SimpleDateFormat("d/M HH:mm", esAR)

/** Paleta única de niveles del Radar (mapa, leyenda, fichas y listas). */
object RadarColors {
    // Escala de oportunidad: violeta, más claro = más movida. Nunca verde/ámbar/rojo (esos son de decisión).
    val muyAlta = Color(0xFFE0D9FF)
    val alta = Color(0xFFA99BFF)
    val media = Color(0xFF8A82E8)
    val baja = Color(0xFF737E98)
    val event = Color(0xFFF2F5F3)
    val land = Color(0xFF151C1A)
    val water = Color(0xFF0E1A20)
    val coast = Color(0xFF34423C)
    fun of(l: DemandLevel): Color = when (l) {
        DemandLevel.MUY_ALTA -> muyAlta
        DemandLevel.ALTA -> alta
        DemandLevel.MEDIA -> media
        DemandLevel.BAJA -> baja
    }
}

/** Último diseño dibujado. Solo lo leen las pruebas instrumentadas para tocar puntos reales. */
object RadarMapTestHook {
    @Volatile var lastLayout: RadarMapLayout.Layout? = null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadarMapCard(
    forecast: RadarForecast,
    signals: List<DemandSignal>,
    city: CityPack,
    driverZoneName: String?,
    now: Long = System.currentTimeMillis(),
) {
    val slots = forecast.slotStarts()
    val choices = RadarTimeChoices.from(slots) { mapClock.format(Date(it)) }
    var choiceKey by remember(forecast.generatedAt) { mutableStateOf("ahora") }
    val choice = choices.firstOrNull { it.key == choiceKey } ?: choices.first()
    val selectedTime = choice.slotStart
    val windows = selectedTime?.let(forecast::ranking).orEmpty()
    val slotEnd = selectedTime?.let { it + forecast.slotMinutes * 60_000L }
    val activeSignals = if (selectedTime == null || slotEnd == null) emptyList() else signals.filter { s ->
        val (from, to) = DemandRadar.impactWindow(s)
        selectedTime < to && slotEnd > from
    }
    val driverZoneId = city.zoneByName(driverZoneName)?.id ?: city.zone(driverZoneName)?.id
    var selected by remember(forecast.generatedAt, choiceKey) { mutableStateOf<RadarMapLayout.Hit?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val textPaint = remember(density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, ar.driverai.bridge.R.font.manrope_bold) }.getOrNull()?.let { typeface = it }
        }
    }
    val layout = remember(canvasSize, windows, activeSignals, selected, driverZoneId, density) {
        if (canvasSize.width == 0) null else RadarMapLayout.build(
            frame = RadarMapLayout.Frame(canvasSize.width.toFloat(), canvasSize.height.toFloat(), density),
            windows = windows,
            activeSignals = activeSignals,
            city = city,
            driverZoneId = driverZoneId,
            selected = selected,
            measure = { text, sizeDp -> textPaint.textSize = sizeDp * density; textPaint.measureText(text) },
        ).also { RadarMapTestHook.lastLayout = it }
    }
    val currentLayout by rememberUpdatedState(layout)
    val statuses = RadarMapStatus.messages(windows, activeSignals, layout?.unmapped?.size ?: 0, now)

    Section("Mapa de oportunidades", Modifier.testTag("radar_map_section")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEach { c ->
                val sel = c.key == choice.key
                val enabled = c.slotStart != null
                // Chip propio con poco relleno: FilterChip recortaba "Después" en pantallas de 320 dp.
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(DriverRadius.control),
                    color = if (sel) DriverPalette.accent.copy(alpha = 0.14f) else DriverPalette.sheen,
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (sel) DriverPalette.accent else DriverPalette.hairline.copy(alpha = if (enabled) 0.10f else 0.05f)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(selected = sel, enabled = enabled, role = androidx.compose.ui.semantics.Role.Tab) { choiceKey = c.key }
                        .testTag("radar_time_${c.key}"),
                ) {
                    Column(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val alpha = if (enabled) 1f else 0.5f
                        Text(c.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                        Text(c.time ?: "sin datos", style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
                    }
                }
            }
        }
        Canvas(
            modifier = Modifier.fillMaxWidth().height(300.dp)
                .clip(RoundedCornerShape(DriverRadius.card))
                .background(RadarColors.land)
                .border(1.dp, DriverPalette.hairline, RoundedCornerShape(DriverRadius.card))
                .onSizeChanged { canvasSize = it }
                .testTag("radar_map_canvas")
                .semantics { contentDescription = "Mapa esquemático de oportunidades con ${windows.size} zonas y ${activeSignals.size} eventos" }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val l = currentLayout ?: return@detectTapGestures
                        selected = l.hitTest(RadarMapLayout.Pt(tap.x, tap.y))
                    }
                },
        ) {
            val l = layout ?: return@Canvas
            drawMap(l, selected, textPaint, density)
        }
        if (statuses.isNotEmpty()) {
            Column(Modifier.testTag("radar_map_status"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                statuses.forEach { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = DriverPalette.text2,
                        modifier = Modifier.testTag("radar_status_text"),
                    )
                }
            }
        }
        layout?.cityWide?.takeIf { it.isNotEmpty() }?.let { cw ->
            SectionCaption("Toda la ciudad: " + cw.joinToString(" · ") { it.title })
        }
        FlowRow(Modifier.fillMaxWidth().testTag("radar_map_legend"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DemandLevel.entries.reversed().forEach { lvl ->
                LegendDot("${lvl.label} ${RadarSheetText.levelThreshold(lvl)}", RadarColors.of(lvl))
            }
            LegendSquare("Evento", filled = true)
            LegendSquare("Lugar aprox.", filled = false)
        }
        SectionCaption(
            if (selected == null) "Tocá una zona o un evento para ver el detalle. Índice relativo: compara zonas, no promete viajes."
            else "Tocá un lugar vacío del mapa para cerrar el detalle."
        )
        when (val s = selected) {
            is RadarMapLayout.Hit.Zone -> layout?.zones?.firstOrNull { it.window.zoneId == s.zoneId }?.let { z ->
                ZoneSheet(z, activeSignals, city) { selected = null }
            }
            is RadarMapLayout.Hit.Event -> layout?.events?.firstOrNull { it.signal.id == s.signalId }?.let { e ->
                EventSheet(e, city) { selected = null }
            }
            null -> windows.firstOrNull()?.let { best -> BestZoneLine(best) }
        }
    }
}

@Composable
private fun BestZoneLine(best: ZoneWindow) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Mejor a las ${mapClock.format(Date(best.slotStart))}: ${best.zoneName}", style = MaterialTheme.typography.titleSmall)
            Text(best.topReason?.label ?: "Suele moverse a esta hora", style = MaterialTheme.typography.bodySmall, color = DriverPalette.text2)
        }
        Text("${best.index}", style = MaterialTheme.typography.titleLarge, color = RadarColors.of(best.level), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SheetBox(tag: String, title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().driverSurface(DriverRadius.card, top = DriverPalette.surfaceHighlight, bottom = DriverPalette.surfaceRaised)
            .padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose, modifier = Modifier.testTag("radar_sheet_close")) { Text("Cerrar") }
        }
        content()
    }
}

@Composable
private fun SheetLine(text: String, muted: Boolean = false) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = if (muted) DriverPalette.text2 else DriverPalette.text)
}

@Composable
private fun ZoneSheet(z: RadarMapLayout.ZoneMark, activeSignals: List<DemandSignal>, city: CityPack, onClose: () -> Unit) {
    val w = z.window
    var more by remember(w.zoneId, w.slotStart) { mutableStateOf(false) }
    SheetBox("radar_zone_sheet", w.zoneName + if (z.isDriverZone) " · tu zona" else "", onClose) {
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${w.index}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = RadarColors.of(w.level))
            Text("${w.level.label} · ${mapClock.format(Date(w.slotStart))}–${mapClock.format(Date(w.slotEnd))}", style = MaterialTheme.typography.bodyMedium)
            ProvenanceChip(if (w.topReason?.sourceName != null) Provenance.PROGRAMADO else Provenance.HISTORICO)
        }
        SheetLine("Por qué: ${w.topReason?.label ?: "suele moverse a esta hora"}")
        val zoneEvents = activeSignals.filter { s -> (s.zoneId ?: city.venue(s.venueId)?.zoneId) == w.zoneId }
        if (zoneEvents.isNotEmpty()) SheetLine("Eventos: " + zoneEvents.joinToString(" · ") { it.title })
        Text(RadarSheetText.zoneRecommendation(w), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
        TextButton(onClick = { more = !more }, modifier = Modifier.testTag("radar_sheet_more")) { Text(if (more) "Ocultar fuente" else "Ver fuente") }
        if (more) {
            SheetLine(RadarSheetText.INDICE_AVISO, muted = true)
            w.topReason?.sourceName?.let { SheetLine("Fuente: $it", muted = true) }
            SheetLine("Confianza ${confidenceLabel(w.confidence).removePrefix("confianza ")}", muted = true)
            if (z.pinned) SheetLine("Zona fuera del encuadre: se muestra en el borde, hacia ${z.arrow}.", muted = true)
        }
    }
}

@Composable
private fun EventSheet(e: RadarMapLayout.EventMark, city: CityPack, onClose: () -> Unit) {
    val s = e.signal
    val venue = city.venue(s.venueId)
    val zone = city.zone(s.zoneId ?: venue?.zoneId)
    val uriHandler = LocalUriHandler.current
    var more by remember(s.id) { mutableStateOf(false) }
    val nf = NumberFormat.getIntegerInstance(esAR)
    SheetBox("radar_event_sheet", s.title, onClose) {
        val (end, endOrigin) = RadarSheetText.endInfo(s)
        val (from, to) = DemandRadar.impactWindow(s)
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ProvenanceChip(
                when (s.origin) {
                    SignalOrigin.CONDUCTOR -> Provenance.OBSERVADO
                    SignalOrigin.IA_EXTERNA -> Provenance.ESTIMADO
                    else -> Provenance.PROGRAMADO
                },
                if (s.origin == SignalOrigin.IA_EXTERNA) "IA sin verificar · ${s.kind.label}" else s.kind.label,
            )
            ConfidenceChip(s.confidence, Modifier.align(Alignment.CenterVertically))
        }
        SheetLine(
            when {
                venue != null && e.placement == RadarMapLayout.Placement.EXACTA -> "${venue.name}${zone?.let { " · ${it.name}" }.orEmpty()}"
                zone != null -> "Lugar aproximado: centro de ${zone.name}"
                else -> "Lugar aproximado"
            } + " · ${mapClock.format(Date(s.startAt))}–${mapClock.format(Date(end))}"
        )
        if (s.kind == ar.driverai.bridge.intel.SignalKind.VUELOS && s.flightMovement != ar.driverai.bridge.intel.FlightMovement.ARRIVAL) {
            SheetLine("Sin impacto puntuado: partida o dirección del vuelo no confirmada.")
        } else {
            SheetLine("Salida de gente estimada: ${mapClock.format(Date(from))}–${mapClock.format(Date(to))}")
        }
        Text(RadarSheetText.RECOMENDACION_EVENTO, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
        val cap = s.capacity ?: venue?.capacity
        if ((cap ?: 0) > 0 || s.reportedCapacity != null) {
            SheetLine("Capacidad del lugar: ${nf.format(s.reportedCapacity ?: cap ?: 0)} personas. ${RadarSheetText.CAPACIDAD_AVISO}", muted = true)
        }
        TextButton(onClick = { more = !more }, modifier = Modifier.testTag("radar_sheet_more")) { Text(if (more) "Ocultar fuente" else "Ver fuente") }
        if (more) {
            SheetLine("Inicio: ${mapDayClock.format(Date(s.startAt))} · fin ${mapClock.format(Date(end))} ($endOrigin)", muted = true)
            s.reportedAttendance?.let { SheetLine("Asistencia reportada: ${nf.format(it)} personas", muted = true) }
            s.expectedAttendance?.let { SheetLine("Asistencia estimada por la fuente: ${nf.format(it)} personas", muted = true) }
            s.ticketStatus?.let { SheetLine("Entradas: ${it.replace('_', ' ')} (según la fuente)", muted = true) }
            s.affectedModes.takeIf { it.isNotEmpty() }?.let { SheetLine("Modos afectados: ${it.joinToString(", ")}", muted = true) }
            s.impactNote?.let { SheetLine("Contexto: $it", muted = true) }
            s.volumeDetails?.takeIf { it.isNotBlank() }?.let { SheetLine("Dato de la fuente: $it", muted = true) }
            SheetLine("Dato declarado: ${s.factType.label} · ${s.origin.label}", muted = true)
            if (s.origin == SignalOrigin.IA_EXTERNA) SheetLine("Sumado con IA: DriverAI no verificó la fuente automáticamente.", muted = true)
            SheetLine("Fuente: ${s.sourceName} · consultada ${mapDayClock.format(Date(s.fetchedAt))}", muted = true)
            s.sourceUrl?.let { url -> TextButton(onClick = { uriHandler.openUri(url) }) { Text("Abrir fuente") } }
            s.sourceUpdatedAt?.let { SheetLine("Fuente actualizada: ${mapDayClock.format(Date(it))}", muted = true) }
                ?: SheetLine("La fuente no informa cuándo actualizó este dato.", muted = true)
            s.validUntil?.let { SheetLine("Vigente hasta ${mapDayClock.format(Date(it))}", muted = true) }
        }
        if (s.confidence < 0.45) SheetLine("Confianza baja: confirmá el horario antes de moverte.")
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}

@Composable
private fun LegendSquare(label: String, filled: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(11.dp)) { drawEventMark(Offset(size.width / 2, size.height / 2), size.width / 2, filled, density) }
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}

/** Evento: cuadrado claro (lleno = lugar exacto; solo borde = lugar aproximado). Distinto de los círculos de zona. */
private fun DrawScope.drawEventMark(c: Offset, r: Float, filled: Boolean, dp: Float) {
    val side = r * 1.6f
    val tl = Offset(c.x - side / 2, c.y - side / 2)
    val sz = Size(side, side)
    val corner = CornerRadius(2 * dp)
    if (filled) {
        drawRoundRect(RadarColors.event, topLeft = tl, size = sz, cornerRadius = corner)
        drawRoundRect(RadarColors.land, topLeft = tl, size = sz, cornerRadius = corner, style = Stroke(width = 1.5f * dp))
    } else {
        drawRoundRect(RadarColors.land, topLeft = tl, size = sz, cornerRadius = corner)
        drawRoundRect(RadarColors.event, topLeft = tl, size = sz, cornerRadius = corner, style = Stroke(width = 1.5f * dp))
    }
}

private fun DrawScope.drawMap(l: RadarMapLayout.Layout, selected: RadarMapLayout.Hit?, paint: android.graphics.Paint, dp: Float) {
    // Agua: polígono geográfico de la costa, no un adorno.
    val water = Path().apply {
        l.water.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }
    drawPath(water, RadarColors.water)
    for (i in 0 until l.coast.size - 1) {
        drawLine(RadarColors.coast, Offset(l.coast[i].x, l.coast[i].y), Offset(l.coast[i + 1].x, l.coast[i + 1].y), strokeWidth = 1.5f * dp)
    }
    // Zonas: de menor a mayor índice para que las más altas queden arriba.
    l.zones.forEach { z ->
        val color = RadarColors.of(z.window.level)
        val c = Offset(z.pos.x, z.pos.y)
        if (!z.pinned) drawCircle(color.copy(alpha = 0.28f), radius = z.haloRadius, center = c)
        drawCircle(color, radius = z.dotRadius, center = c)
        if (z.isDriverZone) drawCircle(DriverPalette.accent, radius = z.dotRadius + 5 * dp, center = c, style = Stroke(width = 2 * dp))
        if (selected is RadarMapLayout.Hit.Zone && selected.zoneId == z.window.zoneId) {
            drawCircle(Color.White, radius = z.dotRadius + 9 * dp, center = c, style = Stroke(width = 2.5f * dp))
        }
    }
    // Eventos después de las zonas, como rombos.
    l.events.forEach { e ->
        val c = Offset(e.pos.x, e.pos.y)
        if (e.pos.dist(e.anchor) > 2 * dp) drawLine(RadarColors.event.copy(alpha = 0.5f), Offset(e.anchor.x, e.anchor.y), c, strokeWidth = 1 * dp)
        drawEventMark(c, e.size, filled = e.placement == RadarMapLayout.Placement.EXACTA, dp = dp)
        if (selected is RadarMapLayout.Hit.Event && selected.signalId == e.signal.id) {
            drawCircle(Color.White, radius = e.size + 6 * dp, center = c, style = Stroke(width = 2.5f * dp))
        }
    }
    // Etiquetas.
    l.labels.forEach { lab ->
        if (lab.leader) {
            val cx = lab.rect.left + lab.rect.width / 2; val cy = lab.rect.top + lab.rect.height / 2
            drawLine(Color.White.copy(alpha = 0.55f), Offset(lab.anchor.x, lab.anchor.y), Offset(cx, cy), strokeWidth = 1 * dp)
        }
        val bg = if (lab.kind == RadarMapLayout.LabelKind.SELECCIONADO) Color(0xF0FFFFFF) else Color(0xE60A0F0D)
        drawRoundRect(bg, topLeft = Offset(lab.rect.left, lab.rect.top), size = Size(lab.rect.width, lab.rect.height), cornerRadius = CornerRadius(6 * dp))
    }
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        paint.textSize = 10 * dp
        paint.isFakeBoldText = false
        l.labels.forEach { lab ->
            paint.color = if (lab.kind == RadarMapLayout.LabelKind.SELECCIONADO) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            nc.drawText(lab.text, lab.rect.left + 5 * dp, lab.rect.bottom - 5 * dp, paint)
        }
        paint.textSize = 9 * dp
        paint.color = android.graphics.Color.rgb(142, 154, 148)
        val river = RadarMapLayout.riverLabelPos(l.frame)
        nc.drawText(RadarMapLayout.RIVER_LABEL, river.x, river.y, paint)
        val tag = l.fixedObstacles.first()
        paint.color = android.graphics.Color.argb(200, 8, 19, 27)
        nc.drawRoundRect(android.graphics.RectF(tag.left, tag.top, tag.right, tag.bottom), 5 * dp, 5 * dp, paint)
        paint.color = android.graphics.Color.LTGRAY
        nc.drawText("Mapa esquemático", tag.left + 5 * dp, tag.bottom - 5 * dp, paint)
    }
}
