package ar.driverai.bridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleWearTest {
    @Test
    fun monthlyUsesTheFasterOfDistanceAndTimeIntervals() {
        val item = WearItem("aceite", "Aceite y filtro", 120_000.0, 10_000, 12)
        // 2,000 km/month: distance reserve = 24,000; time reserve = 10,000.
        assertEquals(24_000.0, VehicleWear.monthly(item, 2_000.0)!!, 0.001)
    }

    @Test
    fun monthlyCanUseTimeIntervalWhenDistanceIsUnavailable() {
        val item = WearItem("seguro", "Seguro", 60_000.0, null, 12)
        assertEquals(5_000.0, VehicleWear.monthly(item, 1_000.0)!!, 0.001)
    }

    @Test
    fun missingPriceIsNotInventedAndIsReported() {
        val item = WearItem("cubiertas", "Cubiertas", null, 40_000, null)
        assertNull(VehicleWear.monthly(item, 2_000.0))

        val estimate = VehicleWear.estimate(listOf(item), 2_000.0)
        assertEquals(0.0, estimate.monthlyArs, 0.001)
        assertEquals(0.0, estimate.annualArs, 0.001)
        assertEquals(0.0, estimate.perKmArs!!, 0.001)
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
