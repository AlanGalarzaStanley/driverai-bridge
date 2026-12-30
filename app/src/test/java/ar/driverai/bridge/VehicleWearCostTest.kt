package ar.driverai.bridge

import ar.driverai.bridge.data.OdometerEntry
import ar.driverai.bridge.data.VehicleWear
import ar.driverai.bridge.data.WearItem
import ar.driverai.bridge.data.WearProfile
import ar.driverai.bridge.engine.DriverSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class VehicleWearCostTest {
    private val today = LocalDate.of(2026, 12, 30)

    @Test fun sinCostosCargados_noHayPerKmReal() {
        assertNull(VehicleWear.realPerKm(WearProfile(), emptyList(), today))
    }

    @Test fun conCostoYKmMensuales_calculaReservaPorKm() {
        val items = listOf(WearItem("aceite", "Aceite y filtro", 20_000.0, 10_000, 12))
        val profile = WearProfile(items, kmPerMonth = 2_000.0)
        // max(20000*2000/10000, 20000/12) = 4000/mes → $2/km
        assertEquals(2.0, VehicleWear.realPerKm(profile, emptyList(), today)!!, 1e-9)
    }

    @Test fun odometro_estimaKmMensualesSiNoHayCargaManual() {
        val entries = listOf(
            OdometerEntry("2026-12-29", 1000.0, 1100.0, 1L),
            OdometerEntry("2026-12-30", 1100.0, 1200.0, 2L),
        )
        assertEquals(3000.0, VehicleWear.kmPerMonthFromOdometer(entries, today)!!, 1e-9)
        val items = listOf(WearItem("cubiertas", "Cubiertas", 40_000.0, 40_000, null))
        val perKm = VehicleWear.realPerKm(WearProfile(items, kmPerMonth = null), entries, today)!!
        assertEquals(1.0, perKm, 1e-9)
    }

    @Test fun desgasteReal_reemplazaCostoPorKmSinTocarCombustible() {
        val settings = DriverSettings(costPerKm = 440.0, fuelLitersPer100Km = 10.0, fuelPricePerLiter = 2200.0, operatingCostsAreEstimates = true)
        val wear = 80.0
        val eval = settings.copy(costPerKm = wear, operatingCostsAreEstimates = false)
        assertEquals(80.0, eval.costPerKm!!, 0.0)
        assertEquals(220.0, eval.fuelCostPerKm!!, 1e-9)
        assertEquals(300.0, eval.effectiveCostPerKm!!, 1e-9)
    }
}
