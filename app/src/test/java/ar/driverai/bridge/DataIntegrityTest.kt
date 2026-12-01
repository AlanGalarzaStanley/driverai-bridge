package ar.driverai.bridge

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ar.driverai.bridge.data.DataIntegrity
import ar.driverai.bridge.data.MoneyCategory
import ar.driverai.bridge.data.MoneyKind
import ar.driverai.bridge.data.MoneyLedgerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataIntegrityTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store(name: String) = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        produceFile = { java.io.File(tmp.root, "$name.preferences_pb") })

    private fun k(name: String) = stringPreferencesKey(name)

    @Test fun datosSanos_noSeTocan() = runBlocking {
        val s = store("sanos")
        val wallet = MoneyLedgerRepository(s)
        wallet.add(MoneyKind.INCOME, 1500.0, MoneyCategory.TRIP_INCOME)
        val before = s.data.first()[k("money_entries_v1")]
        val report = DataIntegrity.run(s)
        assertTrue(report.damagedKeys.isEmpty())
        assertEquals(before, s.data.first()[k("money_entries_v1")])
        assertTrue(DataIntegrity.backedUpKeys(s.data.first()).isEmpty())
    }

    @Test fun billeteraDanada_seRespaldaYLoNuevoSeGuardaSinPisarla() = runBlocking {
        val s = store("danada")
        s.edit { it[k("money_entries_v1")] = "{esto no es json" }
        val report = DataIntegrity.run(s)
        assertEquals(listOf("money_entries_v1"), report.damagedKeys)
        MoneyLedgerRepository(s).add(MoneyKind.INCOME, 2000.0, MoneyCategory.TRIP_INCOME)
        val prefs = s.data.first()
        assertEquals("{esto no es json", prefs[k("money_entries_v1" + DataIntegrity.BACKUP_SUFFIX)])
        assertEquals(1, MoneyLedgerRepository.decode(prefs[k("money_entries_v1")]).size)
        assertEquals(listOf("money_entries_v1"), DataIntegrity.backedUpKeys(prefs))
    }

    @Test fun varias_claves_danadas_y_el_respaldo_anterior_no_se_pisa() = runBlocking {
        val s = store("varias")
        s.edit {
            it[k("history_v1")] = "[roto"
            it[k("driver_settings_v1")] = "no-json"
            it[k("odometer_entries_v1")] = "[]"
        }
        val first = DataIntegrity.run(s)
        assertEquals(setOf("history_v1", "driver_settings_v1"), first.damagedKeys.toSet())
        // Segundo arranque con otro dato dañado en la misma clave: el respaldo original se conserva.
        s.edit { it[k("history_v1")] = "[otro roto" }
        DataIntegrity.run(s)
        assertEquals("[roto", s.data.first()[k("history_v1" + DataIntegrity.BACKUP_SUFFIX)])
        assertNull(s.data.first()[k("history_v1")])
    }
}
