package ar.driverai.bridge.copilot

import ar.driverai.bridge.AppGraph
import ar.driverai.bridge.data.MoneyLedgerRepository
import ar.driverai.bridge.data.MoneyTime
import ar.driverai.bridge.data.ShiftCalculator
import ar.driverai.bridge.data.VehicleRecordsRepository
import ar.driverai.bridge.insights.Insights
import kotlinx.coroutines.flow.first

/** Arma el contexto local y responde por reglas. No espera red. */
object CopilotAsk {
    suspend fun localAnswer(g: AppGraph, query: String, now: Long = System.currentTimeMillis()): String {
        val settings = g.settings.value
        val history = g.historyRepo.entries.first()
        val shiftStart = g.historyRepo.shiftStart.first()
        val moneyEntries = g.walletRepo.entries.first()
        val odometer = g.vehicleRepo.odometerEntries.first()
        val today = MoneyTime.today(now)
        val workdayStart = MoneyTime.workdayStart(shiftStart, now)
        val ctx = CopilotContext(
            lastEvaluation = g.pipeline.last.value?.evaluation,
            shift = shiftStart?.let { ShiftCalculator.compute(history, it, now) },
            strategic = g.strategic.state.value,
            settings = settings,
            now = now,
            moneyToday = MoneyLedgerRepository.summarizeRange(moneyEntries, workdayStart, today.plusDays(1)),
            odometerTodayKm = VehicleRecordsRepository.entryForDay(odometer, today)?.drivenKm,
            radar = g.radar.forecast.value,
            bestHours = Insights.bestHours(history, MoneyTime.ZONE)
                .mapNotNull { (h, b) -> b.avgGrossPerHour?.let { Triple(h, it, b.offers) } },
        )
        return CopilotEngine.answer(query, ctx)
    }
}
