package ar.driverai.bridge.overlay

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ar.driverai.bridge.DriverAiApp
import ar.driverai.bridge.R
import ar.driverai.bridge.capture.DriverAccessibilityService
import ar.driverai.bridge.capture.EvalRecord
import ar.driverai.bridge.capture.ScreenCaptureService
import ar.driverai.bridge.data.JournalResult
import ar.driverai.bridge.data.TripStatus
import ar.driverai.bridge.engine.Fmt
import ar.driverai.bridge.engine.ReasonKind
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.intel.Symbols
import ar.driverai.bridge.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Tarjeta flotante compacta, movible y cerrable. Prioridad de ventana:
 * 1) TYPE_ACCESSIBILITY_OVERLAY si el servicio de lectura está activo (no requiere permiso extra);
 * 2) TYPE_APPLICATION_OVERLAY si el usuario concedió "mostrar sobre otras apps";
 * 3) notificación como alternativa.
 * La tarjeta no es enfocable: no captura el teclado ni bloquea a la app de Uber.
 */
class OverlayManager(private val app: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var card: View? = null
    private var cardWm: WindowManager? = null
    private var readBtn: View? = null
    private var readWm: WindowManager? = null
    private val hideRunnable = Runnable { hideCard() }
    private val prefs = app.getSharedPreferences("overlay", Context.MODE_PRIVATE)
    private data class MetricTile(val label: String, val value: String, val color: Int)

    @Volatile var isCardVisible = false; private set
    @Volatile var lastShownText: String? = null; private set

    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), app.resources.displayMetrics).toInt()

    private fun windowContext(): Pair<Context, Int>? {
        DriverAccessibilityService.instance?.let { return it to WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY }
        if (Settings.canDrawOverlays(app)) {
            val t = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            return app to t
        }
        return null
    }

    fun canShowOverlay(): Boolean = DriverAccessibilityService.instance != null || Settings.canDrawOverlays(app)

    private fun params(type: Int, key: String, defY: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = prefs.getInt("${key}_x", dp(12)); y = prefs.getInt("${key}_y", defY)
    }

    private val timeFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale("es", "AR"))

    fun showEvaluation(rec: EvalRecord, compact: Boolean) = main.post {
        val e = rec.evaluation
        val m = e.metrics
        val settings = DriverAiApp.graph.settings.value
        val amber = 0xFFFFC66D.toInt()
        val color = when (e.verdict) {
            Verdict.CONVIENE -> OverlayMetricColor.GREEN
            Verdict.NO_CONVIENE -> OverlayMetricColor.RED
            Verdict.REVISAR -> amber
        }
        val rawPickupKm = e.offer.pickupKm.value
        val rawPickupMin = e.offer.pickupMin.value
        val pickupKm = rawPickupKm ?: m.pickupKm.takeIf { m.pickupAssumed }
        val pickupMin = rawPickupMin ?: m.pickupMin.takeIf { m.pickupAssumed }
        // Decisión de lectura rápida: solo los dos indicadores principales quedan visibles.
        // Distancias, recogida, confianza y supuestos permanecen detrás del modo ampliado.
        val metricTiles = listOf(
            MetricTile("BRUTO / HORA", m.grossPerHour?.let { Fmt.ars(it) + "/h" } ?: "—", OverlayMetricColor.forThreshold(m.grossPerHour, settings.minGrossPerHour, higherIsBetter = true)),
            MetricTile("BRUTO / KM", m.grossPerKm?.let { Fmt.ars(it) + "/km" } ?: "—", OverlayMetricColor.forThreshold(m.grossPerKm, settings.minGrossPerKm, higherIsBetter = true)),
        ) + listOfNotNull(
            // La recogida es decisiva solo si el conductor fijó un límite: entonces participa del veredicto
            // y debe verse sin ampliar. Sin límite queda en el detalle.
            if (settings.hasPickupLimit) {
                val value = listOfNotNull(
                    pickupKm?.let { (if (rawPickupKm == null) "≈" else "") + Fmt.num(it) + " km" },
                    pickupMin?.let { (if (rawPickupMin == null) "≈" else "") + Fmt.num(it, 0) + " min" },
                ).joinToString(" · ").ifBlank { "—" }
                val kmColor = OverlayMetricColor.forThreshold(rawPickupKm, settings.maxPickupKm, higherIsBetter = false)
                val minColor = OverlayMetricColor.forThreshold(rawPickupMin, settings.maxPickupMin, higherIsBetter = false)
                val tileColor = when {
                    kmColor == OverlayMetricColor.RED || minColor == OverlayMetricColor.RED -> OverlayMetricColor.RED
                    rawPickupKm == null && rawPickupMin == null -> amber
                    else -> if (settings.maxPickupKm != null) kmColor else minColor
                }
                MetricTile("RECOGIDA", value, tileColor)
            } else null,
        )
        val rating = e.offer.passengerRating
        val ratingLine = when {
            rating.value != null -> "Calificación del pasajero: ${Fmt.num(rating.value, 2)}/5 · confianza ${(rating.confidence * 100).toInt()} %"
            settings.minPassengerRating != null -> "Calificación del pasajero: no detectada"
            else -> null
        }
        val extraLine = e.offer.includedExtra.value?.takeIf { it > 0.0 }?.let {
            "Incluye +${Fmt.ars(it)} de dinámica o promoción (ya está dentro de la tarifa)."
        }
        val primaryReason = when (e.verdict) {
            Verdict.CONVIENE -> e.reasons.firstOrNull { it.kind == ReasonKind.PASA }?.text
                ?: "Cumple los mínimos económicos configurados."
            Verdict.NO_CONVIENE -> e.reasons.firstOrNull { it.kind == ReasonKind.FALLA }?.text
                ?: "No cumple uno o más mínimos configurados."
            Verdict.REVISAR -> e.reasons.firstOrNull { it.kind == ReasonKind.AVISO }?.text
                ?: "Faltan datos fiables para decidir."
        }
        val alternativeLine = e.fareAlternative?.let { alternative ->
            val assumptions = listOfNotNull(
                alternative.assumedPickupKm?.let { "recogida ${Fmt.num(it)}km estimada" },
                alternative.assumedPickupMin?.let { "recogida ${Fmt.num(it, 0)}min estimados" },
                if (alternative.emptyReturnFraction > 0.0) "retorno vacío ${Fmt.num(alternative.emptyReturnFraction * 100.0, 0)}%" else null,
            ).joinToString(", ")
            "Piso teórico (no oferta futura): ${Fmt.ars(alternative.minimumFare)}" + if (assumptions.isNotEmpty()) " ($assumptions)" else ""
        }
        val src = when (rec.source.name) { "ACCESSIBILITY" -> "leído de pantalla"; "OCR" -> "leído por OCR"; else -> "ingreso manual" }
        val destinationLine = rec.destination?.shortLine { at -> timeFmt.format(java.util.Date(at)) }
        val totalLine = listOfNotNull(
            m.totalKm?.let { "${Fmt.num(it)} km totales" },
            m.totalMin?.let { "${Fmt.num(it, 0)} min estimados" },
        ).joinToString(" · ").takeIf { it.isNotBlank() }
        val profitLine = m.estimatedProfitBeforeFixed?.let { "Ganancia estimada antes de costos fijos e impuestos: ${Fmt.ars(it)}" }
        val grossNote = if (m.variableCost == null) "Bruto: no descuenta combustible ni desgaste." else null
        val pickupLine = listOfNotNull(
            pickupKm?.let { "Hasta pasajero: ${if (rawPickupKm == null) "≈" else ""}${Fmt.num(it)} km" },
            pickupMin?.let { "Recogida: ${if (rawPickupMin == null) "≈" else ""}${Fmt.num(it, 0)} min" },
        ).joinToString(" · ").takeIf { it.isNotBlank() }
        val details = listOfNotNull(totalLine, pickupLine, profitLine, ratingLine, extraLine, alternativeLine, grossNote, "Lectura: $src${rec.platform?.let { " · ${it.label}" } ?: ""}.")
        val actionHistoryId = rec.historyId.takeIf { settings.historyEnabled }
        val historyDisabledNote = if (settings.historyEnabled) null else "Activá «Guardar historial» para registrar la aceptación y verla en Billetera."
        val body = listOfNotNull(primaryReason, destinationLine, historyDisabledNote)
        val title = "${Symbols.verdictText(e.verdict.name, e.verdict.label)} · ${m.fare?.let { Fmt.ars(it) } ?: "tarifa —"}"
        render(title, color, body, actionHistoryId, compact, metricTiles, details, primaryReason)
    }

    fun showMessage(text: String) = main.post { render("DriverAI", 0xFF62E6A4.toInt(), listOf(text), null, false) }

    /** Confirmación de aceptación con un único toque para deshacerla (vuelve a «observada», sin tocar cobros). */
    fun showAcceptedWithUndo(historyId: String, text: String) = main.post {
        render("Aceptada · estimación", 0xFF62E6A4.toInt(), listOf(text), null, false, undoHistoryId = historyId)
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun render(
        title: String,
        color: Int,
        body: List<String>,
        historyId: String?,
        compact: Boolean,
        metrics: List<MetricTile> = emptyList(),
        details: List<String> = emptyList(),
        emphasizedBody: String? = null,
        undoHistoryId: String? = null,
    ) {
        main.removeCallbacks(hideRunnable)
        hideCard()
        val shownDetails = if (compact) emptyList() else details
        val accessibilitySummary = metrics.map { "${it.label}: ${it.value}" } + shownDetails
        val fallbackBody = body + accessibilitySummary
        lastShownText = (listOf(title) + fallbackBody).joinToString("\n")
        val wc = windowContext()
        if (wc == null) { notifyFallback(title, fallbackBody); return }
        val (ctx, type) = wc
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(12))
            background = GradientDrawable().apply { setColor(0xF20D1410.toInt()); cornerRadius = dp(20).toFloat(); setStroke(dp(2), color) }
            minimumWidth = dp(280)
            contentDescription = "Tarjeta DriverAI"
        }
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(ctx).apply {
            text = title; setTextColor(color); textSize = if (compact) 17f else 19f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fun smallBtn(label: String, desc: String, onClick: () -> Unit) = Button(ctx).apply {
            text = label; contentDescription = desc; textSize = 16f; minWidth = dp(44); minimumWidth = dp(44); minHeight = dp(40); minimumHeight = dp(40)
            setPadding(dp(4), 0, dp(4), 0); setTextColor(Color.WHITE); setBackgroundColor(Color.TRANSPARENT); setOnClickListener { onClick() }
        }
        header.addView(smallBtn(if (compact) "+" else "–", "Cambiar modo compacto") {
            DriverAiApp.graph.scope.launch { DriverAiApp.graph.settingsRepo.update { it.copy(overlayCompact = !compact) } }
            DriverAiApp.graph.pipeline.last.value?.let { showEvaluation(it, !compact) }
        })
        header.addView(smallBtn("×", "Cerrar tarjeta") { hideCard() })
        root.addView(header)
        val visibleMetrics = metrics
        visibleMetrics.chunked(2).forEach { rowMetrics ->
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(5), 0, 0) }
            rowMetrics.forEachIndexed { index, metric ->
                val tileColor = when (metric.color) {
                    OverlayMetricColor.GREEN -> 0xFF14291F.toInt()
                    OverlayMetricColor.RED -> 0xFF301A1C.toInt()
                    0xFFFFC66D.toInt() -> 0xFF2C2517.toInt()
                    else -> 0xFF19221D.toInt()
                }
                val tile = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(9), dp(7), dp(9), dp(7))
                    background = GradientDrawable().apply { setColor(tileColor); cornerRadius = dp(12).toFloat() }
                    contentDescription = "${metric.label}: ${metric.value}"
                }
                tile.addView(TextView(ctx).apply {
                    text = metric.label; setTextColor(0xFFB6C2BB.toInt()); textSize = 9f; maxLines = 1; letterSpacing = 0.04f
                })
                tile.addView(TextView(ctx).apply {
                    text = metric.value; setTextColor(metric.color); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                })
                row.addView(tile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index == 0 && rowMetrics.size > 1) marginEnd = dp(6)
                })
            }
            root.addView(row)
        }
        body.forEach { line ->
            root.addView(TextView(ctx).apply {
                text = line; setTextColor(if (line == emphasizedBody) color else 0xFFECEFF1.toInt())
                textSize = 13f; maxWidth = dp(300); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(5), 0, 0)
            })
        }
        if (!compact) details.forEach { line ->
            root.addView(TextView(ctx).apply {
                text = line; setTextColor(0xFFB6C2BB.toInt()); textSize = 12f; maxWidth = dp(300); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(3), 0, 0)
            })
        }
        if (historyId != null) {
            val actions = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, 0)
            }
            val acceptButton = Button(ctx).apply {
                text = if (compact) "La acepté" else "Confirmar que la acepté"
                isAllCaps = false
                contentDescription = "Confirmar que acepté este viaje. Se agregará como estimación pendiente en Billetera, no como ingreso real."
                textSize = 15f
                minHeight = dp(50); minimumHeight = dp(50)
                setPadding(dp(12), dp(4), dp(12), dp(4))
                setTextColor(0xFF062013.toInt())
                background = GradientDrawable().apply { setColor(0xFF62E6A4.toInt()); cornerRadius = dp(12).toFloat() }
                setOnClickListener {
                    isEnabled = false
                    text = "Guardando…"
                    DriverAiApp.graph.scope.launch {
                        runCatching { DriverAiApp.graph.historyRepo.markTaken(historyId) }
                            .onSuccess { result ->
                                val alreadyAccepted = result == JournalResult.INVALID_TRANSITION &&
                                    DriverAiApp.graph.historyRepo.entries.first().firstOrNull { it.id == historyId }?.tripStatus == TripStatus.ACCEPTED
                                when {
                                    result == JournalResult.UPDATED -> showAcceptedWithUndo(historyId, "Aceptación guardada. La tarifa figura como estimación en Billetera; no es un cobro real.")
                                    // Doble toque: la operación es idempotente, se informa el estado vigente y se ofrece deshacer.
                                    alreadyAccepted -> showAcceptedWithUndo(historyId, "Ya estaba registrada como aceptada. La tarifa sigue como estimación en Billetera.")
                                    result == JournalResult.NOT_FOUND -> showMessage("No se encontró el viaje en el historial; no se guardó la aceptación. Revisá que «Guardar historial» esté activado.")
                                    result == JournalResult.INVALID_TRANSITION -> showMessage("Este viaje ya tiene otra decisión registrada. Revisá Registro antes de volver a marcarlo.")
                                    else -> showMessage("No se pudo guardar la aceptación por un dato inválido. Revisá Registro.")
                                }
                            }
                            .onFailure {
                                showMessage("No se pudo guardar la aceptación. El viaje no quedó confirmado; revisá Registro y reintentá.")
                            }
                    }
                }
            }
            val acceptParams = LinearLayout.LayoutParams(
                if (compact) LinearLayout.LayoutParams.MATCH_PARENT else 0,
                dp(50),
                if (compact) 0f else 1f,
            )
            if (!compact) acceptParams.marginEnd = dp(6)
            actions.addView(acceptButton, acceptParams)
            if (!compact) {
                actions.addView(smallBtn("Corregir", "Abrir DriverAI para corregir datos") {
                    app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.EXTRA_TAB, "evaluar").putExtra(MainActivity.EXTRA_PREFILL, true))
                    hideCard()
                })
            }
            root.addView(actions)
        }
        if (undoHistoryId != null) {
            root.addView(Button(ctx).apply {
                text = "Deshacer"
                isAllCaps = false
                contentDescription = "Deshacer la aceptación registrada en DriverAI"
                textSize = 15f
                minHeight = dp(48); minimumHeight = dp(48)
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0xFFB6C2BB.toInt()) }
                setOnClickListener {
                    isEnabled = false
                    text = "Deshaciendo…"
                    DriverAiApp.graph.scope.launch {
                        val result = runCatching { DriverAiApp.graph.historyRepo.markTaken(undoHistoryId, taken = false) }.getOrNull()
                        showMessage(
                            when (result) {
                                JournalResult.UPDATED -> "Aceptación deshecha. El viaje volvió a «observado» y salió de la estimación de Billetera."
                                JournalResult.INVALID_TRANSITION -> "El viaje ya avanzó (completado, cobrado o cancelado). Corregilo desde Registro."
                                JournalResult.NOT_FOUND -> "No se encontró el viaje en el historial. Revisá Registro."
                                else -> "No se pudo deshacer. Revisá Registro."
                            }
                        )
                    }
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })
        }
        val lp = params(type, "card", dp(80))
        attachDrag(root, wm, lp, "card")
        try {
            wm.addView(root, lp)
            card = root; cardWm = wm; isCardVisible = true
            main.postDelayed(hideRunnable, AUTO_HIDE_MS)
        } catch (e: Exception) {
            notifyFallback(title, fallbackBody)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(v: View, wm: WindowManager, lp: WindowManager.LayoutParams, key: String) {
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        v.setOnTouchListener { view, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = ev.rawX; ty = ev.rawY; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - tx; val dy = ev.rawY - ty
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    lp.x = sx + dx.toInt(); lp.y = sy + dy.toInt()
                    runCatching { wm.updateViewLayout(view, lp) }; true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) prefs.edit().putInt("${key}_x", lp.x).putInt("${key}_y", lp.y).apply() else view.performClick()
                    true
                }
                else -> false
            }
        }
    }

    fun scheduleHide(delayMs: Long) = main.post {
        if (!isCardVisible) return@post
        main.removeCallbacks(hideRunnable); main.postDelayed(hideRunnable, delayMs)
    }

    fun hideCard() {
        val v = card ?: run { isCardVisible = false; return }
        runCatching { cardWm?.removeView(v) }
        card = null; cardWm = null; isCardVisible = false
    }

    fun showReadButton() = main.post {
        if (readBtn != null) return@post
        val wc = windowContext() ?: return@post
        val (ctx, type) = wc
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val b = Button(ctx).apply {
            text = "Leer oferta"; textSize = 15f; setTextColor(0xFF062013.toInt()); contentDescription = "Leer oferta con captura"
            background = GradientDrawable().apply { setColor(0xFF62E6A4.toInt()); cornerRadius = dp(24).toFloat() }
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener {
                // Se ocultan el botón y la tarjeta durante la captura para que no tapen la oferta
                visibility = View.INVISIBLE
                hideCard()
                main.postDelayed({ ScreenCaptureService.instance?.captureOnce(); visibility = View.VISIBLE }, 150)
            }
        }
        val lp = params(type, "read", dp(400))
        attachDrag(b, wm, lp, "read")
        runCatching { wm.addView(b, lp); readBtn = b; readWm = wm }
    }

    fun hideReadButton() = main.post { readBtn?.let { runCatching { readWm?.removeView(it) } }; readBtn = null; readWm = null }

    fun hideAll() = main.post { hideCard(); readBtn?.let { runCatching { readWm?.removeView(it) } }; readBtn = null; readWm = null }

    private fun notifyFallback(title: String, body: List<String>) {
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(app, DriverAiApp.CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(body.firstOrNull())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.joinToString("\n")))
            .setTimeoutAfter(AUTO_HIDE_MS).setOnlyAlertOnce(true).build()
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(7, n) }
    }

    companion object { const val AUTO_HIDE_MS = 25_000L }
}
