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
import ar.driverai.bridge.copilot.ShiftBriefSource
import ar.driverai.bridge.copilot.CopilotFeedback
import ar.driverai.bridge.copilot.CopilotLogStats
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
    val entries by g.historyRepo.entries.collectAsState(initial = emptyList())
    val shiftStart by g.historyRepo.shiftStart.collectAsState(initial = null)
    val surge by g.visibleSurge.collectAsState()
    val f = day ?: short ?: return null
    return remember(f, settings, entries, shiftStart, surge, now / 60_000L) {
        ShiftBriefSource.build(f, settings, entries, shiftStart, now, ::formatHomeTime, surge)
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
            val basis = listOfNotNull(
                "ofertas observadas".takeIf { m.observed },
                "tu historial".takeIf { m.personal },
                "hecho con fuente".takeIf { m.concrete },
            ).ifEmpty { listOf("patrón horario") }
            SectionCaption(
                "Basado en: " + basis.joinToString(", ") +
                    " · índice relativo, no es cantidad de viajes ni ganancia asegurada. Vos decidís.",
                Modifier.testTag("shift_basis"),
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
                        scope.launch { g.settingsRepo.update { it.copy(currentZone = z.name, currentZoneSetAt = System.currentTimeMillis()) } }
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
            "\$/H ACEPT.",
            gph?.let(Fmt::ars) ?: "—",
            minGrossPerHour?.let { "estim. · ref. ${Fmt.ars(it)}" } ?: "estimado",
            Modifier.weight(1f),
            color = when {
                gph == null || minGrossPerHour == null -> MaterialTheme.colorScheme.onSurface
                gph >= minGrossPerHour -> Green
                else -> Amber
            },
        )
        StripCell(
            "ANOTADO HOY",
            Fmt.ars(confirmedTodayArs),
            dailyTargetArs?.takeIf { it > 0.0 }?.let { "meta ${(confirmedTodayArs / it * 100).toInt().coerceAtMost(999)} %" } ?: "hoy",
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

/** Respuesta rápida del conductor a la recomendación vigente (queda en la bitácora del piloto). */
@Composable
fun ShiftFeedbackRow(brief: ShiftBrief, shiftStart: Long?) {
    if (shiftStart == null) return
    val m = brief.move
    if (m.action != ShiftAction.MOVERSE && m.action != ShiftAction.PREPARARSE) return
    // «Quedate en X: se viene un pico» no es un movimiento: no hay nada que responder.
    if (m.targetZoneId != null && m.targetZoneId == brief.currentZoneId) return
    val g = DriverAiApp.graph
    val scope = rememberCoroutineScope()
    val log by g.copilotLog.entries.collectAsState(initial = emptyList())
    // Solo la entrada vigente de este turno: nunca una respuesta de otro día con la misma clave.
    val current = log.firstOrNull()?.takeIf { it.key == m.key && it.at >= shiftStart } ?: return
    if (current.feedback != null) {
        SectionCaption("Anotado: ${(CopilotFeedback.entries.firstOrNull { it.name == current.feedback }?.label ?: current.feedback)}. Te sigo avisando si cambia.", Modifier.testTag("shift_feedback_done"))
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        androidx.compose.material3.Button(
            onClick = { scope.launch { g.copilotLog.feedback(current.id, CopilotFeedback.VOY, System.currentTimeMillis()) } },
            modifier = Modifier.weight(1f).testTag("shift_feedback_go"),
        ) { Text("Voy", maxLines = 1) }
        OutlinedButton(
            onClick = { scope.launch { g.copilotLog.feedback(current.id, CopilotFeedback.ME_QUEDO, System.currentTimeMillis()) } },
            modifier = Modifier.weight(1f).testTag("shift_feedback_stay"),
        ) { Text("Me quedo", maxLines = 1) }
    }
}

/** Bitácora del piloto: cuántas recomendaciones, cuántas seguiste y qué pasó después. Exporta CSV sin datos de pasajeros ni ubicación (incluye el alias de flota si el conductor lo cargó). */
@Composable
fun CopilotLogSection(tz: java.time.ZoneId, driverAlias: String?) {
    val g = DriverAiApp.graph
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val log by g.copilotLog.entries.collectAsState(initial = emptyList())
    val history by g.historyRepo.entries.collectAsState(initial = emptyList())
    val outcomes = remember(log, history) { CopilotLogStats.outcomes(log, history, history.size >= ar.driverai.bridge.data.HistoryRepository.MAX) }
    val minuteTick = System.currentTimeMillis() / 60_000L
    val st = remember(outcomes, minuteTick) { CopilotLogStats.stats(outcomes, System.currentTimeMillis()) }
    Section("Bitácora del piloto", Modifier.fillMaxWidth().testTag("copilot_log")) {
        if (log.isEmpty()) {
            SectionCaption("Se llena sola durante el turno: cada recomendación, tu respuesta y las ofertas que llegaron en los 30 min siguientes.")
            return@Section
        }
        Text("${st.recommendations} ${if (st.recommendations == 1) "recomendación" else "recomendaciones"} · ${st.withFeedback} con respuesta", style = MaterialTheme.typography.bodyMedium)
        Text("Movimientos: ${st.followedMoves} seguidos · ${st.declinedMoves} no", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        if (st.convienenAfterFollowedMove != null || st.convienenAfterStay != null) {
            SectionCaption(
                "Ofertas que convienen en 30 min: " +
                    (st.convienenAfterFollowedMove?.let { "tras moverte ${String.format(java.util.Locale.US, "%.1f", it).replace('.', ',')}" } ?: "tras moverte —") + " · " +
                    (st.convienenAfterStay?.let { "tras quedarte ${String.format(java.util.Locale.US, "%.1f", it).replace('.', ',')}" } ?: "tras quedarte —") +
                    ". Muestra chica: sirve para el piloto, no es una prueba.",
            )
        }
        SectionCaption(
            "Incluye solo hora, zona del catálogo, acción y conteos" +
                (if (!driverAlias.isNullOrBlank()) ", más tu alias de flota (lo cambiás en Ajustes)" else "") +
                ". Sin direcciones, pasajeros ni GPS. Lo compartís vos.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = {
                val body = CopilotLogStats.csv(outcomes, tz, driverAlias)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "DriverAI · bitácora del copiloto")
                    putExtra(android.content.Intent.EXTRA_TEXT, body)
                }
                ctx.startActivity(android.content.Intent.createChooser(send, "Compartir bitácora").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }, modifier = Modifier.weight(1f).testTag("copilot_log_share")) { Text("Compartir CSV", maxLines = 1) }
            TextButton(onClick = { scope.launch { g.copilotLog.clear() } }, modifier = Modifier.testTag("copilot_log_clear")) { Text("Borrar") }
        }
    }
}
