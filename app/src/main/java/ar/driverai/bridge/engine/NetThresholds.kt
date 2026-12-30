package ar.driverai.bridge.engine

/**
 * Los mínimos $/km y $/h del conductor se cargan como **bruto** (así estaban definidos).
 * Si hay costos, el veredicto compara el neto contra un mínimo neto derivado:
 * mínimo bruto − costo por km (y, por hora, el costo del recorrido llevado a hora).
 * Así no se cambia en silencio el resultado de quien ya tenía mínimos brutos.
 * Sin costos, se sigue comparando el bruto.
 */
object NetThresholds {
    fun usesNet(settings: DriverSettings): Boolean = settings.effectiveCostPerKm != null

    fun minNetPerKm(settings: DriverSettings): Double? {
        val gross = settings.minGrossPerKm ?: return null
        val cost = settings.effectiveCostPerKm ?: return gross
        val net = gross - cost
        return net.takeIf { it.isFinite() }
    }

    fun minNetPerHour(settings: DriverSettings, totalKm: Double?, totalMin: Double?): Double? {
        val gross = settings.minGrossPerHour ?: return null
        val cost = settings.effectiveCostPerKm ?: return gross
        if (totalKm == null || totalMin == null || totalMin <= 0.0) return null
        val hours = totalMin / 60.0
        val net = gross - cost * (totalKm / hours)
        return net.takeIf { it.isFinite() }
    }
}
