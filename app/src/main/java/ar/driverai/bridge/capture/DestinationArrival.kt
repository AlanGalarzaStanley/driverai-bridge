package ar.driverai.bridge.capture

/** Devuelve la hora de llegada solo si ambos tramos fueron leídos y son válidos. */
internal fun estimateDestinationArrivalAt(now: Long, pickupMinutes: Double?, tripMinutes: Double?): Long? {
    val pickup = pickupMinutes ?: return null
    val trip = tripMinutes ?: return null
    if (!pickup.isFinite() || !trip.isFinite() || pickup < 0.0 || trip < 0.0) return null
    val totalMinutes = pickup + trip
    if (!totalMinutes.isFinite() || totalMinutes > Long.MAX_VALUE / 60_000.0) return null
    val deltaMillis = (totalMinutes * 60_000.0).toLong()
    if (now > Long.MAX_VALUE - deltaMillis) return null
    return now + deltaMillis
}
