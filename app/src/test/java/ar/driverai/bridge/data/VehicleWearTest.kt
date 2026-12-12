package ar.driverai.bridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleWearTest {
    @Test
    fun monthlyUsesTheFasterOfDistanceAndTimeIntervals() {
        val item = WearItem(
            id = "aceite",
            label = "Aceite y filtro",
            costArs = 120_000.0,
            everyKm = 10_000,
            everyMonths = 12,
        )

        // 2,000 km/month: distance reserve = 24,000; time reserve = 10,000.
        assertEquals(24_000.0, VehicleWear.monthly(item, 2_000.0)!!, 0.001)
    }

    @Test
    fun monthlyCanUseTimeIntervalWhenDistanceIsUnavailable() {
        val item = WearItem(
            id = "seguro",
            label = "Seguro",
            costArs = 60_000.0,
            everyKm = null,
            everyMonths = 12,
        )

        assertEquals(5_000.0, VehicleWear.monthly(item, 1_000.0)!!, 0.001)
    }

    @Test
    fun missingPriceIsNotInventedAndIsReported() {
        val item = WearItem(
            id = "cubiertas",
            label = "Cubiertas",
            costArs = null,
            everyKm = 40_000,
            everyMonths = null,
        )

        assertNull(VehicleWear.monthly(item, 2_000.0))
        val estimate = VehicleWear.estimate(listOf(item), 2_000.0)
        assertEquals(0.0, estimate.monthlyArs, 0.001)
        assertEquals(0.0, estimate.annualArs, 0.001)
        assertNull(estimate.perKmArs?.takeIf { it.isNaN() })
        assertTrue(estimate.missingCosts.contains("Cubiertas"))
    }

    @Test
    fun estimateAggregatesItemsAndHandlesZeroDistance() {
        val items = listOf(
            WearItem("seguro", "Seguro", 60_000.0, null, 12),
            WearItem("vtv", "VTV", 24_000.0, null, 12),
        )

        val estimate = VehicleWear.estimate(items, 0.0)

        assertEquals(7_000.0, estimate.monthlyArs, 0.001)
        assertEquals(84_000.0, estimate.annualArs, 0.001)
        assertNull(estimate.perKmArs)
        assertTrue(estimate.missingCosts.isEmpty())
    }
}
