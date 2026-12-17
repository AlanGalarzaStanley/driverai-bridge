package ar.driverai.bridge.intel

import kotlin.math.min

/**
 * Tipo de evidencia de una señal. Determina cuánta confianza puede tener como máximo, sin importar lo que declare
 * la fuente o la IA. "Sin datos" no es cero eventos: es ausencia de evidencia.
 */
enum class EvidenceType(val label: String, val confidenceCap: Double, val rank: Int) {
    CONFIRMED("Confirmado oficialmente", 0.90, 5),
    SECONDARY("Fuente secundaria", 0.70, 4),
    DRIVER_REPORTED("Observación del conductor", 0.60, 3),
    HISTORICAL("Patrón histórico", 0.60, 2),
    AI_INFERENCE("Inferencia de IA", 0.45, 1),
    NO_DATA("Sin datos", 0.0, 0),
}

enum class CategoricalConfidence(val value: Double) { BAJA(0.35), MEDIA(0.55), ALTA(0.75) }

data class SourceRef(val title: String?, val publisher: String?, val url: String?, val publishedAt: Long?, val checkedAt: Long?)

data class PredictiveSignal(
    val id: String,
    val kind: SignalKind,
    val title: String,
    val zoneIds: List<String>,
    val venueId: String?,
    val startAt: Long,
    val endAt: Long?,
    val impactFrom: Long?,
    val impactTo: Long?,
    val phase: String?,
    val evidence: EvidenceType,
    val sources: List<SourceRef>,
    val confidence: CategoricalConfidence,
    val capacity: Int?,
    val attendanceEstimate: Int?,
    val uncertainties: List<String>,
)

data class ZoneForecast(
    val zoneId: String,
    val windowStart: Long,
    val windowEnd: Long,
    val level: DemandLevel?,
    val relativeIndex: Int?,
    val confidence: CategoricalConfidence,
    val why: String?,
)

data class PredictiveReport(
    val schemaVersion: Int,
    val generatedAt: Long,
    val validFrom: Long?,
    val validUntil: Long?,
    val summary: String?,
    val signals: List<PredictiveSignal>,
    val forecasts: List<ZoneForecast>,
    val noDataZones: List<String>,
    val caveats: List<String>,
)

data class Quarantined(val id: String, val reason: String, val title: String? = null)
data class ValidatedSignal(val signal: PredictiveSignal, val confidence: Double, val attendance: Int?, val notes: List<String>)
data class ValidatedForecast(val forecast: ZoneForecast, val level: DemandLevel?, val index: Int?, val confidence: Double)

data class ValidationResult(
    val usable: Boolean,
    val signals: List<ValidatedSignal>,
    val forecasts: List<ValidatedForecast>,
    val noDataZones: List<String>,
    val quarantined: List<Quarantined>,
    val warnings: List<String>,
    val reportValidUntil: Long? = null,
)

/**
 * Valida un informe predictivo antes de que toque el Radar: versión, vigencia, zonas, fechas, procedencia y duplicados.
 * Lo inválido va a cuarentena con su motivo; nada se rellena inventando datos.
 */
object PredictiveReportValidator {
    const val SUPPORTED_VERSION = 1
    /** Clases de señal que no tienen lugar físico y legítimamente afectan a toda la ciudad. */
    val CITYWIDE_KINDS = setOf(SignalKind.PARO_TRANSPORTE, SignalKind.CLIMA, SignalKind.FERIADO)
    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val FORECAST_CONFIDENCE_CAP = 0.55

    fun levelForIndex(index: Int): DemandLevel = when {
        index >= 80 -> DemandLevel.MUY_ALTA
        index >= 60 -> DemandLevel.ALTA
        index >= 35 -> DemandLevel.MEDIA
        else -> DemandLevel.BAJA
    }

    private fun empty(usable: Boolean, warning: String) =
        ValidationResult(usable, emptyList(), emptyList(), emptyList(), emptyList(), listOf(warning))

    /**
     * @param knownVenueIds recintos del paquete de ciudad. Si se informa, una señal sin zona cuyo venue_id no está
     * en el catálogo va a cuarentena visible (con título) en vez de tratarse como señal de toda la ciudad.
     */
    fun validate(r: PredictiveReport, now: Long, knownZoneIds: Set<String>, knownVenueIds: Set<String>? = null): ValidationResult {
        if (r.schemaVersion != SUPPORTED_VERSION) return empty(false, "Versión de esquema no soportada (${r.schemaVersion}).")
        if (r.validUntil != null && r.validUntil < now) return empty(false, "El informe está vencido.")
        val warnings = mutableListOf<String>()
        val quarantined = mutableListOf<Quarantined>()
        if (r.generatedAt > now + 10 * MINUTE) warnings += "La fecha de generación está en el futuro: revisá el informe."

        val accepted = mutableListOf<ValidatedSignal>()
        for (s in r.signals) {
            if (s.evidence == EvidenceType.NO_DATA) { quarantined += Quarantined(s.id, "Sin datos: no se usa como señal."); continue }
            val zones = s.zoneIds.filter { it in knownZoneIds }
            if (s.zoneIds.isNotEmpty() && zones.isEmpty()) { quarantined += Quarantined(s.id, "Zona desconocida."); continue }
            if (s.zoneIds.isEmpty() && s.venueId == null && s.kind !in CITYWIDE_KINDS) { quarantined += Quarantined(s.id, "Sin ubicación.", s.title); continue }
            if (s.zoneIds.isEmpty() && s.venueId != null && knownVenueIds != null && s.venueId !in knownVenueIds) {
                quarantined += Quarantined(s.id, "Recinto fuera del catálogo y sin zona: no se asigna a ninguna zona ni suma puntos. Revisalo a mano.", s.title)
                continue
            }
            if (s.endAt != null && s.endAt < s.startAt) { quarantined += Quarantined(s.id, "El fin es anterior al inicio."); continue }
            val windowEnd = s.impactTo ?: s.endAt ?: (s.startAt + 3 * HOUR)
            if (windowEnd < now) { quarantined += Quarantined(s.id, "Vencida."); continue }
            val needsSource = s.evidence == EvidenceType.CONFIRMED || s.evidence == EvidenceType.SECONDARY
            if (needsSource && s.sources.none { it.url?.startsWith("https://", ignoreCase = true) == true }) {
                quarantined += Quarantined(s.id, "Sin fuente con URL HTTPS para una evidencia que la requiere.")
                continue
            }

            val notes = mutableListOf<String>()
            var cap = s.evidence.confidenceCap
            if (needsSource && s.sources.none { it.checkedAt != null }) {
                cap = min(cap, 0.50)
                notes += "Sin fecha de verificación de la fuente."
            }
            if (s.evidence == EvidenceType.AI_INFERENCE) notes += "Inferencia de IA: no verificada por la app."
            var attendance = s.attendanceEstimate
            if (attendance != null && s.capacity != null && attendance > s.capacity) {
                attendance = null
                warnings += "${s.title}: la asistencia informada supera el aforo; se descarta la asistencia."
            }
            if (attendance != null) notes += "Asistencia informada por la fuente; no equivale a viajes."
            accepted += ValidatedSignal(s.copy(zoneIds = zones), min(s.confidence.value, cap), attendance, notes)
        }

        // Duplicados: misma clase, mismo lugar y misma franja de 30 min; queda la evidencia más fuerte.
        val unique = accepted.groupBy { Triple(it.signal.kind, it.signal.zoneIds.sorted().ifEmpty { listOf(it.signal.venueId ?: "") }, it.signal.startAt / (30 * MINUTE)) }
            .values.map { group ->
                val best = group.maxWithOrNull(compareBy<ValidatedSignal>({ it.signal.evidence.rank }, { it.confidence }))!!
                if (group.size > 1) warnings += "Duplicado fusionado: ${best.signal.title}."
                best
            }

        val forecasts = mutableListOf<ValidatedForecast>()
        for (f in r.forecasts) {
            val id = "pronóstico:${f.zoneId}"
            if (f.zoneId !in knownZoneIds) { quarantined += Quarantined(id, "Zona desconocida."); continue }
            if (f.windowEnd < now) { quarantined += Quarantined(id, "Vencido."); continue }
            var index = f.relativeIndex
            if (index != null && index !in 0..100) { warnings += "${f.zoneId}: índice fuera de 0–100; se ignora."; index = null }
            val level = f.level ?: index?.let { levelForIndex(it) }
            if (level == null) { quarantined += Quarantined(id, "Sin nivel ni índice."); continue }
            forecasts += ValidatedForecast(f, level, index, min(f.confidence.value, FORECAST_CONFIDENCE_CAP))
        }

        return ValidationResult(true, unique, forecasts, r.noDataZones.filter { it in knownZoneIds }, quarantined, warnings, r.validUntil)
    }
}

/** Convierte señales validadas al modelo que ya usa el Radar. */
object PredictiveReportMapper {
    fun toDemandSignals(result: ValidationResult, city: CityPack, generatedAt: Long): List<DemandSignal> =
        result.signals.mapNotNull { v ->
            val s = v.signal
            val zone = s.zoneIds.firstOrNull() ?: city.venue(s.venueId)?.zoneId
            // zoneId == null significa «toda la ciudad» para el Radar. Un evento sin zona resoluble no puede
            // convertirse en señal de ciudad: sumaría puntos a todas las zonas.
            if (zone == null && s.kind !in PredictiveReportValidator.CITYWIDE_KINDS) return@mapNotNull null
            val isEvent = s.kind == SignalKind.EVENTO_DEPORTIVO || s.kind == SignalKind.EVENTO_SHOW
            val base = if (isEvent) DemandRadar.intensityForCapacity(v.attendance ?: s.capacity) else 0.5
            // El informe proviene de una IA externa: la etiqueta de evidencia no equivale a verificación de DriverAI.
            val adjusted = DemandBoost.adjust(
                s.kind, base, min(v.confidence, 0.55),
                SignalFacts(capacity = s.capacity, expectedAttendance = v.attendance, verification = Verification.UNVERIFIED),
            )
            val source = s.sources.firstOrNull()
            DemandSignal(
                id = s.id, kind = s.kind, origin = SignalOrigin.IA_EXTERNA, title = s.title, zoneId = zone,
                startAt = s.startAt, endAt = s.endAt, intensity = adjusted.intensity, confidence = adjusted.confidence,
                sourceName = source?.publisher ?: source?.title ?: s.evidence.label,
                sourceUrl = source?.url?.takeIf { it.startsWith("https://", ignoreCase = true) && it.length <= 300 && !it.any(Char::isWhitespace) },
                fetchedAt = source?.checkedAt ?: generatedAt, venueId = s.venueId,
                capacity = city.venue(s.venueId)?.capacity?.takeIf { it > 0 },
                reportedCapacity = s.capacity?.takeIf { it > 0 }, expectedAttendance = v.attendance,
                validUntil = result.reportValidUntil,
                volumeDetails = v.attendance?.let { "Asistencia esperada informada por IA; no equivale a viajes: $it" },
            )
        }
}
