package ar.driverai.bridge.ui

import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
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
    val html = remember(windows, activeSignals, selectedTime) { radarMapHtml(windows, activeSignals) }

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
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(320.dp).testTag("radar_map_webview"),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                    }
                    setBackgroundColor(android.graphics.Color.rgb(14, 22, 28))
                    tag = html
                    loadDataWithBaseURL("https://www.openstreetmap.org/", html, "text/html", "UTF-8", null)
                }
            },
            update = { view ->
                if (view.tag != html) {
                    view.tag = html
                    view.loadDataWithBaseURL("https://www.openstreetmap.org/", html, "text/html", "UTF-8", null)
                }
            },
        )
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
    return """
<!doctype html><html lang="es"><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<style>html,body,#map{height:100%;width:100%;margin:0;background:#0e161c;font-family:Arial,sans-serif}.leaflet-popup-content-wrapper,.leaflet-popup-tip{background:#17232b;color:#f8fafc}.leaflet-control-attribution{font-size:9px}.leaflet-tooltip{background:#17232b;color:#fff;border:0}</style></head>
<body><div id="map"></div><script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script><script>
const map=L.map('map',{zoomControl:true,scrollWheelZoom:false}).setView([-34.61,-58.43],10);
L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:18,attribution:'© OpenStreetMap contributors'}).addTo(map);
$circles
$markers
L.control.scale({imperial:false}).addTo(map);
</script></body></html>
""".trimIndent()
}

private fun jsSafe(s: String) = s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ").replace("\r", " ")
private fun htmlSafe(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;")
