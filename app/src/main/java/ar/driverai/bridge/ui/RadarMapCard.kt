package ar.driverai.bridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.RadarGeoPoint
import ar.driverai.bridge.intel.RadarMapGeo
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.RadarForecast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val mapClock = SimpleDateFormat("HH:mm", Locale("es", "AR"))

@Composable
internal fun RadarMapCard(forecast: RadarForecast, signals: List<DemandSignal>) {
    val slots = forecast.slotStarts()
    var selectedIndex by remember(forecast.generatedAt, slots.size) { mutableIntStateOf(0) }
    val index = selectedIndex.coerceIn(0, (slots.size - 1).coerceAtLeast(0))
    val selectedTime = slots.getOrNull(index) ?: forecast.generatedAt
    val windows = forecast.ranking(selectedTime)
    val activeSignals = signals.filter { signal ->
        val (from, to) = DemandRadar.impactWindow(signal)
        selectedTime < to && selectedTime + forecast.slotMinutes * 60_000L > from
    }
    var selectedSignalIndex by remember(activeSignals) { mutableIntStateOf(-1) }
    val unmappedSignalCount = activeSignals.count { RadarMapGeo.venuePoint(it.venueId, it.zoneId) == null }

    Section("Mapa de oportunidades") {
        Text("Una vista rápida de dónde podría haber más actividad. No garantiza viajes ni ganancias.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 1, 2, 4).forEach { offset ->
                val target = offset.coerceAtMost((slots.size - 1).coerceAtLeast(0))
                val start = slots.getOrNull(target)
                FilterChip(
                    selected = target == index,
                    onClick = { selectedIndex = target },
                    label = { Text(if (start == null || target == 0) "Ahora" else "+${(start - (slots.firstOrNull() ?: start)) / 60_000L} min") },
                    modifier = Modifier.testTag("radar_map_time_$offset"),
                )
            }
        }
        // Mapa esquemático nativo: siempre se dibuja, incluso sin conexión o WebView.
        // Coordenadas y valores provienen del pronóstico actual; no simulan calles en tiempo real.
        Canvas(
            modifier = Modifier.fillMaxWidth().height(320.dp)
                .background(Color(0xFF111E27))
                .testTag("radar_map_canvas")
                .pointerInput(activeSignals, windows) {
                    detectTapGestures { tap ->
                        val tapped = activeSignals.mapIndexedNotNull { i, signal ->
                            val point = RadarMapGeo.venuePoint(signal.venueId, signal.zoneId)
                                ?: return@mapIndexedNotNull null
                            val x = ((point.lon - RadarMapGeo.MIN_LON) / (RadarMapGeo.MAX_LON - RadarMapGeo.MIN_LON) * size.width).toFloat()
                            val y = ((RadarMapGeo.NORTH_LAT - point.lat) / (RadarMapGeo.NORTH_LAT - RadarMapGeo.SOUTH_LAT) * size.height).toFloat()
                            val distance = kotlin.math.hypot(tap.x - x, tap.y - y)
                            if (distance < 34f) i to distance else null
                        }.minByOrNull { it.second }
                        selectedSignalIndex = tapped?.first ?: -1
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            // Grilla urbana esquemática y río: orientación geográfica aproximada.
            for (i in 1..7) {
                val y = h * i / 8f
                drawLine(Color(0xFF38515E), Offset(0f, y), Offset(w, y), strokeWidth = 2f)
            }
            for (i in 1..6) {
                val x = w * i / 7f
                drawLine(Color(0xFF38515E), Offset(x, 0f), Offset(x, h), strokeWidth = 2f)
            }
            // El río se mantiene junto al borde oriental para no tapar los puntos del AMBA.
            drawLine(Color(0xFF1D6074), Offset(w * .88f, -10f), Offset(w * .84f, h * .24f), strokeWidth = 12f)
            drawLine(Color(0xFF1D6074), Offset(w * .84f, h * .24f), Offset(w * .89f, h * .50f), strokeWidth = 12f)
            drawLine(Color(0xFF1D6074), Offset(w * .89f, h * .50f), Offset(w * .82f, h * .76f), strokeWidth = 12f)
            drawLine(Color(0xFF1D6074), Offset(w * .82f, h * .76f), Offset(w * .78f, h + 10f), strokeWidth = 12f)
            drawLine(Color(0xFF617D8B), Offset(w * .08f, h * .88f), Offset(w * .88f, h * .08f), strokeWidth = 2f)
            drawLine(Color(0xFF617D8B), Offset(w * .05f, h * .65f), Offset(w * .92f, h * .32f), strokeWidth = 2f)
            fun xy(point: RadarGeoPoint): Offset = Offset(
                ((point.lon - RadarMapGeo.MIN_LON) / (RadarMapGeo.MAX_LON - RadarMapGeo.MIN_LON) * w).toFloat().coerceIn(8f, w - 8f),
                ((RadarMapGeo.NORTH_LAT - point.lat) / (RadarMapGeo.NORTH_LAT - RadarMapGeo.SOUTH_LAT) * h).toFloat().coerceIn(8f, h - 8f)
            )
            windows.forEach { zone ->
                val point = RadarMapGeo.zonePoint(zone.zoneId) ?: return@forEach
                val pos = xy(point)
                val tint = when { zone.index >= 60 -> Color(0xFFEF4444); zone.index >= 35 -> Color(0xFFF59E0B); else -> Color(0xFF3B82F6) }
                drawCircle(tint.copy(alpha = .24f), radius = (13 + zone.index.coerceIn(0, 100) * .25f).dp.toPx(), center = pos)
                drawCircle(tint, radius = 4.dp.toPx(), center = pos)
            }
            activeSignals.forEach { signal ->
                val point = RadarMapGeo.venuePoint(signal.venueId, signal.zoneId) ?: return@forEach
                val pos = xy(point)
                drawCircle(Color.White, radius = 7.dp.toPx(), center = pos)
                drawCircle(Color(0xFFA855F7), radius = 5.dp.toPx(), center = pos)
            }
            drawIntoCanvas { canvas ->
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = 11.dp.toPx()
                    setShadowLayer(3f, 1f, 1f, android.graphics.Color.BLACK)
                }
                canvas.nativeCanvas.drawText("AMBA · OPORTUNIDADES", 10.dp.toPx(), 18.dp.toPx(), paint)
                paint.textSize = 9.dp.toPx()
                paint.color = android.graphics.Color.LTGRAY
                canvas.nativeCanvas.drawText("Vista esquemática · no son calles en tiempo real", 10.dp.toPx(), 32.dp.toPx(), paint)
                // Etiquetar solo las zonas con mayor índice evita que los nombres se amontonen
                // en el centro del AMBA. Cada etiqueta busca una posición libre alrededor del punto.
                val labelRects = mutableListOf<android.graphics.RectF>()
                windows.sortedByDescending { it.index }.take(5).forEach { zone ->
                    val point = RadarMapGeo.zonePoint(zone.zoneId) ?: return@forEach
                    val pos = xy(point)
                    val label = zone.zoneName.take(13)
                    paint.textSize = 10.dp.toPx()
                    val textWidth = paint.measureText(label)
                    val padX = 6.dp.toPx()
                    val padY = 4.dp.toPx()
                    val labelWidth = textWidth + padX * 2
                    val labelHeight = paint.textSize + padY * 2
                    val gap = 9.dp.toPx()
                    val candidates = listOf(
                        pos.x + gap to pos.y - labelHeight - gap,
                        pos.x + gap to pos.y + gap,
                        pos.x - labelWidth - gap to pos.y - labelHeight - gap,
                        pos.x - labelWidth - gap to pos.y + gap,
                        pos.x - labelWidth / 2 to pos.y - labelHeight - 18.dp.toPx(),
                        pos.x - labelWidth / 2 to pos.y + 18.dp.toPx()
                    )
                    val bounds = android.graphics.RectF(2f, 2f, w - 2f, h - 2f)
                    val chosen = candidates.asSequence().map { (x, y) ->
                        android.graphics.RectF(
                            x.coerceIn(bounds.left, (bounds.right - labelWidth).coerceAtLeast(bounds.left)),
                            y.coerceIn(bounds.top, (bounds.bottom - labelHeight).coerceAtLeast(bounds.top)),
                            x.coerceIn(bounds.left, (bounds.right - labelWidth).coerceAtLeast(bounds.left)) + labelWidth,
                            y.coerceIn(bounds.top, (bounds.bottom - labelHeight).coerceAtLeast(bounds.top)) + labelHeight
                        )
                    }.firstOrNull { candidate -> labelRects.none { android.graphics.RectF.intersects(it, candidate) } }
                        ?: return@forEach
                    labelRects += chosen
                    val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.argb(220, 8, 19, 27)
                    }
                    canvas.nativeCanvas.drawRoundRect(chosen, 7.dp.toPx(), 7.dp.toPx(), bgPaint)
                    paint.color = android.graphics.Color.WHITE
                    paint.textSize = 10.dp.toPx()
                    canvas.nativeCanvas.drawText(label, chosen.left + padX, chosen.bottom - padY - 1.dp.toPx(), paint)
                }
                paint.color = android.graphics.Color.LTGRAY
                paint.textSize = 9.dp.toPx()
                canvas.nativeCanvas.drawText("Río de la Plata", w * .60f, h * .13f, paint)
            }
        }
        if (unmappedSignalCount > 0) {
            Text(
                "\$unmappedSignalCount señal(es) activa(s) sin ubicación cartografiable. No se ocultan sin aviso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("radar_unmapped_signals"),
            )
        }
        activeSignals.getOrNull(selectedSignalIndex)?.let { signal ->
            Column(Modifier.fillMaxWidth()) {
                Text(signal.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${signal.kind.label} · Confianza ${(signal.confidence * 100).toInt()}% · ${signal.volumeDetails.orEmpty().ifBlank { signal.sourceName }}",
                    style = MaterialTheme.typography.bodySmall, color = TextMuted
                )
                Text("Impacto estimado: ${mapClock.format(Date(DemandRadar.impactWindow(signal).first))}–${mapClock.format(Date(DemandRadar.impactWindow(signal).second))}. No garantiza viajes.",
                    style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MapLegend("Alta", Color(0xFFEF4444))
            MapLegend("Media", Color(0xFFF59E0B))
            MapLegend("Baja", Color(0xFF3B82F6))
        }
        Text("Tocá los puntos violetas para ver eventos. Vista esquemática disponible sin conexión.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        windows.firstOrNull()?.let { best ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Para ${mapClock.format(Date(selectedTime))}: ${best.zoneName}", style = MaterialTheme.typography.titleMedium)
                    Text(best.topReason?.label ?: "Patrón horario general", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                Text("${best.index}/100", style = MaterialTheme.typography.titleLarge, color = levelColor(best.level))
            }
        }
    }
}

@Composable
private fun MapLegend(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.size(9.dp)) { drawCircle(color) }
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}
