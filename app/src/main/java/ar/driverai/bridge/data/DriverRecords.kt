package ar.driverai.bridge.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@Serializable
enum class MoneyKind { INCOME, EXPENSE }

@Serializable
enum class MoneyCategory {
    TRIP_INCOME, BONUS, OTHER_INCOME,
    FUEL, TOLL, PARKING, MAINTENANCE, OTHER_EXPENSE,
}

/** Parseo estricto de pesos: miles con punto y decimales con coma; no adivina separadores ambiguos. */
object MoneyAmountParser {
    const val MAX_AMOUNT_ARS = 100_000_000.0
    private val integer = Regex("^\\d+$")
    private val thousands = Regex("^\\d{1,3}(\\.\\d{3})+(,\\d{1,2})?$")
    private val commaDecimal = Regex("^\\d+,\\d{1,2}$")
    private val dotDecimal = Regex("^\\d+\\.\\d{1,2}$")

    fun parse(raw: String): Double? {
        // Espacios normales, duros (U+00A0) y finos (U+202F) que dejan los formatos de moneda al copiar y pegar.
        val value = raw.trim().removePrefix("$").trim().replace(" ", "").replace("\u00A0", "").replace("\u202F", "")
        val parsed = when {
            integer.matches(value) -> value.toDoubleOrNull()
            thousands.matches(value) -> value.replace(".", "").replace(',', '.').toDoubleOrNull()
            commaDecimal.matches(value) -> value.replace(',', '.').toDoubleOrNull()
            dotDecimal.matches(value) -> value.toDoubleOrNull()
            else -> null
        } ?: return null
        return MoneyCents.canonical(parsed)
    }
}

/** Movimiento de caja confirmado por el conductor. No se deriva de una oferta detectada. */
@Serializable
data class MoneyEntry(
    val id: String,
    val at: Long,
    val kind: MoneyKind,
    val amountArs: Double,
    val category: MoneyCategory,
    /** Links a confirmed trip payment to its offer history record; null for manual entries. */
    val tripHistoryId: String? = null,
    /** Visible source label for a statement imported by the user (for example, Uber or DiDi). */
    val sourceLabel: String? = null,
    /** Stable fingerprint of normalized OCR text; used to prevent duplicate statement imports. */
    val sourceFingerprint: String? = null,
    /** Inclusive start date of a summarized statement; null means this movement belongs to the local day of at. */
    val periodStartDate: String? = null,
    /** Inclusive end date of a summarized statement; null means this movement belongs to the local day of at. */
    val periodEndDate: String? = null,
)

data class MoneyDaySummary(
    val incomeArs: Double,
    val expensesArs: Double,
    val cashBalanceArs: Double,
    val entries: List<MoneyEntry>,
    /** Imported statement totals excluded because their date range crosses a summary boundary. */
    val unallocatedStatementCount: Int = 0,
    /**
     * Individual confirmed incomes left out of the total because an imported statement of the same
     * platform already covers their day (the statement is the platform's own total; adding both would double count).
     */
    val supersededByStatementCount: Int = 0,
    /** Movimientos con importe inválido (negativo, NaN, infinito, absurdo o con más de 2 decimales): no se suman. */
    val invalidAmountCount: Int = 0,
)

/** What an import would overlap with, so the driver can review it before saving. */
data class StatementOverlap(
    /** Confirmed incomes of the same platform inside the period: the statement replaces them in totals. */
    val samePlatformCount: Int,
    val samePlatformArs: Double,
    /** Confirmed incomes without platform inside the period: cannot be reconciled automatically. */
    val unlabeledCount: Int,
    val unlabeledArs: Double,
    /** Another imported statement of the same platform whose period overlaps this one. */
    val overlappingStatementCount: Int,
)

class MoneyLedgerRepository(private val store: DataStore<Preferences>) {
    private val key = stringPreferencesKey("money_entries_v1")
    val entries: Flow<List<MoneyEntry>> = store.data.map { decode(it[key]) }

    /**
     * Anota un movimiento confirmado por el conductor. [requestId] hace la operación idempotente: el diálogo
     * genera uno al abrirse, así un doble toque o un reintento no duplica el cobro. Devuelve false si ese
     * movimiento ya estaba guardado. Nunca borra movimientos viejos: si la billetera está llena, falla.
     */
    suspend fun add(
        kind: MoneyKind,
        amountArs: Double,
        category: MoneyCategory,
        at: Long = System.currentTimeMillis(),
        requestId: String = UUID.randomUUID().toString(),
    ): Boolean {
        val amount = requireValidAmount(amountArs)
        require(requestId.isNotBlank()) { "Falta el identificador del movimiento." }
        require(kind == MoneyKind.INCOME == (category in INCOME_CATEGORIES)) { "La categoría no corresponde al tipo de movimiento." }
        var inserted = false
        store.edit { prefs ->
            val current = decode(prefs[key])
            if (current.any { it.id == requestId }) return@edit
            check(current.size < MAX_ENTRIES) { LEDGER_FULL_MESSAGE }
            prefs[key] = encode(current + MoneyEntry(requestId, at, kind, amount, category))
            inserted = true
        }
        return inserted
    }

    /**
     * Saves a user-reviewed OCR statement as confirmed income. The raw image is never stored;
     * a fingerprint of the locally recognized text prevents importing the same statement twice.
     * Returns false when that statement has already been imported.
     */
    suspend fun addImported(
        amountArs: Double,
        sourceLabel: String,
        fingerprint: String,
        at: Long = System.currentTimeMillis(),
        periodStartDate: String? = null,
        periodEndDate: String? = null,
    ): Boolean {
        val amount = requireValidAmount(amountArs)
        require(sourceLabel.isNotBlank()) { "Elegí la plataforma del resumen." }
        require(fingerprint.isNotBlank()) { "No se pudo identificar el resumen para evitar duplicados." }
        val parsedStart = periodStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val parsedEnd = periodEndDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        require((periodStartDate == null && periodEndDate == null) || (parsedStart != null && parsedEnd != null && !parsedEnd.isBefore(parsedStart))) {
            "El período del resumen debe usar fechas válidas (AAAA-MM-DD) y no puede terminar antes de empezar."
        }
        var inserted = false
        store.edit { prefs ->
            val current = decode(prefs[key])
            if (current.any { it.sourceFingerprint == fingerprint }) return@edit
            // A second screenshot of the same statement produces different OCR text; the same
            // platform, period and amount is treated as the same statement too.
            val sameStatement = current.any {
                it.sourceFingerprint != null && it.sourceLabel.equals(sourceLabel, ignoreCase = true) &&
                    it.periodStartDate == parsedStart?.toString() && it.periodEndDate == parsedEnd?.toString() &&
                    MoneyCents.ofValid(it.amountArs) == MoneyCents.ofValid(amount)
            }
            if (sameStatement) return@edit
            if (parsedStart != null && parsedEnd != null && current.any { existing ->
                    existing.sourceLabel.equals(sourceLabel, ignoreCase = true) &&
                        statementPeriod(existing)?.let { (existingStart, existingEnd) ->
                            !existingEnd.isBefore(parsedStart) && !existingStart.isAfter(parsedEnd)
                        } == true
                }
            ) return@edit
            check(current.size < MAX_ENTRIES) { LEDGER_FULL_MESSAGE }
            val entry = MoneyEntry(
                id = UUID.randomUUID().toString(),
                at = at,
                kind = MoneyKind.INCOME,
                amountArs = amount,
                category = MoneyCategory.TRIP_INCOME,
                sourceLabel = sourceLabel,
                sourceFingerprint = fingerprint,
                periodStartDate = parsedStart?.toString(),
                periodEndDate = parsedEnd?.toString(),
            )
            prefs[key] = encode(current + entry)
            inserted = true
        }
        return inserted
    }

    suspend fun delete(id: String): Boolean {
        var deleted = false
        store.edit { prefs ->
            val entries = decode(prefs[key])
            if (entries.any { it.id == id && it.tripHistoryId != null }) return@edit
            deleted = entries.any { it.id == id }
            if (deleted) prefs[key] = encode(entries.filterNot { it.id == id })
        }
        return deleted
    }

    /**
     * Deshace un borrado: vuelve a guardar el mismo movimiento (mismo id). Idempotente; no restaura cobros
     * vinculados a un viaje (esos se corrigen desde el historial) ni importes inválidos.
     */
    suspend fun restore(entry: MoneyEntry): Boolean {
        if (entry.tripHistoryId != null || MoneyCents.ofValid(entry.amountArs) == null) return false
        var restored = false
        store.edit { prefs ->
            val current = decode(prefs[key])
            if (current.any { it.id == entry.id }) return@edit
            check(current.size < MAX_ENTRIES) { LEDGER_FULL_MESSAGE }
            prefs[key] = encode(current + entry)
            restored = true
        }
        return restored
    }

    suspend fun clear() { store.edit { it.remove(key) } }

    companion object {
        /**
         * Tope de movimientos (≈ 2 MB en DataStore). Antes era 3000 y se descartaban los más viejos en silencio,
         * lo que cambiaba totales de meses anteriores. Ahora nunca se descarta: al llegar al tope se rechaza el alta.
         */
        const val MAX_ENTRIES = 10_000
        const val LEDGER_FULL_MESSAGE = "La billetera llegó al máximo de movimientos. Exportá una copia y borrá movimientos viejos para seguir anotando."
        val INCOME_CATEGORIES = setOf(MoneyCategory.TRIP_INCOME, MoneyCategory.BONUS, MoneyCategory.OTHER_INCOME)
        private val serializer = kotlinx.serialization.builtins.ListSerializer(MoneyEntry.serializer())

        fun requireValidAmount(amountArs: Double): Double = requireNotNull(MoneyCents.canonical(amountArs)) {
            "El importe debe ser positivo, no superar ${MoneyAmountParser.MAX_AMOUNT_ARS.toLong()} ARS y tener hasta dos decimales."
        }

        /**
         * Lee la billetera. Migración compatible: los importes válidos se normalizan a su valor canónico en
         * centavos (datos de versiones anteriores pueden traer 100.00000001); los inválidos se conservan tal
         * cual (no se borra nada) pero [summarizeRange] no los suma y los cuenta aparte.
         */
        fun decode(raw: String?): List<MoneyEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            val decoded = runCatching { AppJson.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
            return decoded.map { entry ->
                val canonical = MoneyCents.canonical(entry.amountArs)
                if (canonical != null && canonical != entry.amountArs) entry.copy(amountArs = canonical) else entry
            }
        }

        fun encode(entries: List<MoneyEntry>): String = AppJson.encodeToString(serializer, entries)

        fun summarize(entries: List<MoneyEntry>, day: LocalDate = MoneyTime.today(), zone: ZoneId = MoneyTime.ZONE): MoneyDaySummary =
            summarizeRange(entries, day, day.plusDays(1), zone)

        /**
         * Aggregate confirmed money for the half-open local-date interval [startInclusive, endExclusive).
         * Keeping date conversion in one place avoids UTC/local-day drift and supports daily, weekly and
         * monthly views without counting provisional trip estimates as cash.
         */
        fun summarizeRange(
            entries: List<MoneyEntry>,
            startInclusive: LocalDate,
            endExclusive: LocalDate,
            zone: ZoneId = MoneyTime.ZONE,
        ): MoneyDaySummary {
            require(endExclusive.isAfter(startInclusive)) { "El período debe contener al menos un día." }
            val invalid = entries.filter { MoneyCents.ofValid(it.amountArs) == null }
            if (invalid.isNotEmpty()) {
                val valid = entries.filter { MoneyCents.ofValid(it.amountArs) != null }
                val invalidInRange = invalid.count { entry ->
                    statementPeriod(entry)?.let { (s, e) -> !e.isBefore(startInclusive) && s.isBefore(endExclusive) }
                        ?: localDay(entry.at, zone).let { !it.isBefore(startInclusive) && it.isBefore(endExclusive) }
                }
                return summarizeRange(valid, startInclusive, endExclusive, zone).copy(invalidAmountCount = invalidInRange)
            }
            val importedPeriods = entries.mapNotNull { entry -> statementPeriod(entry)?.let { entry to it } }
            val ambiguousStatementIds = importedPeriods
                .groupBy { (entry, _) -> entry.sourceLabel?.lowercase() ?: "#${entry.id}" }
                .values
                .flatMap { group ->
                    group.filter { (candidate, period) ->
                        group.any { (other, otherPeriod) ->
                            candidate.id != other.id && !period.second.isBefore(otherPeriod.first) && !period.first.isAfter(otherPeriod.second)
                        }
                    }.map { it.first.id }
                }.toSet()
            var unallocated = importedPeriods.count { (entry, period) ->
                entry.id in ambiguousStatementIds && !period.second.isBefore(startInclusive) && period.first.isBefore(endExclusive)
            }
            var superseded = 0
            val coveringStatements = importedPeriods
                .filter { (entry, period) -> entry.id !in ambiguousStatementIds && !period.first.isBefore(startInclusive) && period.second.isBefore(endExclusive) }
            val selected = entries.filter { entry ->
                val rawStart = entry.periodStartDate
                val rawEnd = entry.periodEndDate
                if (entry.id in ambiguousStatementIds) {
                    false
                } else if (rawStart != null || rawEnd != null) {
                    val periodStart = rawStart?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    val periodEnd = rawEnd?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    if (periodStart == null || periodEnd == null || periodEnd.isBefore(periodStart)) {
                        unallocated++
                        false
                    } else {
                        val overlaps = !periodEnd.isBefore(startInclusive) && periodStart.isBefore(endExclusive)
                        val contained = !periodStart.isBefore(startInclusive) && periodEnd.isBefore(endExclusive)
                        if (overlaps && !contained) unallocated++
                        contained
                    }
                } else {
                    val day = localDay(entry.at, zone)
                    val inRange = !day.isBefore(startInclusive) && day.isBefore(endExclusive)
                    val coveredByStatement = inRange && entry.kind == MoneyKind.INCOME && entry.sourceLabel != null &&
                        coveringStatements.any { (statement, period) ->
                            statement.sourceLabel.equals(entry.sourceLabel, ignoreCase = true) &&
                                !day.isBefore(period.first) && !day.isAfter(period.second)
                        }
                    if (coveredByStatement) superseded++
                    inRange && !coveredByStatement
                }
            }.sortedByDescending { it.at }
            val incomeCents = selected.filter { it.kind == MoneyKind.INCOME }.sumOf { MoneyCents.ofValid(it.amountArs)!! }
            val expenseCents = selected.filter { it.kind == MoneyKind.EXPENSE }.sumOf { MoneyCents.ofValid(it.amountArs)!! }
            return MoneyDaySummary(
                MoneyCents.toArs(incomeCents), MoneyCents.toArs(expenseCents), MoneyCents.toArs(incomeCents - expenseCents),
                selected, unallocated, superseded,
            )
        }

        /** Valid inclusive period of an imported statement, or null for regular movements. */
        fun statementPeriod(entry: MoneyEntry): Pair<LocalDate, LocalDate>? {
            if (entry.sourceFingerprint == null || entry.kind != MoneyKind.INCOME) return null
            val start = entry.periodStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
            val end = entry.periodEndDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
            return if (end.isBefore(start)) null else start to end
        }

        /** Describe what an import for [sourceLabel] over [start]..[end] (inclusive) overlaps with. */
        fun statementOverlap(
            entries: List<MoneyEntry>,
            sourceLabel: String,
            start: LocalDate,
            end: LocalDate,
            zone: ZoneId = MoneyTime.ZONE,
        ): StatementOverlap {
            val inPeriod = entries.filter { entry ->
                entry.kind == MoneyKind.INCOME && entry.sourceFingerprint == null &&
                    localDay(entry.at, zone).let { !it.isBefore(start) && !it.isAfter(end) }
            }
            val same = inPeriod.filter { it.sourceLabel.equals(sourceLabel, ignoreCase = true) }
            val unlabeled = inPeriod.filter { it.sourceLabel == null }
            val statements = entries.count { entry ->
                entry.sourceLabel.equals(sourceLabel, ignoreCase = true) &&
                    statementPeriod(entry)?.let { (s, e) -> !e.isBefore(start) && !s.isAfter(end) } == true
            }
            fun sum(list: List<MoneyEntry>) = MoneyCents.toArs(list.sumOf { MoneyCents.ofValid(it.amountArs) ?: 0L })
            return StatementOverlap(same.size, sum(same), unlabeled.size, sum(unlabeled), statements)
        }

        fun localDay(at: Long, zone: ZoneId = MoneyTime.ZONE): LocalDate =
            Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    }
}

@Serializable
data class OdometerEntry(
    /** Fecha local del registro en ISO-8601 (yyyy-MM-dd); una lectura diaria se edita, no se duplica. */
    val localDate: String,
    val startKm: Double,
    val endKm: Double,
    val savedAt: Long,
) {
    val drivenKm: Double get() = endKm - startKm
}

@Serializable
data class MaintenanceRecord(
    val id: String,
    val title: String,
    val dueOdometerKm: Double? = null,
    /** Fecha local ISO-8601 (yyyy-MM-dd), opcional si hay vencimiento por kilometraje. */
    val dueDate: String? = null,
    val createdAt: Long,
    val completedAt: Long? = null,
    val completedAtKm: Double? = null,
)

sealed class OdometerSaveResult {
    data object Saved : OdometerSaveResult()
    data class Invalid(val message: String) : OdometerSaveResult()
}

class VehicleRecordsRepository(private val store: DataStore<Preferences>) {
    private val odometerKey = stringPreferencesKey("odometer_entries_v1")
    private val maintenanceKey = stringPreferencesKey("maintenance_records_v1")
    private val wearKey = stringPreferencesKey("wear_profile_v1")

    val odometerEntries: Flow<List<OdometerEntry>> = store.data.map { decodeOdometer(it[odometerKey]) }
    val maintenanceRecords: Flow<List<MaintenanceRecord>> = store.data.map { decodeMaintenance(it[maintenanceKey]) }
    val wearProfile: Flow<WearProfile> = store.data.map { decodeWear(it[wearKey]) }

    suspend fun saveOdometer(entry: OdometerEntry): OdometerSaveResult {
        val parsedDay = runCatching { LocalDate.parse(entry.localDate) }.getOrNull()
            ?: return OdometerSaveResult.Invalid("La fecha del odómetro no es válida.")
        if (!entry.startKm.isFinite() || !entry.endKm.isFinite() || entry.startKm < 0 || entry.endKm < entry.startKm) {
            return OdometerSaveResult.Invalid("Revisá el odómetro: el final no puede ser menor al inicio.")
        }
        val existing = odometerEntries.first()
        val otherDays = existing.filterNot { it.localDate == parsedDay.toString() }
        val prior = otherDays.filter { it.localDate < parsedDay.toString() }.maxByOrNull { it.localDate }
        val next = otherDays.filter { it.localDate > parsedDay.toString() }.minByOrNull { it.localDate }
        if (prior != null && entry.startKm < prior.endKm) {
            return OdometerSaveResult.Invalid("El odómetro inicial no puede ser menor a la última lectura anterior (${formatKm(prior.endKm)} km).")
        }
        if (next != null && entry.endKm > next.startKm) {
            return OdometerSaveResult.Invalid("El odómetro final supera la lectura inicial del día siguiente (${formatKm(next.startKm)} km).")
        }
        val normalized = entry.copy(localDate = parsedDay.toString())
        store.edit { prefs ->
            val updated = (decodeOdometer(prefs[odometerKey]).filterNot { it.localDate == normalized.localDate } + normalized)
                .sortedBy { it.localDate }
                .takeLast(MAX_ODOMETER_DAYS)
            prefs[odometerKey] = encodeOdometer(updated)
        }
        return OdometerSaveResult.Saved
    }

    suspend fun addMaintenance(title: String, dueOdometerKm: Double?, dueDate: String?, now: Long = System.currentTimeMillis()): String? {
        val cleanTitle = title.trim().take(40)
        if (cleanTitle.isBlank()) return "Elegí una tarea de mantenimiento."
        if (dueOdometerKm != null && (!dueOdometerKm.isFinite() || dueOdometerKm < 0)) return "El kilometraje de vencimiento no es válido."
        val cleanDate = dueDate?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanDate != null && runCatching { LocalDate.parse(cleanDate) }.isFailure) return "Usá la fecha AAAA-MM-DD."
        if (dueOdometerKm == null && cleanDate == null) return "Agregá un vencimiento por fecha o por kilometraje."
        val record = MaintenanceRecord(UUID.randomUUID().toString(), cleanTitle, dueOdometerKm, cleanDate, now)
        store.edit { prefs -> prefs[maintenanceKey] = encodeMaintenance((decodeMaintenance(prefs[maintenanceKey]) + record).takeLast(MAX_MAINTENANCE_RECORDS)) }
        return null
    }

    suspend fun markMaintenanceDone(id: String, currentOdometerKm: Double?, now: Long = System.currentTimeMillis()) {
        store.edit { prefs ->
            prefs[maintenanceKey] = encodeMaintenance(decodeMaintenance(prefs[maintenanceKey]).map {
                if (it.id == id) it.copy(completedAt = now, completedAtKm = currentOdometerKm) else it
            })
        }
    }

    suspend fun deleteMaintenance(id: String) {
        store.edit { prefs -> prefs[maintenanceKey] = encodeMaintenance(decodeMaintenance(prefs[maintenanceKey]).filterNot { it.id == id }) }
    }

    suspend fun saveWearProfile(profile: WearProfile) {
        store.edit { prefs -> prefs[wearKey] = AppJson.encodeToString(WearProfile.serializer(), profile) }
    }

    suspend fun clearAll() {
        store.edit { prefs ->
            prefs.remove(odometerKey)
            prefs.remove(maintenanceKey)
            prefs.remove(wearKey)
        }
    }

    companion object {
        const val MAX_ODOMETER_DAYS = 1500
        const val MAX_MAINTENANCE_RECORDS = 300
        private val odoSerializer = kotlinx.serialization.builtins.ListSerializer(OdometerEntry.serializer())
        private val maintenanceSerializer = kotlinx.serialization.builtins.ListSerializer(MaintenanceRecord.serializer())

        fun decodeOdometer(raw: String?): List<OdometerEntry> =
            if (raw.isNullOrBlank()) emptyList() else runCatching { AppJson.decodeFromString(odoSerializer, raw) }.getOrDefault(emptyList())

        fun encodeOdometer(entries: List<OdometerEntry>): String = AppJson.encodeToString(odoSerializer, entries)

        fun decodeMaintenance(raw: String?): List<MaintenanceRecord> =
            if (raw.isNullOrBlank()) emptyList() else runCatching { AppJson.decodeFromString(maintenanceSerializer, raw) }.getOrDefault(emptyList())

        fun decodeWear(raw: String?): WearProfile =
            if (raw.isNullOrBlank()) WearProfile()
            else runCatching { AppJson.decodeFromString(WearProfile.serializer(), raw) }.getOrDefault(WearProfile())

        fun encodeMaintenance(records: List<MaintenanceRecord>): String = AppJson.encodeToString(maintenanceSerializer, records)

        fun latestOdometerKm(entries: List<OdometerEntry>): Double? = entries.maxByOrNull { it.localDate }?.endKm

        fun entryForDay(entries: List<OdometerEntry>, day: LocalDate = LocalDate.now()): OdometerEntry? =
            entries.firstOrNull { it.localDate == day.toString() }

        fun maintenanceIsOverdue(record: MaintenanceRecord, currentOdometerKm: Double?, today: LocalDate = LocalDate.now()): Boolean {
            if (record.completedAt != null) return false
            val kmOverdue = record.dueOdometerKm?.let { currentOdometerKm != null && currentOdometerKm >= it } == true
            val dateOverdue = record.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull()?.let { due -> !due.isAfter(today) } } == true
            return kmOverdue || dateOverdue
        }
    }
}

private fun formatKm(km: Double): String = if (km % 1.0 == 0.0) km.toLong().toString() else String.format(java.util.Locale.US, "%.1f", km)
