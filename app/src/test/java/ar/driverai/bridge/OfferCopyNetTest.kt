package ar.driverai.bridge

import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.EstimatedOperatingCosts
import ar.driverai.bridge.engine.FuelKind
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.ui.OfferCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferCopyNetTest {
    private fun offer() = OfferData(
        Reading.manual(8000.0), Reading.manual(2.0), Reading.manual(5.0), Reading.manual(8.0), Reading.manual(20.0),
    )

    @Test fun heroe_sinCostos_sigueSiendoBruto() {
        val e = OfferEvaluator.evaluate(offer(), DriverSettings(minGrossPerKm = 500.0))
        assertEquals("$19.200/h", OfferCopy.heroNumber(e))
        assertFalse(OfferCopy.showsNet(e))
    }

    @Test fun heroe_conCostos_muestraNetoPorHora() {
        val s = DriverSettings(
            minGrossPerKm = 500.0,
            costPerKm = 100.0,
            fuelLitersPer100Km = 8.0,
            fuelPricePerLiter = 1500.0,
            fuelPriceUpdatedAt = 1L,
        )
        val e = OfferEvaluator.evaluate(offer(), s, nowMillis = 2L)
        assertEquals("$13.920/h neto", OfferCopy.heroNumber(e))
        assertTrue(OfferCopy.showsNet(e))
    }

    @Test fun heroe_conEstimadosDeNafta_muestraNeto() {
        val s = EstimatedOperatingCosts.applyTo(DriverSettings(minGrossPerKm = 1.0), 1L, FuelKind.NAFTA)
        val e = OfferEvaluator.evaluate(offer(), s, nowMillis = 2L)
        assertEquals("$3.360/h neto", OfferCopy.heroNumber(e))
    }
}
