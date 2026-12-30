package ar.driverai.bridge

import ar.driverai.bridge.engine.CabifyOfferParser
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.OfferTextParser.Recognition
import ar.driverai.bridge.engine.RidePlatform
import ar.driverai.bridge.ui.OfferCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures sintéticas de Cabify Driver.
 *
 * **NO VALIDADAS con pantallas reales.** Hipótesis: botón «Aceptar Viaje», tarifa,
 * recogida, viaje y medio de pago. No marcan `verified = true`.
 */
class CabifyOfferParserTest {
    private fun p(vararg f: String, src: DataSource = DataSource.ACCESSIBILITY) =
        CabifyOfferParser.parse(f.toList(), src)

    @Test fun fixturePublica_aceptarViajeTarifaYPago() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p(
            "Cabify Lite",
            "Nuevo viaje",
            "10.250 ARS",
            "Punto de recogida",
            "A 3 min (0,9 km)",
            "Viaje 31 min (14,2 km)",
            "Pago en efectivo",
            "Aceptar Viaje",
        )
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(10_250.0, r.offer.fare.value!!, 0.0)
        assertEquals(0.9, r.offer.pickupKm.value!!, 1e-9)
        assertEquals(14.2, r.offer.tripKm.value!!, 1e-9)
        assertEquals(31.0, r.offer.tripMin.value!!, 0.0)
        assertTrue(r.notes.any { it.contains("NO VALIDADAS") })
        assertTrue(r.notes.any { it.contains("efectivo") })
        assertFalse(RidePlatform.CABIFY.verified)
    }

    @Test fun ocr_codigoArsAlFinal() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("Cabify Lite", "Nuevo viaje", "10.250 ARS", "A 3 min (0,9 km)", "Viaje 31 min (14,2 km)", "Aceptar", src = DataSource.OCR)
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(14.2, r.offer.tripKm.value!!, 1e-9)
    }

    @Test fun reservaSinDatos_quedaIncompleta() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("Cabify", "Reserva", "Hoy 18:30", "Aceptar Viaje")
        assertEquals(Recognition.INCOMPLETA, r.recognition)
        assertFalse(r.isLikelyOffer)
        assertEquals("cabify_reserva_incompleta", r.rule)
    }

    @Test fun ganancias_noEsOferta() {
        val r = p("Ganancias", "Esta semana", "$ 88.000", "12 viajes")
        assertEquals(Recognition.NO_ES_OFERTA, r.recognition)
    }

    @Test fun chip_cabifyEsBeta() {
        assertEquals("Cabify · beta", OfferCopy.platformChip(RidePlatform.CABIFY))
    }
}
