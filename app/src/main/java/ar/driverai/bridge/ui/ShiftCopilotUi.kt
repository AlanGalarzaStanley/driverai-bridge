package ar.driverai.bridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.copilot.ShiftAction
import ar.driverai.bridge.copilot.ShiftBrief
import ar.driverai.bridge.copilot.ShiftCopilot
import ar.driverai.bridge.copilot.ShiftMoment
import ar.driverai.bridge.data.ShiftStats
import ar.driverai.bridge.engine.Fmt
import ar.driverai.bridge.intel.CityPack
import kotlinx.coroutines.launch

/**
 * Calcula el brief del copiloto de turno con los datos ya disponibles en el teléfono.
 * Se recalcula cuando cambia el pronóstico (cada 5 min o con nuevas señales), la zona o los ajustes.
 */
@Composable
fun rememberShiftBrief(now: Long): ShiftBrief? {
    val g = DriverAiApp.graph
    val day by g.radar.dayForecast.collectAsState()
    val short by g.radar.forecast.collectAsState()
    val settings by g.settings.collectAsState()
    val city = ar.driverai.bridge.intel.Cities.byId(settings.cityId)
    val f = day ?: short ?: return null
    val zoneId = city.zoneByName(settings.currentZone ?: settings.homeZone)?.id
    return remember(f, zoneId, settings.effectiveCostPerKm, settings.minGrossPerHour, now / 60_000L) {
        ShiftCopilot.build(
            forecast = f, city = city, currentZoneId = zoneId, now = now,
            costPerKm = settings.effectiveCostPerKm, referenceGrossPerHour = settings.minGrossPerHour,
            fmt = ::formatHomeTime,
        )
    }
}

/** Misma gramática visual que la tarjeta de oferta: verde = acción respaldada, ámbar = incierto o a preparar. */
internal fun shiftColor(b: ShiftBrief): Color = when (b.move.action) {
    ShiftAction.MOVERSE, ShiftAction.QUEDARSE -> if (b.move.confidence >= 0.65) Green else Amber
    ShiftAction.PREPARARSE -> AccentMint
    ShiftAction.SIN_REFERENCIA, ShiftAction.POCA_EVIDENCIA -> Amber
}

private fun shiftSymbol(a: ShiftAction): String = when (a) {
    ShiftAction.MOVERSE -> "→"
    ShiftAction.QUEDARSE -> "●"
    ShiftAction.PREPARARSE -> "◷"
    ShiftAction.SIN_REFERENCIA -> "?"
    ShiftAction.POCA_EVIDENCIA -> "~"
}

/** Tarjeta principal "Ahora": una sola acción, sus motivos y la procedencia. */
@Composable
fun ShiftHeroCard(brief: ShiftBrief, modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = shiftColor(brief)
    val m = brief.move
    Column(
        modifier.fillMaxWidth()
            .background(c.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { contentDescription = "${m.action.label}. ${m.title}" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(shiftSymbol(m.action), color = c, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            StatusPill(m.action.label, c, Modifier.testTag("shift_action"))
            Box(Modifier.weight(1f))
            Text(confidenceLabel(m.confidence), style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        Text(m.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("shift_title"))
        val reasons = if (compact) m.reasons.take(1) else m.reasons
        reasons.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
        if (!compact) {
            m.arriveAt?.let { a ->
                val leave = m.leaveAt
                SectionCaption(if (leave != null) "Salida sugerida ${formatHomeTime(leave)} · llegada ~${formatHomeTime(a)}" else "Llegada estimada ~${formatHomeTime(a)}")
            }
            SectionCaption(
                (if (m.concrete) "Basado en un hecho con fuente" else "Basado en patrón horario e historial") +
                    " · índice relativo, no es cantidad de viajes ni ganancia asegurada. Vos decidís.",
            )
        }
    }
}

/** Selector de la zona donde está el conductor (se guarda en ajustes; no usa GPS). */
@Composable
fun ShiftZonePicker(city: CityPack, currentName: String?) {
    val g = DriverAiApp.graph
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Estoy en", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
        Box {
            TextButton(onClick = { open = true }, modifier = Modifier.testTag("shift_zone")) {
                Text(currentName ?: "Elegir zona", fontWeight = FontWeight.SemiBold)
                Text(" ▾", color = TextMuted)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                city.zones.sortedBy { it.name }.forEach { z ->
                    DropdownMenuItem(text = { Text(z.name) }, onClick = {
                        open = false
                        scope.launch { g.settingsRepo.update { it.copy(currentZone = z.name) } }
                    }, modifier = Modifier.testTag("shift_zone_${z.id}"))
                }
            }
        }
        Box(Modifier.weight(1f))
        SectionCaption("sin GPS")
    }
}

/** Franja de rendimiento del turno contra la referencia del conductor. */
@Composable
fun ShiftPerformanceStrip(shiftStart: Long?, stats: ShiftStats, confirmedTodayArs: Double, minGrossPerHour: Double?, dailyTargetArs: Double?) {
    Row(Modifier.fillMaxWidth().testTag("shift_strip"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StripCell(
            "EN TURNO",
            shiftStart?.let { stats.hours?.let { h -> "%d h %02d".format(h.toInt(), ((h - h.toInt()) * 60).toInt()) } ?: "0 h 00" } ?: "—",
            if (shiftStart == null) "sin iniciar" else "${stats.trips} aceptados",
            Modifier.weight(1f),
        )
        val gph = stats.grossPerHour
        StripCell(
            "\$/H OFERTAS",
            gph?.let(Fmt::ars) ?: "—",
            minGrossPerHour?.let { "ref. ${Fmt.ars(it)}" } ?: "estimado",
            Modifier.weight(1f),
            color = when {
                gph == null || minGrossPerHour == null -> MaterialTheme.colorScheme.onSurface
                gph >= minGrossPerHour -> Green
                else -> Amber
            },
        )
        StripCell(
            "COBRADO HOY",
            Fmt.ars(confirmedTodayArs),
            dailyTargetArs?.let { "meta ${(confirmedTodayArs / it * 100).toInt().coerceAtMost(999)} %" } ?: "anotado",
            Modifier.weight(1f),
            color = Green,
        )
    }
}

@Composable
private fun StripCell(label: String, value: String, caption: String, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier.background(DriverPalette.surfaceRaised, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(caption, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1)
    }
}

/** Línea de tiempo "Lo que viene": eventos con fuente y huecos por patrón (antes, Plan del día). */
@Composable
fun ShiftTimeline(moments: List<ShiftMoment>, onOpenAi: () -> Unit, aiFresh: Boolean) {
    Section("Lo que viene", Modifier.fillMaxWidth().testTag("radar_day_plan")) {
        if (moments.isEmpty()) {
            SectionCaption("No hay eventos con fuente para las próximas horas. El copiloto se guía por patrón e historial.")
        }
        moments.forEach { mo ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.width(52.dp)) {
                    Text(formatHomeTime(mo.at), style = MaterialTheme.typography.titleSmall, color = if (mo.concrete) AccentMint else TextMuted, fontWeight = FontWeight.Bold)
                    mo.until?.let { Text(formatHomeTime(it), style = MaterialTheme.typography.labelSmall, color = TextMuted) }
                }
                Column(Modifier.weight(1f)) {
                    Text(mo.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                    Text(mo.zoneName, style = MaterialTheme.typography.bodySmall, color = AccentMint)
                    SectionCaption(mo.detail + " · " + confidenceLabel(mo.confidence))
                }
            }
        }
        if (!aiFresh) {
            OutlinedButton(onClick = onOpenAi, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("plan_ask_ai")) {
                Text("Sumar eventos de hoy con IA")
            }
        }
    }
}
