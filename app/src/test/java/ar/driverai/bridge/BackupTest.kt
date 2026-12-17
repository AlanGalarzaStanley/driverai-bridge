package ar.driverai.bridge

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ar.driverai.bridge.data.AppJson
import ar.driverai.bridge.data.Backup
import ar.driverai.bridge.data.MoneyCategory
import ar.driverai.bridge.data.MoneyKind
import ar.driverai.bridge.data.MoneyLedgerRepository
import ar.driverai.bridge.data.SettingsRepository
import ar.driverai.bridge.engine.DriverSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun store(name: String) = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        produceFile = { java.io.File(tmp.root, "$name.preferences_pb") })
    private fun k(n: String) = stringPreferencesKey(n)

    private fun err(text: String): String = (Backup.decode(text) as Backup.Decoded.Error).reason

    @Test fun exportarEImportarEnOtroTelefonoConservaTodo() = runBlocking {
        val a = store("a")
        MoneyLedgerRepository(a).add(MoneyKind.INCOME, 7600.5, MoneyCategory.TRIP_INCOME)
        MoneyLedgerRepository(a).add(MoneyKind.EXPENSE, 1200.0, MoneyCategory.FUEL)
        SettingsRepository(a).update { DriverSettings(minGrossPerKm = 420.0, sportsApiKey = "SECRETO123") }
        val text = Backup.export(a, 1_000L, "test")
        assertFalse("la clave deportiva no se exporta", text.contains("SECRETO123"))
        val ok = Backup.decode(text) as Backup.Decoded.Ok
        assertEquals(2, ok.summary.money)

        val b = store("b")
        Backup.restore(b, ok, 2_000L, "test")
        val pb = b.data.first()
        assertEquals(a.data.first()[k("money_entries_v1")], pb[k("money_entries_v1")])
        val s = AppJson.decodeFromString(DriverSettings.serializer(), pb[k("driver_settings_v1")]!!)
        assertEquals(420.0, s.minGrossPerKm!!, 0.0)
        assertEquals("importar no duplica", 2, MoneyLedgerRepository.decode(pb[k("money_entries_v1")]).size)
    }

    @Test fun importarDosVecesNoDuplicaYSePuedeDeshacer() = runBlocking {
        val src = store("src")
        MoneyLedgerRepository(src).add(MoneyKind.INCOME, 5000.0, MoneyCategory.TRIP_INCOME)
        val ok = Backup.decode(Backup.export(src, 1L, "t")) as Backup.Decoded.Ok
        val dst = store("dst")
        MoneyLedgerRepository(dst).add(MoneyKind.INCOME, 999.0, MoneyCategory.TRIP_INCOME)
        val before = dst.data.first()[k("money_entries_v1")]
        Backup.restore(dst, ok, 2L, "t")
        Backup.restore(dst, ok, 3L, "t")
        assertEquals(1, MoneyLedgerRepository.decode(dst.data.first()[k("money_entries_v1")]).size)
        assertTrue(Backup.undoLastImport(dst))
        // Deshace la última importación (la segunda); como ambas eran iguales, vuelve al estado importado.
        assertEquals(1, MoneyLedgerRepository.decode(dst.data.first()[k("money_entries_v1")]).size)
        assertFalse(Backup.hasUndo(dst))
        // Deshacer luego de una sola importación vuelve a los datos originales.
        Backup.restore(dst, Backup.decode(Backup.encode(mapOf("money_entries_v1" to before!!), 4L, "t")) as Backup.Decoded.Ok, 5L, "t")
        Backup.restore(dst, ok, 6L, "t")
        Backup.undoLastImport(dst)
        assertEquals(before, dst.data.first()[k("money_entries_v1")])
    }

    @Test fun importarConservaLaClaveDeportivaDelTelefono() = runBlocking {
        val src = store("s2"); SettingsRepository(src).update { DriverSettings(minFare = 3000.0) }
        val ok = Backup.decode(Backup.export(src, 1L, "t")) as Backup.Decoded.Ok
        val dst = store("d2"); SettingsRepository(dst).update { DriverSettings(sportsApiKey = "MIA") }
        Backup.restore(dst, ok, 2L, "t")
        val s = AppJson.decodeFromString(DriverSettings.serializer(), dst.data.first()[k("driver_settings_v1")]!!)
        assertEquals("MIA", s.sportsApiKey); assertEquals(3000.0, s.minFare!!, 0.0)
    }

    @Test fun archivosInvalidosSeRechazanSinImportarNada() {
        val good = Backup.encode(mapOf("money_entries_v1" to "[]"), 1L, "t")
        assertTrue(err("").contains("vacío"))
        assertTrue(err("{no json").contains("dañado"))
        assertTrue(err(good.dropLast(10)).contains("dañado"))
        assertTrue(err(good.replace("driverai-backup", "otra-app")).contains("No es una copia"))
        assertTrue(err(good.replace("\"version\":1", "\"version\":9")).contains("más nueva"))
        // Editar un monto rompe la verificación.
        val tampered = Backup.encode(mapOf("money_entries_v1" to "[]"), 1L, "t").replace("\"money_entries_v1\":\"[]\"", "\"money_entries_v1\":\"[ ]\"")
        assertTrue(err(tampered).contains("verificación"))
        // Contenido ilegible aunque la suma coincida.
        assertTrue(err(Backup.encode(mapOf("history_v1" to "[roto"), 1L, "t")).contains("historial"))
    }

    @Test fun clavesDesconocidasSeRechazan() {
        val entries = mapOf("otra_cosa" to "x")
        val f = Backup.File(Backup.FORMAT, 1, 1L, "t", entries, Backup.checksum(entries))
        val text = kotlinx.serialization.json.Json.encodeToString(Backup.File.serializer(), f)
        assertTrue(err(text).contains("desconocidos"))
    }

    @Test fun sinDatosLaCopiaEsValidaYVacia() = runBlocking {
        val ok = Backup.decode(Backup.export(store("vacio"), 1L, "t")) as Backup.Decoded.Ok
        assertEquals(0, ok.summary.history)
        assertNull(ok.file.entries["history_v1"])
    }
}
