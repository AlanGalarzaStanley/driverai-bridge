package ar.driverai.bridge.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import ar.driverai.bridge.BuildConfig
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.R
import ar.driverai.bridge.capture.DriverAccessibilityService
import ar.driverai.bridge.capture.EvalRecord
import ar.driverai.bridge.capture.ScreenCaptureService
import ar.driverai.bridge.data.MoneyLedgerRepository
import ar.driverai.bridge.data.ShiftCalculator
import ar.driverai.bridge.engine.Fmt
import ar.driverai.bridge.intel.AiReport
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

const val DISCLOSURE_ACCESSIBILITY = """DriverAI usa el servicio de accesibilidad de Android para LEER el texto visible de las apps de conductor que habilites (Uber Driver, DiDi Conductor, Cabify Driver, inDrive y Bolt Driver; solo esos paquetes) mientras están abiertas, con el único fin de detectar tarifa, distancias, tiempos y una calificación del pasajero si está explícitamente etiquetada, y mostrarte una evaluación económica.

• Qué procesa: el texto visible de esas apps, incluida la calificación del pasajero solo si está etiquetada explícitamente, dentro de tu teléfono.
• Qué guarda: solo tarifa, km, minutos y veredicto en el historial si lo activás. La calificación no se añade al historial; el Diagnóstico temporal puede mostrarla reducida. Del destino se guarda solo la zona aproximada (ej. "Palermo"), nunca la dirección. Nunca nombres ni capturas.
• Qué transmite: nada del contenido de pantalla. Al servidor solo se envía la zona que elegís para el reporte estratégico.
• Qué NO hace: no toca la pantalla, no acepta ni rechaza viajes, no lee otras apps fuera de esa lista.

DriverAI no es una herramienta de accesibilidad para personas con discapacidad. Podés desactivarlo cuando quieras en Ajustes > Accesibilidad."""

const val DISCLOSURE_CAPTURE = """La lectura por captura usa la grabación de pantalla de Android SOLO cuando tocás el botón "Leer oferta": se toma una imagen, se reconoce el texto en el teléfono (OCR local) y la imagen se descarta en el acto.

• No se graba video ni se guardan imágenes.
• No se envía ninguna imagen a servidores.
• Android te pedirá confirmación y mostrará un aviso mientras esté activa. Se apaga sola a los 10 minutos sin uso o desde la notificación."""

fun openAccessibilitySettings(ctx: Context) = ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
fun openOverlaySettings(ctx: Context) = ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/**
 * Inicio = tres preguntas del conductor, en este orden:
 * 1. ¿Dónde conviene estar ahora? (radar)
 * 2. ¿Está leyendo mis ofertas? / ¿qué tal la última? (lector + veredicto)
 * 3. ¿Cómo voy hoy? (ingresos anotados vs meta)
 * Todo lo demás vive en Radar, Billetera o Más.
 */
@Composable
fun HomeScreen(activity: Activity, onNavigate: (String) -> Unit = {}) {
    val g = DriverAiApp.graph
    val scope = rememberCoroutineScope()
    val settings by g.settings.collectAsState()
    val status by g.pipeline.status.collectAsState()
    val last by g.pipeline.last.collectAsState()
    val shiftStart by g.historyRepo.shiftStart.collectAsState(initial = null)
    val history by g.historyRepo.entries.collectAsState(initial = emptyList())
    val moneyEntries by g.walletRepo.entries.collectAsState(initial = emptyList())
    val capturing by ScreenCaptureService.running.collectAsState()
    val cache by g.radar.cache.collectAsState()
    var a11yOn by remember { mutableStateOf(false) }
    var overlayOk by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var showRestrictedHelp by remember { mutableStateOf(false) }

    val today = LocalDate.now()
    val moneyToday = remember(moneyEntries, today) { MoneyLedgerRepository.summarize(moneyEntries, today) }
    val reading = a11yOn || capturing

    LifecycleResumeEffect(Unit) {
        a11yOn = DriverAccessibilityService.isEnabled(activity)
        overlayOk = Settings.canDrawOverlays(activity)
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }
    LaunchedEffect(Unit) { if (g.weather.state.value.enabled) g.weather.refresh() }

    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK && r.data != null) ScreenCaptureService.start(activity, r.resultCode, r.data!!)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        val mpm = activity.getSystemService(MediaProjectionManager::class.java)
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    val startShift: () -> Unit = {
        scope.launch {
            g.historyRepo.startShift(System.currentTimeMillis())
            g.radar.refreshIfStale(maxAgeMs = 30 * 60_000L)
            launch { g.weather.refresh() }
        }
        // El turno arranca igual; si no hay eventos de hoy, se ofrece sumarlos (opcional).
        if (!AiReport.isFresh(cache.aiImportedAt, now)) dialog = "ai_day"
    }
    val stats = remember(history, shiftStart, now) { ShiftCalculator.compute(history, shiftStart, now) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = DriverSpace.screen, vertical = 12.dp)) {
        // 1. Barra de estado: lector + turno. Es el único lugar donde se inicia o termina el turno.
        StatusBar(
            reading = reading,
            statusText = if (reading) "Lector activo" else "Lector apagado",
            shiftStart = shiftStart,
            stats = stats,
            onReader = { dialog = if (reading) "reading" else "a11y" },
            onStart = startShift,
            onEnd = { scope.launch { g.historyRepo.endShift() } },
        )

        val stepsDone = listOf(settings.hasEconomicThreshold, reading, settings.readerVerifiedAt != null)
        if (!settings.onboardingDismissed && stepsDone.any { !it }) {
            FirstStepsCard(
                done = stepsDone,
                onThresholds = { dialog = "quick" },
                onReading = { dialog = "reading" },
                onTestReader = { activity.startActivity(android.content.Intent(activity, SimulatorActivity::class.java)) },
                onHide = { scope.launch { g.settingsRepo.update { it.copy(onboardingDismissed = true) } } },
            )
        }

        // 2. ¿Dónde conviene estar? Tarjeta de decisión de zona.
        NowCard(
            cityId = settings.cityId,
            shiftStart = shiftStart,
            now = now,
            onRadar = { onNavigate("radar") },
        )

        // Aviso único: eventos del día.
        val aiAt = cache.aiImportedAt
        val aiFresh = AiReport.isFresh(aiAt, now)
        Notice(
            text = when {
                aiFresh -> "Eventos de hoy sumados a las ${formatHomeTime(aiAt!!)}."
                aiAt != null -> "Los eventos cargados tienen más de 6 h."
                else -> "Sin eventos de hoy: se usa el patrón de cada hora."
            },
            action = if (aiFresh) "Actualizar" else "Sumar eventos",
            onAction = { onNavigate("ia") },
            modifier = Modifier.testTag("home_ai_notice"),
            actionModifier = Modifier.testTag("home_ai"),
        )

        // 3. ¿Qué tal la última oferta?
        LatestOfferCard(last, onEvaluate = { onNavigate("evaluar") })

        // 4. ¿Cómo voy? En turno · $/h · Cobrado hoy.
        ShiftPerformanceStrip(
            shiftStart = shiftStart,
            stats = stats,
            confirmedTodayArs = moneyToday.incomeArs,
            minGrossPerHour = settings.minGrossPerHour,
            dailyTargetArs = settings.dailyTargetArs,
            onIncome = { onNavigate("billetera") },
            incomeModifier = Modifier.testTag("home_wallet"),
            incomeValueModifier = Modifier.testTag("home_daily_income"),
        )

        PrimaryButton("Preguntar", { onNavigate("copiloto") }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("home_open_copilot"))
        HonestyFooter()
    }

    when (dialog) {
        "ai_day" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("¿Sumás los eventos de hoy?") },
            text = {
                Text("Es opcional. Tu IA busca partidos, shows, vuelos y paros de hoy; pegás la respuesta y DriverAI los suma al mapa con su horario.")
            },
            confirmButton = {
                Button(onClick = { dialog = null; onNavigate("ia") }, modifier = Modifier.testTag("ai_day_ask")) { Text("Sumar eventos") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }, modifier = Modifier.testTag("ai_day_skip")) { Text("Ahora no") }
            },
        )
        "quick" -> QuickSetupDialog(onDismiss = { dialog = null })
        "reading" -> AlertDialog(onDismissRequest = { dialog = null },
            title = { Text("Cómo leer ofertas") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (a11yOn) "Lectura automática activa." else "Lectura automática apagada.", color = DriverPalette.text)
                    Text("Para empezar, lo más simple es leer por captura. La lectura automática es opcional y pide activar Accesibilidad en Android.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    OutlinedButton(onClick = { dialog = if (a11yOn) "a11y_off" else "a11y" }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (a11yOn) "Configurar accesibilidad" else "Activar lectura automática")
                    }
                    OutlinedButton(onClick = { if (capturing) { ScreenCaptureService.stop(activity); dialog = null } else dialog = "capture" }, modifier = Modifier.fillMaxWidth().testTag("home_capture")) {
                        Text(if (capturing) "Detener lectura por captura" else "Leer por captura")
                    }
                    if (!overlayOk && !a11yOn) OutlinedButton(onClick = { openOverlaySettings(activity) }, modifier = Modifier.fillMaxWidth()) { Text("Permitir tarjeta sobre otras apps") }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cerrar") } })
        "a11y" -> AlertDialog(onDismissRequest = { dialog = null; showRestrictedHelp = false },
            title = { Text("Lectura automática de ofertas") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(DISCLOSURE_ACCESSIBILITY)
                    TextButton(onClick = { showRestrictedHelp = !showRestrictedHelp }) {
                        Text(if (showRestrictedHelp) "Ocultar ayuda" else "¿Android bloqueó la opción?")
                    }
                    if (showRestrictedHelp) {
                        Section("Si aparece «Configuración restringida»") {
                            Text("1. Volvé a la pantalla de inicio del teléfono.\n2. Mantené apretado el icono DriverAI y tocá Información de la app.\n3. Abrí el menú ⋮ de arriba y elegí «Permitir configuración restringida».\n4. Volvé a DriverAI y repetí Activar lectura automática.", style = MaterialTheme.typography.bodySmall)
                            Text("¿No encontrás esa opción o preferís algo más simple? Cerrá esta ventana y elegí Lectura por captura (OCR). No necesitás activar Accesibilidad.", style = MaterialTheme.typography.bodySmall, color = DriverPalette.text)
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { dialog = null; showRestrictedHelp = false; openAccessibilitySettings(activity) }) { Text("Acepto, ir a Accesibilidad") } },
            dismissButton = { TextButton(onClick = { dialog = null; showRestrictedHelp = false }) { Text("No, gracias") } })
        "a11y_off" -> AlertDialog(onDismissRequest = { dialog = null },
            title = { Text("Desactivar lectura") },
            text = { Text("En la pantalla que se abre, elegí DriverAI y desactivalo.") },
            confirmButton = { Button(onClick = { dialog = null; openAccessibilitySettings(activity) }) { Text("Abrir Accesibilidad") } })
        "capture" -> AlertDialog(onDismissRequest = { dialog = null },
            title = { Text("Lectura por captura") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(DISCLOSURE_CAPTURE) } },
            confirmButton = { Button(onClick = {
                dialog = null
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else projectionLauncher.launch(activity.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
            }) { Text("Acepto") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } })
    }
}

/** Barra de estado: ¿está leyendo mis ofertas? ¿estoy en turno? */
@Composable
private fun StatusBar(
    reading: Boolean,
    statusText: String,
    shiftStart: Long?,
    stats: ar.driverai.bridge.data.ShiftStats,
    onReader: () -> Unit,
    onStart: () -> Unit,
    onEnd: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(50))
                .background(DriverPalette.surface)
                .border(1.dp, DriverPalette.outline, RoundedCornerShape(50))
                .clickable(onClick = onReader)
                .padding(horizontal = 14.dp)
                .testTag("home_reading_options"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (reading) DriverPalette.text else Color.Transparent).border(2.dp, DriverPalette.text, CircleShape))
            Text(statusText, style = MaterialTheme.typography.labelLarge, color = DriverPalette.text, maxLines = 1, modifier = Modifier.testTag("status"))
        }
        if (shiftStart == null) {
            Button(onClick = onStart, shape = RoundedCornerShape(50), modifier = Modifier.heightIn(min = 48.dp).testTag("shift_start")) {
                Text("Iniciar turno", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        } else {
            val h = stats.hours ?: 0.0
            OutlinedButton(
                onClick = onEnd, shape = RoundedCornerShape(50),
                border = androidx.compose.foundation.BorderStroke(1.dp, DriverPalette.outline),
                modifier = Modifier.heightIn(min = 48.dp).testTag("end_shift"),
            ) {
                Text("%d h %02d · Terminar".format(h.toInt(), ((h - h.toInt()) * 60).toInt()), style = MaterialTheme.typography.labelLarge, color = DriverPalette.text, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FirstStepsCard(done: List<Boolean>, onThresholds: () -> Unit, onReading: () -> Unit, onTestReader: () -> Unit, onHide: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .clip(RoundedCornerShape(DriverRadius.hero))
            .background(DriverPalette.surfaceRaised)
            .padding(DriverSpace.md)
            .testTag("home_first_steps"),
    ) {
        Text("Listo en 5 minutos", style = MaterialTheme.typography.titleLarge)
        Text("$/km y $/h se calculan con la tarifa completa, antes de nafta y desgaste. DriverAI no acepta ni rechaza viajes: vos decidís.",
            style = MaterialTheme.typography.bodyMedium, color = DriverPalette.text2, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        StepRow(1, "Cargá tus mínimos", "Con lo que gastás en nafta calculamos tu mínimo por km.", done[0], onThresholds, "step_thresholds")
        StepRow(2, "Elegí cómo leer las ofertas", "Por captura es lo más simple. La automática es opcional.", done[1], onReading, "step_reading")
        StepRow(3, "Probá con una oferta de ejemplo", if (BuildConfig.SIMULATOR_WATCH) "Abrí el ejemplo y fijate que aparezca la tarjeta." else "Se marca sola con tu primera oferta leída.", done[2], if (BuildConfig.SIMULATOR_WATCH) onTestReader else onReading, "step_test_reader")
        TextButton(onClick = onHide, modifier = Modifier.align(Alignment.End).testTag("first_steps_hide")) { Text("Más tarde") }
    }
}

@Composable
private fun StepRow(n: Int, title: String, caption: String, done: Boolean, onClick: () -> Unit, tag: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(DriverRadius.control)).clickable(enabled = !done, onClick = onClick).padding(vertical = 6.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(if (done) DriverPalette.surfaceHighlight else DriverPalette.accent),
            contentAlignment = Alignment.Center,
        ) { Text(if (done) "✓" else "$n", color = if (done) DriverPalette.text2 else DriverPalette.onAccent, fontWeight = FontWeight.Bold) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (done) DriverPalette.text3 else DriverPalette.text)
            if (!done) Text(caption, style = MaterialTheme.typography.bodySmall, color = DriverPalette.text2)
        }
        if (!done) Text("›", style = MaterialTheme.typography.titleLarge, color = DriverPalette.text2)
    }
}

/** ¿Dónde conviene estar? La recomendación de zona, con selector "Estoy en" y respuesta Voy / Me quedo. */
@Composable
private fun NowCard(cityId: String, shiftStart: Long?, now: Long, onRadar: () -> Unit) {
    val brief = rememberShiftBrief(now)
    val city = ar.driverai.bridge.intel.Cities.byId(cityId)
    Column(Modifier.fillMaxWidth().testTag("home_radar")) {
        if (brief == null) {
            DecisionCard(verdict = "Calculando", tone = DecisionTone.NEUTRAL, reason = "Comparando zonas…", modifier = Modifier.testTag("radar_now"))
        } else {
            ShiftHeroCard(
                brief,
                modifier = Modifier.testTag("radar_now"),
                header = { ShiftZonePicker(city, brief.currentZoneName) },
                actions = {
                    ShiftFeedbackRow(brief, shiftStart)
                    TextButton(onClick = onRadar, modifier = Modifier.testTag("home_open_radar")) { Text("Ver mapa ›", style = MaterialTheme.typography.labelLarge) }
                },
            )
        }
    }
}

/** ¿Qué tal la última oferta? Misma gramática que la tarjeta flotante. */
@Composable
private fun LatestOfferCard(record: EvalRecord?, onEvaluate: () -> Unit) {
    val settings by DriverAiApp.graph.settings.collectAsState()
    if (record == null) {
        Section("Última oferta") {
            EmptyState("Cuando llegue una oferta, la ves acá", "Con el lector activo aparece sola. También podés cargarla a mano.")
            SecondaryButton("Cargar oferta a mano", onEvaluate, Modifier.fillMaxWidth().testTag("home_open_evaluate"))
        }
        return
    }
    val e = record.evaluation
    DecisionCard(
        verdict = e.verdict.label,
        tone = toneOf(e.verdict),
        trailing = { Text("Última oferta · ${formatHomeTime(record.at)}", style = MaterialTheme.typography.labelSmall, color = DriverPalette.text2) },
        number = OfferCopy.heroNumber(e),
        numberSide = OfferCopy.fare(e),
        reason = OfferCopy.decisiveLine(e, settings),
        chips = { ProvenanceChip(Provenance.OBSERVADO, OfferCopy.sourceLabel(record.source.name, record.platform?.label)) },
        actions = { SecondaryButton("Revisar o corregir", onEvaluate, Modifier.fillMaxWidth().testTag("home_open_evaluate")) },
    )
}

@Composable
fun MetricsSummary(m: ar.driverai.bridge.engine.Metrics) {
    fun d(v: Double?, f: (Double) -> String) = v?.let(f) ?: "—"
    Text("Tarifa: ${d(m.fare, Fmt::ars)}")
    Text("Km recogida: ${d(m.pickupKm) { Fmt.num(it) }} · Km con pasajero: ${d(m.tripKm) { Fmt.num(it) }} · Retorno vacío: ${d(m.returnKm) { Fmt.num(it) }}")
    Text("Km totales: ${d(m.totalKm) { Fmt.num(it) }} · Min con pasajero: ${d(m.tripMin) { Fmt.num(it, 0) }} · Min totales: ${d(m.totalMin) { Fmt.num(it, 0) }}")
    Text("Bruto/km: ${d(m.grossPerKm, Fmt::ars)} · Bruto/h: ${d(m.grossPerHour, Fmt::ars)}", fontWeight = FontWeight.Bold, modifier = Modifier.testTag("metrics_gross"))
    if (m.variableCost != null) Text("Costo variable est.: ${Fmt.ars(m.variableCost)} · Ganancia est. antes de fijos e impuestos: ${d(m.estimatedProfitBeforeFixed, Fmt::ars)} · Margen: ${d(m.marginPct) { Fmt.num(it) + " %" }}")
}

