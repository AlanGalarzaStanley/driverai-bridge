package ar.driverai.bridge.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ar.driverai.bridge.engine.DriverSettings
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/**
 * Copia de seguridad completa de los datos del conductor (ajustes, historial, billetera, vehículo).
 * Formato JSON versionado con suma SHA-256: un archivo dañado o editado se rechaza entero, nunca se
 * importa a medias. No incluye la clave de API deportiva (es un secreto) ni el caché del Radar.
 */
object Backup {
    const val FORMAT = "driverai-backup"
    const val VERSION = 1

    /** Claves respaldadas y su validador. Deben coincidir con las de los repositorios. */
    /** Validación de contenido (además del formato) que se aplica a copias externas. */
    private val semanticChecks: Map<String, (String) -> Unit> = mapOf(
        "history_v1" to { s -> checkHistory(AppJson.decodeFromString(ListSerializer(HistoryEntry.serializer()), s)) },
        "money_entries_v1" to { s -> checkMoney(AppJson.decodeFromString(ListSerializer(MoneyEntry.serializer()), s)) },
    )

    private val validators: Map<String, (String) -> Int> = linkedMapOf(
        "driver_settings_v1" to { s -> AppJson.decodeFromString(DriverSettings.serializer(), s); 1 },
        "history_v1" to { s -> AppJson.decodeFromString(ListSerializer(HistoryEntry.serializer()), s).size },
        "money_entries_v1" to { s -> AppJson.decodeFromString(ListSerializer(MoneyEntry.serializer()), s).size },
        "odometer_entries_v1" to { s -> AppJson.decodeFromString(ListSerializer(OdometerEntry.serializer()), s).size },
        "maintenance_records_v1" to { s -> AppJson.decodeFromString(ListSerializer(MaintenanceRecord.serializer()), s).size },
        "wear_profile_v1" to { s -> AppJson.decodeFromString(WearProfile.serializer(), s); 1 },
    )
    val KEYS: Set<String> get() = validators.keys

    /** Datos que parsean como JSON pero no son dinero válido: la copia se rechaza entera, no se importa a medias. */
    class InvalidData(message: String) : IllegalArgumentException(message)

    /**
     * Reglas de la billetera aplicadas también al importar: un archivo editado a mano (o de otra app) no puede
     * meter importes negativos, NaN, absurdos, con más de 2 decimales, ids repetidos ni períodos inválidos.
     */
    internal fun checkMoney(entries: List<MoneyEntry>) {
        if (entries.size > MoneyLedgerRepository.MAX_ENTRIES) throw InvalidData("la billetera tiene más de ${MoneyLedgerRepository.MAX_ENTRIES} movimientos")
        val ids = HashSet<String>()
        entries.forEachIndexed { i, e ->
            val n = i + 1
            if (e.id.isBlank() || !ids.add(e.id)) throw InvalidData("movimiento $n sin identificador único")
            if (MoneyCents.ofValid(e.amountArs) == null) throw InvalidData("movimiento $n con importe inválido")
            if ((e.periodStartDate != null || e.periodEndDate != null)) {
                val start = e.periodStartDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                val end = e.periodEndDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                if (start == null || end == null || end.isBefore(start)) throw InvalidData("movimiento $n con período inválido")
            }
        }
    }

    internal fun checkHistory(entries: List<HistoryEntry>) {
        entries.forEachIndexed { i, e ->
            val income = e.actualIncomeArs
            if (income != null && MoneyCents.ofValid(income) == null) throw InvalidData("viaje ${i + 1} con cobro inválido")
        }
    }

    @Serializable
    data class File(
        val format: String,
        val version: Int,
        val createdAt: Long,
        val appVersion: String,
        val entries: Map<String, String>,
        val sha256: String,
    )

    data class Summary(val counts: Map<String, Int>) {
        val history get() = counts["history_v1"] ?: 0
        val money get() = counts["money_entries_v1"] ?: 0
        val text: String
            get() = "Historial: $history · Plata: $money · Odómetro: ${counts["odometer_entries_v1"] ?: 0} · " +
                "Mantenimiento: ${counts["maintenance_records_v1"] ?: 0}" + if ((counts["driver_settings_v1"] ?: 0) > 0) " · Ajustes" else ""
    }

    sealed interface Decoded {
        data class Ok(val file: File, val summary: Summary) : Decoded
        data class Error(val reason: String) : Decoded
    }

    private val strictJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun checksum(entries: Map<String, String>): String {
        val md = MessageDigest.getInstance("SHA-256")
        entries.toSortedMap().forEach { (k, v) ->
            md.update(k.toByteArray()); md.update(0); md.update(v.toByteArray()); md.update(0)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Quita secretos de los ajustes antes de exportar. */
    private fun sanitize(key: String, value: String): String =
        if (key == "driver_settings_v1") {
            val s = AppJson.decodeFromString(DriverSettings.serializer(), value)
            AppJson.encodeToString(DriverSettings.serializer(), s.copy(sportsApiKey = null))
        } else value

    fun encode(raw: Map<String, String>, now: Long, appVersion: String): String {
        val entries = raw.filterKeys { it in KEYS }.filterValues { it.isNotBlank() }
            .mapValues { (k, v) -> sanitize(k, v) }
        val f = File(FORMAT, VERSION, now, appVersion, entries, checksum(entries))
        return strictJson.encodeToString(File.serializer(), f)
    }

    /**
     * [checkContent] = false solo para la copia automática previa a importar (la hizo la propia app con los
     * datos del teléfono): deshacer debe poder volver atrás aunque esos datos viejos no cumplan las reglas nuevas.
     */
    fun decode(text: String, checkContent: Boolean = true): Decoded {
        if (text.isBlank()) return Decoded.Error("El archivo está vacío.")
        if (text.length > 20_000_000) return Decoded.Error("El archivo es demasiado grande para ser una copia de Driver AI.")
        val f = runCatching { strictJson.decodeFromString(File.serializer(), text) }.getOrNull()
            ?: return Decoded.Error("No es una copia de Driver AI o el archivo está dañado.")
        if (f.format != FORMAT) return Decoded.Error("No es una copia de Driver AI.")
        if (f.version > VERSION) return Decoded.Error("La copia es de una versión más nueva de la app. Actualizá Driver AI antes de importarla.")
        if (f.version < 1) return Decoded.Error("Versión de copia desconocida.")
        if (checksum(f.entries) != f.sha256) return Decoded.Error("La copia está dañada o fue modificada (no coincide la verificación).")
        val unknown = f.entries.keys - KEYS
        if (unknown.isNotEmpty()) return Decoded.Error("La copia tiene datos desconocidos: ${unknown.joinToString()}.")
        val counts = mutableMapOf<String, Int>()
        for ((k, v) in f.entries) {
            val n = runCatching { validators.getValue(k)(v) }.getOrNull()
                ?: return Decoded.Error("La copia tiene datos ilegibles en ${label(k)}.")
            counts[k] = n
            if (checkContent) {
                val invalid = semanticChecks[k]?.let { check -> runCatching { check(v) }.exceptionOrNull() }
                if (invalid != null) {
                    return Decoded.Error("La copia tiene datos inválidos en ${label(k)}: ${(invalid as? InvalidData)?.message ?: "contenido ilegible"}.")
                }
            }
        }
        return Decoded.Ok(f, Summary(counts))
    }

    fun label(key: String) = when (key) {
        "driver_settings_v1" -> "ajustes"
        "history_v1" -> "historial"
        "money_entries_v1" -> "billetera"
        "odometer_entries_v1" -> "odómetro"
        "maintenance_records_v1" -> "mantenimiento"
        "wear_profile_v1" -> "desgaste"
        else -> key
    }

    fun snapshot(prefs: Preferences): Map<String, String> =
        KEYS.mapNotNull { k -> prefs[stringPreferencesKey(k)]?.let { k to it } }.toMap()

    suspend fun export(store: DataStore<Preferences>, now: Long, appVersion: String): String =
        encode(snapshot(store.data.first()), now, appVersion)

    /**
     * Reemplaza los datos por los de la copia, en una sola transacción. Antes guarda los datos actuales
     * en una clave de respaldo para poder deshacer. Conserva la clave deportiva que ya tenía el teléfono.
     */
    suspend fun restore(store: DataStore<Preferences>, ok: Decoded.Ok, now: Long, appVersion: String) {
        store.edit { prefs ->
            prefs[stringPreferencesKey(PRE_IMPORT_KEY)] = encode(snapshot(prefs), now, appVersion)
            apply(prefs, ok.file.entries)
        }
    }

    /** Escribe las entradas de una copia; conserva la clave deportiva que ya tenía el teléfono. */
    private fun apply(prefs: androidx.datastore.preferences.core.MutablePreferences, entries: Map<String, String>) {
        val keepSportsKey = prefs[stringPreferencesKey("driver_settings_v1")]?.let {
            runCatching { AppJson.decodeFromString(DriverSettings.serializer(), it).sportsApiKey }.getOrNull()
        }
        for (k in KEYS) {
            val v = entries[k]
            val key = stringPreferencesKey(k)
            if (v == null) prefs.remove(key)
            else if (k == "driver_settings_v1" && keepSportsKey != null) {
                val s = AppJson.decodeFromString(DriverSettings.serializer(), v)
                prefs[key] = AppJson.encodeToString(DriverSettings.serializer(), s.copy(sportsApiKey = keepSportsKey))
            } else prefs[key] = v
        }
    }

    /** Copia automática previa a la última importación (para deshacer). */
    const val PRE_IMPORT_KEY = "backup_before_import_v1"

    suspend fun hasUndo(store: DataStore<Preferences>): Boolean = store.data.first()[stringPreferencesKey(PRE_IMPORT_KEY)] != null

    suspend fun undoLastImport(store: DataStore<Preferences>): Boolean {
        val raw = store.data.first()[stringPreferencesKey(PRE_IMPORT_KEY)] ?: return false
        val ok = decode(raw, checkContent = false) as? Decoded.Ok ?: return false
        store.edit { prefs ->
            apply(prefs, ok.file.entries)
            prefs.remove(stringPreferencesKey(PRE_IMPORT_KEY))
        }
        return true
    }
}
