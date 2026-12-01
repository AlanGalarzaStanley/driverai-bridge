package ar.driverai.bridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DayPlanner
import ar.driverai.bridge.intel.PlanEntry
import ar.driverai.bridge.intel.PlanItem
import ar.driverai.bridge.intel.PlanText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val planHm = SimpleDateFormat("HH:mm", Locale("es", "AR"))
private val planDayHm = SimpleDateFormat("EEE HH:mm", Locale("es", "AR"))
private val planDay = SimpleDateFormat("yyyyMMdd", Locale("es", "AR"))

/** Esquema del día: cada hecho con dónde, cuándo, qué hacer y con qué confianza, más lo que conviene en los huecos. */
@Composable
fun PlanDelDiaSection(onOpenAi: () -> Unit = {}) {
    val g = DriverAiApp.graph
    val forecast by g.radar.dayForecast.collectAsState()
    val cache by g.radar.cache.collectAsState()
    val settings by g.settings.collectAsState()
    val city = Cities.byId(settings.cityId)
    val f = forecast

    Section("Plan del día", Modifier.fillMaxWidth().testTag("radar_day_plan")) {
        if (f == null) {
            SectionCaption("Calculando…")
        } else {
            val now = f.generatedAt
            val aiAt = cache.aiImportedAt
            val aiFresh = aiAt != null && now - aiAt < 12 * 3_600_000L
            if (aiFresh) {
                SectionCaption("Informe IA de las ${planHm.format(Date(aiAt!!))}")
            } else {
                Button(onClick = onOpenAi, modifier = Modifier.fillMaxWidth().testTag("plan_ask_ai")) { Text("Pedir informe del día a mi IA") }
                SectionCaption("Opcional: con el informe, el plan usa los lugares y horarios reales de hoy.")
            }
            val today = planDay.format(Date(now))
            val fmt: (Long) -> String = { t -> if (planDay.format(Date(t)) == today) planHm.format(Date(t)) else planDayHm.format(Date(t)) }
            val entries = remember(f) { DayPlanner.build(f, city, f.generatedAt) }
            if (entries.none { it is PlanEntry.Event }) {
                SectionCaption("No hay eventos ni señales concretas para armar el día. Pedí el informe del día a tu IA o cargá una señal y se arma solo.")
            } else {
                entries.forEach { e ->
                    when (e) {
                        is PlanEntry.Event -> EventBlock(e.item, fmt)
                        is PlanEntry.Gap -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            StatusPill("LIBRE", DriverPalette.textMuted)
                            Text(
                                PlanText.gap(e, fmt),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            SectionCaption("El fin de cada evento es estimado salvo que diga lo contrario. Todavía no hay puntos de espera por calle: el plan indica zonas.")
        }
    }
}

@Composable
private fun EventBlock(item: PlanItem, fmt: (Long) -> String) {
    val peak = item.peak
    val accent = if (peak != null) levelColor(peak.level) else DriverPalette.textMuted
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(accent, RoundedCornerShape(3.dp)))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(PlanText.title(item), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (peak != null) StatusPill("${peak.level.label} · ${peak.index}", accent)
            }
            Text(PlanText.timing(item, fmt), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            Text(PlanText.where(item), style = MaterialTheme.typography.bodyMedium)
            Text(PlanText.action(item, fmt), style = MaterialTheme.typography.bodyMedium)
            PlanText.also(item)?.let { SectionCaption(it) }
            SectionCaption(PlanText.confidence(item))
        }
    }
}
