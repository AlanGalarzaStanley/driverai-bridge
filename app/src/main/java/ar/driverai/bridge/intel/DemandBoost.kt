package ar.driverai.bridge.intel

import kotlin.math.max
import kotlin.math.min

enum class Verification { OFFICIAL, SECONDARY, UNVERIFIED }
enum class AlertLevel { YELLOW, ORANGE, RED }
enum class TransportMode { BUS, SUBWAY, TRAIN }
enum class StrikeScope { TOTAL, PARTIAL }

/** Datos estructurados opcionales que una fuente o un informe de IA pueden aportar sobre una señal. */
data class SignalFacts(
    val capacity: Int? = null,
    val soldOut: Boolean? = null,
    val expectedAttendance: Int? = null,
    val verification: Verification = Verification.UNVERIFIED,
    val arrivals: Int? = null,
    val windowMinutes: Int? = null,
    val airportId: String? = null,
    val cruisePassengers: Int? = null,
    val alertLevel: AlertLevel? = null,
    val strikeMode: TransportMode? = null,
    val strikeScope: StrikeScope? = null,
)

data class Adjusted(val intensity: Double, val confidence: Double, val notes: List<String>)

/**
 * Convierte datos estructurados en intensidad y confianza con reglas explícitas y probadas. Son SUPUESTOS heurísticos
 * (ver docs/DEMANDA_Y_SIMBOLOS_EN_CURSO.md, sección 5): no miden demanda real y deben recalibrarse con datos propios.
 * Aforo no es asistencia y asistencia no es cantidad de viajes.
 */
object DemandBoost {
    /** Llegadas por hora de referencia (aprox. histórica a partir de frecuencias semanales 2017). */
    val airportArrivalsPerHour: Map<String, Double> = mapOf("aep" to 9.0, "eze" to 5.0)

    fun confidenceCap(v: Verification): Double = when (v) {
        Verification.OFFICIAL -> 0.90
        Verification.SECONDARY -> 0.70
        Verification.UNVERIFIED -> 0.40
    }

    fun adjust(kind: SignalKind, baseIntensity: Double, baseConfidence: Double, f: SignalFacts): Adjusted {
        val notes = mutableListOf<String>()
        var intensity = baseIntensity
        var confidence = baseConfidence
        when (kind) {
            SignalKind.EVENTO_DEPORTIVO, SignalKind.EVENTO_SHOW -> {
                val reference = f.expectedAttendance ?: if (f.soldOut == true) f.capacity else null
                if (reference != null) {
                    intensity = max(intensity, DemandRadar.intensityForCapacity(reference))
                    notes += if (f.expectedAttendance != null) "Asistencia esperada informada por la fuente." else "Entradas agotadas: se usa el aforo como escala."
                }
                if (f.soldOut == true && f.verification != Verification.UNVERIFIED) {
                    intensity += 0.10
                    confidence += 0.10
                    notes += "Entradas agotadas informadas (no equivale a asistencia ni a viajes)."
                } else if (f.soldOut == true) {
                    notes += "Entradas agotadas sin verificar: no se sube la confianza."
                }
            }
            SignalKind.VUELOS -> {
                val ref = f.airportId?.let { airportArrivalsPerHour[it.lowercase()] }
                val perHour = if (f.arrivals != null && (f.windowMinutes ?: 0) > 0) f.arrivals * 60.0 / f.windowMinutes!! else null
                if (ref != null && perHour != null) {
                    intensity = (0.25 + 0.25 * (perHour / ref)).coerceIn(0.20, 0.95)
                    notes += "Llegadas por hora respecto de la referencia histórica del aeropuerto."
                } else {
                    notes += "Sin conteo de llegadas o sin referencia del aeropuerto: se mantiene la intensidad informada."
                }
            }
            SignalKind.CRUCERO -> {
                val pax = f.cruisePassengers
                if (pax != null && pax > 0) {
                    intensity = (pax / 5000.0).coerceIn(0.20, 0.95)
                    notes += "Pasajeros publicados; no todos usan apps de transporte."
                } else {
                    notes += "Sin pasajeros publicados: no se convierte el buque en demanda."
                }
            }
            SignalKind.PARO_TRANSPORTE -> {
                val mode = f.strikeMode
                if (mode != null) {
                    val base = when (mode) { TransportMode.BUS -> 0.90; TransportMode.TRAIN -> 0.85; TransportMode.SUBWAY -> 0.60 }
                    intensity = if (f.strikeScope == StrikeScope.PARTIAL) base * 0.70 else base
                    notes += "Intensidad según el modo de transporte afectado y el alcance."
                }
            }
            SignalKind.CLIMA -> {
                f.alertLevel?.let { level ->
                    intensity = when (level) { AlertLevel.YELLOW -> 0.50; AlertLevel.ORANGE -> 0.70; AlertLevel.RED -> 0.75 }
                    notes += "Alerta ${level.name.lowercase()} del servicio meteorológico."
                    if (level == AlertLevel.RED) notes += "Alerta roja: riesgo para circular; no asumas viajes seguros."
                }
            }
            else -> Unit
        }
        confidence = min(confidence, confidenceCap(f.verification))
        return Adjusted(intensity.coerceIn(0.0, 1.0), confidence.coerceIn(0.0, 1.0), notes)
    }
}
