package ar.driverai.bridge.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ar.driverai.bridge.BuildConfig
import ar.driverai.bridge.data.Backup
import ar.driverai.bridge.driverStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Exportar e importar todos los datos. Importar siempre muestra qué se va a cargar y pide confirmación. */
@Composable
fun BackupSection(onRestored: () -> Unit = {}) {
    val ctx = LocalContext.current.applicationContext
    val store = ctx.driverStore
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Backup.Decoded.Ok?>(null) }
    var canUndo by remember { mutableStateOf(false) }
    LaunchedEffect(pending, msg) { canUndo = Backup.hasUndo(store) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            msg = runCatching {
                val text = Backup.export(store, System.currentTimeMillis(), BuildConfig.VERSION_NAME)
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
                when (val back = Backup.decode(text)) {
                    is Backup.Decoded.Ok -> "Copia guardada y verificada. ${back.summary.text}"
                    is Backup.Decoded.Error -> "Copia guardada, pero no pasa la verificación: ${back.reason} Revisá Plata antes de usarla."
                }
            }.getOrElse { "No se pudo guardar la copia: ${it.message ?: "error desconocido"}" }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = runCatching {
                withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            }.getOrNull()
            when (val d = if (text == null) Backup.Decoded.Error("No se pudo leer el archivo.") else Backup.decode(text)) {
                is Backup.Decoded.Ok -> pending = d
                is Backup.Decoded.Error -> msg = "No se importó nada. ${d.reason}"
            }
        }
    }

    Section("Copia de seguridad", Modifier.testTag("backup_section")) {
        SectionCaption("Guardá todos tus datos en un archivo (historial, billetera, vehículo y ajustes). Sirve para cambiar de teléfono o reinstalar. No incluye tu clave deportiva.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                exporter.launch("driverai-copia-$day.json")
            }, modifier = Modifier.weight(1f).testTag("backup_export")) { Text("Exportar") }
            OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.weight(1f).testTag("backup_import")) { Text("Importar") }
        }
        if (canUndo) {
            TextButton(onClick = {
                scope.launch { msg = if (Backup.undoLastImport(store)) "Se volvió a los datos de antes de importar." else "No hay nada para deshacer."; onRestored() }
            }, modifier = Modifier.testTag("backup_undo")) { Text("Deshacer la última importación") }
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("backup_msg")) }
    }

    pending?.let { ok ->
        val created = SimpleDateFormat("d/M/yyyy HH:mm", Locale("es", "AR")).format(Date(ok.file.createdAt))
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("¿Reemplazar tus datos?") },
            text = { Text("Copia del $created.\n${ok.summary.text}\n\nTus datos actuales se reemplazan. Se guarda una copia automática para poder deshacer.") },
            confirmButton = {
                Button(onClick = {
                    pending = null
                    scope.launch {
                        msg = runCatching { Backup.restore(store, ok, System.currentTimeMillis(), BuildConfig.VERSION_NAME); "Datos importados. ${ok.summary.text}" }
                            .getOrElse { "No se importó nada: ${it.message}" }
                        onRestored()
                    }
                }, modifier = Modifier.testTag("backup_confirm")) { Text("Importar") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancelar") } },
        )
    }
}
