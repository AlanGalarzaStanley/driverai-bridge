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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.RadarForecast
import ar.driverai.bridge.intel.ZoneWindow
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
    var selectedSignalIndex by remember { mutableIntStateOf(-1) }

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
                            val point = signal.venueId?.let { venueGeo[it] } ?: zoneGeo[signal.zoneId]
                                ?: return@mapIndexedNotNull null
                            val x = ((point.lon + 58.70) / 0.50 * size.width).toFloat()
                            val y = ((-34.42 - point.lat) / 0.53 * size.height).toFloat()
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
            drawLine(Color(0xFF1D6074), Offset(w * .78f, -10f), Offset(w * .70f, h * .22f), strokeWidth = 18f)
            drawLine(Color(0xFF1D6074), Offset(w * .70f, h * .22f), Offset(w * .80f, h * .55f), strokeWidth = 18f)
            drawLine(Color(0xFF1D6074), Offset(w * .80f, h * .55f), Offset(w * .66f, h + 10f), strokeWidth = 18f)
            drawLine(Color(0xFF617D8B), Offset(w * .08f, h * .88f), Offset(w * .88f, h * .08f), strokeWidth = 2f)
            drawLine(Color(0xFF617D8B), Offset(w * .05f, h * .65f), Offset(w * .92f, h * .32f), strokeWidth = 2f)
            fun xy(point: GeoPoint): Offset = Offset(
                ((point.lon + 58.70) / 0.50 * w).toFloat().coerceIn(8f, w - 8f),
                ((-34.42 - point.lat) / 0.53 * h).toFloat().coerceIn(8f, h - 8f)
            )
            windows.forEach { zone ->
                val point = zoneGeo[zone.zoneId] ?: return@forEach
                val pos = xy(point)
                val tint = when { zone.index >= 60 -> Color(0xFFEF4444); zone.index >= 35 -> Color(0xFFF59E0B); else -> Color(0xFF3B82F6) }
                drawCircle(tint.copy(alpha = .24f), radius = (13 + zone.index.coerceIn(0, 100) * .25f).dp.toPx(), center = pos)
                drawCircle(tint, radius = 4.dp.toPx(), center = pos)
            }
            activeSignals.forEach { signal ->
                val point = signal.venueId?.let { venueGeo[it] } ?: zoneGeo[signal.zoneId] ?: return@forEach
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
                windows.forEach { zone ->
                    val point = zoneGeo[zone.zoneId] ?: return@forEach
                    val pos = xy(point)
                    paint.color = android.graphics.Color.WHITE
                    paint.textSize = 9.dp.toPx()
                    canvas.nativeCanvas.drawText(zone.zoneName.take(16), pos.x + 5.dp.toPx(), pos.y - 5.dp.toPx(), paint)
                }
                paint.color = android.graphics.Color.LTGRAY
                canvas.nativeCanvas.drawText("Río de la Plata", w * .68f, h * .15f, paint)
            }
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
        Text("Tocá los puntos violetas para ver eventos. Mapa y calles requieren conexión.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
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

private data class GeoPoint(val lat: Double, val lon: Double)
private val zoneGeo = mapOf(
    "microcentro" to GeoPoint(-34.604, -58.382), "puerto_madero" to GeoPoint(-34.612, -58.362),
    "retiro" to GeoPoint(-34.592, -58.375), "recoleta" to GeoPoint(-34.589, -58.393),
    "palermo" to GeoPoint(-34.573, -58.423), "aeroparque" to GeoPoint(-34.558, -58.416),
    "belgrano" to GeoPoint(-34.562, -58.456), "nunez" to GeoPoint(-34.545, -58.449),
    "villa_urquiza" to GeoPoint(-34.571, -58.488), "villa_crespo" to GeoPoint(-34.599, -58.436),
    "almagro" to GeoPoint(-34.608, -58.421), "caballito" to GeoPoint(-34.620, -58.442),
    "flores" to GeoPoint(-34.635, -58.463), "liniers" to GeoPoint(-34.643, -58.520),
    "devoto" to GeoPoint(-34.600, -58.512), "san_telmo" to GeoPoint(-34.621, -58.373),
    "la_boca" to GeoPoint(-34.634, -58.363), "avellaneda" to GeoPoint(-34.662, -58.365),
    "lanus" to GeoPoint(-34.706, -58.392), "lomas" to GeoPoint(-34.761, -58.402),
    "quilmes" to GeoPoint(-34.720, -58.255), "vicente_lopez" to GeoPoint(-34.526, -58.475),
    "san_isidro" to GeoPoint(-34.470, -58.510), "moron" to GeoPoint(-34.650, -58.620),
    "ezeiza" to GeoPoint(-34.822, -58.535), "la_plata" to GeoPoint(-34.920, -57.953),
)

private val venueGeo = mapOf(
    "monumental" to GeoPoint(-34.5457, -58.4498),
    "movistar_arena" to GeoPoint(-34.6034, -58.4420),
    "bombonera" to GeoPoint(-34.6356, -58.3649),
    "cilindro" to GeoPoint(-34.6673, -58.3681),
    "libertadores" to GeoPoint(-34.6701, -58.3717),
    "amalfitani" to GeoPoint(-34.6355, -58.5207),
    "gasometro" to GeoPoint(-34.6524, -58.4400),
    "luna_park" to GeoPoint(-34.6005, -58.3699),
    "gran_rex" to GeoPoint(-34.6032, -58.3831),
    "teatro_flores" to GeoPoint(-34.6352, -58.4621),
    "aeroparque" to GeoPoint(-34.5592, -58.4156),
    "ezeiza" to GeoPoint(-34.8222, -58.5353),
    "puerto" to GeoPoint(-34.5940, -58.3660),
)

private fun radarMapHtml(windows: List<ZoneWindow>, signals: List<DemandSignal>): String {
    val circles = windows.mapNotNull { w ->
        val p = zoneGeo[w.zoneId] ?: return@mapNotNull null
        val color = when { w.index >= 60 -> "#ef4444"; w.index >= 35 -> "#f59e0b"; else -> "#3b82f6" }
        "L.circle([${p.lat},${p.lon}],{radius:850,color:'$color',fillColor:'$color',fillOpacity:${(0.12 + w.index / 180.0).coerceIn(0.14,0.62)},weight:2}).addTo(map).bindTooltip('${jsSafe(w.zoneName)} · ${w.index}/100');"
    }.joinToString("\n")
    val markers = signals.mapNotNull { s ->
        val p = s.venueId?.let { venueGeo[it] } ?: zoneGeo[s.zoneId] ?: return@mapNotNull null
        val title = htmlSafe(jsSafe(s.title))
        val kind = htmlSafe(jsSafe(s.kind.label))
        val (impactFrom, impactTo) = DemandRadar.impactWindow(s)
        val time = "${mapClock.format(Date(impactFrom))}–${mapClock.format(Date(impactTo))}"
        val details = htmlSafe(jsSafe(s.volumeDetails.orEmpty().ifBlank { s.sourceName }))
        "L.circleMarker([${p.lat},${p.lon}],{radius:8,color:'#ffffff',weight:2,fillColor:'#a855f7',fillOpacity:1}).addTo(map).bindPopup('<b>$title</b><br>$kind<br>Impacto estimado: $time<br>$details<br><small>Confianza ${(s.confidence * 100).toInt()}% · no garantiza viajes</small>');"
    }.joinToString("\n")
    fun project(p: GeoPoint): Pair<Int, Int> {
        val x = (24 + ((p.lon + 58.70) / 0.80 * 352)).toInt().coerceIn(18, 382)
        val y = (24 + ((-34.45 - p.lat) / 0.50 * 432)).toInt().coerceIn(18, 462)
        return x to y
    }
    val fallbackZones = windows.mapNotNull { w ->
        val p = zoneGeo[w.zoneId] ?: return@mapNotNull null
        val (x, y) = project(p)
        val color = when { w.index >= 60 -> "#ef4444"; w.index >= 35 -> "#f59e0b"; else -> "#3b82f6" }
        """<circle cx="$x" cy="$y" r="${12 + w.index / 9}" fill="$color" fill-opacity=".45" stroke="$color" stroke-width="2"/><circle cx="$x" cy="$y" r="4" fill="$color"/><text x="${(x + 12).coerceAtMost(370)}" y="${y + 4}" class="zone">${htmlSafe(w.zoneName)} ${w.index}</text>"""
    }.joinToString("\n")
    val fallbackEvents = signals.mapNotNull { s ->
        val p = s.venueId?.let { venueGeo[it] } ?: zoneGeo[s.zoneId] ?: return@mapNotNull null
        val (x, y) = project(p)
        """<circle cx="$x" cy="$y" r="7" fill="#a855f7" stroke="#fff" stroke-width="2"/><text x="${(x + 10).coerceAtMost(370)}" y="${y - 9}" class="event">${htmlSafe(s.title.take(24))}</text>"""
    }.joinToString("\n")
    return """
<!doctype html><html lang="es"><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<style>
html,body,#map{height:100%;width:100%;margin:0;background:#0e161c;font-family:Arial,sans-serif;overflow:hidden}
#fallback{position:absolute;inset:0;width:100%;height:100%;background:#111e27;z-index:1000;pointer-events:none}
.zone{font-size:10px;fill:#f8fafc;paint-order:stroke;stroke:#111e27;stroke-width:2px;stroke-linejoin:round}
.event{font-size:9px;fill:#f3e8ff;paint-order:stroke;stroke:#111e27;stroke-width:2px;stroke-linejoin:round}
.road{fill:none;stroke:#3a5361;stroke-width:2}.river{fill:none;stroke:#1d6074;stroke-width:14;opacity:.8}
.leaflet-popup-content-wrapper,.leaflet-popup-tip{background:#17232b;color:#f8fafc}.leaflet-control-attribution{font-size:9px}.leaflet-tooltip{background:#17232b;color:#fff;border:0}
</style></head>
<body>
<div id="map">
<svg id="fallback" viewBox="0 0 400 480" preserveAspectRatio="xMidYMid meet" role="img" aria-label="Mapa esquemático de oportunidades de AMBA">
<rect width="400" height="480" fill="#111e27"/>
<path class="river" d="M310 -20 C280 60 335 110 300 175 S320 300 275 500"/>
<path d="M18 70 L380 70 M15 125 L370 125 M18 185 L380 185 M15 245 L380 245 M15 305 L380 305 M15 365 L380 365 M15 425 L380 425 M65 15 L65 465 M130 15 L130 465 M195 15 L195 465 M260 15 L260 465 M325 15 L325 465" class="road"/>
<path d="M30 450 L350 25 M20 350 L370 120 M35 100 L360 400" class="road" opacity=".65"/>
<text x="18" y="24" fill="#dbeafe" font-size="14" font-weight="bold">AMBA · OPORTUNIDADES</text>
<text x="18" y="42" fill="#94a3b8" font-size="9">Vista esquemática · sin calles en tiempo real</text>
$fallbackZones
$fallbackEvents
<g fill="#cbd5e1" font-size="10"><text x="260" y="95">Río de la Plata</text><text x="20" y="468">Sur</text><text x="330" y="468">AMBA</text></g>
</svg></div>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script><script>
try {
 if (typeof L !== 'undefined') {
  const fallback=document.getElementById('fallback');
  const map=L.map('map',{zoomControl:true,scrollWheelZoom:false}).setView([-34.61,-58.43],10);
  const tiles=L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:18,attribution:'© OpenStreetMap contributors'});
  // Leaflet's layer "load" event also fires after failed tile requests. Never
  // remove the offline SVG until at least one real map tile loaded successfully.
  tiles.once('tileload',()=>{ if (fallback) fallback.remove(); });
  tiles.addTo(map);
  $circles
  $markers
  L.control.scale({imperial:false}).addTo(map);
 }
} catch(e) { /* Keep the visible schematic fallback if online tiles fail. */ }
</script></body></html>
""".trimIndent()
}

private fun jsSafe(s: String) = s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ").replace("\r", " ")
private fun htmlSafe(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;")
