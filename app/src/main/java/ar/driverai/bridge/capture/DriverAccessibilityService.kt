package ar.driverai.bridge.capture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import ar.driverai.bridge.BuildConfig
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.RidePlatform
import ar.driverai.bridge.ui.SimulatorActivity

/**
 * Lee SOLO el texto visible de las apps de conductor habilitadas (Uber, DiDi, Cabify, inDrive, Bolt)
 * y del simulador interno en debug. Cada app puede desactivarse en Ajustes.
 * No realiza gestos, no toca botones, no acepta ni rechaza viajes: la configuración XML
 * no declara canPerformGestures y el código nunca llama a performAction.
 *
 * En teléfonos viejos Uber a menudo no expone todo el texto al árbol de accesibilidad.
 * Si hay indicios de oferta y la captura de pantalla ya está autorizada, se dispara OCR
 * automático una vez (sin tocar el botón) para completar la lectura.
 */
internal fun shouldRetryAccessibilityScan(retryCount: Int, maxRetries: Int, recentUiChange: Boolean, offerHints: Boolean): Boolean =
    retryCount < maxRetries && (recentUiChange || offerHints)

internal fun shouldAttemptOcrFallback(windowChanged: Boolean, contentChanged: Boolean, offerHints: Boolean): Boolean =
    ScanPolicy.ocrReason(windowChanged, contentChanged, offerHints, offerOnScreen = false) != null

internal fun shouldClearDetectedOffer(offerOnScreen: Boolean, windowChanged: Boolean, offerFound: Boolean): Boolean =
    !offerFound && ScanPolicy.shouldClearOffer(offerOnScreen, windowChanged, contentChanged = false, offerHints = false, consecutiveMisses = 0)

class DriverAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastScanAt = 0L
    private var offerOnScreen = false
    private var pendingEventPackage: String? = null
    private var lastTargetPackage: String? = null
    private var retryCount = 0
    private var scanPending = false
    private var lastOcrAssistAt = 0L
    private var windowChangedSinceScan = false
    private var contentChangedSinceScan = false
    private var lastWindowSummary = ""
    /** Primer evento desde el último escaneo: base para medir la latencia evento→decisión. */
    private var firstEventAt: Long? = null
    /** Escaneos seguidos sin oferta mientras una tarjeta seguía mostrada. */
    private var missesWithOfferShown = 0
    private var treeTruncated = false
    /** Texto efímero del evento: nunca se persiste ni se envía fuera del teléfono. */
    private val pendingEventTexts = linkedSetOf<String>()
    private val scanRunnable = Runnable { scanPending = false; scan() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = serviceInfo.apply {
            packageNames = watchedPackages(this@DriverAccessibilityService).toTypedArray()
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or AccessibilityEvent.TYPE_VIEW_SCROLLED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 120
            flags = flags or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        DriverAiApp.graph.pipeline.setStatus(PipelineStatus.SIN_OFERTA)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in activePackages(this) || (pkg == packageName && !SimulatorActivity.isVisible)) {
            pendingEventTexts.clear()
            pendingEventPackage = null
            lastTargetPackage = null
            retryCount = 0
            windowChangedSinceScan = false
            contentChangedSinceScan = false
            handler.removeCallbacks(scanRunnable)
            scanPending = false
            if (offerOnScreen) DriverAiApp.graph.pipeline.onOfferGone()
            offerOnScreen = false
            return
        }
        if (lastTargetPackage != null && lastTargetPackage != pkg) pendingEventTexts.clear()
        if (!scanPending) retryCount = 0
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            pendingEventTexts.clear()
            windowChangedSinceScan = true
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            contentChangedSinceScan = true
        }
        pendingEventPackage = pkg
        lastTargetPackage = pkg
        if (firstEventAt == null) firstEventAt = System.currentTimeMillis()
        event.text.orEmpty().forEach { addEventText(it.toString()) }
        event.contentDescription?.toString()?.let(::addEventText)
        val urgentChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        val minGap = if (urgentChange || offerOnScreen) MIN_INTERVAL_MS else IDLE_INTERVAL_MS
        val since = System.currentTimeMillis() - lastScanAt
        scheduleScan(if (since > minGap) DEBOUNCE_MS else minGap - since)
    }

    private fun scan() {
        lastScanAt = System.currentTimeMillis()
        val eventTexts = pendingEventTexts.toList()
        pendingEventTexts.clear()
        val eventPackage = pendingEventPackage ?: lastTargetPackage
        pendingEventPackage = null
        if (eventPackage == null || eventPackage !in activePackages(this)) {
            finishScan(found = false, offerHints = false)
            return
        }
        val root = rootInActiveWindow
        val rootPackage = root?.packageName?.toString()
        treeTruncated = false
        val activeWindowId = root?.windowId
        val treeTexts = buildList {
            // Primero las ventanas superpuestas de la app (las tarjetas de solicitud suelen estar arriba).
            addAll(collectFromOtherWindows(eventPackage, skipWindowId = activeWindowId))
            if (root != null && rootPackage == eventPackage) addAll(collect(root, requireVisible = true))
            // En algunos equipos viejos isVisibleToUser es falso aunque el texto esté en pantalla.
            // Desde el segundo reintento se suma el texto no visible de la ventana activa.
            if ((isEmpty() || retryCount >= HIDDEN_TEXT_RETRY) && root != null && rootPackage == eventPackage) {
                addAll(collect(root, requireVisible = false))
            }
        }.distinct()
        val texts = AccessibleTextSnapshot.select(eventPackage, rootPackage, eventTexts, treeTexts)
        val observedAt = firstEventAt
        firstEventAt = null
        DriverAiApp.graph.pipeline.noteScan(
            "app=${eventPackage.substringAfterLast('.')} raiz=${rootPackage == eventPackage} " +
                "textosArbol=${treeTexts.size} textosEvento=${eventTexts.size} arbolTruncado=$treeTruncated " +
                "reintento=$retryCount $lastWindowSummary",
        )
        val found = texts.isNotEmpty() && DriverAiApp.graph.pipeline.onScreenText(
            texts,
            DataSource.ACCESSIBILITY,
            RidePlatform.fromPackage(eventPackage),
            observedAt,
        )
        val incomplete = !found && DriverAiApp.graph.pipeline.lastRecognition.value == ar.driverai.bridge.engine.OfferTextParser.Recognition.INCOMPLETA
        val hints = !found && (incomplete || looksLikeOfferHint(texts.ifEmpty { eventTexts }))
        finishScan(found = found, offerHints = hints)
    }

    private fun finishScan(found: Boolean, offerHints: Boolean) {
        if (found) {
            offerOnScreen = true
            retryCount = 0
            missesWithOfferShown = 0
            windowChangedSinceScan = false
            contentChangedSinceScan = false
            return
        }
        val recentUiChange = windowChangedSinceScan || contentChangedSinceScan
        if (lastTargetPackage != null && shouldRetryAccessibilityScan(retryCount, MAX_RETRIES, recentUiChange, offerHints)) {
            retryCount++
            scheduleScan(RESCAN_DELAY_MS)
            return
        }
        val windowChanged = windowChangedSinceScan
        val contentChanged = contentChangedSinceScan
        windowChangedSinceScan = false
        contentChangedSinceScan = false
        if (offerOnScreen) missesWithOfferShown++ else missesWithOfferShown = 0
        // Ocultar la tarjeta anterior también cuando la app reemplaza la oferta dentro de la misma ventana.
        if (ScanPolicy.shouldClearOffer(offerOnScreen, windowChanged, contentChanged, offerHints, missesWithOfferShown)) {
            offerOnScreen = false
            missesWithOfferShown = 0
            DriverAiApp.graph.pipeline.onOfferGone()
        } else if (!offerOnScreen) {
            DriverAiApp.graph.pipeline.setStatus(PipelineStatus.SIN_OFERTA)
        } else if (ScanPolicy.shouldConfirmMiss(offerOnScreen, contentChanged, offerHints, missesWithOfferShown)) {
            contentChangedSinceScan = true
            scheduleScan(ScanPolicy.CONFIRM_MISS_DELAY_MS)
        }
        // OCR local de respaldo solo con un motivo concreto y con espera creciente si no encuentra nada.
        ScanPolicy.ocrReason(windowChanged, contentChanged, offerHints, offerOnScreen)?.let(::maybeOcrAssist)
    }

    /**
     * Solo si el conductor ya autorizó la captura de pantalla (botón LEER OFERTA visible).
     * No pide permisos nuevos ni captura en bucle: la decide [OcrAssistGate].
     */
    private fun maybeOcrAssist(reason: OcrReason) {
        val capture = ScreenCaptureService.instance ?: return
        if (!DriverAiApp.graph.pipeline.ocrGate.tryAcquire(System.currentTimeMillis(), reason)) return
        lastOcrAssistAt = System.currentTimeMillis()
        // Ocultar solo la burbuja/tarjeta un instante para no contaminar el OCR.
        DriverAiApp.graph.overlay.hideCard()
        handler.postDelayed({
            capture.captureOnce(manual = false)
        }, 120)
    }

    private fun looksLikeOfferHint(texts: List<String>): Boolean {
        if (texts.isEmpty()) return false
        val joined = texts.joinToString(" ")
        val hasMoney = Regex("""(?i)(?:\d[\d.,]*\s*ARS|ARS\s*\d|\$\s*\d)""").containsMatchIn(joined)
        val hasCta = Regex(
            """(?i)(?:me interesa|aceptar|accept|toca para aceptar|tap to accept|solicitud|nuevo viaje|offer)""",
        ).containsMatchIn(joined)
        // Textos propios de una tarjeta de solicitud: alcanzan solos para pedir un OCR de respaldo.
        val hasStrongCta = Regex(
            """(?i)(?:me interesa|toca para aceptar|tap to accept|nuevo viaje|solicitud de viaje|nueva solicitud)""",
        ).containsMatchIn(joined)
        val hasTimeDist = Regex("""(?i)\d{1,3}\s*min""").containsMatchIn(joined) &&
            Regex("""(?i)\d+(?:[.,]\d+)?\s*km""").containsMatchIn(joined)
        return hasStrongCta || (hasMoney && (hasCta || hasTimeDist)) || (hasCta && hasTimeDist)
    }

    /**
     * Ventanas de la misma app distintas de la activa, de la capa superior a la inferior.
     * Antes se recorría también la ventana activa sin filtrar visibilidad, lo que mezclaba texto oculto
     * (listas, historial) con la tarjeta y consumía el presupuesto de nodos.
     */
    private fun collectFromOtherWindows(eventPackage: String, skipWindowId: Int?): List<String> {
        lastWindowSummary = ""
        val out = ArrayList<String>()
        val windows = try { windows } catch (_: Exception) { null } ?: return emptyList()
        val types = ArrayList<Int>()
        for (w in windows.sortedByDescending { it.layer }) {
            // Cualquier tipo de ventana de la app (incluidas las superpuestas), salvo el teclado.
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            if (skipWindowId != null && w.id == skipWindowId) continue
            val root = try { w.root } catch (_: Exception) { null } ?: continue
            val pkg = root.packageName?.toString()
            if (pkg != eventPackage) continue
            // Con el simulador (mismo paquete que DriverAI) no hay que leer la propia tarjeta flotante:
            // sus importes parecen indicios de oferta y la tarjeta nunca se ocultaría.
            if (pkg == packageName && w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            types += w.type
            val visible = collect(root, requireVisible = true)
            out += visible.ifEmpty { collect(root, requireVisible = false) }
        }
        lastWindowSummary = "ventanasExtra=${types.size} tipos=${types.joinToString(",")}"
        return out
    }

    private fun collect(root: AccessibilityNodeInfo, requireVisible: Boolean): List<String> =
        collectTextsWithBudget(root, requireVisible).also { if (it.second) treeTruncated = true }.first

    private fun scheduleScan(delayMs: Long) {
        handler.removeCallbacks(scanRunnable)
        scanPending = true
        handler.postDelayed(scanRunnable, delayMs.coerceAtLeast(0L))
    }

    override fun onInterrupt() {}

    private fun addEventText(text: String) {
        val safeText = text.trim().take(MAX_EVENT_TEXT_CHARS)
        if (safeText.isBlank()) return
        if (pendingEventTexts.size >= MAX_EVENT_TEXTS) pendingEventTexts.remove(pendingEventTexts.first())
        pendingEventTexts += safeText
    }

    override fun onDestroy() {
        handler.removeCallbacks(scanRunnable)
        scanPending = false
        if (instance === this) instance = null
        DriverAiApp.graph.overlay.hideAll()
        // Permiso revocado o servicio detenido por el sistema: la app lo muestra como «Permiso pendiente».
        DriverAiApp.graph.pipeline.setStatus(PipelineStatus.PERMISO_PENDIENTE)
        super.onDestroy()
    }

    companion object {
        const val UBER_DRIVER_PACKAGE = "com.ubercab.driver"
        private const val DEBOUNCE_MS = 220L
        private const val MIN_INTERVAL_MS = 250L
        private const val IDLE_INTERVAL_MS = 700L
        private const val RESCAN_DELAY_MS = 180L
        private const val MAX_RETRIES = 4
        private const val HIDDEN_TEXT_RETRY = 2
        private const val MAX_NODES = 2500
        private const val MAX_EVENT_TEXTS = 100
        private const val MAX_EVENT_TEXT_CHARS = 400
        private const val OCR_ASSIST_COOLDOWN_MS = 4_000L
        @Volatile var instance: DriverAccessibilityService? = null
            private set

        fun watchedPackages(ctx: Context): Set<String> {
            val apps = RidePlatform.READABLE.mapNotNull { it.packageName }.toSet()
            return if (BuildConfig.SIMULATOR_WATCH) apps + ctx.packageName else apps
        }

        fun activePackages(ctx: Context): Set<String> {
            val s = DriverAiApp.graph.settings.value
            val apps = RidePlatform.READABLE.filter { s.platformEnabled(it) }.mapNotNull { it.packageName }.toSet()
            return if (BuildConfig.SIMULATOR_WATCH) apps + ctx.packageName else apps
        }

        fun collectTexts(root: AccessibilityNodeInfo, requireVisible: Boolean = true): List<String> =
            collectTextsWithBudget(root, requireVisible).first

        /** @return textos y si se cortó por el límite de nodos (se informa en el diagnóstico). */
        fun collectTextsWithBudget(root: AccessibilityNodeInfo, requireVisible: Boolean = true): kotlin.Pair<List<String>, Boolean> {
            val out = ArrayList<String>()
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val n = queue.removeFirst()
                visited++
                if (!requireVisible || n.isVisibleToUser) {
                    n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
                    n.contentDescription?.toString()?.takeIf { it.isNotBlank() && it != n.text?.toString() }?.let { out += it }
                }
                for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
            }
            return out to queue.isNotEmpty()
        }

        fun isEnabled(ctx: Context): Boolean {
            val expected = ComponentName(ctx, DriverAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
