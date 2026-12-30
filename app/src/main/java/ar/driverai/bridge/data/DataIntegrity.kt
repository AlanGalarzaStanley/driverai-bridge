package ar.driverai.bridge.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ar.driverai.bridge.engine.DriverSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/**
 * Protege los datos guardados contra el pisado silencioso: al arrancar, todo registro que no se pueda leer
 * se copia a una clave de respaldo y se quita de su lugar, así ninguna escritura posterior lo sobrescribe
 * y el conductor no pierde en silencio billetera, historial ni ajustes.
 */
object DataIntegrity {
    data class Report(val damagedKeys: List<String> = emptyList())

    private class Check(val key: String, val validate: (String) -> Unit)

    private val checks = listOf(
        Check("driver_settings_v1") { AppJson.decodeFromString(DriverSettings.serializer(), it) },
        Check("history_v1") { AppJson.decodeFromString(ListSerializer(HistoryEntry.serializer()), it) },
        Check("money_entries_v1") { AppJson.decodeFromString(ListSerializer(MoneyEntry.serializer()), it) },
        Check("odometer_entries_v1") { AppJson.decodeFromString(ListSerializer(OdometerEntry.serializer()), it) },
        Check("maintenance_records_v1") { AppJson.decodeFromString(ListSerializer(MaintenanceRecord.serializer()), it) },
        Check("wear_profile_v1") { AppJson.decodeFromString(WearProfile.serializer(), it) },
    )

    const val BACKUP_SUFFIX = "_corrupt_backup"

    private val _report = MutableStateFlow(Report())

    /** Resultado de la última revisión de este arranque; vacío si todo estaba sano. */
    val report: StateFlow<Report> = _report

    /** Revisa y protege los datos. Debe ejecutarse antes de cualquier escritura (al crear el grafo de la app). */
    suspend fun run(store: DataStore<Preferences>): Report {
        val damaged = mutableListOf<String>()
        store.edit { prefs ->
            for (check in checks) {
                val key = stringPreferencesKey(check.key)
                val raw = prefs[key]
                if (raw.isNullOrBlank()) continue
                if (runCatching { check.validate(raw) }.isFailure) {
                    val backup = stringPreferencesKey(check.key + BACKUP_SUFFIX)
                    // Nunca se pisa un respaldo anterior: el primer dato dañado es el que vale recuperar.
                    if (prefs[backup].isNullOrBlank()) prefs[backup] = raw
                    prefs.remove(key)
                    damaged += check.key
                }
            }
        }
        val report = Report(damaged)
        _report.value = report
        return report
    }

    /** Claves que tienen una copia de respaldo guardada (de este arranque o de uno anterior). */
    fun backedUpKeys(prefs: Preferences): List<String> =
        checks.map { it.key }.filter { !prefs[stringPreferencesKey(it + BACKUP_SUFFIX)].isNullOrBlank() }
}
