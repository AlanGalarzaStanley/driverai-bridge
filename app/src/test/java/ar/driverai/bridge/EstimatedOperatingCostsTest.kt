package ar.driverai.bridge

import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.EstimatedOperatingCosts
import ar.driverai.bridge.engine.FuelKind
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EstimatedOperatingCostsTest {
    @Test fun nafta_estimadosRedondeadosYEditables() {
        val s = EstimatedOperatingCosts.applyTo(DriverSettings(), nowMillis = 1L, kind = FuelKind.NAFTA)
        assertEquals(FuelKind.NAFTA, s.fuelKind)
        assertEquals(10.0, s.fuelLitersPer100Km!!, 1e-9)
        assertEquals(2200.0, s.fuelPricePerLiter!!, 1e-9)
        assertEquals(220.0, s.fuelCostPerKm!!, 1e-9)
        assertEquals(440.0, s.costPerKm!!, 1e-9)
        assertEquals(660.0, s.effectiveCostPerKm!!, 1e-9)
        assertTrue(s.operatingCostsAreEstimates)
    }

    @Test fun gnc_usaM3YPrecioEstimadoPropio() {
        val s = EstimatedOperatingCosts.applyTo(DriverSettings(), nowMillis = 1L, kind = FuelKind.GNC)
        assertEquals(FuelKind.GNC, s.fuelKind)
        assertEquals(10.0, s.fuelLitersPer100Km!!, 1e-9)
        assertEquals(850.0, s.fuelPricePerLiter!!, 1e-9)
        assertEquals(85.0, s.fuelCostPerKm!!, 1e-9)
        assertEquals(170.0, s.costPerKm!!, 1e-9)
        assertEquals(255.0, s.effectiveCostPerKm!!, 1e-9)
    }

    @Test fun estimados_alcanzanParaCalcularNetoConRecogida() {
        val s = EstimatedOperatingCosts.applyTo(
            DriverSettings(minGrossPerKm = 1.0),
            nowMillis = 1L,
            kind = FuelKind.NAFTA,
        )
        val e = OfferEvaluator.evaluate(
            OfferData(Reading.manual(8000.0), Reading.manual(2.0), Reading.manual(5.0), Reading.manual(8.0), Reading.manual(20.0)),
            s,
            nowMillis = 2L,
        )
        // 10 km × $660 = $6.600; neto $1.400 → $140/km y $3.360/h.
        assertEquals(6600.0, e.metrics.variableCost!!, 1e-9)
        assertEquals(140.0, e.metrics.netPerKm!!, 1e-9)
        assertEquals(3360.0, e.metrics.netPerHour!!, 1e-9)
    }

    @Test fun ajustesViejosSinCostos_noSeRellenan() {
        val old = DriverSettings(minGrossPerKm = 500.0)
        assertTrue(EstimatedOperatingCosts.needsEstimateFill(old))
        assertFalse(old.operatingCostsAreEstimates)
    }
}
