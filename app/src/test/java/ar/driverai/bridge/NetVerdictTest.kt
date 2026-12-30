package ar.driverai.bridge

import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.NetThresholds
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.engine.ReasonKind
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.ui.OfferCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetVerdictTest {
    private fun offer(fare: Double, pkm: Double, pmin: Double, tkm: Double, tmin: Double) =
        OfferData(Reading.manual(fare), Reading.manual(pkm), Reading.manual(pmin), Reading.manual(tkm), Reading.manual(tmin))

    @Test fun sinCostos_veredictoYMotivoSiguenEnBruto() {
        val s = DriverSettings(minGrossPerKm = 700.0, minGrossPerHour = 15000.0)
        val e = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s)
        assertEquals(Verdict.CONVIENE, e.verdict)
        assertTrue(e.reasons.any { it.text.contains("Bruto por km") && it.text.contains("bruto") })
        assertFalse(e.reasons.any { it.text.contains("Neto por") })
        val line = OfferCopy.decisiveLine(e, s)
        assertTrue(line, line.contains("bruto"))
        assertFalse(line, line.contains("neto"))
    }

    @Test fun conCostos_veredictoComparaNetoYConservaElResultadoDelBruto() {
        // Costo 100 + 120 = 220/km. Bruto $800/km ≥ $700. Neto $580 ≥ $700 − $220 = $480.
        val s = DriverSettings(
            minGrossPerKm = 700.0,
            costPerKm = 100.0,
            fuelLitersPer100Km = 8.0,
            fuelPricePerLiter = 1500.0,
            fuelPriceUpdatedAt = 1L,
        )
        val e = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s, nowMillis = 2L)
        assertEquals(580.0, e.metrics.netPerKm!!, 1e-9)
        assertEquals(480.0, NetThresholds.minNetPerKm(s)!!, 1e-9)
        assertEquals(Verdict.CONVIENE, e.verdict)
        assertTrue(e.reasons.any { it.kind == ReasonKind.PASA && it.text.startsWith("Neto por km") })
        val line = OfferCopy.decisiveLine(e, s)
        assertTrue(line, line.contains("neto"))
        assertTrue(line, line.contains("$580/km neto"))
    }

    @Test fun conCostos_netoBajoElMinimoDerivado_noConviene() {
        val s = DriverSettings(minGrossPerKm = 700.0, costPerKm = 100.0, fuelLitersPer100Km = 8.0, fuelPricePerLiter = 1500.0, fuelPriceUpdatedAt = 1L)
        // $5.000 / 10 km = $500 bruto < $700; neto $280 < $480.
        val e = OfferEvaluator.evaluate(offer(5000.0, 2.0, 5.0, 8.0, 20.0), s, nowMillis = 2L)
        assertEquals(Verdict.NO_CONVIENE, e.verdict)
        assertTrue(e.reasons.any { it.kind == ReasonKind.FALLA && it.text.startsWith("Neto por km") })
        val line = OfferCopy.decisiveLine(e, s)
        assertTrue(line, line.contains("neto"))
    }

    @Test fun sinCostos_noConviene_motivoDiceBruto() {
        val s = DriverSettings(minGrossPerKm = 700.0)
        val e = OfferEvaluator.evaluate(offer(2500.0, 3.0, 10.0, 6.0, 18.0), s)
        assertEquals(Verdict.NO_CONVIENE, e.verdict)
        val line = OfferCopy.decisiveLine(e, s)
        assertTrue(line, line.contains("bruto"))
    }
}
