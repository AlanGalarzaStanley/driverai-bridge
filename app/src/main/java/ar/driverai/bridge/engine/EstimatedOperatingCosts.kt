package ar.driverai.bridge.engine

/**
 * Estimados iniciales de consumo, precio de combustible y desgaste.
 *
 * No son precios oficiales ni de un surtidor concreto. Sirven para que el neto se pueda
 * calcular desde el primer día; el chofer los ajusta en Ajustes. Referencia redondeada
 * de AMBA a fines de diciembre 2026 (promedios públicos de nafta súper y GNC), marcada
 * siempre como estimación.
 *
 * El desgaste estimado usa la misma regla que [QuickThresholds]: el combustible suele
 * ser cerca de un tercio del costo variable, así que el costo propio ronda el doble
 * del combustible por km.
 */
object EstimatedOperatingCosts {
    const val NAFTA_LITERS_PER_100KM = 10.0
    const val NAFTA_PRICE_ARS = 2_200.0
    const val GNC_M3_PER_100KM = 10.0
    const val GNC_PRICE_ARS = 850.0

    fun consumptionPer100Km(kind: FuelKind): Double = when (kind) {
        FuelKind.NAFTA -> NAFTA_LITERS_PER_100KM
        FuelKind.GNC -> GNC_M3_PER_100KM
    }

    fun pricePerUnit(kind: FuelKind): Double = when (kind) {
        FuelKind.NAFTA -> NAFTA_PRICE_ARS
        FuelKind.GNC -> GNC_PRICE_ARS
    }

    fun fuelCostPerKm(kind: FuelKind): Double = consumptionPer100Km(kind) * pricePerUnit(kind) / 100.0

    fun wearCostPerKm(kind: FuelKind): Double = fuelCostPerKm(kind) * (QuickThresholds.FUEL_MULTIPLIER - 1.0)

    fun applyTo(settings: DriverSettings, nowMillis: Long, kind: FuelKind = settings.fuelKind): DriverSettings =
        settings.copy(
            fuelKind = kind,
            fuelLitersPer100Km = consumptionPer100Km(kind),
            fuelPricePerLiter = pricePerUnit(kind),
            fuelPriceUpdatedAt = nowMillis,
            costPerKm = wearCostPerKm(kind),
            operatingCostsAreEstimates = true,
        )

    /** Primera instalación: todavía no hay ajustes guardados. */
    fun freshDefaults(nowMillis: Long = System.currentTimeMillis()): DriverSettings =
        applyTo(DriverSettings(), nowMillis, FuelKind.NAFTA)

    fun needsEstimateFill(settings: DriverSettings): Boolean =
        settings.fuelLitersPer100Km == null && settings.fuelPricePerLiter == null && settings.costPerKm == null
}
