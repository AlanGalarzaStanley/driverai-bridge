package ar.driverai.bridge.data

/** Un ítem de desgaste o gasto periódico. El costo lo carga el conductor; nunca se inventa un precio. */
data class WearItem(val id: String, val label: String, val costArs: Double?, val everyKm: Int?, val everyMonths: Int?)

data class WearEstimate(val monthlyArs: Double, val annualArs: Double, val perKmArs: Double?, val missingCosts: List<String>)

/** Reserva sugerida para arreglos y gastos periódicos. Es una estimación: no incluye imprevistos. */
object VehicleWear {
    /** Intervalos genéricos de referencia; el conductor debe ajustarlos al manual de su auto. Sin precios. */
    val referenceItems: List<WearItem> = listOf(
        WearItem("aceite", "Aceite y filtro", null, 10_000, 12),
        WearItem("cubiertas", "Cubiertas", null, 40_000, null),
        WearItem("frenos", "Pastillas y discos", null, 30_000, null),
        WearItem("bateria", "Batería", null, null, 48),
        WearItem("distribucion", "Correa de distribución", null, 60_000, 60),
        WearItem("service", "Service general", null, 20_000, 12),
        WearItem("seguro", "Seguro", null, null, 1),
        WearItem("patente", "Patente", null, null, 1),
        WearItem("vtv", "VTV", null, null, 12),
    )

    /** Mensual de un ítem: lo que se consuma más rápido entre kilómetros y tiempo. */
    fun monthly(item: WearItem, kmPerMonth: Double): Double? {
        val cost = item.costArs ?: return null
        val byKm = item.everyKm?.takeIf { it > 0 }?.let { cost * kmPerMonth / it }
        val byTime = item.everyMonths?.takeIf { it > 0 }?.let { cost / it }
        return listOfNotNull(byKm, byTime).maxOrNull()
    }

    fun estimate(items: List<WearItem>, kmPerMonth: Double): WearEstimate {
        val monthly = items.sumOf { monthly(it, kmPerMonth) ?: 0.0 }
        val missing = items.filter { it.costArs == null }.map { it.label }
        return WearEstimate(monthly, monthly * 12, if (kmPerMonth > 0) monthly / kmPerMonth else null, missing)
    }
}
