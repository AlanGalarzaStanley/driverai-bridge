package ar.driverai.bridge.capture

import ar.driverai.bridge.AppGraph
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.Evaluation
import ar.driverai.bridge.engine.Fmt
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.OfferParsers
import ar.driverai.bridge.engine.OfferTextParser
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.engine.RidePlatform
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DestinationOutlook
import ar.driverai.bridge.intel.ZoneMatcher
import ar.driverai.bridge.predict.DemandIntegration
import ar.driverai.bridge.predict.DemandLearning
import ar.driverai.bridge.predict.HistoryAdapter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.roundToInt

enum class PipelineStatus(val label: String) {
    INACTIVO("Inactivo"), LEYENDO("Leyendo oferta"), CALCULANDO("Calculando"), RESULTADO("Resultado listo"),
    SIN_OFERTA("Sin oferta en pantalla"), ERROR("Error de lectura"), PERMISO_PENDIENTE("Permiso pendiente"),
}

data class EvalRecord(
    val evaluation: Evaluation,
    val at: Long,
    val source: DataSource,
    val notes: List<String>,
    val historyId: String = UUID.randomUUID().toString(),
    /** App de origen de la oferta; null si no se pudo determinar. */
    val platform: RidePlatform? = null,
    /** Demanda prevista en la zona de destino al llegar; solo zona aproximada, nunca la dirección. */
    val destination: DestinationOutlook? = null,
    /** Evaluación económica original, antes de que el factor de demanda pueda bajar un CONVIENE a REVISAR. Es lo que se guarda en el historial. */
    val baseEvaluation: Evaluation? = null,
)

data class DiagnosticField(val value: String?, val confidencePercent: Int) {
    fun displayText(): String = value?.let { "$it (confianza $confidencePercent%)" } ?: "no detectada"
}

data class DiagnosticSnapshot(
    val source: DataSource,
    val snippets: List<String>,
    val fare: DiagnosticField,
    val tripKm: DiagnosticField,
    val tripMin: DiagnosticField,
    val passengerRating: DiagnosticField,
    val verdict: String,
    /** Contexto técnico de la lectura (ventanas, cantidad de textos). Sin contenido personal. */
    val scanInfo: String = "",
) {
    fun clipboardText(): String = buildString {
        appendLine("DriverAI · Diagnóstico de oferta")
        appendLine("Origen: ${if (source == DataSource.OCR) "OCR local" else "Accesibilidad"}")
        appendLine("Veredicto: $verdict")
        appendLine("Tarifa detectada: ${fare.displayText()}")
        appendLine("Distancia del viaje: ${tripKm.displayText()}")
        appendLine("Duración del viaje: ${tripMin.displayText()}")
        appendLine("Calificación del pasajero: ${passengerRating.displayText()}")
        if (scanInfo.isNotBlank()) appendLine("Contexto de lectura: $scanInfo")
        appendLine("Fragmentos anonimizados:")
        if (snippets.isEmpty()) appendLine("- ninguno")
        else snippets.forEach { appendLine("- $it") }
    }.trim()
}

/**
 * Orquesta: texto visible → parser → motor → tarjeta flotante / historial / voz.
 * Evita duplicados (misma oferta en ventana de 90 s) y nunca interactúa con la app de origen.
 */
class OfferPipeline(private val g: AppGraph, private val clock: () -> Long = System::currentTimeMillis) {
    private val _status = MutableStateFlow(PipelineStatus.INACTIVO)
    val status: StateFlow<PipelineStatus> = _status.asStateFlow()
    private val _last = MutableStateFlow<EvalRecord?>(null)
    val last: StateFlow<EvalRecord?> = _last.asStateFlow()

    /** Solo en memoria y solo si el usuario activa el diagnóstico. Nunca se persiste. */
    val diagnosticsEnabled = MutableStateFlow(false)
    private val _lastDiagnostic = MutableStateFlow<DiagnosticSnapshot?>(null)
    val lastDiagnostic: StateFlow<DiagnosticSnapshot?> = _lastDiagnostic.asStateFlow()
    @Volatile var scans = 0L; private set
    @Volatile var offersDetected = 0L; private set

    @Volatile private var lastScanInfo: String = ""
    @Volatile var duplicatesSuppressed = 0L; private set
    /** Compuerta del OCR automático (compartida por accesibilidad y captura). */
    val ocrGate = OcrAssistGate()
    /** Latencia evento→decisión de ofertas automáticas (en memoria). */
    val latency = LatencyStats()
    /** Últimas lecturas anonimizadas, para el diagnóstico exportable. */
    val traces = ReadingTraceLog()
    private var lastOffer: OfferData? = null

    /** Anota qué vio el lector en el último escaneo (solo cantidades y tipos de ventana, nunca texto). */
    fun noteScan(info: String) { lastScanInfo = info }

    private var lastSignature: String? = null
    private var lastSignatureAt = 0L

    fun setStatus(s: PipelineStatus) { _status.value = s }

    fun setDiagnosticsEnabled(enabled: Boolean) {
        diagnosticsEnabled.value = enabled
        _lastDiagnostic.value = null
    }

    private fun recordDiagnostic(
        source: DataSource,
        fragments: List<String>,
        offer: OfferData,
        verdict: String,
    ) {
        if (!diagnosticsEnabled.value) return
        _lastDiagnostic.value = DiagnosticSnapshot(
            source = source,
            snippets = DiagnosticTextSanitizer.sanitize(fragments),
            fare = diagnosticField(offer.fare, Fmt::ars),
            tripKm = diagnosticField(offer.tripKm) { "${Fmt.num(it)} km" },
            tripMin = diagnosticField(offer.tripMin) { "${Fmt.num(it)} min" },
            passengerRating = diagnosticField(offer.passengerRating) { "${Fmt.num(it, 2)}/5" },
            verdict = verdict,
            scanInfo = lastScanInfo,
        )
    }

    private fun diagnosticField(reading: Reading, format: (Double) -> String) =
        DiagnosticField(reading.value?.let(format), (reading.confidence * 100).roundToInt())

    /**
     * @param observedAt momento del primer evento de la app de viajes que originó esta lectura (para latencia).
     * @return true si se reconoció una oferta (nueva o repetida).
     */
    fun onScreenText(
        fragments: List<String>,
        source: DataSource,
        platform: RidePlatform? = null,
        observedAt: Long? = null,
    ): Boolean {
        val t0 = clock()
        scans++
        _status.value = PipelineStatus.LEYENDO
        val resolvedPlatform = platform ?: RidePlatform.guessFromText(fragments)
        val parsed = OfferParsers.parse(fragments, source, resolvedPlatform)
        fun trace(outcome: String, latencyMs: Long? = null) = traces.add(
            ReadingTrace(
                at = t0, source = source, platform = resolvedPlatform?.name, recognition = parsed.recognition,
                rule = parsed.rule, foundFields = parsed.foundFields, missingFields = parsed.missingFields,
                reasons = parsed.missing, fragmentCount = fragments.size, processingMs = clock() - t0,
                latencyMs = latencyMs, scanInfo = if (source == DataSource.ACCESSIBILITY) lastScanInfo else ocrGate.summary(),
                outcome = outcome,
            ),
        )
        if (source == DataSource.OCR) ocrGate.onResult(parsed.isLikelyOffer)
        if (!parsed.isLikelyOffer) {
            if (parsed.recognition == OfferTextParser.Recognition.NO_ES_OFERTA) noteVisibleSurge(fragments, source, resolvedPlatform, t0)
            val why = parsed.missing.joinToString("; ")
            recordDiagnostic(source, fragments, parsed.offer, if (why.isEmpty()) "NO ENTENDÍ LA OFERTA" else "NO ENTENDÍ LA OFERTA: $why")
            trace(if (parsed.recognition == OfferTextParser.Recognition.INCOMPLETA) "incompleta_sin_decision" else "ignorada")
            _lastRecognition.value = parsed.recognition
            _status.value = PipelineStatus.SIN_OFERTA
            return false
        }
        _lastRecognition.value = parsed.recognition
        val o = parsed.offer
        val now = clock()
        val previous = lastOffer
        if (previous != null && now - lastSignatureAt < DEDUPE_MS && OfferDedupe.isSameOffer(previous, o, lastSignature, resolvedPlatform?.name)) {
            duplicatesSuppressed++
            lastSignatureAt = now
            recordDiagnostic(source, fragments, parsed.offer, _last.value?.evaluation?.verdict?.label ?: "REVISAR")
            trace("duplicado_ignorado")
            _status.value = PipelineStatus.RESULTADO
            return true
        }
        lastSignature = resolvedPlatform?.name; lastSignatureAt = now; lastOffer = o
        offersDetected++
        _status.value = PipelineStatus.CALCULANDO
        val settings = g.settingsForEvaluation()
        val eval = OfferEvaluator.evaluate(o, settings, now)
        recordDiagnostic(source, fragments, parsed.offer, eval.verdict.label)
        // El texto de direcciones se usa solo aquí, en memoria, para obtener una zona aproximada.
        val destinationRaw = if (settings.showDestinationDemand) destinationFor(fragments, eval, now) else null
        ensureLearning()
        val demand = DemandIntegration.decorate(learning, eval, destinationRaw)
        val destination = demand.destination
        val latencyMs = observedAt?.let { clock() - it }?.also(latency::add)
        trace("decision_${eval.verdict.name}", latencyMs)
        publish(
            EvalRecord(demand.evaluation, now, source, parsed.notes, platform = resolvedPlatform, destination = destination, baseEvaluation = eval),
            showOverlay = true,
        )
        return true
    }

    /**
     * Dinámica visible en una pantalla que no es solicitud (mapa). Se guarda solo el número más alto, la app,
     * la hora y la zona que eligió el conductor. No se guarda texto, captura ni posición en el mapa.
     */
    private fun noteVisibleSurge(fragments: List<String>, source: DataSource, platform: RidePlatform?, now: Long) {
        val reading = OfferTextParser.readVisibleSurge(fragments, source) ?: return
        if (reading.confidence < 0.6) return
        val s = g.settings.value
        val zoneId = ar.driverai.bridge.copilot.ShiftBriefSource.currentZoneId(s, now)
        g.visibleSurge.value = ar.driverai.bridge.copilot.VisibleSurge(
            at = now, platform = platform?.name, zoneId = zoneId,
            maxArs = reading.maxArs, maxMultiplier = reading.maxMultiplier,
            labels = reading.labels, confidence = reading.confidence,
        )
    }

    private val _lastRecognition = MutableStateFlow<OfferTextParser.Recognition?>(null)
    /** Último resultado del reconocimiento (sirve para pedir OCR cuando la oferta llegó incompleta). */
    val lastRecognition: StateFlow<OfferTextParser.Recognition?> = _lastRecognition.asStateFlow()

    fun onOfferGone() {
        if (_status.value == PipelineStatus.RESULTADO) _status.value = PipelineStatus.SIN_OFERTA
        g.overlay.scheduleHide(OFFER_GONE_HIDE_MS)
    }

    /** Lo que el conductor aprendió de su propio historial; se recalcula cada vez que cambia. Nunca bloquea la tarjeta. */
    @Volatile private var learning: DemandLearning? = null
    private var learningJob: Job? = null

    private fun ensureLearning() {
        if (learningJob != null) return
        learningJob = g.scope.launch {
            g.historyRepo.entries.collect { entries ->
                runCatching { DemandLearning.build(HistoryAdapter.offers(entries), HistoryAdapter.busy(entries)) }
                    .onSuccess { learning = it }
            }
        }
    }

    private fun destinationFor(fragments: List<String>, eval: Evaluation, now: Long): DestinationOutlook? {
        val arrivalAt = estimateDestinationArrivalAt(now, eval.metrics.pickupMin, eval.metrics.tripMin) ?: return null
        val city = Cities.byId(g.settings.value.cityId)
        return ZoneMatcher.outlook(fragments, city, g.radar.forecast.value, arrivalAt)
    }

    fun evaluateManual(offer: OfferData, showOverlay: Boolean = false, platform: RidePlatform? = null): EvalRecord {
        val now = clock()
        val rec = EvalRecord(OfferEvaluator.evaluate(offer, g.settingsForEvaluation(), now), now, DataSource.MANUAL, emptyList(), platform = platform)
        publish(rec, showOverlay)
        return rec
    }

    private fun publish(rec: EvalRecord, showOverlay: Boolean) {
        _last.value = rec
        _status.value = PipelineStatus.RESULTADO
        val s = g.settings.value
        if (s.historyEnabled) {
            // El overlay se muestra después de persistir para que “La tomé” nunca gane la carrera
            // contra DataStore y marque una entrada que todavía no existe.
            g.scope.launch {
                // Solo la zona elegida y vigente: etiquetar con la zona de casa contaminaría el pulso y el aprendizaje.
                val origin = ar.driverai.bridge.copilot.ShiftBriefSource.currentZoneId(s, System.currentTimeMillis())
                val radarIndex = origin?.let { z -> g.radar.forecast.value?.at(z, rec.at)?.index }
                g.historyRepo.add(rec.baseEvaluation ?: rec.evaluation, rec.at, rec.source, rec.historyId, rec.platform, rec.destination?.zoneId, origin, radarIndex)
                if (showOverlay) g.overlay.showEvaluation(rec, s.overlayCompact)
            }
        } else if (showOverlay) {
            g.overlay.showEvaluation(rec, s.overlayCompact)
        }
        if (rec.source != DataSource.MANUAL && s.readerVerifiedAt == null) {
            g.scope.launch { g.settingsRepo.update { if (it.readerVerifiedAt == null) it.copy(readerVerifiedAt = rec.at) else it } }
        }
        if (s.voiceEnabled && s.speakVerdicts && rec.source != DataSource.MANUAL) g.tts.speak(shortSpeech(rec.evaluation), s.voiceVolume)
    }

    companion object {
        /** Ventana en la que la misma oferta (por accesibilidad u OCR) no genera otro registro ni aviso. */
        const val DEDUPE_MS = 90_000L
        const val OFFER_GONE_HIDE_MS = 8_000L

        fun shortSpeech(e: Evaluation): String = when (e.verdict) {
            Verdict.CONVIENE -> "Conviene." + (e.metrics.grossPerKm?.let { " ${Fmt.ars(it).drop(1)} pesos por kilómetro." } ?: "")
            Verdict.NO_CONVIENE -> "No conviene."
            Verdict.REVISAR -> "Revisar la oferta."
        }
    }
}

/**
 * Igualdad tolerante entre dos lecturas de la misma tarjeta. El OCR y la accesibilidad pueden diferir
 * en decimales o en un campo faltante; eso no debe crear dos registros ni dos avisos.
 * Exige misma app (si se conoce), misma tarifa y, si ambos tienen km de viaje, diferencia ≤ 0,3 km.
 */
object OfferDedupe {
    fun isSameOffer(previous: OfferData, current: OfferData, previousPlatform: String?, currentPlatform: String?): Boolean {
        if (previousPlatform != null && currentPlatform != null && previousPlatform != currentPlatform) return false
        val f1 = previous.fare.value ?: return false
        val f2 = current.fare.value ?: return false
        if (kotlin.math.abs(f1 - f2) > 0.5) return false
        fun close(a: Double?, b: Double?, tol: Double) = a == null || b == null || kotlin.math.abs(a - b) <= tol
        return close(previous.tripKm.value, current.tripKm.value, 0.3) &&
            close(previous.tripMin.value, current.tripMin.value, 1.0) &&
            close(previous.pickupKm.value, current.pickupKm.value, 0.3) &&
            close(previous.pickupMin.value, current.pickupMin.value, 1.0)
    }
}
