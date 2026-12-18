package ar.driverai.bridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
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

/**
 * Una recomendación de zona nunca usa verde ni ámbar: esos colores son del veredicto de una oferta.
 * Confianza alta o media: acento. Baja o sin referencia: neutro.
 */
internal fun shiftTone(b: ShiftBrief): DecisionTone = when (b.move.action) {
    ShiftAction.SIN_REFERENCIA, ShiftAction.POCA_EVIDENCIA -> DecisionTone.NEUTRAL
    else -> if (b.move.confidence >= 0.45) DecisionTone.ACCENT else DecisionTone.NEUTRAL
}

internal fun shiftColor(b: ShiftBrief): Color = toneColor(shiftTone(b))

/** Procedencia principal de una recomendación de zona. */
internal fun shiftProvenance(b: ShiftBrief): Pair<Provenance, String?> {
    val m = b.move
    return when {
        m.observed -> Provenance.OBSERVADO to "tus ofertas"
        m.concrete -> Provenance.PROGRAMADO to null
        m.personal -> Provenance.HISTORICO to "tu historial"
        else -> Provenance.HISTORICO to null
    }
}

/** Tarjeta de decisión de zona: QUÉ (acción) · CUÁNTO (traslado u hora) · POR QUÉ (un motivo) · QUÉ HAGO. */
@Composable
fun ShiftHeroCard(
    brief: ShiftBrief,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    header: (@Composable () -> Unit)? = null,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val m = brief.move
    val (prov, provDetail) = shiftProvenance(brief)
    val combinedActions: (@Composable ColumnScope.() -> Unit)? =
        if (header == null && actions == null) null
        else {
            {
                header?.invoke()
                actions?.invoke(this)
            }
        }
    val leave = m.leaveAt
    val number: String?
    val side: String?
    when {
        leave != null && m.action == ShiftAction.PREPARARSE -> { number = formatHomeTime(leave); side = "salida" }
        m.travel != null && m.action == ShiftAction.MOVERSE -> { number = "≈${m.travel.minutes} min"; side = "de traslado" }
        else -> { number = null; side = null }
    }
    Column(modifier.fillMaxWidth().semantics { contentDescription = "${m.action.label}. ${m.title}" }) {
        DecisionCard(
            verdict = m.action.label,
            tone = shiftTone(brief),
            verdictModifier = Modifier.testTag("shift_action"),
            trailing = { ConfidenceChip(m.confidence) },
            number = number,
            numberSide = side,
            title = m.title,
            titleModifier = Modifier.testTag("shift_title"),
            reason = m.reasons.firstOrNull(),
            chips = {
                ProvenanceChip(prov, provDetail, Modifier.testTag("shift_basis"))
                if (!compact && m.arriveAt != null) Text("llegás ≈${formatHomeTime(m.arriveAt)}", style = MaterialTheme.typography.labelSmall, color = DriverPalette.text2)
            },
            actions = combinedActions,
        )
    }
}

/** Selector de la zona donde está el conductor (se guarda en ajustes; no usa GPS). */
@Composable
fun ShiftZonePicker(city: CityPack, currentName: String?) {
    val g = DriverAiApp.graph
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f, fill = false)) {
            OutlinedButton(
                onClick = { open = true },
                shape = RoundedCornerShape(50),
                border = androidx.compose.foundation.BorderStroke(1.dp, DriverPalette.hairline),
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = DriverPalette.sheen),
                modifier = Modifier.heightIn(min = 48.dp).testTag("shift_zone"),
            ) {
                androidx.compose.material3.Icon(DriverIcons.Pin, contentDescription = null, tint = DriverPalette.accent, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                if (currentName != null) Text("Estoy en ", style = MaterialTheme.typography.labelLarge, color = DriverPalette.text2, maxLines = 1)
                Text(currentName ?: "Elegí tu zona", style = MaterialTheme.typography.labelLarge, color = DriverPalette.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                androidx.compose.material3.Icon(DriverIcons.ChevronDown, contentDescription = null, tint = DriverPalette.text2, modifier = Modifier.padding(start = 4.dp).size(16.dp))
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
        Text("sin GPS", style = MaterialTheme.typography.labelSmall, color = DriverPalette.text3, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Fila de métricas del turno: En turno · $/h ≈ · Cobrado hoy. */
@Composable
fun ShiftPerformanceStrip(
    shiftStart: Long?,
    stats: ShiftStats,
    confirmedTodayArs: Double,
    minGrossPerHour: Double?,
    dailyTargetArs: Double?,
    onIncome: (() -> Unit)? = null,
    incomeModifier: Modifier = Modifier,
    incomeValueModifier: Modifier = Modifier,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min)
            .driverSurface(DriverRadius.card, top = DriverPalette.surfaceRaised, bottom = DriverPalette.surface)
            .testTag("shift_strip"),
    ) {
        StripCell(
            "En turno",
            shiftStart?.let { stats.hours?.let { h -> "%d h %02d".format(h.toInt(), ((h - h.toInt()) * 60).toInt()) } ?: "0 h 00" } ?: "—",
            if (shiftStart == null) "sin iniciar" else "${stats.trips} aceptados",
            Modifier.weight(1f),
        )
        StripDivider()
        val gph = stats.grossPerHour
        StripCell(
            "\$/h ≈",
            gph?.let(Fmt::ars) ?: "—",
            minGrossPerHour?.let { "mín. ${Fmt.ars(it)}" } ?: "estimado",
            Modifier.weight(1f),
            color = when {
                gph == null || minGrossPerHour == null -> DriverPalette.text
                gph >= minGrossPerHour -> DriverPalette.decConviene
                else -> DriverPalette.decRevisar
            },
        )
        StripDivider()
        StripCell(
            "Cobrado hoy",
            Fmt.ars(confirmedTodayArs),
            dailyTargetArs?.takeIf { it > 0.0 }?.let { "Meta ${Fmt.ars(it)} · ${(confirmedTodayArs / it * 100).toInt().coerceAtMost(999)} %" } ?: "sin meta",
            Modifier.weight(1f).then(incomeModifier).then(if (onIncome != null) Modifier.clickable(onClick = onIncome) else Modifier),
            valueModifier = incomeValueModifier,
        )
    }
}

@Composable
private fun StripCell(label: String, value: String, caption: String, modifier: Modifier, color: Color = DriverPalette.text, valueModifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DriverPalette.text3, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.ExtraBold, maxLines = 1, modifier = valueModifier)
        Text(caption, style = MaterialTheme.typography.labelSmall, color = DriverPalette.text3, maxLines = 2)
    }
}

@Composable
private fun StripDivider() {
    androidx.compose.foundation.layout.Box(Modifier.padding(vertical = 14.dp).width(1.dp).fillMaxHeight().background(DriverPalette.hairline))
}

/** Línea de tiempo "Lo que viene": eventos con fuente y huecos por patrón (antes, Plan del día). */
@Composable
fun ShiftTimeline(moments: List<ShiftMoment>, onOpenAi: () -> Unit, aiFresh: Boolean) {
    Section("Lo que viene", Modifier.fillMaxWidth().testTag("radar_day_plan")) {
        if (moments.isEmpty()) {
            EmptyState("Sin eventos programados", "Por ahora DriverAI se guía por el patrón de cada hora y tu historial.")
        }
        moments.forEach { mo ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.width(52.dp)) {
                    Text(formatHomeTime(mo.at), style = MaterialTheme.typography.titleSmall, color = DriverPalette.text, fontWeight = FontWeight.Bold)
                    mo.until?.let { Text(formatHomeTime(it), style = MaterialTheme.typography.labelSmall, color = DriverPalette.text3) }
                }
                Column(Modifier.weight(1f)) {
                    Text(mo.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                    Text(mo.zoneName, style = MaterialTheme.typography.bodyMedium, color = DriverPalette.text2)
                    ProvenanceChip(if (mo.concrete) Provenance.PROGRAMADO else Provenance.HISTORICO, modifier = Modifier.padding(top = 4.dp))
                }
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
        SectionCaption("Anotado: ${(CopilotFeedback.entries.firstOrNull { it.name == current.feedback }?.label ?: current.feedback)}. Si cambia, te aviso.", Modifier.testTag("shift_feedback_done"))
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
        Text("${st.recommendations} ${if (st.recommendations == 1) "recomendación" else "recomendaciones"} · respondiste ${st.withFeedback}", style = MaterialTheme.typography.bodyMedium)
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
