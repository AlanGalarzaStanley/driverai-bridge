package ar.driverai.bridge

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ar.driverai.bridge.intel.PeakAlerts
import ar.driverai.bridge.copilot.CopilotLogRepository
import ar.driverai.bridge.copilot.ShiftAction
import ar.driverai.bridge.copilot.ShiftBriefSource
import ar.driverai.bridge.ui.MainActivity
import kotlinx.coroutines.flow.combine
import ar.driverai.bridge.copilot.AlertGate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import android.os.Build
import androidx.datastore.preferences.preferencesDataStore
import ar.driverai.bridge.backend.DriverAiApi
import ar.driverai.bridge.backend.LocalWeatherRepository
import ar.driverai.bridge.backend.StrategicRepository
import ar.driverai.bridge.backend.ShiftBriefingRepository
import ar.driverai.bridge.capture.OfferPipeline
import ar.driverai.bridge.data.DataIntegrity
import ar.driverai.bridge.data.HistoryRepository
import ar.driverai.bridge.data.MoneyLedgerRepository
import ar.driverai.bridge.data.SettingsRepository
import ar.driverai.bridge.data.VehicleRecordsRepository
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.intel.IntelRepository
import ar.driverai.bridge.intel.RadarController
import ar.driverai.bridge.overlay.OverlayManager
import ar.driverai.bridge.voice.TtsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

val Context.driverStore by preferencesDataStore(name = "driverai")

class DriverAiApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        graph = AppGraph(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_CAPTURE, "Lectura de pantalla", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_RESULT, "Resultado de ofertas", NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(CH_RADAR, "Avisos de picos del radar", NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(CH_SHIFT, "Turno activo", NotificationManager.IMPORTANCE_LOW))
        }
    }

    companion object {
        const val CH_CAPTURE = "capture"
        const val CH_RESULT = "result"
        const val CH_RADAR = "radar"
        const val CH_SHIFT = "shift"
        lateinit var instance: DriverAiApp
            private set
        val graph: AppGraph get() = instance.graph
    }
}

class AppGraph(val app: DriverAiApp) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settingsRepo = SettingsRepository(app.driverStore)
    val historyRepo = HistoryRepository(app.driverStore)
    val walletRepo = MoneyLedgerRepository(app.driverStore)
    val vehicleRepo = VehicleRecordsRepository(app.driverStore)
    val api = DriverAiApi(BuildConfig.BACKEND_BASE_URL, installId = { installId })
    /** Identificador anónimo y aleatorio de esta instalación: solo sirve para los límites diarios del servidor (copiloto, reporte, posición). */
    val installId: String by lazy {
        val prefs = app.getSharedPreferences("driverai_install", android.content.Context.MODE_PRIVATE)
        prefs.getString("id", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }
    }
    val remoteCopilot = ar.driverai.bridge.copilot.RemoteCopilotClient(BuildConfig.BACKEND_BASE_URL, installId = { installId })
    val strategic = StrategicRepository(api)
    val weather = LocalWeatherRepository()
    val shiftBriefing = ShiftBriefingRepository(app.driverStore)
    val settings: StateFlow<DriverSettings> = settingsRepo.settings.stateIn(
        scope, SharingStarted.Eagerly, ar.driverai.bridge.engine.EstimatedOperatingCosts.freshDefaults(),
    )
    val wearProfile = vehicleRepo.wearProfile.stateIn(scope, SharingStarted.Eagerly, ar.driverai.bridge.data.WearProfile())
    val odometerEntries = vehicleRepo.odometerEntries.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Si hay costos reales de desgaste en Vehículo, reemplazan el costo por km estimado de Ajustes. El combustible no se toca. */
    fun settingsForEvaluation(): DriverSettings {
        val s = settings.value
        val wear = ar.driverai.bridge.data.VehicleWear.realPerKm(wearProfile.value, odometerEntries.value) ?: return s
        return s.copy(costPerKm = wear, operatingCostsAreEstimates = false)
    }
    val tts: TtsManager by lazy { TtsManager(app) }
    val intelRepo = IntelRepository(app.driverStore)
    /** Fixtures deportivos: clave de prueba solo en build privada; en release requiere clave propia. */
    val radar = RadarController(
        scope = scope,
        repo = intelRepo,
        settings = settings,
        history = historyRepo.entries,
        weather = weather.state,
        sportsAllowed = { s -> BuildConfig.DEBUG || !s.sportsApiKey.isNullOrBlank() },
    )
    val overlay = OverlayManager(app)
    val pipeline = OfferPipeline(this)
    /** Última dinámica visible en el mapa de la app de viajes (solo números, en memoria, vence en minutos). */
    val visibleSurge = kotlinx.coroutines.flow.MutableStateFlow<ar.driverai.bridge.copilot.VisibleSurge?>(null)

    private var peakBudget = PeakAlerts.Budget()
    val copilotLog = CopilotLogRepository(app.driverStore)
    private var lastLoggedKey: String? = null
    private var lastLoggedAt = 0L
    /** Último aviso por destino (AlertGate): evita repetir notificación y voz si la recomendación oscila. */
    private val alertedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var alertsSeeded = false

    init {
        // Primero y antes de cualquier escritura: respalda los datos que no se pueden leer para que nada los pise.
        scope.launch {
            val report = runCatching { DataIntegrity.run(app.driverStore) }.getOrNull()
            if (report != null && report.damagedKeys.isNotEmpty()) notifyDamagedData(report.damagedKeys.size)
        }
        // Notificación fija del turno: un toque abre el dictado, sin pasar por Preguntar.
        scope.launch {
            historyRepo.shiftStart.collect { start ->
                if (start != null) notifyVoiceAsk() else cancelVoiceAsk()
            }
        }
        // Aviso de picos: se calcula en el teléfono con el pronóstico local; no envía nada a ningún servidor.
        scope.launch {
            combine(radar.forecast, settings, historyRepo.shiftStart) { f, s, shift -> Triple(f, s, shift) }.collect { (f, s, shift) ->
                if (f == null) return@collect
                val now = System.currentTimeMillis()
                val city = ar.driverai.bridge.intel.Cities.byId(s.cityId)
                val zoneId = s.currentZone ?: s.homeZone
                val alert = PeakAlerts.due(
                    f, now, peakBudget,
                    PeakAlerts.Context(
                        silenced = !s.peakAlerts,
                        offerOnScreen = overlay.isCardVisible,
                        driverZoneId = zoneId,
                        city = city,
                    ),
                ) ?: return@collect
                peakBudget = PeakAlerts.record(peakBudget, alert, now)
                notifyPeak(alert.text(now))
                if (s.voiceEnabled && shift != null) tts.speak(alert.text(now), s.voiceVolume)
            }
        }
        // Copiloto de turno en segundo plano: registra cada cambio de recomendación y avisa cuando hay que moverse
        // o salir hacia un pico. Todo se calcula en el teléfono; no se envía nada.
        scope.launch {
            // Reloj propio de 1 min: la notificación y la pantalla cruzan los umbrales (seco, hora de salida) a la par.
            val minuteTicker = kotlinx.coroutines.flow.flow { while (true) { emit(System.currentTimeMillis() / 60_000L); kotlinx.coroutines.delay(60_000L) } }
            val forecastFlow = combine(radar.dayForecast, radar.forecast) { d, f -> d ?: f }.distinctUntilChanged()
            combine(forecastFlow, settings, historyRepo.entries, historyRepo.shiftStart, visibleSurge) { fc, s, e, sh, surge ->
                CopilotInputs(fc, s, e, sh, surge)
            }.combine(minuteTicker) { inputs, _ -> inputs }
                .conflate()
                .map { i ->
                    val now = System.currentTimeMillis()
                    val fc = i.forecast ?: return@map null
                    if (i.shiftStart == null) return@map null
                    now to ShiftBriefSource.build(fc, i.settings, i.entries, i.shiftStart, now, { ar.driverai.bridge.ui.formatHomeTime(it) }, i.surge)
                }
                .flowOn(Dispatchers.Default)
                .collect { pair ->
                    if (pair == null) { lastLoggedKey = null; return@collect }
                    val (now, brief) = pair
                    val s = settings.value
                    val m = brief.move
                    if (m.key != lastLoggedKey || now - lastLoggedAt >= CopilotLogRepository.SAME_KEY_REFRESH_MS) {
                        lastLoggedKey = m.key; lastLoggedAt = now
                        try { copilotLog.record(brief, now) } catch (c: kotlinx.coroutines.CancellationException) { throw c } catch (_: Exception) {}
                    }
                    if (!alertsSeeded) {
                        alertsSeeded = true
                        // Tras reiniciar el proceso, no repetir lo que ya se avisó en los últimos minutos.
                        runCatching { copilotLog.entries.first() }.getOrNull().orEmpty()
                            .filter { it.action == ShiftAction.MOVERSE.name && now - it.at < AlertGate.COOLDOWN_MS }
                            .forEach { e -> alertedAt[e.targetZoneId ?: e.key] = e.at }
                    }
                    val alert = AlertGate.alertFor(m, now) ?: return@collect
                    if (!s.peakAlerts || !AlertGate.shouldAlert(alert, now, alertedAt)) return@collect
                    alertedAt[AlertGate.slotOf(alert)] = now
                    notifyCopilot(alert.text)
                    if (s.voiceEnabled) tts.speak(alert.speak, s.voiceVolume)
                }
        }
    }

    private data class CopilotInputs(
        val forecast: ar.driverai.bridge.intel.RadarForecast?,
        val settings: DriverSettings,
        val entries: List<ar.driverai.bridge.data.HistoryEntry>,
        val shiftStart: Long?,
        val surge: ar.driverai.bridge.copilot.VisibleSurge?,
    )

    private fun notifyVoiceAsk() {
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        val ask = PendingIntent.getActivity(
            app, ar.driverai.bridge.voice.VoiceAskNotice.NOTIFICATION_ID,
            Intent(app, ar.driverai.bridge.voice.VoiceAskActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(app, DriverAiApp.CH_SHIFT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(ar.driverai.bridge.voice.VoiceAskNotice.TITLE)
            .setContentText(ar.driverai.bridge.voice.VoiceAskNotice.TEXT)
            .setContentIntent(ask)
            .addAction(0, ar.driverai.bridge.voice.VoiceAskNotice.ACTION_LABEL, ask)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ar.driverai.bridge.voice.VoiceAskNotice.NOTIFICATION_ID, n) }
    }

    private fun cancelVoiceAsk() {
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(ar.driverai.bridge.voice.VoiceAskNotice.NOTIFICATION_ID) }
    }

    private fun notifyPeak(text: String) {
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            app, 31,
            Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "radar").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(app, DriverAiApp.CH_RADAR)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("DriverAI · Radar").setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(45 * 60_000L).build()
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(31, n) }
    }

    private fun notifyCopilot(text: String) {
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            app, 32,
            Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "radar").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(app, DriverAiApp.CH_RADAR)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("DriverAI · Copiloto").setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(30 * 60_000L).build()
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(32, n) }
    }

    private fun notifyDamagedData(count: Int) {
        val nm = androidx.core.app.NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        val text = if (count == 1) "Un registro guardado no se pudo leer. Guardé una copia aparte para no perderlo."
            else "$count registros guardados no se pudieron leer. Guardé una copia aparte para no perderlos."
        val n = androidx.core.app.NotificationCompat.Builder(app, DriverAiApp.CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Datos dañados detectados")
            .setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .build()
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(8, n) }
    }
}
