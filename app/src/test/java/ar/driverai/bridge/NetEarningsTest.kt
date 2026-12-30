package ar.driverai.bridge

import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Neto estimado por km y por hora: combustible, desgaste y km de recogida. */
class NetEarningsTest {
    private fun offer(fare: Double?, pkm: Double?, pmin: Double?, tkm: Double?, tmin: Double?) =
        OfferData(Reading.manual(fare), Reading.manual(pkm), Reading.manual(pmin), Reading.manual(tkm), Reading.manual(tmin))

    @Test fun sinCostos_noHayNeto() {
        val e = OfferEvaluator.evaluate(
            offer(8000.0, 2.0, 5.0, 8.0, 20.0),
            DriverSettings(minGrossPerKm = 700.0),
        )
        assertNull(e.metrics.netPerKm)
        assertNull(e.metrics.netPerHour)
        assertNull(e.metrics.fuelCost)
        assertNull(e.metrics.wearCost)
        assertEquals(800.0, e.metrics.grossPerKm!!, 1e-9)
    }

    @Test fun combustibleNafta_descuentaSobreKmTotalesIncluidaRecogida() {
        // 8 l/100 km × $1.500 = $120/km. Recogida 2 km + viaje 8 km = 10 km → combustible $1.200.
        // Neto: ($8.000 − $1.200) / 10 km = $680/km; / (25/60) h = $16.320/h.
        val s = DriverSettings(fuelLitersPer100Km = 8.0, fuelPricePerLiter = 1500.0, fuelPriceUpdatedAt = 1L)
        val e = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s, nowMillis = 2L)
        assertEquals(10.0, e.metrics.totalKm!!, 1e-9)
        assertEquals(1200.0, e.metrics.fuelCost!!, 1e-9)
        assertNull(e.metrics.wearCost)
        assertEquals(6800.0, e.metrics.estimatedProfitBeforeFixed!!, 1e-9)
        assertEquals(680.0, e.metrics.netPerKm!!, 1e-9)
        assertEquals(16320.0, e.metrics.netPerHour!!, 1e-9)
        assertTrue(e.metrics.netPerKm!! < e.metrics.grossPerKm!!)
    }

    @Test fun combustibleGnc_usaLasMismasUnidadesPor100Km() {
        // GNC: 10 m³/100 km × $850/m³ = $85/km. 10 km → $850. Neto $7.150 / 10 = $715/km.
        val s = DriverSettings(fuelLitersPer100Km = 10.0, fuelPricePerLiter = 850.0, fuelPriceUpdatedAt = 1L)
        val e = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s, nowMillis = 2L)
        assertEquals(850.0, e.metrics.fuelCost!!, 1e-9)
        assertEquals(715.0, e.metrics.netPerKm!!, 1e-9)
        assertEquals(17160.0, e.metrics.netPerHour!!, 1e-9)
    }

    @Test fun desgaste_soloCostoPropioPorKm() {
        val s = DriverSettings(costPerKm = 100.0)
        val e = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s)
        assertEquals(1000.0, e.metrics.wearCost!!, 1e-9)
        assertNull(e.metrics.fuelCost)
        assertEquals(700.0, e.metrics.netPerKm!!, 1e-9)
        assertEquals(16800.0, e.metrics.netPerHour!!, 1e-9)
    }

    @Test fun combustibleYDesgaste_seSuman() {
        val s = DriverSettings(
            costPerKm = 100.0,
            fuelLitersPer100Km = 8.0,
            fuelPricePerLiter = 1500.0,
            fuelPriceUpdatedAt = 1L,
        )
        val e = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s, nowMillis = 2L)
        assertEquals(1200.0, e.metrics.fuelCost!!, 1e-9)
        assertEquals(1000.0, e.metrics.wearCost!!, 1e-9)
        assertEquals(2200.0, e.metrics.variableCost!!, 1e-9)
        assertEquals(580.0, e.metrics.netPerKm!!, 1e-9)
        assertEquals(13920.0, e.metrics.netPerHour!!, 1e-9)
    }

    @Test fun kmDeRecogida_bajanElNetoRespectoDeIgnorarlos() {
        val s = DriverSettings(costPerKm = 100.0, fuelLitersPer100Km = 8.0, fuelPricePerLiter = 1500.0, fuelPriceUpdatedAt = 1L)
        val conRecogida = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s, nowMillis = 2L)
        val sinRecogida = OfferEvaluator.evaluate(offer(8000.0, 0.0, 0.0, 8.0, 20.0), s, nowMillis = 2L)
        assertEquals(10.0, conRecogida.metrics.totalKm!!, 1e-9)
        assertEquals(8.0, sinRecogida.metrics.totalKm!!, 1e-9)
        assertEquals(2200.0, conRecogida.metrics.variableCost!!, 1e-9)
        assertEquals(1760.0, sinRecogida.metrics.variableCost!!, 1e-9)
        assertTrue(conRecogida.metrics.netPerKm!! < sinRecogida.metrics.netPerKm!!)
        assertTrue(conRecogida.metrics.netPerHour!! < sinRecogida.metrics.netPerHour!!)
        // Sin recogida el neto sería optimista: $780/km frente a $580/km.
        assertEquals(780.0, sinRecogida.metrics.netPerKm!!, 1e-9)
        assertEquals(580.0, conRecogida.metrics.netPerKm!!, 1e-9)
    }

    @Test fun retornoVacio_tambienEntraAlNeto() {
        val s = DriverSettings(costPerKm = 50.0, emptyReturnFraction = 0.5)
        val e = OfferEvaluator.evaluate(offer(8000.0, 2.0, 5.0, 8.0, 20.0), s)
        // 2 + 8 + 4 = 14 km; desgaste $700; neto ($8.000 − $700) / 14.
        assertEquals(14.0, e.metrics.totalKm!!, 1e-9)
        assertEquals(700.0, e.metrics.wearCost!!, 1e-9)
        assertEquals(7300.0 / 14.0, e.metrics.netPerKm!!, 1e-9)
    }

    @Test fun recogidaPorDefecto_cuentaEnElNetoYQuedaMarcada() {
        val s = DriverSettings(
            costPerKm = 100.0,
            defaultPickupKm = 2.0,
            defaultPickupMin = 5.0,
        )
        val e = OfferEvaluator.evaluate(offer(8000.0, null, null, 8.0, 20.0), s)
        assertTrue(e.metrics.pickupAssumed)
        assertEquals(10.0, e.metrics.totalKm!!, 1e-9)
        assertEquals(1000.0, e.metrics.wearCost!!, 1e-9)
        assertEquals(700.0, e.metrics.netPerKm!!, 1e-9)
    }
}
