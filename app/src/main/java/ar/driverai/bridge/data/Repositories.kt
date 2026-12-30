package ar.driverai.bridge.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.Evaluation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true; coerceInputValues = true }

/** Configuración del conductor, persistida localmente (DataStore, almacenamiento privado de la app). */
class SettingsRepository(private val store: DataStore<Preferences>) {
    private val key = stringPreferencesKey("driver_settings_v1")

    val settings: Flow<DriverSettings> = store.data.map { p -> decode(p[key]) }

    suspend fun current(): DriverSettings = settings.first()

    suspend fun update(transform: (DriverSettings) -> DriverSettings) {
        store.edit { p -> p[key] = AppJson.encodeToString(DriverSettings.serializer(), transform(decode(p[key]))) }
    }

    companion object {
        fun decode(raw: String?): DriverSettings =
            if (raw.isNullOrBlank()) ar.driverai.bridge.engine.EstimatedOperatingCosts.freshDefaults()
            else runCatching { AppJson.decodeFromString(DriverSettings.serializer(), raw) }.getOrDefault(DriverSettings())
    }
}

@Serializable
enum class TripStatus { OBSERVED, ACCEPTED, REJECTED, CANCELLED, COMPLETED, PAID }

enum class JournalResult { UPDATED, NOT_FOUND, INVALID_TRANSITION, INVALID_AMOUNT, LEDGER_FULL }

/**
 * Historial mínimo: números, veredicto, fuente, hora y estado confirmado por el conductor.
 * NO guarda direcciones, nombres de pasajeros, capturas ni ubicación.
 */
@Serializable
data class HistoryEntry(
    val at: Long,
    val verdict: String,
    val fare: Double?,
    val totalKm: Double?,
    val totalMin: Double?,
    val grossPerKm: Double?,
    val grossPerHour: Double?,
    val source: DataSource,
    /** Compatibilidad con la versión anterior: significó que el conductor dijo "la tomé". */
    val taken: Boolean = false,
    /** Identidad estable; queda antes de los campos nuevos para mantener constructores antiguos. */
    val id: String = "",
    val tripStatus: TripStatus = TripStatus.OBSERVED,
    val tripStatusUpdatedAt: Long? = null,
    val actualDistanceKm: Double? = null,
    val actualDurationMin: Double? = null,
    val actualIncomeArs: Double? = null,
    /** App de origen (nombre de [ar.driverai.bridge.engine.RidePlatform]); null en registros antiguos. */
    val platform: String? = null,
    /** Zona aproximada de destino detectada; nunca la dirección. */
    val destinationZoneId: String? = null,
    /** Zona elegida por el conductor cuando llegó la oferta (no es GPS). Alimenta el pulso y el aprendizaje del copiloto. */
    val originZoneId: String? = null,
    /** «+X ARS incluido» de la tarjeta (dinámica o promoción ya sumada a la tarifa). Solo el importe. */
    val includedExtraArs: Double? = null,
    /** Índice relativo (0–100) que el radar daba para la zona de origen al llegar la oferta. Permite calibrar el índice contra lo observado. */
    val radarIndex: Int? = null,
)

class HistoryRepository(private val store: DataStore<Preferences>) {
    private val key = stringPreferencesKey("history_v1")
    private val shiftKey = longPreferencesKey("shift_start")
    private val moneyKey = stringPreferencesKey("money_entries_v1")
    // distinctUntilChanged: cualquier escritura en el mismo DataStore (ajustes, billetera, bitácora) reemite
    // store.data; sin esto se recalculaban radar y copiloto sin que cambiara el historial.
    val entries: Flow<List<HistoryEntry>> = store.data.map { it[key] }.distinctUntilChanged().map { decode(it) }
    val shiftStart: Flow<Long?> = store.data.map { it[shiftKey] }

    suspend fun add(
        e: Evaluation,
        at: Long,
        source: DataSource,
        id: String = UUID.randomUUID().toString(),
        platform: ar.driverai.bridge.engine.RidePlatform? = null,
        destinationZoneId: String? = null,
        originZoneId: String? = null,
        radarIndex: Int? = null,
    ) {
        val m = e.metrics
        val entry = HistoryEntry(
            at = at,
            verdict = e.verdict.name,
            fare = m.fare,
            totalKm = m.totalKm,
            totalMin = m.totalMin,
            grossPerKm = m.grossPerKm,
            grossPerHour = m.grossPerHour,
            source = source,
            id = id,
            platform = platform?.name,
            destinationZoneId = destinationZoneId,
            originZoneId = originZoneId,
            includedExtraArs = e.offer.includedExtra.value?.takeIf { it.isFinite() && it > 0.0 },
            radarIndex = radarIndex?.takeIf { it in 0..100 },
        )
        store.edit { p ->
            val combined = listOf(entry) + decode(p[key])
            // Never evict trips still contributing to the pending wallet estimate.
            // Normal history remains bounded by MAX; unresolved trips stay until paid/corrected.
            val pending = combined.filter {
                it.tripStatus == TripStatus.ACCEPTED || it.tripStatus == TripStatus.COMPLETED
            }
            val recent = combined.filterNot {
                it.tripStatus == TripStatus.ACCEPTED || it.tripStatus == TripStatus.COMPLETED
            }.take((MAX - pending.size).coerceAtLeast(0))
            val retainedIds = (pending + recent).mapTo(mutableSetOf()) { it.id }
            val retained = (pending + recent).sortedByDescending { it.at }
            val evictedIds = combined.filter { it.id !in retainedIds }.mapTo(mutableSetOf()) { it.id }
            if (evictedIds.isNotEmpty()) {
                val money = MoneyLedgerRepository.decode(p[moneyKey])
                if (money.any { it.tripHistoryId != null && it.tripHistoryId in evictedIds }) {
                    p[moneyKey] = MoneyLedgerRepository.encode(
                        money.map { movement ->
                            if (movement.tripHistoryId != null && movement.tripHistoryId in evictedIds) {
                                movement.copy(tripHistoryId = null)
                            } else movement
                        },
                    )
                }
            }
            p[key] = encode(retained)
        }
    }

    /** Called by the floating card; this records acceptance, never completion or payment. */
    suspend fun markTaken(id: String, taken: Boolean = true, at: Long = System.currentTimeMillis()): JournalResult {
        if (taken) {
            return recordOfferDecision(id, accepted = true, at = at)
        }
        var result = JournalResult.NOT_FOUND
        store.edit { p ->
            val list = decode(p[key])
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@edit
            if (list[index].tripStatus != TripStatus.ACCEPTED) {
                result = JournalResult.INVALID_TRANSITION
                return@edit
            }
            p[key] = encode(list.toMutableList().also { items ->
                items[index] = items[index].copy(taken = false, tripStatus = TripStatus.OBSERVED, tripStatusUpdatedAt = at)
            })
            result = JournalResult.UPDATED
        }
        return result
    }

    suspend fun recordOfferDecision(id: String, accepted: Boolean, at: Long = System.currentTimeMillis()): JournalResult =
        updateEntry(id) { current ->
            if (current.tripStatus != TripStatus.OBSERVED) return@updateEntry JournalResult.INVALID_TRANSITION to current
            val next = if (accepted) TripStatus.ACCEPTED else TripStatus.REJECTED
            JournalResult.UPDATED to current.copy(
                taken = accepted,
                tripStatus = next,
                tripStatusUpdatedAt = at,
            )
        }

    suspend fun completeTrip(
        id: String,
        actualDistanceKm: Double?,
        actualDurationMin: Double?,
        at: Long = System.currentTimeMillis(),
    ): JournalResult {
        if (!validOptionalMetric(actualDistanceKm, 2_000.0) || !validOptionalMetric(actualDurationMin, 48 * 60.0)) {
            return JournalResult.INVALID_AMOUNT
        }
        return updateEntry(id) { current ->
            if (current.tripStatus != TripStatus.ACCEPTED) return@updateEntry JournalResult.INVALID_TRANSITION to current
            JournalResult.UPDATED to current.copy(
                taken = true,
                tripStatus = TripStatus.COMPLETED,
                tripStatusUpdatedAt = at,
                actualDistanceKm = actualDistanceKm,
                actualDurationMin = actualDurationMin,
            )
        }
    }

    suspend fun cancelTrip(id: String, at: Long = System.currentTimeMillis()): JournalResult =
        updateEntry(id) { current ->
            if (current.tripStatus != TripStatus.ACCEPTED) return@updateEntry JournalResult.INVALID_TRANSITION to current
            JournalResult.UPDATED to current.copy(taken = false, tripStatus = TripStatus.CANCELLED, tripStatusUpdatedAt = at)
        }

    /** Return a recorded decision to observed when the driver wants to correct it. */
    suspend fun restoreObserved(id: String, at: Long = System.currentTimeMillis()): JournalResult =
        updateEntry(id) { current ->
            if (current.tripStatus !in setOf(TripStatus.ACCEPTED, TripStatus.REJECTED, TripStatus.CANCELLED)) {
                return@updateEntry JournalResult.INVALID_TRANSITION to current
            }
            JournalResult.UPDATED to current.copy(taken = false, tripStatus = TripStatus.OBSERVED, tripStatusUpdatedAt = at)
        }

    /**
     * Saves a confirmed payment and its linked wallet income in one DataStore transaction.
     * Idempotent: repeating it (double tap, retry) keeps a single linked movement. A correction keeps the
     * original payment time, so editing the amount the next day does not move the income to another day.
     */
    suspend fun recordTripPayment(id: String, amountArs: Double, at: Long = System.currentTimeMillis()): JournalResult {
        val amount = MoneyCents.canonical(amountArs) ?: return JournalResult.INVALID_AMOUNT
        var result = JournalResult.NOT_FOUND
        store.edit { p ->
            val list = decode(p[key])
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@edit
            val current = list[index]
            if (current.tripStatus !in setOf(TripStatus.COMPLETED, TripStatus.PAID)) {
                result = JournalResult.INVALID_TRANSITION
                return@edit
            }

            val money = MoneyLedgerRepository.decode(p[moneyKey])
            val linked = money.firstOrNull { it.tripHistoryId == id }
            if (linked == null && money.size >= MoneyLedgerRepository.MAX_ENTRIES) {
                result = JournalResult.LEDGER_FULL
                return@edit
            }
            val paidAt = linked?.at ?: at
            val payment = MoneyEntry(
                id = linked?.id ?: UUID.randomUUID().toString(),
                at = paidAt,
                kind = MoneyKind.INCOME,
                amountArs = amount,
                category = MoneyCategory.TRIP_INCOME,
                tripHistoryId = id,
                sourceLabel = current.platform?.let { platform ->
                    when (platform.uppercase()) {
                        "UBER" -> "Uber"
                        "DIDI" -> "DiDi"
                        "CABIFY" -> "Cabify"
                        "INDRIVE" -> "inDrive"
                        "BOLT" -> "Bolt"
                        else -> platform
                    }
                },
            )
            p[moneyKey] = MoneyLedgerRepository.encode(money.filterNot { it.tripHistoryId == id } + payment)
            p[key] = encode(list.toMutableList().also { items ->
                items[index] = current.copy(
                    taken = true,
                    tripStatus = TripStatus.PAID,
                    tripStatusUpdatedAt = at,
                    actualIncomeArs = amount,
                )
            })
            result = JournalResult.UPDATED
        }
        return result
    }

    /** Reverses a linked payment without deleting the completed-trip record or other wallet entries. */
    suspend fun removeTripPayment(id: String, at: Long = System.currentTimeMillis()): JournalResult {
        var result = JournalResult.NOT_FOUND
        store.edit { p ->
            val list = decode(p[key])
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@edit
            val current = list[index]
            if (current.tripStatus != TripStatus.PAID) {
                result = JournalResult.INVALID_TRANSITION
                return@edit
            }
            p[moneyKey] = MoneyLedgerRepository.encode(MoneyLedgerRepository.decode(p[moneyKey]).filterNot { it.tripHistoryId == id })
            p[key] = encode(list.toMutableList().also { items ->
                items[index] = current.copy(
                    taken = true,
                    tripStatus = TripStatus.COMPLETED,
                    tripStatusUpdatedAt = at,
                    actualIncomeArs = null,
                )
            })
            result = JournalResult.UPDATED
        }
        return result
    }

    private suspend fun updateEntry(
        id: String,
        transform: (HistoryEntry) -> Pair<JournalResult, HistoryEntry>,
    ): JournalResult {
        var result = JournalResult.NOT_FOUND
        store.edit { p ->
            val list = decode(p[key])
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@edit
            val (updateResult, updated) = transform(list[index])
            result = updateResult
            if (updateResult == JournalResult.UPDATED) {
                p[key] = encode(list.toMutableList().also { it[index] = updated })
            }
        }
        return result
    }

    suspend fun clear() {
        // Real cash entries survive clearing offer history; detach them instead of deleting them.
        store.edit { p ->
            p.remove(key)
            val money = MoneyLedgerRepository.decode(p[moneyKey])
            if (money.any { it.tripHistoryId != null }) {
                p[moneyKey] = MoneyLedgerRepository.encode(money.map { it.copy(tripHistoryId = null) })
            }
        }
    }

    suspend fun startShift(now: Long) { store.edit { it[shiftKey] = now } }
    suspend fun endShift() { store.edit { it.remove(shiftKey) } }

    private fun validOptionalMetric(value: Double?, max: Double): Boolean =
        value == null || (value.isFinite() && value > 0.0 && value <= max)

    companion object {
        /** ~2-3 semanas de turnos: alcanza para el aprendizaje por zona y franja sin pesar en DataStore. */
        const val MAX = 500
        private val ser = kotlinx.serialization.builtins.ListSerializer(HistoryEntry.serializer())
        fun decode(raw: String?): List<HistoryEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            val decoded = runCatching { AppJson.decodeFromString(ser, raw) }.getOrDefault(emptyList())
            // Older app versions only persisted `taken`; migrate it to the explicit accepted state.
            return decoded.mapIndexed { index, entry ->
                val id = if (entry.id.isBlank()) "legacy-${entry.at}-$index" else entry.id
                val status = if (entry.tripStatus == TripStatus.OBSERVED && entry.taken) TripStatus.ACCEPTED else entry.tripStatus
                entry.copy(
                    id = id,
                    tripStatus = status,
                    taken = status in setOf(TripStatus.ACCEPTED, TripStatus.COMPLETED, TripStatus.PAID),
                )
            }
        }
        fun encode(list: List<HistoryEntry>): String = AppJson.encodeToString(ser, list)
    }
}

/** Offer fares waiting for a driver-confirmed payment; never a wallet movement. */
data class PendingTripEstimateSummary(
    val pendingTrips: List<HistoryEntry>,
    val offeredFareArs: Double,
) {
    val tripCount: Int get() = pendingTrips.size

    companion object {
        fun from(entries: List<HistoryEntry>): PendingTripEstimateSummary {
            val pending = entries.filter {
                it.tripStatus == TripStatus.ACCEPTED || it.tripStatus == TripStatus.COMPLETED
            }
            val estimatedFare = MoneyCents.toArs(pending.sumOf { MoneyCents.ofEstimate(it.fare) })
            return PendingTripEstimateSummary(pending, estimatedFare)
        }
    }
}

/** Shift figures keep offer estimates separate from confirmed money received. */
data class ShiftStats(
    val trips: Int,
    val grossFare: Double,
    val hours: Double?,
    val grossPerHour: Double?,
    val paidTrips: Int = 0,
    val actualIncome: Double = 0.0,
    val actualIncomePerHour: Double? = null,
)

object ShiftCalculator {
    fun compute(entries: List<HistoryEntry>, shiftStart: Long?, now: Long): ShiftStats {
        val shiftEntries = entries.filter { it.at >= (shiftStart ?: Long.MIN_VALUE) }
        val accepted = shiftEntries.filter {
            it.taken || it.tripStatus in setOf(TripStatus.ACCEPTED, TripStatus.COMPLETED, TripStatus.PAID)
        }
        // Sumas en centavos: sin deriva de redondeo y sin NaN/negativos de una lectura rota.
        val gross = MoneyCents.toArs(accepted.sumOf { MoneyCents.ofEstimate(it.fare) })
        val paid = accepted.filter { it.tripStatus == TripStatus.PAID && it.actualIncomeArs?.let(MoneyCents::isValid) == true }
        val actualIncome = MoneyCents.toArs(paid.sumOf { MoneyCents.ofValid(it.actualIncomeArs!!)!! })
        val hours = shiftStart?.let { (now - it) / 3_600_000.0 }?.takeIf { it > 0 }
        return ShiftStats(
            trips = accepted.size,
            grossFare = gross,
            hours = hours,
            grossPerHour = hours?.takeIf { it >= 0.05 }?.let { gross / it },
            paidTrips = paid.size,
            actualIncome = actualIncome,
            actualIncomePerHour = hours?.takeIf { it >= 0.05 && actualIncome > 0.0 }?.let { actualIncome / it },
        )
    }
}
