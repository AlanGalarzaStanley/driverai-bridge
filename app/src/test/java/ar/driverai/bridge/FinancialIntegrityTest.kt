package ar.driverai.bridge

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ar.driverai.bridge.data.Backup
import ar.driverai.bridge.data.HistoryEntry
import ar.driverai.bridge.data.HistoryRepository
import ar.driverai.bridge.data.JournalResult
import ar.driverai.bridge.data.MoneyAmountParser
import ar.driverai.bridge.data.MoneyCategory
import ar.driverai.bridge.data.MoneyCents
import ar.driverai.bridge.data.MoneyEntry
import ar.driverai.bridge.data.MoneyKind
import ar.driverai.bridge.data.MoneyLedgerRepository
import ar.driverai.bridge.data.MoneyTime
import ar.driverai.bridge.data.PaymentSanity
import ar.driverai.bridge.data.PendingTripEstimateSummary
import ar.driverai.bridge.data.ShiftCalculator
import ar.driverai.bridge.data.TripStatus
import ar.driverai.bridge.data.VehicleWear
import ar.driverai.bridge.data.WearItem
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.Fmt
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.insights.FleetReport
import ar.driverai.bridge.insights.Insights
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Auditoría financiera (D-F7-FIN): cada test cubre un hallazgo de docs/AUDITORIA_FINANCIERA.md. */
class FinancialIntegrityTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun store(name: String) = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        produceFile = { java.io.File(tmp.root, "$name.preferences_pb") })

    private val ba: ZoneId = ZoneId.of("America/Argentina/Buenos_Aires")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, ba).toInstant().toEpochMilli()

    private fun evaluation(fare: Double) = OfferEvaluator.evaluate(
        OfferData(Reading.manual(fare), Reading.manual(2.0), Reading.manual(5.0), Reading.manual(8.0), Reading.manual(20.0)),
        DriverSettings(minFare = 1.0),
    )

    // ---- FIN-01: centavos, sin deriva de Double ----

    @Test fun sumaEnCentavos_sinErroresDeRedondeo() {
        val day = LocalDate.of(2026, 12, 20)
        val entries = (1..1000).map { MoneyEntry("i$it", at(2026, 12, 20, 10), MoneyKind.INCOME, 0.1, MoneyCategory.TRIP_INCOME) } +
            (1..300).map { MoneyEntry("e$it", at(2026, 12, 20, 11), MoneyKind.EXPENSE, 0.2, MoneyCategory.FUEL) }
        // Con Double puro: 1000 × 0.1 = 99.9999999999986 y 0.1·1000 − 0.2·300 no da 40 exacto.
        assertTrue((1..1000).fold(0.0) { acc, _ -> acc + 0.1 } != 100.0)
        val s = MoneyLedgerRepository.summarize(entries, day, ba)
        assertEquals(100.0, s.incomeArs, 0.0)
        assertEquals(60.0, s.expensesArs, 0.0)
        assertEquals(40.0, s.cashBalanceArs, 0.0)
    }

    @Test fun migracion_importesLegadosSeNormalizanSinPerderDatos() {
        // JSON tal como lo guardaba la versión anterior (amountArs Double, sin campos nuevos), con un importe
        // con ruido binario de una suma vieja y otro inválido que no se debe borrar.
        val legacy = """[
            {"id":"a","at":${at(2026, 12, 20, 9)},"kind":"INCOME","amountArs":1234.5000000001,"category":"TRIP_INCOME"},
            {"id":"b","at":${at(2026, 12, 20, 9)},"kind":"EXPENSE","amountArs":0.30000000000000004,"category":"TOLL"},
            {"id":"c","at":${at(2026, 12, 20, 9)},"kind":"INCOME","amountArs":-500.0,"category":"OTHER_INCOME"}
        ]"""
        val decoded = MoneyLedgerRepository.decode(legacy)
        assertEquals("no se pierde ningún movimiento", 3, decoded.size)
        assertEquals(1234.5, decoded[0].amountArs, 0.0)
        assertEquals(0.3, decoded[1].amountArs, 0.0)
        assertEquals("el inválido se conserva tal cual", -500.0, decoded[2].amountArs, 0.0)
        val s = MoneyLedgerRepository.summarize(decoded, LocalDate.of(2026, 12, 20), ba)
        assertEquals(1234.5, s.incomeArs, 0.0)
        assertEquals(0.3, s.expensesArs, 0.0)
        assertEquals(1234.2, s.cashBalanceArs, 0.0)
        assertEquals("el negativo no se suma y se informa", 1, s.invalidAmountCount)
        // Releer lo reescrito es estable (idempotente).
        assertEquals(decoded, MoneyLedgerRepository.decode(MoneyLedgerRepository.encode(decoded)))
    }

    @Test fun importesInvalidosNoEntranPorNingunaPuerta() = runBlocking {
        val repo = MoneyLedgerRepository(store("invalid"))
        for (bad in listOf(-1.0, 0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 100_000_000.01, 1e300, 10.001)) {
            assertTrue("rechaza $bad", runCatching { repo.add(MoneyKind.INCOME, bad, MoneyCategory.TRIP_INCOME) }.isFailure)
            assertTrue("rechaza $bad importado", runCatching { repo.addImported(bad, "Uber", "fp$bad") }.isFailure)
        }
        assertTrue(repo.entries.first().isEmpty())
        val history = HistoryRepository(store("invalid-trip"))
        history.add(evaluation(8000.0), 1L, DataSource.MANUAL, id = "t")
        history.recordOfferDecision("t", true, 2L)
        history.completeTrip("t", null, null, 3L)
        for (bad in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, 1e9)) {
            assertEquals(JournalResult.INVALID_AMOUNT, history.recordTripPayment("t", bad, 4L))
        }
        assertEquals("100.00000001 se guarda canónico", JournalResult.UPDATED, history.recordTripPayment("t", 100.00000001, 5L))
        assertEquals(100.0, history.entries.first().single().actualIncomeArs!!, 0.0)
    }

    // ---- FIN-02: nunca hay ingreso sin confirmación; idempotencia; deshacer ----

    @Test fun cicloOfertaTomadaTerminadaCobrada_soloElCobroConfirmadoEsIngreso() = runBlocking {
        val shared = store("lifecycle")
        val history = HistoryRepository(shared)
        val wallet = MoneyLedgerRepository(shared)
        history.add(evaluation(8000.0), at(2026, 12, 20, 10), DataSource.ACCESSIBILITY, id = "o")
        assertTrue("oferta detectada: sin ingreso", wallet.entries.first().isEmpty())
        assertEquals(JournalResult.INVALID_TRANSITION, history.recordTripPayment("o", 8000.0))
        history.recordOfferDecision("o", accepted = true, at = at(2026, 12, 20, 10, 1))
        assertEquals("tomada: no se puede cobrar sin terminar", JournalResult.INVALID_TRANSITION, history.recordTripPayment("o", 8000.0))
        assertTrue("tomada: sin ingreso", wallet.entries.first().isEmpty())
        history.completeTrip("o", 9.0, 25.0, at(2026, 12, 20, 10, 30))
        assertTrue("terminada: sin ingreso hasta que el conductor lo confirme", wallet.entries.first().isEmpty())
        val pending = PendingTripEstimateSummary.from(history.entries.first())
        assertEquals("la tarifa ofrecida queda como por cobrar", 8000.0, pending.offeredFareArs, 0.0)
        assertEquals(0.0, MoneyLedgerRepository.summarize(wallet.entries.first(), LocalDate.of(2026, 12, 20), ba).incomeArs, 0.0)
        assertEquals(JournalResult.UPDATED, history.recordTripPayment("o", 7600.5, at(2026, 12, 20, 10, 40)))
        assertEquals(7600.5, MoneyLedgerRepository.summarize(wallet.entries.first(), LocalDate.of(2026, 12, 20), ba).incomeArs, 0.0)
    }

    @Test fun cobroDeViaje_dobleToqueYReintentoNoDuplican() = runBlocking {
        val shared = store("idem-trip")
        val history = HistoryRepository(shared)
        val wallet = MoneyLedgerRepository(shared)
        history.add(evaluation(8000.0), 1L, DataSource.MANUAL, id = "t")
        history.recordOfferDecision("t", true, 2L)
        history.completeTrip("t", null, null, 3L)
        // Doble toque simultáneo + reintento.
        (1..5).map { async(Dispatchers.IO) { history.recordTripPayment("t", 7500.0, 10L) } }.awaitAll()
        history.recordTripPayment("t", 7500.0, 11L)
        assertEquals(1, wallet.entries.first().size)
        assertEquals(7500.0, wallet.entries.first().single().amountArs, 0.0)
    }

    @Test fun corregirCobro_alDiaSiguienteNoMueveElIngresoDeDia() = runBlocking {
        val shared = store("correct-day")
        val history = HistoryRepository(shared)
        val wallet = MoneyLedgerRepository(shared)
        history.add(evaluation(8000.0), at(2026, 12, 19, 22), DataSource.MANUAL, id = "t")
        history.recordOfferDecision("t", true, at(2026, 12, 19, 22, 1))
        history.completeTrip("t", null, null, at(2026, 12, 19, 22, 30))
        history.recordTripPayment("t", 7500.0, at(2026, 12, 19, 22, 40))
        history.recordTripPayment("t", 7800.0, at(2026, 12, 20, 9)) // corrección al otro día
        val entries = wallet.entries.first()
        assertEquals(1, entries.size)
        assertEquals(7800.0, MoneyLedgerRepository.summarize(entries, LocalDate.of(2026, 12, 19), ba).incomeArs, 0.0)
        assertEquals(0.0, MoneyLedgerRepository.summarize(entries, LocalDate.of(2026, 12, 20), ba).incomeArs, 0.0)
        // Deshacer el cobro vuelve el viaje a terminado y lo saca de Plata, sin tocar otros movimientos.
        wallet.add(MoneyKind.EXPENSE, 3000.0, MoneyCategory.FUEL, at(2026, 12, 19, 20))
        assertEquals(JournalResult.UPDATED, history.removeTripPayment("t"))
        assertEquals(TripStatus.COMPLETED, history.entries.first().single().tripStatus)
        assertEquals(listOf(MoneyKind.EXPENSE), wallet.entries.first().map { it.kind })
    }

    @Test fun altaManual_idempotentePorRequestId() = runBlocking {
        val wallet = MoneyLedgerRepository(store("idem-manual"))
        val results = (1..4).map { async(Dispatchers.IO) { wallet.add(MoneyKind.INCOME, 1500.0, MoneyCategory.TRIP_INCOME, 1L, requestId = "dialog-1") } }.awaitAll()
        assertEquals("solo una inserción efectiva", 1, results.count { it })
        assertEquals(1, wallet.entries.first().size)
        assertTrue(wallet.add(MoneyKind.INCOME, 1500.0, MoneyCategory.TRIP_INCOME, 2L, requestId = "dialog-2"))
        assertEquals(2, wallet.entries.first().size)
    }

    @Test fun altaManual_categoriaDebeCoincidirConElTipo() = runBlocking {
        val wallet = MoneyLedgerRepository(store("kind-category"))
        assertTrue(runCatching { wallet.add(MoneyKind.INCOME, 100.0, MoneyCategory.FUEL) }.isFailure)
        assertTrue(runCatching { wallet.add(MoneyKind.EXPENSE, 100.0, MoneyCategory.BONUS) }.isFailure)
        assertTrue(wallet.entries.first().isEmpty())
    }

    @Test fun borrarYDeshacer_restauraElMismoMovimientoUnaSolaVez() = runBlocking {
        val wallet = MoneyLedgerRepository(store("undo-delete"))
        wallet.add(MoneyKind.EXPENSE, 2500.0, MoneyCategory.FUEL, 5L, requestId = "x")
        val entry = wallet.entries.first().single()
        assertTrue(wallet.delete(entry.id))
        assertTrue(wallet.entries.first().isEmpty())
        assertTrue(wallet.restore(entry))
        assertFalse("deshacer dos veces no duplica", wallet.restore(entry))
        assertEquals(listOf(entry), wallet.entries.first())
        assertFalse("un cobro vinculado no se restaura desde Plata", wallet.restore(entry.copy(id = "y", tripHistoryId = "t")))
    }

    @Test fun billeteraLlena_rechazaEnVezDeBorrarMovimientosViejos() = runBlocking {
        val s = store("full")
        val full = (1..MoneyLedgerRepository.MAX_ENTRIES).map { MoneyEntry("m$it", it.toLong(), MoneyKind.INCOME, 1.0, MoneyCategory.TRIP_INCOME) }
        s.edit { it[stringPreferencesKey("money_entries_v1")] = MoneyLedgerRepository.encode(full) }
        val wallet = MoneyLedgerRepository(s)
        val failure = runCatching { wallet.add(MoneyKind.INCOME, 5.0, MoneyCategory.TRIP_INCOME) }.exceptionOrNull()
        assertEquals(MoneyLedgerRepository.LEDGER_FULL_MESSAGE, failure?.message)
        val after = wallet.entries.first()
        assertEquals(MoneyLedgerRepository.MAX_ENTRIES, after.size)
        assertEquals("el más viejo sigue ahí", "m1", after.first().id)
        val history = HistoryRepository(s)
        history.add(evaluation(8000.0), 1L, DataSource.MANUAL, id = "t")
        history.recordOfferDecision("t", true, 2L)
        history.completeTrip("t", null, null, 3L)
        assertEquals(JournalResult.LEDGER_FULL, history.recordTripPayment("t", 7000.0, 4L))
        assertEquals("el viaje sigue sin cobrar", TripStatus.COMPLETED, history.entries.first().single().tripStatus)
    }

    @Test fun dobleConfirmacion_paraImportesSospechosos() {
        assertNull(PaymentSanity.secondConfirmationReason(7600.5, 8000.0))
        assertNull(PaymentSanity.secondConfirmationReason(12_000.0))
        assertTrue(PaymentSanity.secondConfirmationReason(80_000.0, 8000.0)!!.contains("10 veces"))
        assertTrue(PaymentSanity.secondConfirmationReason(24_000.0, 8000.0)!!.contains("triple"))
        assertTrue(PaymentSanity.secondConfirmationReason(1_000_000.0)!!.contains("muy alto"))
        assertNull("tarifa no detectada: solo el tope absoluto", PaymentSanity.secondConfirmationReason(50_000.0, null))
    }

    // ---- FIN-03: entradas es-AR y visualización ----

    @Test fun parserEsAr_aceptaFormatosRealesYRechazaBasura() {
        assertEquals(1234.5, MoneyAmountParser.parse("1.234,50")!!, 0.0)
        assertEquals(1234.5, MoneyAmountParser.parse("$ 1.234,50")!!, 0.0)
        assertEquals(1234.5, MoneyAmountParser.parse("$\u00A01.234,50")!!, 0.0)
        assertEquals(1234567.0, MoneyAmountParser.parse("1\u202F234\u202F567")!!, 0.0)
        assertEquals(12.5, MoneyAmountParser.parse("12.50")!!, 0.0)
        for (bad in listOf("-100", "−100", "NaN", "Infinity", "1e5", "0", "0,00", "1.234.5", "12,345", "", "abc", "1,2,3", "100.000.000,01")) {
            assertNull("rechaza «$bad»", MoneyAmountParser.parse(bad))
        }
    }

    @Test fun visualizacion_conCentavosYPuntoDeMiles_balanceCuadra() {
        assertEquals("$1.234,50", Fmt.arsCents(1234.5))
        assertEquals("$1.234", Fmt.arsCents(1234.0))
        assertEquals("$1.234.567,05", Fmt.arsCents(1234567.05))
        assertEquals("-$0,50", Fmt.arsCents(-0.5))
        assertEquals("—", Fmt.arsCents(Double.NaN))
        // Con redondeo a pesos, $100 − $1 ≠ $100 (100,40 − 0,60 = 99,80). Con centavos la pantalla cuadra.
        val s = MoneyLedgerRepository.summarize(listOf(
            MoneyEntry("i", at(2026, 12, 20, 9), MoneyKind.INCOME, 100.4, MoneyCategory.TRIP_INCOME),
            MoneyEntry("e", at(2026, 12, 20, 9), MoneyKind.EXPENSE, 0.6, MoneyCategory.TOLL),
        ), LocalDate.of(2026, 12, 20), ba)
        assertEquals("$100,40", Fmt.arsCents(s.incomeArs))
        assertEquals("$0,60", Fmt.arsCents(s.expensesArs))
        assertEquals("$99,80", Fmt.arsCents(s.cashBalanceArs))
    }

    @Test fun textoDeEdicion_reparseaIgual() {
        for (v in listOf(12500.5, 7600.0, 10_000_000.0, 99_999_999.99, 0.01)) {
            assertEquals(v, MoneyAmountParser.parse(MoneyCents.editText(v))!!, 0.0)
        }
        assertEquals("10000000", MoneyCents.editText(10_000_000.0))
        assertEquals("12500,50", MoneyCents.editText(12500.5))
    }

    // ---- FIN-04: zona horaria y cortes de día ----

    @Test fun corteDeDia_usaBuenosAiresAunqueElTelefonoEsteEnUtc() {
        // 23:30 en Buenos Aires = 02:30 UTC del día siguiente.
        val lateNight = at(2026, 12, 20, 23, 30)
        assertEquals(LocalDate.of(2026, 12, 20), MoneyLedgerRepository.localDay(lateNight))
        assertEquals(LocalDate.of(2026, 12, 20), MoneyTime.today(lateNight))
        val e = MoneyEntry("n", lateNight, MoneyKind.INCOME, 5000.0, MoneyCategory.TRIP_INCOME)
        assertEquals(5000.0, MoneyLedgerRepository.summarize(listOf(e), LocalDate.of(2026, 12, 20)).incomeArs, 0.0)
        assertEquals(0.0, MoneyLedgerRepository.summarize(listOf(e), LocalDate.of(2026, 12, 21)).incomeArs, 0.0)
    }

    @Test fun turnoQueCruzaMedianoche_laJornadaArrancaElDiaDelTurno() {
        val shiftStart = at(2026, 12, 20, 20)
        val now = at(2026, 12, 21, 2)
        assertEquals(LocalDate.of(2026, 12, 20), MoneyTime.workdayStart(shiftStart, now))
        assertEquals("sin turno: día calendario", LocalDate.of(2026, 12, 21), MoneyTime.workdayStart(null, now))
        assertEquals("turno olvidado (>20 h): no extiende", LocalDate.of(2026, 12, 21), MoneyTime.workdayStart(at(2026, 12, 20, 4), now))
        assertEquals("turno de hoy", LocalDate.of(2026, 12, 21), MoneyTime.workdayStart(at(2026, 12, 21, 1), now))
        val before = MoneyEntry("a", at(2026, 12, 20, 22), MoneyKind.INCOME, 6000.0, MoneyCategory.TRIP_INCOME)
        val after = MoneyEntry("b", at(2026, 12, 21, 1), MoneyKind.INCOME, 4000.0, MoneyCategory.TRIP_INCOME)
        val workday = MoneyLedgerRepository.summarizeRange(listOf(before, after), MoneyTime.workdayStart(shiftStart, now), MoneyTime.today(now).plusDays(1))
        assertEquals("la meta no se reinicia a medianoche", 10_000.0, workday.incomeArs, 0.0)
    }

    @Test fun turno_ignoraTarifasYCobrosInvalidos() {
        val paid = HistoryEntry(1L, "CONVIENE", 8000.0, 10.0, 30.0, 800.0, 16000.0, DataSource.MANUAL,
            id = "p", tripStatus = TripStatus.PAID, actualIncomeArs = 7600.5, taken = true)
        val broken = paid.copy(id = "x", fare = Double.NaN, actualIncomeArs = -5.0)
        val shift = ShiftCalculator.compute(listOf(paid, broken), shiftStart = 0L, now = 3_600_000L)
        assertEquals("NaN de una lectura rota no contamina", 8000.0, shift.grossFare, 0.0)
        assertEquals("cobro inválido no se suma", 7600.5, shift.actualIncome, 0.0)
        assertEquals(1, shift.paidTrips)
    }

    // ---- FIN-05: informes semanales consistentes con la billetera ----

    @Test fun informeSemanalYFlota_noDuplicanCobrosCubiertosPorResumenImportado() {
        val monday = LocalDate.of(2026, 12, 14)
        val trip = MoneyEntry("t", at(2026, 12, 15, 10), MoneyKind.INCOME, 7000.0, MoneyCategory.TRIP_INCOME, tripHistoryId = "h", sourceLabel = "Uber")
        val statement = MoneyEntry("s", at(2026, 12, 20, 12), MoneyKind.INCOME, 50_000.0, MoneyCategory.TRIP_INCOME,
            sourceLabel = "Uber", sourceFingerprint = "fp", periodStartDate = "2026-12-14", periodEndDate = "2026-12-20")
        val fuel = MoneyEntry("f", at(2026, 12, 16, 10), MoneyKind.EXPENSE, 0.3, MoneyCategory.FUEL)
        val money = listOf(trip, statement, fuel)
        val wallet = MoneyLedgerRepository.summarizeRange(money, monday, monday.plusWeeks(1), ba)
        assertEquals(50_000.0, wallet.incomeArs, 0.0)
        val week = Insights.weekly(money, ba, weeks = 1, today = LocalDate.of(2026, 12, 20)).single()
        assertEquals("informe = billetera", wallet.incomeArs, week.income, 0.0)
        assertEquals(49_999.7, week.net, 0.0)
        val fleet = FleetReport.week(emptyList(), money, emptyList(), emptyList(), null, null, null, ba, today = LocalDate.of(2026, 12, 20))
        assertEquals("flota = billetera", wallet.incomeArs, fleet.incomeArs, 0.0)
        assertEquals(49_999.7, fleet.netArs, 0.0)
    }

    // ---- FIN-06: CSV ----

    @Test fun csv_neutralizaFormulasIncluidasTabulacionYEspacios() {
        for (payload in listOf("=1+1", "+cmd", "-2+3", "@SUM(A1)", "\t=1", "\r=1", "  =HYPERLINK(\"x\")", "＝1+1")) {
            val cell = Insights.csvCell(payload)
            val unquoted = cell.removePrefix("\"")
            assertTrue("«$payload» → «$cell»", unquoted.startsWith("'"))
        }
        assertEquals("-1500.00", Insights.csvCell(-1500.0))
        assertEquals("-1500", Insights.csvCell("-1500"))
        assertEquals("\"a\r\nb\"", Insights.csvCell("a\r\nb"))
        assertEquals("\"x,\"\"y\"\"\"", Insights.csvCell("x,\"y\""))
        assertEquals("", Insights.csvCell(Double.NaN))
    }

    // ---- FIN-07: copia de seguridad ----

    private fun backupWith(money: String): String {
        val entries = mapOf("money_entries_v1" to money)
        return """{"format":"driverai-backup","version":1,"createdAt":1,"appVersion":"t","entries":${
            kotlinx.serialization.json.Json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(),
                kotlinx.serialization.json.JsonObject(entries.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }))
        },"sha256":"${Backup.checksum(entries)}"}"""
    }

    @Test fun backup_rechazaImportesInvalidosAunqueElChecksumSeaCorrecto() {
        val negative = """[{"id":"a","at":1,"kind":"INCOME","amountArs":-9000000.0,"category":"TRIP_INCOME"}]"""
        val absurd = """[{"id":"a","at":1,"kind":"INCOME","amountArs":1.0E12,"category":"TRIP_INCOME"}]"""
        val dup = """[{"id":"a","at":1,"kind":"INCOME","amountArs":1.0,"category":"TRIP_INCOME"},{"id":"a","at":2,"kind":"INCOME","amountArs":2.0,"category":"TRIP_INCOME"}]"""
        val badPeriod = """[{"id":"a","at":1,"kind":"INCOME","amountArs":1.0,"category":"TRIP_INCOME","sourceFingerprint":"f","periodStartDate":"2026-12-20","periodEndDate":"2026-12-01"}]"""
        for (bad in listOf(negative, absurd, dup, badPeriod)) {
            val d = Backup.decode(backupWith(bad))
            assertTrue("rechaza $bad", d is Backup.Decoded.Error && d.reason.contains("billetera"))
        }
        val ok = """[{"id":"a","at":1,"kind":"INCOME","amountArs":1234.5,"category":"TRIP_INCOME"}]"""
        assertTrue(Backup.decode(backupWith(ok)) is Backup.Decoded.Ok)
    }

    @Test fun backup_manipuladoOVersionNuevaSeRechazaYNoTocaNada() = runBlocking {
        val s = store("tamper")
        val wallet = MoneyLedgerRepository(s)
        wallet.add(MoneyKind.INCOME, 5000.0, MoneyCategory.TRIP_INCOME, 1L)
        val text = Backup.export(s, 1L, "t")
        val tampered = text.replace("5000.0", "50000.0")
        assertTrue(tampered != text)
        assertTrue(Backup.decode(tampered) is Backup.Decoded.Error)
        assertTrue(Backup.decode(text.replace("\"version\":1", "\"version\":2")) is Backup.Decoded.Error)
        assertEquals(5000.0, wallet.entries.first().single().amountArs, 0.0)
    }

    @Test fun backup_deshacerFuncionaAunqueLosDatosPreviosNoCumplanLasReglasNuevas() = runBlocking {
        val s = store("undo-legacy")
        val legacy = """[{"id":"old","at":1,"kind":"INCOME","amountArs":-1.0,"category":"TRIP_INCOME"}]"""
        s.edit { it[stringPreferencesKey("money_entries_v1")] = legacy }
        val src = store("undo-src")
        MoneyLedgerRepository(src).add(MoneyKind.INCOME, 100.0, MoneyCategory.TRIP_INCOME, 1L)
        val ok = Backup.decode(Backup.export(src, 1L, "t")) as Backup.Decoded.Ok
        Backup.restore(s, ok, 2L, "t")
        assertEquals(100.0, MoneyLedgerRepository(s).entries.first().single().amountArs, 0.0)
        assertTrue(Backup.undoLastImport(s))
        assertEquals("vuelve exactamente lo que había", legacy, s.data.first()[stringPreferencesKey("money_entries_v1")])
    }

    // ---- FIN-08: reserva de desgaste ----

    @Test fun desgaste_ignoraCostosYKmInvalidos() {
        val items = listOf(
            WearItem("ok", "Aceite", 60_000.0, 10_000, 12),
            WearItem("neg", "Negativo", -1_000_000.0, 10_000, null),
            WearItem("nan", "NaN", Double.NaN, null, 1),
        )
        val est = VehicleWear.estimate(items, 2_000.0)
        assertEquals(12_000.0, est.monthlyArs, 1e-6)
        assertEquals(listOf("Negativo", "NaN"), est.missingCosts)
        assertNull(VehicleWear.estimate(items, Double.NaN).perKmArs)
        assertEquals(5_000.0, VehicleWear.estimate(items, Double.NaN).monthlyArs, 1e-6)
    }
}
