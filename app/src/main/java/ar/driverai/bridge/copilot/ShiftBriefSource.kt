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
        // Solo la zona que el conductor eligió y que no esté vencida. La zona de casa no es ubicación actual.
        val zoneId = currentZoneId(settings, now)
        return ShiftCopilot.build(
            forecast = forecast, city = city, currentZoneId = zoneId, now = now,
            costPerKm = settings.effectiveCostPerKm, referenceGrossPerHour = settings.minGrossPerHour,
            pulse = OfferPulseCalc.pulse(entries, now, shiftStart, zoneId, surge, settings.currentZoneSetAt),
            learning = OfferPulseCalc.learning(entries, now, tz),
            fmt = fmt,
        )
    }

    /** Una zona elegida hace más de este plazo se considera vencida: hay que volver a confirmarla. */
    const val ZONE_TTL_MS = 4 * 60 * 60_000L

    fun currentZoneId(settings: DriverSettings, now: Long): String? {
        val name = settings.currentZone ?: return null
        val setAt = settings.currentZoneSetAt
        if (setAt != null && now - setAt > ZONE_TTL_MS) return null
        return Cities.byId(settings.cityId).zoneByName(name)?.id
    }
}
