package ar.driverai.bridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.data.MoneyLedgerRepository
import ar.driverai.bridge.data.ShiftCalculator
import ar.driverai.bridge.intel.AiReport
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.CityPack
import ar.driverai.bridge.intel.CityZone
import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.IntelRepository
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.Symbols
import ar.driverai.bridge.intel.Venue
import ar.driverai.bridge.intel.VenueKind
import ar.driverai.bridge.intel.ZoneWindow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val hhmm = SimpleDateFormat("HH:mm", Locale("es", "AR"))
private val dayHhmm = SimpleDateFormat("EEE d/M HH:mm", Locale("es", "AR"))

/** Misma paleta que el mapa: un nivel tiene un solo color en toda la app. */
internal fun levelColor(l: DemandLevel): Color = RadarColors.of(l)

internal fun confidenceLabel(c: Double): String = when {
    c >= 0.65 -> "confianza alta"
    c >= 0.45 -> "confianza media"
    else -> "confianza baja"
}

@Composable
fun RadarScreen(onOpenAi: () -> Unit = {}) {
    val g = DriverAiApp.graph
    val forecast by g.radar.forecast.collectAsState()
    val cache by g.radar.cache.collectAsState()
    val refreshing by g.radar.refreshing.collectAsState()
    val settings by g.settings.collectAsState()
    val city = Cities.byId(settings.cityId)
    var showAdd by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    val shiftStart by g.historyRepo.shiftStart.collectAsState(initial = null)
    val history by g.historyRepo.entries.collectAsState(initial = emptyList())
    val moneyEntries by g.walletRepo.entries.collectAsState(initial = emptyList())
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); clock = System.currentTimeMillis() } }

    LaunchedEffect(Unit) { g.radar.refreshIfStale() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        ScreenTitle("TURNO", "Tu copiloto en tiempo real", city.name)

        val f = forecast
        if (f == null) {
            Section("Calculando", Modifier.testTag("radar_loading")) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else {
            val brief = rememberShiftBrief(clock)
            val stats = remember(history, shiftStart, clock) { ShiftCalculator.compute(history, shiftStart, clock) }
            val moneyToday = java.time.LocalDate.now().let { today -> remember(moneyEntries, today) { MoneyLedgerRepository.summarize(moneyEntries, today) } }
            val aiAt = cache.aiImportedAt
            val aiFresh = AiReport.isFresh(aiAt, clock)

            Section("Ahora", Modifier.fillMaxWidth().testTag("radar_now")) {
                ShiftZonePicker(city, brief?.currentZoneName)
                if (brief != null) ShiftHeroCard(brief)
                if (brief != null) ShiftFeedbackRow(brief, shiftStart)
                if (shiftStart == null) {
                    OutlinedButton(
                        onClick = { scope.launch { g.historyRepo.startShift(System.currentTimeMillis()) } },
                        modifier = Modifier.fillMaxWidth().testTag("shift_start"),
                    ) { Text("Iniciar turno: activar pulso, avisos y bitácora", maxLines = 2) }
                }
                if (brief != null && brief.bestNow.isNotEmpty()) {
                    SectionCaption("Ranking de esta franja · tocá \"¿Por qué?\" para ver el motivo")
                    brief.bestNow.forEachIndexed { i, w -> ZoneRecommendationCard(i + 1, w) }
                }
                f.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = DriverPalette.warning) }
                SectionCaption(
                    "Actualizado ${hhmm.format(Date(f.generatedAt))} · " +
                        when {
                            aiFresh -> "informe IA de las ${hhmm.format(Date(aiAt!!))} (${cache.aiSignals.size} señales)"
                            aiAt != null -> "informe IA vencido"
                            else -> "sin informe IA de hoy"
                        } + " · clima y fuentes públicas en Detalles",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Button(onClick = onOpenAi, modifier = Modifier.weight(1f).testTag("radar_ai")) { Text(if (aiFresh) "Refrescar IA" else "Usar IA", maxLines = 1) }
                    OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.weight(1f).testTag("radar_add_signal")) { Text("+ Señal", maxLines = 1) }
                }
            }

            ShiftPerformanceStrip(shiftStart, stats, moneyToday.incomeArs, settings.minGrossPerHour, settings.dailyTargetArs)

            if (brief != null) ShiftTimeline(brief.moments, onOpenAi, aiFresh)

            RadarMapCard(f, IntelRepository.allSignals(cache), city, settings.currentZone ?: settings.homeZone)
            val now = f.now()

            if (details) {

                Section("Top zonas en esta franja") {
                    now.take(3).forEachIndexed { i, w -> ZoneRow(i + 1, w) }
                }

                Section("Próximas 6 horas") {
                    SectionCaption("Mejor zona prevista por franja de ${f.slotMinutes} min")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        f.bestPerSlot().forEach { w ->
                            Column(Modifier.width(92.dp)) {
                                Text(hhmm.format(Date(w.slotStart)), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Text(w.zoneName, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                Text("${w.index}", style = MaterialTheme.typography.titleMedium, color = levelColor(w.level), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                val peaks = f.upcomingPeaks()
                Section("Picos por eventos y señales") {
                    if (peaks.isEmpty()) SectionCaption("No hay picos concretos detectados en las próximas horas.")
                    peaks.take(6).forEach { w ->
                        Text("${hhmm.format(Date(w.slotStart))} · ${w.zoneName} · ${w.level.label} (${w.index})", style = MaterialTheme.typography.bodyMedium)
                        w.topReason?.let { SectionCaption(it.label) }
                    }
                }
            }
        }

        TextButton(onClick = { details = !details }, modifier = Modifier.fillMaxWidth().testTag("radar_details")) {
            Text(if (details) "Ocultar detalles" else "Ver señales, fuentes y clima")
        }
        if (details) {
            val signals = IntelRepository.allSignals(cache)
                .sortedWith(compareByDescending<DemandSignal> { it.operationalPriority }.thenBy { it.startAt })
            Section("Señales en uso") {
                if (signals.isEmpty()) SectionCaption("Todavía no hay señales. Actualizá con IA, actualizá fuentes o cargá un paro, partido, vuelo o crucero.")
                signals.take(25).forEach { s ->
                    SignalRow(s, onDelete = when (s.origin) {
                        SignalOrigin.CONDUCTOR -> ({ g.radar.removeManual(s.id) })
                        SignalOrigin.IA_EXTERNA -> ({ g.radar.removeAi(s.id) })
                        else -> null
                    })
                }
                OutlinedButton(onClick = { g.radar.refresh() }, enabled = !refreshing, modifier = Modifier.testTag("radar_refresh")) {
                    Text(if (refreshing) "Actualizando…" else "Actualizar fuentes públicas")
                }
            }

            Section("Estado de fuentes") {
                if (cache.sources.isEmpty()) SectionCaption("Sin consultas todavía. Funciona igual con patrón general, feriados fijos y tu historial.")
                cache.sources.forEach { st ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(if (st.ok) "OK" else "Sin datos", if (st.ok) DriverPalette.success else DriverPalette.warning)
                        Column(Modifier.weight(1f)) {
                            Text(st.name, style = MaterialTheme.typography.bodyMedium)
                            SectionCaption("${st.message} · ${hhmm.format(Date(st.checkedAt))}")
                        }
                    }
                }
            }

            CopilotLogSection(runCatching { java.time.ZoneId.of(city.timeZone) }.getOrDefault(java.time.ZoneId.of("America/Argentina/Buenos_Aires")), settings.fleetDriverAlias)

            RadarWeatherCard()
            ServerContextCard(System.currentTimeMillis())

            Section("Cómo leer el radar") {
                SectionCaption(
                    "El índice 0–100 se calcula en tu teléfono y combina el patrón típico de cada zona por hora y tipo de día, señales concretas (partidos, shows, vuelos, cruceros, paros, lluvia, informe IA) " +
                        "con su horario de salida estimado y tu propio historial de ofertas. No es demanda medida ni promesa de ganancia: es una guía explicable. Vos decidís.",
                )
            }
        }
    }

    if (showAdd) AddSignalDialog(city = city, onDismiss = { showAdd = false }) { sig ->
        g.radar.addManual(sig)
        showAdd = false
    }
}

@Composable
private fun ZoneRecommendationCard(rank: Int, w: ZoneWindow) {
    var expanded by remember(w.zoneName, w.slotStart) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .background(DriverPalette.surfaceRaised, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$rank", style = MaterialTheme.typography.labelLarge, color = TextMuted)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(w.zoneName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(w.topReason?.label ?: "Patrón horario e histórico", style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 2)
            }
            StatusPill(w.level.label, levelColor(w.level))
            Text("${w.index}", style = MaterialTheme.typography.titleLarge, color = levelColor(w.level), fontWeight = FontWeight.Bold)
        }
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.align(Alignment.End).testTag("radar_zone_expand_$rank"),
        ) { Text(if (expanded) "Ocultar detalles" else "¿Por qué?") }
        if (expanded) {
            SectionCaption("Índice relativo: ${w.index}/100 · ${confidenceLabel(w.confidence)}")
            SectionCaption("Franja: ${hhmm.format(Date(w.slotStart))}–${hhmm.format(Date(w.slotEnd))}")
            SectionCaption("No representa cantidad de pedidos ni ganancia garantizada.")
        }
    }
}

@Composable
private fun ZoneRow(rank: Int, w: ZoneWindow) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$rank", style = MaterialTheme.typography.titleMedium, color = TextMuted, modifier = Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(w.zoneName, style = MaterialTheme.typography.bodyLarge)
            SectionCaption((w.topReason?.label ?: "Patrón general") + " · " + confidenceLabel(w.confidence))
        }
        Text("${w.index}", style = MaterialTheme.typography.titleMedium, color = levelColor(w.level), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun signalKindColor(kind: SignalKind): Color = when (kind) {
    SignalKind.EVENTO_DEPORTIVO, SignalKind.EVENTO_SHOW -> DriverPalette.mint
    SignalKind.VUELOS, SignalKind.CRUCERO -> DriverPalette.blue
    SignalKind.PARO_TRANSPORTE -> DriverPalette.danger
    SignalKind.CLIMA -> DriverPalette.blue
    SignalKind.FERIADO -> DriverPalette.gold
    SignalKind.OTRO -> DriverPalette.textMuted
}

private fun signalOriginColor(origin: SignalOrigin): Color = when (origin) {
    SignalOrigin.API_PUBLICA -> DriverPalette.success
    SignalOrigin.CONDUCTOR -> DriverPalette.blue
    SignalOrigin.PATRON_GENERAL -> DriverPalette.textMuted
    SignalOrigin.TU_HISTORIAL -> DriverPalette.mint
    SignalOrigin.IA_EXTERNA -> DriverPalette.warning
}

@Composable
private fun SignalRow(s: DemandSignal, onDelete: (() -> Unit)?) {
    val (from, to) = DemandRadar.impactWindow(s)
    Column(
        Modifier.fillMaxWidth()
            .background(DriverPalette.surfaceRaised, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusPill(s.kind.label, signalKindColor(s.kind))
            StatusPill(s.origin.label, signalOriginColor(s.origin))
        }
        Text("${Symbols.kind(s.kind)} ${s.title}", style = MaterialTheme.typography.titleMedium, maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusPill(s.operationalPriorityLabel, when {
                s.operationalPriority >= 0.62 -> DriverPalette.danger
                s.operationalPriority >= 0.42 -> DriverPalette.warning
                else -> DriverPalette.textMuted
            })
            SectionCaption("confianza ${(s.confidence * 100).toInt()}%")
        }
        s.volumeDetails?.let { SectionCaption("Dato de la fuente: $it") }
        s.capacity?.let { SectionCaption("Aforo del recinto: ${"%,d".format(Locale.forLanguageTag("es-AR"), it)} personas (capacidad, no asistencia confirmada)") }
        SectionCaption("Consultado por DriverAI: ${dayHhmm.format(Date(s.fetchedAt))}")
        s.sourceUpdatedAt?.let { SectionCaption("Fuente actualizada: ${dayHhmm.format(Date(it))}") }
            ?: SectionCaption("La fuente no informa su hora de actualización.")
        s.validUntil?.let { SectionCaption("Vigencia de esta señal: hasta ${dayHhmm.format(Date(it))}") }
        SectionCaption("${dayHhmm.format(Date(s.startAt))} · impacto ${hhmm.format(Date(from))}–${hhmm.format(Date(to))}")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(confidenceLabel(s.confidence), if (s.confidence >= 0.65) DriverPalette.success else DriverPalette.warning)
            Text(s.sourceName, style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.weight(1f), maxLines = 1)
            onDelete?.let { TextButton(onClick = it) { Text("Quitar") } }
        }
        if (s.origin == SignalOrigin.IA_EXTERNA) {
            SectionCaption("Señal importada: verificá la fuente y el horario antes de decidir.")
        }
    }
}

private enum class Template(val label: String, val kind: SignalKind, val citywide: Boolean, val venueKinds: Set<VenueKind>) {
    PARO_COLECTIVOS("Paro de colectivos", SignalKind.PARO_TRANSPORTE, true, emptySet()),
    PARO_SUBTE("Paro de subte", SignalKind.PARO_TRANSPORTE, true, emptySet()),
    PARO_TRENES("Paro de trenes", SignalKind.PARO_TRANSPORTE, true, emptySet()),
    PARTIDO("Partido", SignalKind.EVENTO_DEPORTIVO, false, setOf(VenueKind.ESTADIO_FUTBOL)),
    RECITAL("Recital / show", SignalKind.EVENTO_SHOW, false, setOf(VenueKind.ESTADIO_FUTBOL, VenueKind.ARENA, VenueKind.TEATRO, VenueKind.PREDIO)),
    VUELOS("Pico de vuelos", SignalKind.VUELOS, false, setOf(VenueKind.AEROPUERTO)),
    CRUCERO("Llega un crucero", SignalKind.CRUCERO, false, setOf(VenueKind.PUERTO)),
    LLUVIA("Lluvia fuerte", SignalKind.CLIMA, true, emptySet()),
    OTRO("Otra", SignalKind.OTRO, true, emptySet()),
    OBSERVACION_UBER("Heatmap Uber observado", SignalKind.OTRO, false, emptySet()),
}

@Composable
private fun AddSignalDialog(city: CityPack, onDismiss: () -> Unit, onAdd: (DemandSignal) -> Unit) {
    var template by remember { mutableStateOf(Template.PARO_COLECTIVOS) }
    var venue by remember { mutableStateOf<Venue?>(null) }
    var zone by remember { mutableStateOf<CityZone?>(null) }
    var observedHeat by remember { mutableStateOf("Alta") }
    var startOffsetH by remember { mutableStateOf(0) }
    var durationH by remember { mutableStateOf(3) }
    var note by remember { mutableStateOf("") }
    val venues = city.venues.filter { it.kind in template.venueKinds }
    val isHeatObservation = template == Template.OBSERVACION_UBER

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isHeatObservation) "Registrar mapa de Uber" else "Cargar señal") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionCaption("Se guarda solo en tu teléfono. Las observaciones del mapa son manuales, no un feed oficial ni una garantía de viajes.")
                ChipRow(Template.entries.toList(), { it.label }, template) { template = it; venue = null; zone = null }
                if (isHeatObservation) {
                    Text("Zona que ves en Uber Driver", style = MaterialTheme.typography.labelLarge)
                    ChipRow(city.zones, { it.name }, zone) { zone = it }
                    Text("Intensidad que muestra el mapa", style = MaterialTheme.typography.labelLarge)
                    ChipRow(listOf("Normal", "Alta", "Surge"), { it }, observedHeat) { observedHeat = it }
                    SectionCaption("Miralo en Uber Driver y registrá lo que ves ahora. La observación vence en 15 minutos.")
                } else if (!template.citywide) {
                    Text("Lugar", style = MaterialTheme.typography.labelLarge)
                    ChipRow(venues, { it.name }, venue) { venue = it }
                }
                if (!isHeatObservation) {
                    Text("Empieza", style = MaterialTheme.typography.labelLarge)
                    ChipRow(listOf(0, 1, 2, 3, 4, 6), { if (it == 0) "Ahora" else "en $it h" }, startOffsetH) { startOffsetH = it }
                    Text("Dura", style = MaterialTheme.typography.labelLarge)
                    ChipRow(listOf(2, 3, 6, 12, 24), { "$it h" }, durationH) { durationH = it }
                }
                OutlinedTextField(value = note, onValueChange = { note = it.take(60) }, label = { Text("Detalle opcional, sin datos personales") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                enabled = if (isHeatObservation) zone != null else template.citywide || venue != null,
                onClick = {
                    val now = System.currentTimeMillis()
                    val signal = if (isHeatObservation) {
                        val selectedZone = zone ?: return@Button
                        IntelRepository.platformHeatmapObservation(selectedZone.id, selectedZone.name, observedHeat, now, note)
                    } else {
                        val start = now + startOffsetH * 3_600_000L
                        val title = listOfNotNull(template.label, venue?.name, note.takeIf { it.isNotBlank() }).joinToString(" · ")
                        val intensity = when (template) {
                            Template.PARO_COLECTIVOS, Template.PARO_TRENES -> 0.9
                            Template.PARO_SUBTE -> 0.6
                            Template.LLUVIA -> 0.7
                            Template.PARTIDO, Template.RECITAL -> DemandRadar.intensityForCapacity(venue?.capacity)
                            else -> 0.5
                        }
                        val end = if (template.kind == SignalKind.EVENTO_DEPORTIVO || template.kind == SignalKind.EVENTO_SHOW) null else start + durationH * 3_600_000L
                        IntelRepository.manualSignal(template.kind, title, venue?.zoneId, start, end, intensity, now, venue)
                    }
                    signal?.let(onAdd)
                },
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun <T> ChipRow(items: List<T>, label: (T) -> String, selected: T?, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item -> FilterChip(selected = item == selected, onClick = { onSelect(item) }, label = { Text(label(item), maxLines = 1) }) }
    }
}
