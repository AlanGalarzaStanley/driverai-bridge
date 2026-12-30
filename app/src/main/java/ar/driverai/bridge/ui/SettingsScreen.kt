package ar.driverai.bridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.copilot.Zones
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.EstimatedOperatingCosts
import ar.driverai.bridge.engine.FuelKind
import ar.driverai.bridge.engine.RidePlatform
import ar.driverai.bridge.engine.Fmt
import ar.driverai.bridge.engine.UncertaintyTolerance
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private fun f(v: Double?) = v?.let { Fmt.num(it, 2) } ?: ""

@Composable
fun SettingsScreen() {
    val g = DriverAiApp.graph
    val scope = rememberCoroutineScope()
    val saved by g.settings.collectAsState()
    var loaded by remember { mutableStateOf(false) }
    var minFare by remember { mutableStateOf("") }
    var minKm by remember { mutableStateOf("") }
    var minHour by remember { mutableStateOf("") }
    var costKm by remember { mutableStateOf("") }
    var fuelL by remember { mutableStateOf("") }
    var fuelP by remember { mutableStateOf("") }
    var fuelKind by remember { mutableStateOf(FuelKind.NAFTA) }
    var costsAreEstimates by remember { mutableStateOf(false) }
    var defPkm by remember { mutableStateOf("") }
    var defPmin by remember { mutableStateOf("") }
    var ret by remember { mutableStateOf("0") }
    var margin by remember { mutableStateOf("") }
    var minPassengerRating by remember { mutableStateOf("") }
    var dailyTarget by remember { mutableStateOf("") }
    var maxPkm by remember { mutableStateOf("") }
    var maxPmin by remember { mutableStateOf("") }
    var sportsKey by remember { mutableStateOf("") }
    var tol by remember { mutableStateOf(UncertaintyTolerance.NORMAL) }
    var msg by remember { mutableStateOf<String?>(null) }
    var homeMenu by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var quick by remember { mutableStateOf(false) }
    var fleetName by remember { mutableStateOf("") }
    var fleetDriver by remember { mutableStateOf("") }
    var fleetVehicle by remember { mutableStateOf("") }

    LaunchedEffect(saved) {
        if (!loaded) {
            val s = g.settingsRepo.current()
            minFare = f(s.minFare); minKm = f(s.minGrossPerKm); minHour = f(s.minGrossPerHour); costKm = f(s.costPerKm)
            fuelL = f(s.fuelLitersPer100Km); fuelP = f(s.fuelPricePerLiter); fuelKind = s.fuelKind; costsAreEstimates = s.operatingCostsAreEstimates
            defPkm = f(s.defaultPickupKm); defPmin = f(s.defaultPickupMin)
            ret = Fmt.num(s.emptyReturnFraction * 100, 0); margin = f(s.minMarginPct); minPassengerRating = f(s.minPassengerRating); dailyTarget = f(s.dailyTargetArs); tol = s.tolerance
            maxPkm = f(s.maxPickupKm); maxPmin = f(s.maxPickupMin); sportsKey = s.sportsApiKey.orEmpty()
            fleetName = s.fleetName.orEmpty(); fleetDriver = s.fleetDriverAlias.orEmpty(); fleetVehicle = s.fleetVehicleAlias.orEmpty()
            loaded = true
        }
    }

    @Composable
    fun num(label: String, v: String, tag: String, set: (String) -> Unit) = OutlinedTextField(v, set, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag(tag))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp)) {
        ScreenTitle("", "Mis mínimos", "Con esto DriverAI decide Conviene, Revisar o No conviene")
        Text("Dejá vacío un mínimo si no querés usarlo. Los costos del auto vienen como estimados: no son precios oficiales.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        Section("Tus mínimos") {
            num("Tarifa mínima (\$)", minFare, "set_minfare") { minFare = it }
            num("Mínimo \$ por km", minKm, "set_minkm") { minKm = it }
            num("Mínimo \$ por hora", minHour, "set_minhour") { minHour = it }
            Text(
                "Estos mínimos se cargan como bruto (tarifa por km u hora). Si cargaste costos del auto, el veredicto compara el neto contra un mínimo neto derivado: tu mínimo bruto menos el costo por km. Sin costos, todo sigue en bruto.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.testTag("set_mins_bruto_neto_note"),
            )
            val costNow = saved.effectiveCostPerKm
            val grossKm = parseUserNumber(minKm)
            if (costNow != null && grossKm != null) {
                Text("Con tus costos actuales, ese mínimo bruto equivale a ${Fmt.ars(grossKm - costNow)}/km neto.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            OutlinedButton(onClick = { quick = true }, modifier = Modifier.fillMaxWidth().testTag("set_quick")) { Text("Calcular con mi costo de combustible") }
        }
        Section("Costos del auto") {
            Text("Elegí nafta o GNC. Consumo, precio y desgaste son estimados editables para calcular el neto; cambialos por los de tu auto y tu surtidor.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FuelKind.entries.forEach { kind ->
                    FilterChip(
                        selected = fuelKind == kind,
                        onClick = {
                            fuelKind = kind
                            if (costsAreEstimates) {
                                fuelL = f(EstimatedOperatingCosts.consumptionPer100Km(kind))
                                fuelP = f(EstimatedOperatingCosts.pricePerUnit(kind))
                                costKm = f(EstimatedOperatingCosts.wearCostPerKm(kind))
                            }
                        },
                        label = { Text(kind.label) },
                        modifier = Modifier.testTag("set_fuel_${kind.name.lowercase()}"),
                    )
                }
            }
            num(fuelKind.consumptionLabel, fuelL, "set_fuell") { fuelL = it; costsAreEstimates = false }
            num(fuelKind.priceLabel, fuelP, "set_fuelp") { fuelP = it; costsAreEstimates = false }
            num("Desgaste y mantenimiento (\$/km)", costKm, "set_costkm") { costKm = it; costsAreEstimates = false }
            if (costsAreEstimates) {
                Text("Estos números son estimados iniciales, no un precio oficial. Ajustalos cuando cargues nafta o GNC.", style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.testTag("set_costs_estimate_note"))
            }
            saved.fuelPriceUpdatedAt?.let { Text("Precio cargado el ${DateFormat.getDateInstance().format(Date(it))}", style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(
                onClick = {
                    fuelL = f(EstimatedOperatingCosts.consumptionPer100Km(fuelKind))
                    fuelP = f(EstimatedOperatingCosts.pricePerUnit(fuelKind))
                    costKm = f(EstimatedOperatingCosts.wearCostPerKm(fuelKind))
                    costsAreEstimates = true
                },
                modifier = Modifier.fillMaxWidth().testTag("set_costs_reset_estimate"),
            ) { Text("Volver a los estimados") }
        }
        Section("Recogida") {
            num("Máximo km hasta el pasajero", maxPkm, "set_max_pickup_km") { maxPkm = it }
            num("Máximo minutos hasta el pasajero", maxPmin, "set_max_pickup_min") { maxPmin = it }
            Text("Si la oferta muestra una recogida más lejana, el resultado será NO CONVIENE aunque la tarifa sea buena.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Section("Objetivo del día") {
            num("Objetivo de ingresos registrados (ARS)", dailyTarget, "set_daily_target") { dailyTarget = it }
            Text("Opcional. El progreso se compara solo con lo cobrado que anotes en Plata; no es una predicción ni una medida de ganancia neta.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Section("Apps que DriverAI lee") {
            RidePlatform.READABLE.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.label + if (p.verified) "" else " (beta)", Modifier.weight(1f))
                    Switch(saved.platformEnabled(p), { on ->
                        scope.launch {
                            g.settingsRepo.update { st ->
                                val next = if (on) (st.enabledPlatforms + p.name).distinct() else st.enabledPlatforms - p.name
                                st.copy(enabledPlatforms = next)
                            }
                        }
                    }, modifier = Modifier.testTag("platform_${p.name.lowercase()}"))
                }
            }
            Text("Solo lectura del texto visible. «beta» = diseño de pantalla aún sin muestras reales confirmadas; si algo no se lee bien, cargala a mano desde Ahora.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Section("Avisos") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Avisarme antes de un pico (partido, show, paro)", Modifier.weight(1f))
                Switch(saved.peakAlerts, { v -> scope.launch { g.settingsRepo.update { it.copy(peakAlerts = v) } } }, modifier = Modifier.testTag("set_peak_alerts"))
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Voz activada", Modifier.weight(1f)); Switch(saved.voiceEnabled, { v -> scope.launch { g.settingsRepo.update { it.copy(voiceEnabled = v) } } }) }
            Text("Con la voz activa y el turno iniciado, el aviso también se dice en voz alta.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        TextButton(onClick = { advanced = !advanced }, modifier = Modifier.fillMaxWidth().testTag("settings_advanced")) {
            Text(if (advanced) "Ocultar ajustes avanzados" else "Ajustes avanzados")
        }
        if (advanced) {
            Section("Copiloto con IA") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Usar IA en el servidor", Modifier.weight(1f))
                    Switch(saved.remoteCopilotEnabled, { v -> scope.launch { g.settingsRepo.update { it.copy(remoteCopilotEnabled = v) } } }, modifier = Modifier.testTag("set_remote_copilot"))
                }
                Text("Apagado: responde el copiloto local. Encendido: se envía tu pregunta y datos resumidos (zona, última oferta, cobrado hoy, mapa). Nunca capturas ni datos de pasajeros. Si el servidor no responde, sigue el local.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Section("Margen") {
                num("Margen mínimo (%)", margin, "set_margin") { margin = it }
                Text("Porcentaje de la tarifa que debe quedar después del costo variable.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Section("Preferencias del pasajero") {
                num("Calificación mínima (1–5)", minPassengerRating, "set_min_passenger_rating") { minPassengerRating = it }
                Text("Se compara solo si DriverAI lee una calificación explícita del pasajero. Si falta o es ambigua, el resultado será REVISAR; no se completa por inferencia.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Section("Supuestos") {
                num("Km a recogida si no se lee", defPkm, "set_defpkm") { defPkm = it }
                num("Min a recogida si no se lee", defPmin, "set_defpmin") { defPmin = it }
                num("Retorno vacío (% del viaje, 0–100)", ret, "set_return") { ret = it }
                Text("Tolerancia a la incertidumbre de lectura:")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UncertaintyTolerance.entries.forEach { t -> FilterChip(selected = tol == t, onClick = { tol = t }, label = { Text("${t.label} (${(t.minConfidence * 100).toInt()} %)") }) }
                }
            }
            Section("Mapa de oportunidades") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mostrar demanda en el destino de cada oferta", Modifier.weight(1f))
                    Switch(saved.showDestinationDemand, { v -> scope.launch { g.settingsRepo.update { it.copy(showDestinationDemand = v) } } })
                }
                OutlinedTextField(sportsKey, { sportsKey = it.trim().take(64) }, label = { Text("Clave TheSportsDB (opcional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("set_sports_key"))
                Text("Con tu clave el radar trae más partidos del fútbol argentino. Se guarda solo en este teléfono.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Section("Flota") {
                OutlinedTextField(fleetName, { fleetName = it.take(40) }, label = { Text("Nombre de la flota") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("set_fleet_name"))
                OutlinedTextField(fleetDriver, { fleetDriver = it.take(30) }, label = { Text("Tu alias o número de legajo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(fleetVehicle, { fleetVehicle = it.take(20) }, label = { Text("Vehículo (interno o patente)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Se usa solo en el resumen semanal que vos enviás desde Informes. No se sincroniza.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Section("Voz y privacidad") {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Decir el veredicto de cada oferta", Modifier.weight(1f)); Switch(saved.speakVerdicts, { v -> scope.launch { g.settingsRepo.update { it.copy(speakVerdicts = v) } } }) }
                Text("Volumen de voz: ${(saved.voiceVolume * 100).toInt()} %")
                Slider(saved.voiceVolume, { v -> scope.launch { g.settingsRepo.update { it.copy(voiceVolume = v) } } })
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Guardar historial (solo números)", Modifier.weight(1f)); Switch(saved.historyEnabled, { v -> scope.launch { g.settingsRepo.update { it.copy(historyEnabled = v) } } }) }
                Column {
                    OutlinedButton(onClick = { homeMenu = true }) { Text("Zona de casa: ${saved.homeZone ?: "sin definir"}") }
                    DropdownMenu(homeMenu, { homeMenu = false }) {
                        Zones.ALL.forEach { z -> DropdownMenuItem(text = { Text(z) }, onClick = { homeMenu = false; scope.launch { g.settingsRepo.update { it.copy(homeZone = z) } } }) }
                    }
                }
            }
        }
        Button(onClick = {
            val errors = mutableListOf<String>()
            fun p(label: String, s: String, max: Double = 1e9): Double? {
                if (s.isBlank()) return null
                val v = parseUserNumber(s)
                if (v == null || !v.isFinite() || v < 0 || v > max) { errors += label; return null }
                return v
            }
            val retPct = p("Retorno vacío", ret, 100.0) ?: 0.0
            val newFuelP = p("Precio combustible", fuelP)
            val parsedMinPassengerRating = p("Calificación mínima del pasajero", minPassengerRating, 5.0)
            val parsedDailyTarget = p("Objetivo diario", dailyTarget, 100_000_000.0)
            if (parsedMinPassengerRating != null && parsedMinPassengerRating < 1.0) errors += "Calificación mínima del pasajero"
            if (parsedDailyTarget != null && parsedDailyTarget <= 0.0) errors += "Objetivo diario"
            val upd: (DriverSettings) -> DriverSettings = { s -> s.copy(
                minFare = p("Tarifa mínima", minFare), minGrossPerKm = p("Mínimo por km", minKm), minGrossPerHour = p("Mínimo por hora", minHour),
                costPerKm = p("Costo por km", costKm), fuelLitersPer100Km = p("Consumo", fuelL, 100.0), fuelPricePerLiter = newFuelP,
                fuelKind = fuelKind, operatingCostsAreEstimates = costsAreEstimates,
                fuelPriceUpdatedAt = if (newFuelP == null) null else if (newFuelP != s.fuelPricePerLiter || s.fuelPriceUpdatedAt == null) System.currentTimeMillis() else s.fuelPriceUpdatedAt,
                defaultPickupKm = p("Km recogida", defPkm), defaultPickupMin = p("Min recogida", defPmin),
                emptyReturnFraction = retPct / 100.0, minMarginPct = p("Margen", margin, 100.0), tolerance = tol,
                minPassengerRating = parsedMinPassengerRating?.takeIf { it >= 1.0 },
                dailyTargetArs = parsedDailyTarget?.takeIf { it > 0.0 },
                maxPickupKm = p("Máximo km a recogida", maxPkm, 200.0)?.takeIf { it > 0.0 },
                maxPickupMin = p("Máximo min a recogida", maxPmin, 240.0)?.takeIf { it > 0.0 },
                sportsApiKey = sportsKey.takeIf { it.matches(Regex("^[A-Za-z0-9]{1,64}$")) },
                fleetName = fleetName.trim().ifBlank { null },
                fleetDriverAlias = fleetDriver.trim().ifBlank { null },
                fleetVehicleAlias = fleetVehicle.trim().ifBlank { null },
            ) }
            // Se valida primero sin guardar
            upd(saved)
            if (errors.isNotEmpty()) msg = "Valores inválidos: ${errors.distinct().joinToString()}"
            else { scope.launch { g.settingsRepo.update(upd) }; msg = "Guardado." }
        }, modifier = Modifier.fillMaxWidth().height(56.dp).testTag("btn_save")) { Text("Guardar ajustes") }
        msg?.let { Text(it, modifier = Modifier.testTag("settings_msg")) }
        BackupSection(onRestored = { loaded = false })
    }
    if (quick) QuickSetupDialog(onDismiss = { quick = false; loaded = false })
}
