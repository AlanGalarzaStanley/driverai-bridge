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
import android.widget.ScrollView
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

    /** Manrope empaquetada; si no carga, cae a la del sistema en negrita. */
    private fun font(id: Int): Typeface? = fonts.getOrPut(id) {
        runCatching { androidx.core.content.res.ResourcesCompat.getFont(app, id) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    }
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
        val amber = OverlayMetricColor.AMBER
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
            MetricTile("$/h", m.grossPerHour?.let { Fmt.ars(it) + "/h" } ?: "—", OverlayMetricColor.forThreshold(m.grossPerHour, settings.minGrossPerHour, higherIsBetter = true)),
            MetricTile("$/km", m.grossPerKm?.let { Fmt.ars(it) + "/km" } ?: "—", OverlayMetricColor.forThreshold(m.grossPerKm, settings.minGrossPerKm, higherIsBetter = true)),
        ) + listOfNotNull(
            m.netPerHour?.let {
                MetricTile(
                    "Neto/h",
                    Fmt.ars(it) + "/h neto",
                    OverlayMetricColor.forThreshold(it, ar.driverai.bridge.engine.NetThresholds.minNetPerHour(settings, m.totalKm, m.totalMin), higherIsBetter = true),
                )
            },
            m.netPerKm?.let {
                MetricTile(
                    "Neto/km",
                    Fmt.ars(it) + "/km neto",
                    OverlayMetricColor.forThreshold(it, ar.driverai.bridge.engine.NetThresholds.minNetPerKm(settings), higherIsBetter = true),
                )
            },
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
                MetricTile("Recogida", value, tileColor)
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
        val costBreakdown = if (m.fuelCost != null || m.wearCost != null) {
            listOfNotNull(
                m.fuelCost?.let { "Combustible est.: ${Fmt.ars(it)}" },
                m.wearCost?.let { "Desgaste est.: ${Fmt.ars(it)}" },
            ).joinToString(" · ")
        } else null
        val grossNote = when {
            m.variableCost == null -> "Bruto: no descuenta combustible ni desgaste."
            settings.operatingCostsAreEstimates -> "Neto con costos estimados: ajustalos en Ajustes."
            else -> "Neto: descuenta combustible y desgaste estimados."
        }
        val pickupLine = listOfNotNull(
            pickupKm?.let { "Hasta pasajero: ${if (rawPickupKm == null) "≈" else ""}${Fmt.num(it)} km" },
            pickupMin?.let { "Recogida: ${if (rawPickupMin == null) "≈" else ""}${Fmt.num(it, 0)} min" },
        ).joinToString(" · ").takeIf { it.isNotBlank() }
        // Recogida primero: en pantallas bajas el detalle se recorta y el test busca «Hasta pasajero».
        val details = listOfNotNull(pickupLine, totalLine, profitLine, costBreakdown, ratingLine, extraLine, alternativeLine, grossNote, "Lectura: $src${rec.platform?.let { " · ${it.label}" } ?: ""}.")
        val actionHistoryId = rec.historyId.takeIf { settings.historyEnabled }
        val historyDisabledNote = if (settings.historyEnabled) null else "Activá «Guardar historial» para anotar la oferta y verla en Plata."
        // Misma gramática que en Ahora: veredicto, número, un motivo, una acción.
        val decisive = ar.driverai.bridge.ui.OfferCopy.decisiveLine(e, settings)
        val body = listOfNotNull(decisive, destinationLine, historyDisabledNote)
        val fareText = m.fare?.let { Fmt.ars(it) } ?: "sin tarifa"
        val title = "${e.verdict.label} · $fareText"
        val heroText = ar.driverai.bridge.ui.OfferCopy.heroNumber(e)
        render(title, color, body, actionHistoryId, compact, metricTiles, details, decisive,
            verdictWord = e.verdict.label, fareText = fareText, appChip = rec.platform?.label,
            heroText = heroText)
    }

    fun showMessage(text: String) = main.post { render("DriverAI", ACCENT, listOf(text), null, false) }

    /** Confirmación de aceptación con un único toque para deshacerla (vuelve a «observada», sin tocar cobros). */
    fun showAcceptedWithUndo(historyId: String, text: String) = main.post {
        render("Anotada · por cobrar", ACCENT, listOf(text), null, false, undoHistoryId = historyId)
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
        verdictWord: String? = null,
        fareText: String? = null,
        appChip: String? = null,
        heroText: String? = null,
    ) {
        main.removeCallbacks(hideRunnable)
        hideCard()
        val shownDetails = if (compact) emptyList() else details
        val accessibilitySummary = metrics.map { "${it.label}: ${it.value}" } + shownDetails
        val fallbackBody = listOfNotNull(heroText) + body + accessibilitySummary
        lastShownText = (listOf(title) + fallbackBody).joinToString("\n")
        val hideAfter = OverlayHidePolicy.hideDelayMs(isOfferEvaluation = verdictWord != null)
        val wc = windowContext()
        if (wc == null) { notifyFallback(title, fallbackBody, hideAfter); return }
        val (ctx, type) = wc
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val maxCardPx = (ctx.resources.displayMetrics.heightPixels * OverlayCardStyle.CARD_MAX_HEIGHT_FRACTION).toInt()
        val root = HeightCapLayout(ctx, maxCardPx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(14), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(OverlayCardStyle.CARD_TOP, OverlayCardStyle.CARD_BOTTOM),
            ).apply { cornerRadius = dp(24).toFloat(); setStroke(dp(3), color) }
            minimumWidth = dp(OverlayCardStyle.CARD_MIN_WIDTH_DP)
            contentDescription = "Tarjeta de oferta"
        }
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (verdictWord != null) {
            header.addView(TextView(ctx).apply {
                text = verdictWord
                contentDescription = title
                // REVISAR no va relleno: el ámbar de marca queda solo para acciones como «La acepté».
                val revisar = verdictWord == "REVISAR"
                setTextColor(if (revisar) OverlayCardStyle.REVISAR else OverlayCardStyle.ON_VERDICT)
                val verdictSp = if (compact) OverlayCardStyle.VERDICT_COMPACT_SP else OverlayCardStyle.VERDICT_SP
                setTextSize(TypedValue.COMPLEX_UNIT_SP, verdictSp)
                // En pantallas angostas «NO CONVIENE» no puede quedar cortado en «NO».
                setAutoSizeTextTypeUniformWithConfiguration(
                    OverlayCardStyle.VERDICT_MIN_SP.toInt(),
                    verdictSp.toInt(),
                    1,
                    TypedValue.COMPLEX_UNIT_SP,
                )
                typeface = font(R.font.manrope_extrabold); maxLines = 1
                setPadding(dp(12), dp(6), dp(12), dp(6)); letterSpacing = 0.04f
                background = GradientDrawable().apply {
                    cornerRadius = dp(50).toFloat()
                    if (revisar) {
                        setColor(OverlayCardStyle.REVISAR_FILL)
                        setStroke(dp(2), OverlayCardStyle.REVISAR)
                    } else {
                        setColor(color)
                    }
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            header.addView(TextView(ctx).apply {
                text = title; setTextColor(color)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 18f else 20f)
                typeface = font(R.font.manrope_extrabold); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        fun smallBtn(label: String, desc: String, onClick: () -> Unit) = Button(ctx).apply {
            text = label; contentDescription = desc
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            minWidth = dp(OverlayCardStyle.TOUCH_DP); minimumWidth = dp(OverlayCardStyle.TOUCH_DP)
            minHeight = dp(OverlayCardStyle.TOUCH_DP); minimumHeight = dp(OverlayCardStyle.TOUCH_DP)
            setPadding(dp(4), 0, dp(4), 0); isAllCaps = false; typeface = font(R.font.manrope_bold)
            setTextColor(OverlayCardStyle.TEXT); setBackgroundColor(Color.TRANSPARENT); setOnClickListener { onClick() }
        }
        header.addView(smallBtn(if (compact) "+" else "–", "Cambiar modo compacto") {
            DriverAiApp.graph.scope.launch { DriverAiApp.graph.settingsRepo.update { it.copy(overlayCompact = !compact) } }
            DriverAiApp.graph.pipeline.last.value?.let { showEvaluation(it, !compact) }
        })
        header.addView(smallBtn("×", "Cerrar tarjeta") { hideCard() })
        root.addView(header)
        val bodyCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        if (!fareText.isNullOrBlank()) {
            bodyCol.addView(TextView(ctx).apply {
                text = fareText
                setTextColor(OverlayCardStyle.TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) OverlayCardStyle.FARE_COMPACT_SP else OverlayCardStyle.FARE_SP)
                typeface = font(R.font.manrope_bold)
                fontFeatureSettings = "tnum"
                maxLines = 1
                setPadding(0, dp(6), 0, 0)
                contentDescription = "Tarifa $fareText"
            })
        }
        if (heroText != null) {
            bodyCol.addView(TextView(ctx).apply {
                text = heroText
                setTextColor(OverlayCardStyle.TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) OverlayCardStyle.HERO_COMPACT_SP else OverlayCardStyle.HERO_SP)
                typeface = font(R.font.manrope_extrabold)
                fontFeatureSettings = "tnum"
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
                contentDescription = heroText
            })
        }
        // El héroe ya muestra $/h o $/km. Solo la recogida queda como tesela, y solo si hay límite.
        metrics.filter { it.label == "Recogida" }.forEach { metric ->
            val tile = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11), dp(8), dp(11), dp(8))
                background = GradientDrawable().apply {
                    setColor(OverlayCardStyle.TILE); cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (metric.color != OverlayMetricColor.NEUTRAL) metric.color else 0x1FFFFFFF)
                }
                contentDescription = "${metric.label}: ${metric.value}"
            }
            tile.addView(TextView(ctx).apply {
                text = metric.label; setTextColor(OverlayCardStyle.TEXT2)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayCardStyle.LABEL_SP)
                maxLines = 1; typeface = font(R.font.manrope_semibold)
            })
            tile.addView(TextView(ctx).apply {
                text = metric.value; setTextColor(metric.color)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayCardStyle.METRIC_VALUE_SP)
                typeface = font(R.font.manrope_extrabold); fontFeatureSettings = "tnum"; maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            bodyCol.addView(tile, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            })
        }
        body.forEach { line ->
            bodyCol.addView(TextView(ctx).apply {
                text = line; setTextColor(OverlayCardStyle.TEXT)
                typeface = font(if (line == emphasizedBody) R.font.manrope_bold else R.font.manrope_medium)
                setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    if (line == emphasizedBody) OverlayCardStyle.DECISIVE_SP else OverlayCardStyle.BODY_SP,
                )
                maxWidth = dp(OverlayCardStyle.BODY_MAX_WIDTH_DP); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(6), 0, 0)
            })
        }
        if (!compact) details.forEach { line ->
            bodyCol.addView(TextView(ctx).apply {
                text = line; setTextColor(OverlayCardStyle.TEXT2)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayCardStyle.DETAIL_SP)
                typeface = font(R.font.manrope_medium); maxWidth = dp(OverlayCardStyle.BODY_MAX_WIDTH_DP); maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            })
        }
        root.addView(ScrollView(ctx).apply {
            isFillViewport = false
            addView(bodyCol)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (historyId != null) {
            val actions = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            }
            val acceptButton = Button(ctx).apply {
                text = "La acepté"
                isAllCaps = false
                contentDescription = "Confirmar que acepté este viaje. Queda en Plata como por cobrar, no como cobrado."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayCardStyle.BUTTON_SP)
                minHeight = dp(OverlayCardStyle.ACTION_DP); minimumHeight = dp(OverlayCardStyle.ACTION_DP)
                setPadding(dp(12), dp(4), dp(12), dp(4))
                setTextColor(OverlayCardStyle.ON_ACCENT); typeface = font(R.font.manrope_extrabold)
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(OverlayCardStyle.ACCENT_HI, ACCENT)).apply { cornerRadius = dp(14).toFloat() }
                setOnClickListener {
                    isEnabled = false
                    text = "Guardando…"
                    DriverAiApp.graph.scope.launch {
                        runCatching { DriverAiApp.graph.historyRepo.markTaken(historyId) }
                            .onSuccess { result ->
                                val alreadyAccepted = result == JournalResult.INVALID_TRANSITION &&
                                    DriverAiApp.graph.historyRepo.entries.first().firstOrNull { it.id == historyId }?.tripStatus == TripStatus.ACCEPTED
                                when {
                                    result == JournalResult.UPDATED -> showAcceptedWithUndo(historyId, "Anotado como por cobrar. Cuando cobres, marcalo en Plata.")
                                    // Doble toque: la operación es idempotente, se informa el estado vigente y se ofrece deshacer.
                                    alreadyAccepted -> showAcceptedWithUndo(historyId, "Ya estaba anotado. Revisalo en Historial.")
                                    result == JournalResult.NOT_FOUND -> showMessage("No encontré la oferta en el historial; no se anotó. Revisá que «Guardar historial» esté activado.")
                                    result == JournalResult.INVALID_TRANSITION -> showMessage("Esta oferta ya tiene otra decisión anotada. Revisala en Historial.")
                                    else -> showMessage("No se pudo anotar por un dato inválido. Revisalo en Historial.")
                                }
                            }
                            .onFailure {
                                showMessage("No se pudo anotar. Revisá Historial y probá de nuevo.")
                            }
                    }
                }
            }
            val acceptParams = LinearLayout.LayoutParams(
                if (compact) LinearLayout.LayoutParams.MATCH_PARENT else 0,
                dp(OverlayCardStyle.ACTION_DP),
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
        if (appChip != null) {
            root.addView(TextView(ctx).apply {
                text = "Leída de $appChip · vos decidís en la app"
                setTextColor(OverlayCardStyle.TEXT2)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayCardStyle.LABEL_SP)
                maxLines = 1; typeface = font(R.font.manrope_semibold)
                setPadding(0, dp(6), 0, 0)
            })
        }
        if (undoHistoryId != null) {
            root.addView(Button(ctx).apply {
                text = "Deshacer"
                isAllCaps = false
                contentDescription = "Deshacer la aceptación registrada en DriverAI"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayCardStyle.BUTTON_SP)
                minHeight = dp(OverlayCardStyle.ACTION_DP); minimumHeight = dp(OverlayCardStyle.ACTION_DP)
                setTextColor(OverlayCardStyle.TEXT)
                background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(12).toFloat(); setStroke(dp(1), OverlayCardStyle.TEXT2) }
                setOnClickListener {
                    isEnabled = false
                    text = "Deshaciendo…"
                    DriverAiApp.graph.scope.launch {
                        val result = runCatching { DriverAiApp.graph.historyRepo.markTaken(undoHistoryId, taken = false) }.getOrNull()
                        showMessage(
                            when (result) {
                                JournalResult.UPDATED -> "Listo, deshecho. Ya no figura como por cobrar."
                                JournalResult.INVALID_TRANSITION -> "El viaje ya avanzó (completado, cobrado o cancelado). Corregilo desde Historial."
                                JournalResult.NOT_FOUND -> "No encontré la oferta en el historial. Revisá Historial."
                                else -> "No se pudo deshacer. Revisá Historial."
                            }
                        )
                    }
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(OverlayCardStyle.ACTION_DP)).apply { topMargin = dp(6) })
        }
        val lp = params(type, "card", dp(80))
        attachDrag(root, wm, lp, "card")
        try {
            wm.addView(root, lp)
            card = root; cardWm = wm; isCardVisible = true
            main.postDelayed(hideRunnable, hideAfter)
        } catch (e: Exception) {
            notifyFallback(title, fallbackBody, hideAfter)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(v: View, wm: WindowManager, lp: WindowManager.LayoutParams, key: String) {
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        v.setOnTouchListener { view, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = ev.rawX; ty = ev.rawY; moved = false; false }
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
            text = "Leer oferta"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayCardStyle.BUTTON_SP)
            setTextColor(OverlayCardStyle.ON_ACCENT); contentDescription = "Leer oferta con captura"
            minHeight = dp(OverlayCardStyle.TOUCH_DP); minimumHeight = dp(OverlayCardStyle.TOUCH_DP)
            background = GradientDrawable().apply { setColor(ACCENT); cornerRadius = dp(24).toFloat() }
            setPadding(dp(16), dp(10), dp(16), dp(10))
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

    private fun notifyFallback(title: String, body: List<String>, hideAfterMs: Long = OverlayHidePolicy.MESSAGE_MS) {
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(app, DriverAiApp.CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(body.firstOrNull())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.joinToString("\n")))
            .setTimeoutAfter(hideAfterMs).setOnlyAlertOnce(true).build()
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(7, n) }
    }

    /**
     * Tope de alto: la tarjeta no puede tapar el botón de aceptar.
     * El detalle va en un ScrollView que recibe solo el alto que queda entre encabezado y botones.
     */
    private class HeightCapLayout(context: Context, private val maxPx: Int) : LinearLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val widthSize = MeasureSpec.getSize(widthMeasureSpec)
            var used = paddingTop + paddingBottom
            var scroll: ScrollView? = null
            val childWidth = MeasureSpec.makeMeasureSpec(
                (widthSize - paddingLeft - paddingRight).coerceAtLeast(0),
                MeasureSpec.EXACTLY,
            )
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child is ScrollView) {
                    scroll = child
                    continue
                }
                child.measure(childWidth, MeasureSpec.makeMeasureSpec(maxPx, MeasureSpec.AT_MOST))
                used += child.measuredHeight
            }
            val remain = (maxPx - used).coerceAtLeast(1)
            scroll?.measure(childWidth, MeasureSpec.makeMeasureSpec(remain, MeasureSpec.AT_MOST))
            val height = (used + (scroll?.measuredHeight ?: 0)).coerceAtMost(maxPx)
            setMeasuredDimension(widthSize.coerceAtLeast(suggestedMinimumWidth), height)
        }
    }

    companion object {
        const val AUTO_HIDE_MS = OverlayHidePolicy.MESSAGE_MS
        /** Acento de acción (ámbar de marca): nunca verde ni el ámbar de REVISAR. */
        val ACCENT: Int = OverlayCardStyle.ACCENT
        private val fonts = HashMap<Int, Typeface?>()
    }
}
