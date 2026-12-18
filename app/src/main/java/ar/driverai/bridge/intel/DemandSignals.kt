package ar.driverai.bridge.intel

import kotlinx.serialization.Serializable

/** Tipo de señal que puede mover la demanda de viajes. */
@Serializable
enum class SignalKind(val label: String) {
    EVENTO_DEPORTIVO("Partido"),
    EVENTO_SHOW("Show / evento"),
    VUELOS("Vuelos"),
    CRUCERO("Crucero"),
    PARO_TRANSPORTE("Paro / corte de transporte"),
    CLIMA("Clima"),
    FERIADO("Feriado"),
    OTRO("Otra señal"),
}

/** De dónde viene una señal; define cómo se presenta y cuánto pesa su confianza. */
@Serializable
enum class SignalOrigin(val label: String) {
    API_PUBLICA("Fuente pública"),
    CONDUCTOR("Cargada por vos"),
    PATRON_GENERAL("Patrón general"),
    TU_HISTORIAL("Tu historial"),
    /** Importada desde la respuesta de una IA externa que eligió el conductor. No verificada por la app. */
    IA_EXTERNA("Informe IA (verificar)"),
}

/** Clasificación declarada por la fuente; una señal importada por IA sigue siendo no verificada por DriverAI. */
@Serializable
enum class SignalFactType(val label: String) {
    OBSERVADO("Observado por el conductor"),
    CONFIRMADO("Confirmado por fuente"),
    PROGRAMADO("Programado"),
    ESTIMADO("Estimado"),
    PRONOSTICO("Pronóstico"),
    HISTORICO("Histórico"),
    NO_VERIFICADO("No verificado"),
}

/** Dirección declarada del movimiento aéreo. UNKNOWN nunca se convierte en demanda de arribos. */
@Serializable
enum class FlightMovement { ARRIVAL, DEPARTURE, UNKNOWN }

/**
 * Señal con fuente, vigencia y confianza. Nunca se presenta como demanda medida:
 * es un indicio que el radar convierte en puntos explicables.
 *
 * @param zoneId null = afecta a toda la ciudad (paro, lluvia).
 * @param startAt hora de inicio del hecho (comienzo del partido, arribo del vuelo, inicio del paro).
 * @param endAt fin del hecho si se conoce; si es null el radar usa la duración típica del tipo.
 * @param intensity 0..1, escala relativa (capacidad del estadio, volumen de vuelos, alcance del paro).
 * @param confidence 0..1, qué tan seguros estamos de que el hecho ocurre en ese horario.
 */
@Serializable
data class DemandSignal(
    val id: String,
    val kind: SignalKind,
    val origin: SignalOrigin,
    val title: String,
    val zoneId: String?,
    val startAt: Long,
    val endAt: Long? = null,
    val intensity: Double,
    val confidence: Double,
    val sourceName: String,
    val sourceUrl: String? = null,
    val fetchedAt: Long,
    val venueId: String? = null,
    val capacity: Int? = null,
    /** Conteo/volumen legible de la fuente (p. ej. vuelos por franja); no se interpreta como demanda garantizada. */
    val volumeDetails: String? = null,
    /** Hora de actualización declarada por la fuente; no equivale a fetchedAt. */
    val sourceUpdatedAt: Long? = null,
    /** Vencimiento conservador de la señal. Si ya pasó, no debe influir en el Radar. */
    val validUntil: Long? = null,
    /** Tipo de evidencia declarado; origin sigue determinando si DriverAI lo verificó. */
    val factType: SignalFactType = SignalFactType.NO_VERIFICADO,
    val reportedAttendance: Int? = null,
    val expectedAttendance: Int? = null,
    /** Aforo publicado por la fuente, separado de la capacidad del catálogo local. */
    val reportedCapacity: Int? = null,
    val ticketStatus: String? = null,
    val affectedModes: List<String> = emptyList(),
    val impactNote: String? = null,
    /** Solo ARRIVAL tiene una ventana de impacto calculada por ahora; salidas requieren otro modelo. */
    val flightMovement: FlightMovement = FlightMovement.UNKNOWN,
) {
    /**
     * Prioridad operativa relativa (no probabilidad de conseguir viaje).
     * Usa tipo, intensidad, confianza y escala del recinto cuando se conoce su capacidad.
     */
    val operationalPriority: Double
        get() {
            val kindWeight = when (kind) {
                SignalKind.EVENTO_DEPORTIVO -> 1.00
                SignalKind.PARO_TRANSPORTE -> 0.95
                SignalKind.EVENTO_SHOW -> 0.90
                SignalKind.VUELOS -> 0.82
                SignalKind.CRUCERO -> 0.72
                SignalKind.CLIMA -> 0.68
                SignalKind.OTRO -> 0.45
                SignalKind.FERIADO -> 0.30
            }
            val venueScale = capacity?.takeIf { it > 0 }?.let {
                (0.35 + 0.65 * kotlin.math.sqrt((it / 85_000.0).coerceIn(0.0, 1.0)))
            } ?: 0.65
            return kindWeight * venueScale * (0.4 + 0.6 * intensity.coerceIn(0.0, 1.0)) *
                (0.5 + 0.5 * confidence.coerceIn(0.0, 1.0))
        }

    val operationalPriorityLabel: String
        get() = when {
            operationalPriority >= 0.62 -> "Prioridad alta"
            operationalPriority >= 0.42 -> "Prioridad media"
            else -> "Prioridad baja"
        }

    val isValid: Boolean
        get() = id.isNotBlank() && title.isNotBlank() && startAt > 0 &&
            intensity.isFinite() && intensity in 0.0..1.0 &&
            confidence.isFinite() && confidence in 0.0..1.0 &&
            (endAt == null || endAt >= startAt) &&
            (sourceUpdatedAt == null || sourceUpdatedAt <= fetchedAt + 5 * 60_000L) &&
            (validUntil == null || validUntil >= fetchedAt) &&
            (reportedAttendance == null || reportedAttendance in 0..1_000_000) &&
            (expectedAttendance == null || expectedAttendance in 0..1_000_000) &&
            (reportedCapacity == null || reportedCapacity in 0..1_000_000) &&
            (sourceUpdatedAt == null || sourceUpdatedAt <= fetchedAt + 5 * 60_000L) &&
            (validUntil == null || validUntil >= fetchedAt) &&
            (reportedAttendance == null || reportedAttendance in 0..1_000_000) &&
            (expectedAttendance == null || expectedAttendance in 0..1_000_000) &&
            (reportedCapacity == null || reportedCapacity in 0..1_000_000)
}

/** Aporte de una señal concreta al índice de una zona/franja. */
data class Contribution(
    val label: String,
    val points: Double,
    val confidence: Double,
    val origin: SignalOrigin,
    val signalId: String? = null,
    val sourceName: String? = null,
)

enum class DemandLevel(val label: String) { BAJA("Baja"), MEDIA("Media"), ALTA("Alta"), MUY_ALTA("Muy alta") }

/** Índice relativo 0–100 de una zona en una franja. No es probabilidad de viaje ni promesa de ganancia. */
data class ZoneWindow(
    val zoneId: String,
    val zoneName: String,
    val slotStart: Long,
    val slotEnd: Long,
    val index: Int,
    val confidence: Double,
    val contributions: List<Contribution>,
) {
    val level: DemandLevel
        get() = when {
            index >= 80 -> DemandLevel.MUY_ALTA
            index >= 60 -> DemandLevel.ALTA
            index >= 35 -> DemandLevel.MEDIA
            else -> DemandLevel.BAJA
        }

    /** Motivo principal, excluyendo el patrón general si hay algo más concreto. */
    val topReason: Contribution?
        get() = contributions.filter { it.points > 0 }.sortedByDescending { it.points }
            .let { list -> list.firstOrNull { it.origin != SignalOrigin.PATRON_GENERAL } ?: list.firstOrNull() }
}

data class RadarForecast(
    val cityId: String,
    val generatedAt: Long,
    val slotMinutes: Int,
    val windows: List<ZoneWindow>,
    val signalsUsed: List<DemandSignal>,
    val warnings: List<String>,
) {
    fun slotStarts(): List<Long> = windows.map { it.slotStart }.distinct().sorted()

    fun ranking(slotStart: Long): List<ZoneWindow> =
        windows.filter { it.slotStart == slotStart }.sortedWith(compareByDescending<ZoneWindow> { it.index }.thenByDescending { it.confidence })

    fun now(): List<ZoneWindow> = slotStarts().firstOrNull()?.let(::ranking).orEmpty()

    fun at(zoneId: String, time: Long): ZoneWindow? =
        windows.firstOrNull { it.zoneId == zoneId && time >= it.slotStart && time < it.slotEnd }

    /** Mejor zona por franja, para la línea de tiempo de las próximas horas. */
    fun bestPerSlot(): List<ZoneWindow> = slotStarts().mapNotNull { ranking(it).firstOrNull() }

    /** Picos concretos (no patrón general) ordenados por hora. */
    fun upcomingPeaks(minIndex: Int = 45): List<ZoneWindow> =
        windows.filter { w -> w.index >= minIndex && w.contributions.any { it.origin != SignalOrigin.PATRON_GENERAL && it.points >= 10 } }
            .groupBy { it.zoneId to (it.topReason?.signalId ?: it.topReason?.label) }
            .values.mapNotNull { group -> group.maxByOrNull { it.index } }
            .sortedBy { it.slotStart }
}
