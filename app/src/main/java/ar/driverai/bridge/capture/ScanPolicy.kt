package ar.driverai.bridge.capture

import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.OfferTextParser
import kotlin.math.min

/**
 * Reglas puras (sin Android) del lector automático. Viven acá para poder probarlas en JVM.
 *
 * Problema que atacan: las apps de viaje emiten cambios de contenido casi continuos (mapa, contadores).
 * Antes, cada cambio de contenido sin oferta podía pedir OCR cada 4 s, sin límite, y además
 * mostrar avisos de error al conductor. Ahora el OCR automático se justifica por un motivo concreto
 * y, si no encuentra oferta, espera cada vez más antes de volver a intentar.
 */
enum class OcrReason(val label: String) {
    /** El árbol de accesibilidad mostró indicios de oferta (botón, importe + km/min). */
    INDICIOS_DE_OFERTA("indicios de oferta"),
    /** Apareció una ventana nueva de la app de viajes (las tarjetas suelen llegar así). */
    VENTANA_NUEVA("ventana nueva"),
    /** Solo cambió contenido dentro de la misma ventana. Es el motivo más débil. */
    CAMBIO_DE_CONTENIDO("cambio de contenido"),
    /** El conductor tocó «Leer oferta». Siempre permitido. */
    MANUAL("pedido manual"),
}

/**
 * Compuerta del OCR automático. No hace capturas: solo decide si corresponde pedir una.
 *
 * - Manual: siempre.
 * - Indicios de oferta: mínimo [HINT_COOLDOWN_MS] entre intentos.
 * - Ventana nueva: mínimo [WINDOW_COOLDOWN_MS].
 * - Cambio de contenido: [CONTENT_BASE_COOLDOWN_MS] duplicándose por cada OCR consecutivo sin oferta,
 *   hasta [MAX_COOLDOWN_MS]. Se reinicia cuando el OCR encuentra una oferta.
 */
class OcrAssistGate {
    @Volatile var lastAttemptAt: Long = Long.MIN_VALUE / 2; private set
    @Volatile var consecutiveMisses: Int = 0; private set
    @Volatile var attempts: Long = 0; private set
    @Volatile var skipped: Long = 0; private set
    @Volatile var lastReason: OcrReason? = null; private set

    fun cooldownFor(reason: OcrReason): Long = when (reason) {
        OcrReason.MANUAL -> 0L
        OcrReason.INDICIOS_DE_OFERTA -> HINT_COOLDOWN_MS
        OcrReason.VENTANA_NUEVA -> WINDOW_COOLDOWN_MS
        OcrReason.CAMBIO_DE_CONTENIDO -> min(MAX_COOLDOWN_MS, CONTENT_BASE_COOLDOWN_MS shl consecutiveMisses.coerceAtMost(4))
    }

    /** @return true si se permite pedir un OCR ahora; registra el intento. */
    fun tryAcquire(now: Long, reason: OcrReason): Boolean {
        if (reason != OcrReason.MANUAL && now - lastAttemptAt < cooldownFor(reason)) {
            skipped++
            return false
        }
        lastAttemptAt = now
        lastReason = reason
        attempts++
        return true
    }

    fun onResult(foundOffer: Boolean) {
        consecutiveMisses = if (foundOffer) 0 else (consecutiveMisses + 1).coerceAtMost(16)
    }

    fun summary(): String = "ocrIntentos=$attempts ocrOmitidos=$skipped ocrSinOfertaSeguidos=$consecutiveMisses" +
        (lastReason?.let { " ultimoMotivo=${it.name}" } ?: "")

    companion object {
        const val HINT_COOLDOWN_MS = 2_500L
        const val WINDOW_COOLDOWN_MS = 4_000L
        const val CONTENT_BASE_COOLDOWN_MS = 8_000L
        const val MAX_COOLDOWN_MS = 60_000L
    }
}

/** Qué hacer al terminar un escaneo de accesibilidad sin oferta reconocida. */
object ScanPolicy {
    /**
     * Motivo de OCR automático, o null si no se justifica.
     * Un cambio de contenido solo cuenta si no hay una oferta ya mostrada (evita tapar la tarjeta).
     */
    fun ocrReason(windowChanged: Boolean, contentChanged: Boolean, offerHints: Boolean, offerOnScreen: Boolean): OcrReason? = when {
        offerHints -> OcrReason.INDICIOS_DE_OFERTA
        windowChanged -> OcrReason.VENTANA_NUEVA
        contentChanged && !offerOnScreen -> OcrReason.CAMBIO_DE_CONTENIDO
        else -> null
    }

    /**
     * Ocultar la tarjeta de una oferta anterior.
     * - Ventana nueva sin oferta: la tarjeta original se fue.
     * - Mismo contenido cambiado, sin indicios, en [MISSES_TO_CLEAR] escaneos seguidos: también se fue
     *   (las apps suelen reemplazar la tarjeta dentro de la misma ventana).
     * Con indicios de oferta no se oculta: puede ser la misma tarjeta leída a medias.
     */
    fun shouldClearOffer(offerOnScreen: Boolean, windowChanged: Boolean, contentChanged: Boolean, offerHints: Boolean, consecutiveMisses: Int): Boolean =
        offerOnScreen && !offerHints && (windowChanged || (contentChanged && consecutiveMisses >= MISSES_TO_CLEAR))

    const val MISSES_TO_CLEAR = 2

    /**
     * Tras una lectura sin oferta (y sin indicios) con la tarjeta visible, se programa una lectura de
     * confirmación aunque la app no emita más eventos: así la tarjeta no queda colgada esperando un
     * cambio de pantalla que nunca llega.
     */
    fun shouldConfirmMiss(offerOnScreen: Boolean, contentChanged: Boolean, offerHints: Boolean, consecutiveMisses: Int): Boolean =
        offerOnScreen && contentChanged && !offerHints && consecutiveMisses in 1 until MISSES_TO_CLEAR

    const val CONFIRM_MISS_DELAY_MS = 1_200L
}

/** Latencias medidas en el teléfono: desde el primer evento de la app hasta la decisión publicada. */
class LatencyStats(private val capacity: Int = 50) {
    private val samples = ArrayDeque<Long>()

    @Synchronized fun add(ms: Long) {
        if (ms < 0 || ms > 120_000) return
        if (samples.size >= capacity) samples.removeFirst()
        samples.addLast(ms)
    }

    @Synchronized fun count(): Int = samples.size

    @Synchronized fun percentile(p: Double): Long? {
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        val idx = ((p / 100.0) * (sorted.size - 1)).let { kotlin.math.round(it).toInt() }.coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    fun summary(): String = if (count() == 0) "sin mediciones" else "p50=${percentile(50.0)} ms p95=${percentile(95.0)} ms (n=${count()})"
}

/**
 * Traza anonimizada de un intento de lectura. No contiene texto de pantalla, direcciones,
 * ubicaciones ni capturas: solo nombres de campos, reglas, tiempos y estados.
 */
data class ReadingTrace(
    val at: Long,
    val source: DataSource,
    val platform: String?,
    val recognition: OfferTextParser.Recognition,
    val rule: String,
    val foundFields: List<String>,
    val missingFields: List<String>,
    val reasons: List<String>,
    val fragmentCount: Int,
    val processingMs: Long,
    val latencyMs: Long?,
    val scanInfo: String,
    val outcome: String,
) {
    fun line(): String = buildString {
        append("${source.name} ${platform ?: "app?"} → ${recognition.name} [$rule]")
        append(" campos=${foundFields.joinToString(",").ifEmpty { "ninguno" }}")
        if (missingFields.isNotEmpty()) append(" faltan=${missingFields.joinToString(",")}")
        if (reasons.isNotEmpty()) append(" motivo=${reasons.joinToString("; ")}")
        append(" textos=$fragmentCount proceso=${processingMs}ms")
        latencyMs?.let { append(" latencia=${it}ms") }
        append(" resultado=$outcome")
        if (scanInfo.isNotBlank()) append(" ctx={$scanInfo}")
    }
}

/** Buffer en memoria de las últimas trazas. Se pierde al cerrar la app; se exporta solo si el conductor lo pide. */
class ReadingTraceLog(private val capacity: Int = 30) {
    private val items = ArrayDeque<ReadingTrace>()
    @Synchronized fun add(t: ReadingTrace) { if (items.size >= capacity) items.removeFirst(); items.addLast(t) }
    @Synchronized fun all(): List<ReadingTrace> = items.toList()
    @Synchronized fun clear() = items.clear()
}

/** Texto exportable del diagnóstico. Pensado para copiar y mandar al soporte del piloto. */
object DiagnosticExport {
    fun build(
        appVersion: String,
        device: String,
        permissions: Map<String, Boolean>,
        traces: List<ReadingTrace>,
        latency: LatencyStats,
        ocr: OcrAssistGate,
        scans: Long,
        offers: Long,
        duplicatesSuppressed: Long,
    ): String = buildString {
        appendLine("DriverAI · Diagnóstico anonimizado del lector")
        appendLine("Versión: $appVersion · Dispositivo: $device")
        appendLine("Permisos: " + permissions.entries.joinToString(" · ") { "${it.key}=${if (it.value) "sí" else "NO"}" })
        appendLine("Escaneos=$scans · Ofertas reconocidas=$offers · Duplicados evitados=$duplicatesSuppressed")
        appendLine("Latencia evento→decisión: ${latency.summary()}")
        appendLine("OCR automático: ${ocr.summary()}")
        appendLine("Últimas lecturas (más nueva al final):")
        if (traces.isEmpty()) appendLine("- ninguna todavía")
        traces.forEach { appendLine("- " + it.line()) }
        appendLine("No incluye capturas, direcciones, nombres ni ubicación. Una prueba en emulador no garantiza el funcionamiento con Uber/DiDi/Cabify/inDrive reales.")
    }.trim()
}
