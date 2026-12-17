package ar.driverai.bridge.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.capture.OcrEngine
import ar.driverai.bridge.data.MoneyCategory
import ar.driverai.bridge.data.MoneyEntry
import ar.driverai.bridge.data.MoneyKind
import ar.driverai.bridge.data.MoneyLedgerRepository
import ar.driverai.bridge.data.MoneyDaySummary
import ar.driverai.bridge.data.JournalResult
import ar.driverai.bridge.data.TripStatus
import ar.driverai.bridge.data.MoneyAmountParser
import ar.driverai.bridge.data.PendingTripEstimateSummary
import ar.driverai.bridge.engine.Fmt
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.security.MessageDigest

@Composable
fun WalletScreen(onHistory: () -> Unit = {}) {
    val g = DriverAiApp.graph
    val scope = rememberCoroutineScope()
    val entries by g.walletRepo.entries.collectAsState(initial = emptyList())
    val history by g.historyRepo.entries.collectAsState(initial = emptyList())
    val today = LocalDate.now()
    val summary = remember(entries, today) { MoneyLedgerRepository.summarize(entries, today) }
    val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekSummary = remember(entries, weekStart, today) {
        MoneyLedgerRepository.summarizeRange(entries, weekStart, today.plusDays(1))
    }
    val monthStart = today.withDayOfMonth(1)
    val monthSummary = remember(entries, monthStart, today) {
        MoneyLedgerRepository.summarizeRange(entries, monthStart, today.plusDays(1))
    }
    val pendingTrips = remember(history) { PendingTripEstimateSummary.from(history) }
    var editingType by remember { mutableStateOf<MoneyKind?>(null) }
    var amountText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(MoneyCategory.TRIP_INCOME) }
    var categoryMenu by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<MoneyEntry?>(null) }
    var pendingActionMessage by remember { mutableStateOf<String?>(null) }
    var isImportingStatement by remember { mutableStateOf(false) }
    var importDraft by remember { mutableStateOf<OcrImportDraft?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importPlatform by remember { mutableStateOf("Uber") }
    var importPlatformMenu by remember { mutableStateOf(false) }
    var importPeriodStartText by remember { mutableStateOf(LocalDate.now().toString()) }
    var importPeriodEndText by remember { mutableStateOf(LocalDate.now().toString()) }
    val context = LocalContext.current

    val imageImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            isImportingStatement = true
            importError = null
            scope.launch {
                try {
                    val lines = withContext(Dispatchers.IO) {
                        val bitmap = decodeStatementBitmap(context, uri)
                            ?: throw IllegalArgumentException("No pude abrir esa imagen. Elegí una captura legible.")
                        try { OcrEngine.recognizeLines(bitmap) } finally { bitmap.recycle() }
                    }
                    if (lines.isEmpty()) {
                        pendingActionMessage = "No pude leer texto en la imagen. Probá con una captura más nítida."
                    } else {
                        importDraft = OcrImportDraft(lines, statementFingerprint(lines))
                        importPlatform = "Uber"
                        importPeriodStartText = LocalDate.now().toString()
                        importPeriodEndText = LocalDate.now().toString()
                        amountText = suggestStatementAmount(lines)?.let { String.format(Locale.ROOT, "%.2f", it) } ?: ""
                        category = MoneyCategory.TRIP_INCOME
                        importError = null
                    }
                } catch (error: Exception) {
                    pendingActionMessage = error.message ?: "No pude leer el resumen. Probá con otra imagen."
                } finally {
                    isImportingStatement = false
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp)) {
        ScreenTitle("Control diario", "Billetera", today.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-AR"))))
        MetricCard("Balance anotado hoy", Fmt.ars(summary.cashBalanceArs), "Ingresos anotados − gastos anotados · no es ganancia neta", Modifier.fillMaxWidth().testTag("wallet_balance_metric"), if (summary.cashBalanceArs < 0) Red else AccentMint)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MetricCard("Ingresos anotados", Fmt.ars(summary.incomeArs), "Confirmados por vos", Modifier.weight(1f).testTag("wallet_income_metric"), Green)
            MetricCard("Gastos anotados", Fmt.ars(summary.expensesArs), "Registrados hoy", Modifier.weight(1f).testTag("wallet_expense_metric"), Amber)
        }
        Section("Acumulado semanal y mensual", modifier = Modifier.fillMaxWidth().testTag("wallet_period_summaries")) {
            PeriodSummaryRow("Esta semana · desde lunes", weekSummary, "wallet_period_week")
            PeriodSummaryRow("Este mes · hasta hoy", monthSummary, "wallet_period_month")
            if (weekSummary.unallocatedStatementCount > 0 || monthSummary.unallocatedStatementCount > 0) {
                Text("Algún resumen importado cruza el límite de este período. Se excluyó del total para no inventar cómo repartirlo.", style = MaterialTheme.typography.bodySmall, color = Amber)
            }
            if (weekSummary.supersededByStatementCount > 0 || monthSummary.supersededByStatementCount > 0) {
                Text("Los cobros individuales cubiertos por un resumen importado de la misma plataforma no se suman de nuevo: cuenta el total del resumen.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Text("El balance es dinero confirmado anotado menos gastos registrados; no incluye tarifas estimadas ni equivale a ganancia neta.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        val importedStatements = remember(entries) {
            entries.filter { it.sourceFingerprint != null }.sortedByDescending { it.at }.take(5)
        }
        if (importedStatements.isNotEmpty()) {
            Section("Resúmenes importados", modifier = Modifier.fillMaxWidth().testTag("wallet_imported_statements")) {
                Text("Totales revisados por vos. Se incluyen en los períodos que cubren completos; no se reparten entre días.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                importedStatements.forEach { report ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(report.sourceLabel ?: "Plataforma", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (report.periodStartDate != null && report.periodEndDate != null) "${report.periodStartDate} a ${report.periodEndDate}" else DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("es-AR")).format(java.time.Instant.ofEpochMilli(report.at).atZone(java.time.ZoneId.systemDefault())),
                                style = MaterialTheme.typography.bodySmall, color = TextMuted,
                            )
                            Text(Fmt.ars(report.amountArs), style = MaterialTheme.typography.titleMedium, color = Green)
                        }
                        TextButton(onClick = { deleteTarget = report }, modifier = Modifier.testTag("wallet_delete_imported_statement")) { Text("Borrar") }
                    }
                }
            }
        }
        Text(
            "Los viajes aceptados aparecen aparte como estimación. Para vincular un cobro con un viaje, confirmalo desde Registro; no cargues el mismo importe dos veces.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
        )
        if (summary.unallocatedStatementCount > 0) {
            Text("Hay un resumen importado que cubre varios días y no se puede atribuir solo a hoy; no lo sumé al ingreso diario.", style = MaterialTheme.typography.bodySmall, color = Amber)
        }
        Section("Viajes aceptados · estimación separada", modifier = Modifier.fillMaxWidth().testTag("wallet_pending_trip_estimate")) {
            if (pendingTrips.tripCount == 0) {
                Text("No hay viajes aceptados o completados sin cobro anotado.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            } else {
                Text(
                    pendingTrips.offeredFareArs.takeIf { it > 0.0 }?.let(Fmt::ars) ?: "Tarifa no identificada",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AccentBlue,
                    modifier = Modifier.testTag("wallet_pending_trip_amount"),
                )
                Text("${pendingTrips.tripCount} viaje(s) aceptado(s) o completado(s) sin cobro vinculado.", style = MaterialTheme.typography.bodyMedium)
                pendingTrips.pendingTrips.take(3).forEach { trip ->
                    val status = if (trip.tripStatus == TripStatus.COMPLETED) {
                        "Completado · falta confirmar el cobro"
                    } else {
                        "Aceptado · falta completar el viaje"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(status, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            Text(trip.fare?.let(Fmt::ars) ?: "Tarifa no detectada", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (trip.tripStatus == TripStatus.ACCEPTED) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        val result = runCatching { g.historyRepo.markTaken(trip.id, false) }
                                        pendingActionMessage = when {
                                            result.isFailure -> "No se pudo deshacer. Abrí Registro y corregí el estado."
                                            result.getOrNull() == JournalResult.UPDATED -> "Aceptación deshecha; la estimación se quitó de Billetera."
                                            else -> "El estado ya cambió. Revisá Registro."
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("wallet_undo_accepted_trip"),
                            ) { Text("Deshacer") }
                        }
                    }
                }
                if (pendingTrips.tripCount > 3) Text("Y ${pendingTrips.tripCount - 3} viaje(s) más.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                Text("Estimación según la tarifa ofrecida: no es dinero recibido y no se suma al balance.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                OutlinedButton(onClick = onHistory, modifier = Modifier.fillMaxWidth().testTag("wallet_open_history")) {
                    Text("Abrir Registro para confirmar")
                }
            }
        }
        pendingActionMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("Aceptación deshecha") || it.startsWith("Resumen importado;")) Green else Amber, modifier = Modifier.padding(vertical = 4.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { editingType = MoneyKind.INCOME; category = MoneyCategory.TRIP_INCOME; amountText = ""; formError = null }, modifier = Modifier.weight(1f).height(54.dp).testTag("wallet_add_income")) {
                Text("+ Ingreso real")
            }
            OutlinedButton(onClick = { editingType = MoneyKind.EXPENSE; category = MoneyCategory.FUEL; amountText = ""; formError = null }, modifier = Modifier.weight(1f).height(54.dp).testTag("wallet_add_expense")) {
                Text("+ Gasto")
            }
        }
        OutlinedButton(
            onClick = { imageImportLauncher.launch("image/*") },
            enabled = !isImportingStatement,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("wallet_import_statement"),
        ) { Text(if (isImportingStatement) "Leyendo resumen…" else "Importar resumen por captura (OCR)") }
        Text("La imagen se procesa en el teléfono. Revisás el importe antes de guardarlo; no se conserva la captura.", style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        Text("Movimientos de hoy", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 6.dp))
        if (summary.entries.isEmpty()) {
            Section("Todavía no hay movimientos") {
                Text("Cargá lo que efectivamente cobraste y los gastos del día. Los datos quedan en este teléfono.", color = TextMuted)
            }
        } else {
            summary.entries.forEach { entry ->
                Section(entry.category.displayLabel()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.sourceLabel?.let { label -> if (entry.periodStartDate != null && entry.periodEndDate != null) "Resumen · $label · ${entry.periodStartDate} a ${entry.periodEndDate}" else "Resumen importado · $label" } ?: if (entry.kind == MoneyKind.INCOME) "Ingreso confirmado" else "Gasto", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            Text(DateTimeFormatter.ofPattern("HH:mm", Locale.forLanguageTag("es-AR")).format(java.time.Instant.ofEpochMilli(entry.at).atZone(java.time.ZoneId.systemDefault())), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        Text(
                            (if (entry.kind == MoneyKind.INCOME) "+ " else "− ") + Fmt.ars(entry.amountArs),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (entry.kind == MoneyKind.INCOME) Green else Amber,
                        )
                        if (entry.tripHistoryId == null) {
                            TextButton(onClick = { deleteTarget = entry }) { Text("Borrar") }
                        }
                    }
                    if (entry.tripHistoryId != null) {
                        Text("Vinculado al diario. Corregilo desde Actividad de ofertas.", style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }

    importDraft?.let { draft ->
        AlertDialog(
            onDismissRequest = { importDraft = null; importError = null },
            title = { Text("Revisar resumen importado") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("El OCR propone un importe a partir del texto, pero no es una confirmación automática. Corregilo antes de guardar.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Text("Plataforma", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    OutlinedButton(onClick = { importPlatformMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(importPlatform) }
                    DropdownMenu(expanded = importPlatformMenu, onDismissRequest = { importPlatformMenu = false }) {
                        listOf("Uber", "DiDi", "Cabify", "inDrive", "Otro").forEach { platform ->
                            DropdownMenuItem(text = { Text(platform) }, onClick = { importPlatform = platform; importPlatformMenu = false })
                        }
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it; importError = null },
                        label = { Text("Total del resumen (ARS)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("wallet_import_amount"),
                    )
                    OutlinedTextField(
                        value = importPeriodStartText,
                        onValueChange = { importPeriodStartText = it; importError = null },
                        label = { Text("Desde (AAAA-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("wallet_import_period_start"),
                    )
                    OutlinedTextField(
                        value = importPeriodEndText,
                        onValueChange = { importPeriodEndText = it; importError = null },
                        label = { Text("Hasta inclusive (AAAA-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("wallet_import_period_end"),
                    )
                    Text("Ingresá el período que cubre el resumen. No repartimos totales semanales o mensuales entre días que no conocemos.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    val previewStart = runCatching { LocalDate.parse(importPeriodStartText.trim()) }.getOrNull()
                    val previewEnd = runCatching { LocalDate.parse(importPeriodEndText.trim()) }.getOrNull()
                    if (previewStart != null && previewEnd != null && !previewEnd.isBefore(previewStart)) {
                        val overlap = MoneyLedgerRepository.statementOverlap(entries, importPlatform, previewStart, previewEnd)
                        if (overlap.samePlatformCount > 0) {
                            Text(
                                "Conciliación: ya anotaste ${overlap.samePlatformCount} cobro(s) de $importPlatform en ese período (${Fmt.ars(overlap.samePlatformArs)}). En los totales que cubren todo el resumen, el resumen los reemplaza; no se suman dos veces.",
                                style = MaterialTheme.typography.bodySmall, color = Amber,
                                modifier = Modifier.testTag("wallet_import_overlap_same"),
                            )
                        }
                        if (overlap.unlabeledCount > 0) {
                            Text(
                                "Hay ${overlap.unlabeledCount} ingreso(s) manual(es) sin plataforma en ese período (${Fmt.ars(overlap.unlabeledArs)}). Si ya están dentro de este resumen, borralos para no duplicar.",
                                style = MaterialTheme.typography.bodySmall, color = Amber,
                                modifier = Modifier.testTag("wallet_import_overlap_unlabeled"),
                            )
                        }
                        if (overlap.overlappingStatementCount > 0) {
                            Text(
                                "Ya importaste un resumen de $importPlatform que se superpone con estas fechas. Revisá que no sea el mismo período.",
                                style = MaterialTheme.typography.bodySmall, color = Red,
                            )
                        }
                    }
                    Text("Texto reconocido · solo vista previa", style = MaterialTheme.typography.labelMedium)
                    Text(draft.lines.take(18).joinToString("\n").take(1600), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    importError?.let { Text(it, color = Red, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amount = MoneyAmountParser.parse(amountText)
                    val periodStart = runCatching { LocalDate.parse(importPeriodStartText.trim()) }.getOrNull()
                    val periodEnd = runCatching { LocalDate.parse(importPeriodEndText.trim()) }.getOrNull()
                    if (amount == null || !amount.isFinite() || amount <= 0.0) {
                        importError = "Revisá el importe: debe ser válido, positivo y tener hasta dos decimales."
                    } else if (periodStart == null || periodEnd == null || periodEnd.isBefore(periodStart)) {
                        importError = "Revisá las fechas del resumen: usá AAAA-MM-DD y no pongas un final anterior al inicio."
                    } else {
                        val recordedAt = periodEnd.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        scope.launch {
                            val result = runCatching {
                                g.walletRepo.addImported(
                                    amount, importPlatform, draft.fingerprint, recordedAt,
                                    periodStart.toString(), periodEnd.toString(),
                                )
                            }
                            when {
                                result.isFailure -> importError = result.exceptionOrNull()?.message ?: "No se pudo guardar el resumen."
                                result.getOrNull() == true -> {
                                    importDraft = null
                                    importError = null
                                    amountText = ""
                                    pendingActionMessage = "Resumen importado; ingreso agregado a Billetera como confirmado por vos."
                                }
                                else -> importError = "Este resumen ya se había importado. Evité duplicar el ingreso."
                            }
                        }
                    }
                }, modifier = Modifier.testTag("wallet_import_save")) { Text("Guardar ingreso revisado") }
            },
            dismissButton = { TextButton(onClick = { importDraft = null; importError = null }) { Text("Cancelar") } },
        )
    }

    editingType?.let { type ->
        val categories = if (type == MoneyKind.INCOME) listOf(MoneyCategory.TRIP_INCOME, MoneyCategory.BONUS, MoneyCategory.OTHER_INCOME)
            else listOf(MoneyCategory.FUEL, MoneyCategory.TOLL, MoneyCategory.PARKING, MoneyCategory.MAINTENANCE, MoneyCategory.OTHER_EXPENSE)
        AlertDialog(
            onDismissRequest = { editingType = null },
            title = { Text(if (type == MoneyKind.INCOME) "Registrar ingreso real" else "Registrar gasto") },
            text = {
                Column {
                    Text("Importe en pesos argentinos", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    OutlinedTextField(amountText, { amountText = it; formError = null }, label = { Text("Importe ARS") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("wallet_amount"))
                    Spacer(Modifier.height(8.dp))
                    Text("Categoría", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    OutlinedButton(onClick = { categoryMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(category.displayLabel()) }
                    DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        categories.forEach { item ->
                            DropdownMenuItem(text = { Text(item.displayLabel()) }, onClick = { category = item; categoryMenu = false })
                        }
                    }
                    formError?.let { Text(it, color = Red, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amount = MoneyAmountParser.parse(amountText)
                    if (amount == null || !amount.isFinite() || amount <= 0.0) {
                        formError = "Ingresá un importe válido mayor que cero."
                    } else {
                        scope.launch {
                            runCatching { g.walletRepo.add(type, amount, category) }
                                .onSuccess { editingType = null }
                                .onFailure { formError = it.message ?: "No se pudo guardar el movimiento." }
                        }
                    }
                }, modifier = Modifier.testTag("wallet_save")) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editingType = null }) { Text("Cancelar") } },
        )
    }

    deleteTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Borrar movimiento") },
            text = { Text("¿Querés borrar ${entry.category.displayLabel().lowercase()} por ${Fmt.ars(entry.amountArs)}? Esta acción no se puede deshacer.") },
            confirmButton = { Button(onClick = { scope.launch { g.walletRepo.delete(entry.id); deleteTarget = null } }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancelar") } },
        )
    }
}

private data class OcrImportDraft(val lines: List<String>, val fingerprint: String)

private fun decodeStatementBitmap(context: Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (longest / sample > 1800) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}

private fun statementFingerprint(lines: List<String>): String {
    val normalized = lines.map { it.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ") }
        .filter { it.isNotBlank() }.joinToString("\n")
    val bytes = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

/** Suggests an amount only from a line labelled as a total/earning; the user must review it. */
private fun suggestStatementAmount(lines: List<String>): Double? {
    val keywords = listOf("total", "ganancia", "ingreso", "cobrado", "resumen", "earnings", "payout", "revenue", "monto", "neto", "bruto", "liquidación")
    val amountPattern = Regex("""(?<!\d)(\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+,\d{1,2}|\d+\.\d{1,2}|\d+)(?!\d)""")
    data class Candidate(val score: Int, val amount: Double)
    val candidates = lines.flatMap { line ->
        val normalized = line.lowercase(Locale.ROOT)
        val score = keywords.maxOfOrNull { keyword -> if (normalized.contains(keyword)) keyword.length else 0 } ?: 0
        if (score == 0) emptyList() else amountPattern.findAll(line).mapNotNull { match ->
            MoneyAmountParser.parse(match.groupValues[1])?.let { Candidate(score, it) }
        }.toList()
    }
    return candidates.maxWithOrNull(compareBy<Candidate> { it.score }.thenBy { it.amount })?.amount
}

@Composable
private fun PeriodSummaryRow(label: String, summary: MoneyDaySummary, tag: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("Ingresos ${Fmt.ars(summary.incomeArs)} · Gastos ${Fmt.ars(summary.expensesArs)}",
                style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(Fmt.ars(summary.cashBalanceArs), style = MaterialTheme.typography.titleMedium,
                color = if (summary.cashBalanceArs < 0.0) Red else AccentMint, fontWeight = FontWeight.Bold)
            Text("balance", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
    }
}

private fun MoneyCategory.displayLabel(): String = when (this) {
    MoneyCategory.TRIP_INCOME -> "Viajes"
    MoneyCategory.BONUS -> "Bonificaciones"
    MoneyCategory.OTHER_INCOME -> "Otros ingresos"
    MoneyCategory.FUEL -> "Combustible"
    MoneyCategory.TOLL -> "Peajes"
    MoneyCategory.PARKING -> "Estacionamiento"
    MoneyCategory.MAINTENANCE -> "Mantenimiento"
    MoneyCategory.OTHER_EXPENSE -> "Otros gastos"
}
