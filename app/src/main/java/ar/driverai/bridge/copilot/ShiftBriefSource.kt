package ar.driverai.bridge.copilot

import ar.driverai.bridge.data.HistoryEntry
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.RadarForecast
import java.time.ZoneId

/** Arma el brief con los mismos insumos en la UI y en el aviso en segundo plano, para que nunca digan cosas distintas. */
object ShiftBriefSource {
    fun build(
        forecast: RadarForecast,
        settings: DriverSettings,
        entries: List<HistoryEntry>,
        shiftStart: Long?,
        now: Long,
        fmt: (Long) -> String,
        surge: VisibleSurge? = null,
    ): ShiftBrief {
        val city = Cities.byId(settings.cityId)
        val tz = runCatching { ZoneId.of(city.timeZone) }.getOrDefault(ZoneId.of("America/Argentina/Buenos_Aires"))
        val zoneId = city.zoneByName(settings.currentZone ?: settings.homeZone)?.id
        return ShiftCopilot.build(
            forecast = forecast, city = city, currentZoneId = zoneId, now = now,
            costPerKm = settings.effectiveCostPerKm, referenceGrossPerHour = settings.minGrossPerHour,
            pulse = OfferPulseCalc.pulse(entries, now, shiftStart, zoneId, surge),
            learning = OfferPulseCalc.learning(entries, now, tz),
            fmt = fmt,
        )
    }
}
