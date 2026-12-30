package ar.driverai.bridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.LocalUriHandler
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
import ar.driverai.bridge.intel.EventImpactRank
import ar.driverai.bridge.intel.FlightCruiseIntel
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
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); clock = System.currentTimeMillis() } }

    LaunchedEffect(Unit) { g.radar.refreshIfStale() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = DriverSpace.screen, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ScreenTitle("", "Mapa", "¿Dónde puede haber más actividad? · ${city.name}")

        val f = forecast
        if (f == null) {
            Section("Calculando", Modifier.testTag("radar_loading")) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else {
            val brief = rememberShiftBrief(clock)
            val aiAt = cache.aiImportedAt
            val aiFresh = AiReport.isFresh(aiAt, clock)
            val allSignals = IntelRepository.allSignals(cache, now = clock)
            val freshSignals = allSignals.filterNot { DemandRadar.isStale(it, clock) }
            val staleSignalCount = allSignals.size - freshSignals.size

            ShiftZonePicker(city, brief?.currentZoneName ?: settings.currentZone)

            RadarMapCard(f, freshSignals, city, settings.currentZone ?: settings.homeZone)

            if (brief != null && brief.bestNow.isNotEmpty()) {
                Section("Mejores zonas ahora", Modifier.fillMaxWidth().testTag("radar_top")) {
                    brief.bestNow.forEachIndexed { i, w -> ZoneRecommendationCard(i + 1, w) }
                }
            }
            f.warnings.forEach { Notice(it) }

            if (brief != null) ShiftTimeline(brief.moments, onOpenAi, aiFresh)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                SecondaryButton(if (aiFresh) "Actualizar eventos con IA" else "Sumar eventos con IA", onOpenAi, Modifier.fillMaxWidth().testTag("radar_ai"))
                SecondaryButton("Anotar dinámica o evento", { showAdd = true }, Modifier.fillMaxWidth().testTag("radar_add_signal"))
            }
            Text(
                "Actualizado ${hhmm.format(Date(f.generatedAt))}" + when {
                    aiFresh -> " · eventos de las ${hhmm.format(Date(aiAt!!))}"
                    else -> ""
                },
                style = MaterialTheme.typography.bodySmall, color = DriverPalette.text3,
            )
        }

        TextButton(onClick = { details = !details }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("radar_details")) {
            Text(if (details) "Ocultar fuentes y clima" else "Fuentes y clima", style = MaterialTheme.typography.labelLarge)
        }
        if (details) {
            val allSignals = IntelRepository.allSignals(cache, now = clock)
            val signals = allSignals.filterNot { DemandRadar.isStale(it, clock) }
            val staleSignalCount = allSignals.size - signals.size
            Section("Eventos vigentes") {
                if (staleSignalCount > 0) SectionCaption("Se omitieron $staleSignalCount señal(es) vencida(s) o desactualizada(s); no se usan en el mapa ni en el cálculo.")
                if (signals.isEmpty()) EmptyState("Todavía no hay eventos", "Sumalos con IA, actualizá las fuentes o anotá un paro, partido o vuelo.")
                EventImpactRank.rank(signals, city, clock, settings.currentZone ?: settings.homeZone).take(25).forEach { ranked ->
                    SignalRow(ranked, onDelete = when (ranked.signal.origin) {
                        SignalOrigin.CONDUCTOR -> ({ g.radar.removeManual(ranked.signal.id) })
                        SignalOrigin.IA_EXTERNA -> ({ g.radar.removeAi(ranked.signal.id) })
                        else -> null
                    })
                }
                SecondaryButton(if (refreshing) "Actualizando…" else "Actualizar fuentes públicas", { g.radar.refresh() }, Modifier.fillMaxWidth().testTag("radar_refresh"), enabled = !refreshing)
            }

            Section("Estado de fuentes") {
                if (cache.sources.isEmpty()) SectionCaption("Sin consultas todavía. Funciona igual con el patrón de cada hora, feriados y tu historial.")
                FlightCruiseIntel.officialSources().forEach { (name, url) ->
                    SectionCaption("$name · $url")
                }
                cache.sources.forEach { st ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).clip(androidx.compose.foundation.shape.CircleShape).then(if (st.ok) Modifier.background(DriverPalette.text) else Modifier.border(1.5.dp, DriverPalette.text3, androidx.compose.foundation.shape.CircleShape)))
                        Column(Modifier.weight(1f)) {
                            Text(st.name + if (st.ok) "" else " · sin datos", style = MaterialTheme.typography.bodyMedium)
                            SectionCaption("${st.message} · ${hhmm.format(Date(st.checkedAt))}")
                        }
                    }
                }
            }

            RadarWeatherCard()

            Section("Cómo leer el mapa") {
                SectionCaption(
                    "El índice 0–100 se calcula en tu teléfono. Combina el patrón de cada zona por hora y tipo de día, los eventos programados " +
                        "(partidos, shows, vuelos, paros, lluvia) y tu historial de ofertas. Más claro y más grande = más movida comparada con las otras zonas.",
                )
            }
        }
        HonestyFooter()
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
            .background(DriverPalette.surfaceRaised, RoundedCornerShape(DriverRadius.control))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("$rank", style = MaterialTheme.typography.labelLarge, color = DriverPalette.text3)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(w.zoneName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(w.topReason?.label ?: "Suele moverse a esta hora", style = MaterialTheme.typography.bodySmall, color = DriverPalette.text2, maxLines = 2)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${w.index}", style = MaterialTheme.typography.headlineSmall, color = levelColor(w.level), fontWeight = FontWeight.Bold)
                Text(w.level.label, style = MaterialTheme.typography.labelSmall, color = DriverPalette.text2)
            }
        }
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.align(Alignment.End).testTag("radar_zone_expand_$rank"),
        ) { Text(if (expanded) "Ocultar" else "¿Por qué?") }
        if (expanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ProvenanceChip(if (w.topReason?.sourceName != null) Provenance.PROGRAMADO else Provenance.HISTORICO)
                ConfidenceChip(w.confidence)
            }
            SectionCaption("Franja ${hhmm.format(Date(w.slotStart))}–${hhmm.format(Date(w.slotEnd))}")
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

private fun signalProvenance(origin: SignalOrigin): Provenance = when (origin) {
    SignalOrigin.API_PUBLICA -> Provenance.PROGRAMADO
    SignalOrigin.IA_EXTERNA -> Provenance.ESTIMADO
    SignalOrigin.CONDUCTOR -> Provenance.OBSERVADO
    SignalOrigin.PATRON_GENERAL, SignalOrigin.TU_HISTORIAL -> Provenance.HISTORICO
}

@Composable
private fun SignalRow(ranked: EventImpactRank.Ranked, onDelete: (() -> Unit)?) {
    val s = ranked.signal
    val (from, to) = ranked.impactFrom to ranked.impactTo
    val uriHandler = LocalUriHandler.current
    Column(
        Modifier.fillMaxWidth()
            .background(DriverPalette.surfaceRaised, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ProvenanceChip(signalProvenance(s.origin), if (s.origin == SignalOrigin.IA_EXTERNA) "IA sin verificar · ${s.kind.label}" else s.kind.label)
        }
        Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(ranked.label, style = MaterialTheme.typography.labelLarge, color = DriverPalette.text)
            ConfidenceChip(s.confidence)
        }
        SectionCaption(ranked.reason)
        SectionCaption("Fin estimado ${hhmm.format(Date(ranked.endsAt))} · impacto ${hhmm.format(Date(from))}–${hhmm.format(Date(to))}")
        ranked.waitHint?.let { SectionCaption(it) }
        FlightCruiseIntel.displayLine(s)?.let { SectionCaption(it) }
        s.volumeDetails?.let { SectionCaption("Dato de la fuente: $it") }
        ar.driverai.bridge.intel.RadarSheetText.capacityLines(s.capacity, s.reportedCapacity) {
            "%,d".format(Locale.forLanguageTag("es-AR"), it)
        }.forEach { SectionCaption(it) }
        SectionCaption("Consultado por DriverAI: ${dayHhmm.format(Date(s.fetchedAt))}")
        s.sourceUpdatedAt?.let { SectionCaption("Fuente actualizada: ${dayHhmm.format(Date(it))}") }
            ?: SectionCaption("La fuente no informa su hora de actualización.")
        s.validUntil?.let { SectionCaption("Vigente hasta ${dayHhmm.format(Date(it))}") }
        if (s.kind == SignalKind.VUELOS && s.flightMovement != ar.driverai.bridge.intel.FlightMovement.ARRIVAL) {
            SectionCaption("${dayHhmm.format(Date(s.startAt))} · sin impacto puntuado: partida o dirección no confirmada")
        } else {
            SectionCaption("Inicio ${dayHhmm.format(Date(s.startAt))}")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.sourceName, style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.weight(1f), maxLines = 1)
            s.sourceUrl?.let { url -> TextButton(onClick = { uriHandler.openUri(url) }) { Text("Abrir fuente") } }
            onDelete?.let { TextButton(onClick = it) { Text("Quitar") } }
        }
        if (s.origin == SignalOrigin.IA_EXTERNA) {
            SectionCaption("Sumado con IA: verificá la fuente y el horario antes de moverte.")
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
    OTRO("Otro", SignalKind.OTRO, true, emptySet()),
    OBSERVACION_UBER("Dinámica que ves en la app", SignalKind.OTRO, false, emptySet()),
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
        title = { Text(if (isHeatObservation) "Anotar dinámica" else "Anotar evento") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionCaption("Se guarda solo en tu teléfono. Es lo que vos viste: no es un dato oficial de la app ni promete viajes.")
                ChipRow(Template.entries.toList(), { it.label }, template) { template = it; venue = null; zone = null }
                if (isHeatObservation) {
                    Text("Zona", style = MaterialTheme.typography.labelLarge)
                    ChipRow(city.zones, { it.name }, zone) { zone = it }
                    Text("Intensidad que muestra el mapa", style = MaterialTheme.typography.labelLarge)
                    ChipRow(listOf("Normal", "Alta", "Surge"), { it }, observedHeat) { observedHeat = it }
                    SectionCaption("Anotá lo que ves ahora en el mapa de tu app. Vence en 15 minutos.")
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
