package ar.driverai.bridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.copilot.OfferPulse
import ar.driverai.bridge.copilot.OfferPulseCalc
import ar.driverai.bridge.copilot.VisibleSurge
import ar.driverai.bridge.data.HistoryEntry

/**
 * Pulso observado del turno: solo ofertas que el teléfono realmente leyó.
 * No representa la demanda total de la zona ni predice ingresos.
 */
@Composable
fun ObservedTurnPulseCard(
    entries: List<HistoryEntry>,
    shiftStart: Long?,
    now: Long,
    zoneId: String?,
    zoneSetAt: Long?,
    surge: VisibleSurge?,
    modifier: Modifier = Modifier,
) {
    val pulse = OfferPulseCalc.pulse(entries, now, shiftStart, zoneId, surge, zoneSetAt)
    Column(
        modifier.fillMaxWidth()
            .driverSurface(DriverRadius.card, top = DriverPalette.surfaceRaised, bottom = DriverPalette.surface)
            .padding(14.dp)
            .testTag("observed_turn_pulse"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Pulso observado", style = MaterialTheme.typography.titleSmall, color = DriverPalette.text, fontWeight = FontWeight.ExtraBold)
        if (pulse == null) {
            Text("Iniciá el turno para medir las ofertas que llegan al teléfono.", style = MaterialTheme.typography.bodySmall, color = DriverPalette.text2)
            return@Column
        }
        val state = when {
            pulse.hot -> "ENTRA TRABAJO / EXTRA VISIBLE"
            pulse.dry -> "SIN OFERTAS RECIENTES"
            else -> "SIN SEÑAL FUERTE"
        }
        Text(state, style = MaterialTheme.typography.labelMedium, color = DriverPalette.accent, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PulseMetric("Ofertas", pulse.offers.toString(), Modifier.weight(1f))
            PulseMetric("Convienen", pulse.convienen.toString(), Modifier.weight(1f))
            PulseMetric("Última hace", "${pulse.minutesSinceLast} min", Modifier.weight(1f))
        }
        val extraLine = pulse.maxExtraArs?.let { " · extra máx. visto: ${ar.driverai.bridge.engine.Fmt.ars(it)}" }.orEmpty()
        Text(
            "Ventana de 30 min$extraLine",
            style = MaterialTheme.typography.bodySmall,
            color = DriverPalette.text2,
        )
        Text(
            "Cuenta solo ofertas leídas en este turno y zona; no mide toda la demanda ni garantiza ganancias.",
            style = MaterialTheme.typography.labelSmall,
            color = DriverPalette.text3,
        )
    }
}

@Composable
private fun PulseMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .driverSurface(DriverRadius.small, top = DriverPalette.sheen, bottom = DriverPalette.surface)
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DriverPalette.text2)
        Text(value, style = MaterialTheme.typography.titleMedium, color = DriverPalette.text, fontWeight = FontWeight.ExtraBold)
    }
}
