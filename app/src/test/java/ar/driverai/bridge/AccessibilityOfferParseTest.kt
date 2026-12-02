package ar.driverai.bridge

import ar.driverai.bridge.capture.shouldClearDetectedOffer
import ar.driverai.bridge.capture.shouldAttemptOcrFallback
import ar.driverai.bridge.capture.shouldRetryAccessibilityScan
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.OfferTextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** La tarjeta de solicitud debe reconocerse por accesibilidad aunque la app no exponga el texto del botón. */
class AccessibilityOfferParseTest {
    private fun p(vararg f: String, src: DataSource = DataSource.ACCESSIBILITY) = OfferTextParser.parse(f.toList(), src)

    private val cardWithoutButton = arrayOf("UberX", "ARS 4.500", "★ 4,85", "8 min (2,1 km) de distancia", "Viaje de 22 min (9,4 km)")

    @Test fun lecturaAutomatica_reintentaSoloSiHuboCambioDePantallaOIndiciosDeOferta() {
        assertTrue(shouldRetryAccessibilityScan(0, 4, recentUiChange = true, offerHints = false))
        assertTrue(shouldRetryAccessibilityScan(0, 4, recentUiChange = false, offerHints = true))
        assertFalse(shouldRetryAccessibilityScan(0, 4, recentUiChange = false, offerHints = false))
        assertFalse(shouldRetryAccessibilityScan(4, 4, recentUiChange = true, offerHints = true))
    }

    @Test fun lecturaAutomatica_usaOcrComoRespaldoSiElContenidoCambioPeroAccesibilidadNoLoExpone() {
        assertTrue(shouldAttemptOcrFallback(windowChanged = false, contentChanged = true, offerHints = false))
        assertTrue(shouldAttemptOcrFallback(windowChanged = true, contentChanged = false, offerHints = false))
        assertTrue(shouldAttemptOcrFallback(windowChanged = false, contentChanged = false, offerHints = true))
        assertFalse(shouldAttemptOcrFallback(windowChanged = false, contentChanged = false, offerHints = false))
    }

    @Test fun lecturaAutomatica_noOcultaUnaOfertaPorUnEventoSinTextoReconocible() {
        assertFalse(shouldClearDetectedOffer(offerOnScreen = true, windowChanged = false, offerFound = false))
        assertTrue(shouldClearDetectedOffer(offerOnScreen = true, windowChanged = true, offerFound = false))
        assertFalse(shouldClearDetectedOffer(offerOnScreen = true, windowChanged = true, offerFound = true))
        assertFalse(shouldClearDetectedOffer(offerOnScreen = false, windowChanged = true, offerFound = false))
    }

    @Test fun tarjetaCompletaSinTextoDeBoton_seReconocePorAccesibilidad() {
        val r = p(*cardWithoutButton)
        assertTrue(r.isLikelyOffer)
        assertTrue(r.missing.isEmpty())
        assertEquals(4500.0, r.offer.fare.value!!, 0.0)
        assertEquals(9.4, r.offer.tripKm.value!!, 1e-9)
        assertEquals(2.1, r.offer.pickupKm.value!!, 1e-9)
    }

    @Test fun conOcr_laReglaSigueSiendoEstricta_yDiceQueFalta() {
        val r = p(*cardWithoutButton, src = DataSource.OCR)
        assertFalse(r.isLikelyOffer)
        assertTrue(r.missing.any { it.contains("botón") })
    }

    @Test fun unSoloParSinBoton_noSeReconoce() {
        val r = p("ARS 4.500", "Viaje de 22 min (9,4 km)")
        assertFalse(r.isLikelyOffer)
        assertTrue(r.missing.isNotEmpty())
    }

    @Test fun paresSinRotular_noAlcanzaSinBoton() {
        assertFalse(p("ARS 4.500", "4 min (1,2 km)", "18 min (9,3 km)").isLikelyOffer)
    }

    @Test fun sinTarifa_indicaQueNoEncontroLaTarifa() {
        val r = p("8 min (2,1 km) de distancia", "Viaje de 22 min (9,4 km)")
        assertFalse(r.isLikelyOffer)
        assertTrue(r.missing.contains("no encontré la tarifa"))
    }

    @Test fun ofertaConBoton_noTieneFaltantes() {
        val r = p("Solicitud nueva", "ARS 4.500", "8 min (2,1 km) de distancia", "Viaje de 22 min (9,4 km)", "Aceptar")
        assertTrue(r.isLikelyOffer)
        assertTrue(r.missing.isEmpty())
    }
}
