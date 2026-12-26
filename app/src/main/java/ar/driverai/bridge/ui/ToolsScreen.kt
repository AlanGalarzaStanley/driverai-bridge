package ar.driverai.bridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.intel.Cities

/**
 * Más = todo lo que no se usa manejando. Primero lo de uso frecuente; lo técnico, plegado en Avanzado.
 */
@Composable
fun ToolsScreen(onNavigate: (String) -> Unit) {
    val g = DriverAiApp.graph
    val settings by g.settings.collectAsState()
    var advanced by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = DriverSpace.screen, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScreenTitle("", "Más")
        NavRow("Mis mínimos", { onNavigate("ajustes") }, Modifier.testTag("tab_ajustes"), "Con esto se decide Conviene o No conviene", DriverIcons.Gauge)
        NavRow("Historial de ofertas", { onNavigate("historial") }, Modifier.testTag("tab_historial"), "Ofertas leídas, aceptadas y cobradas", DriverIcons.List)
        NavRow("Preguntar", { onNavigate("copiloto") }, Modifier.testTag("tools_copilot"), "Dudas sobre tu turno y tus ofertas", DriverIcons.Chat)
        NavRow("Informes", { onNavigate("informes") }, Modifier.testTag("tools_informes"), "Por app, por hora y exportación", DriverIcons.Chart)
        NavRow("Vehículo", { onNavigate("vehiculo") }, Modifier.testTag("tab_vehiculo"), "Odómetro y service", DriverIcons.Car)

        TextButton(onClick = { advanced = !advanced }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("tools_advanced")) {
            Text(if (advanced) "Ocultar avanzado" else "Avanzado", style = MaterialTheme.typography.labelLarge)
        }
        if (advanced) {
            NavRow("Diagnóstico", { onNavigate("diag") }, Modifier.testTag("tab_diag"), "Permisos y lector de ofertas", DriverIcons.Wrench)
            val city = Cities.byId(settings.cityId)
            CopilotLogSection(
                runCatching { java.time.ZoneId.of(city.timeZone) }.getOrDefault(java.time.ZoneId.of("America/Argentina/Buenos_Aires")),
                settings.fleetDriverAlias,
            )
            ServerContextCard(System.currentTimeMillis())
        }
        SectionCaption(
            "Tus datos (cobros, gastos, odómetro) quedan en este teléfono. DriverAI no acepta ni rechaza viajes: vos decidís en la app.",
            Modifier.padding(top = 8.dp),
        )
    }
}
