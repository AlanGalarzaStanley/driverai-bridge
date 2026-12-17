package ar.driverai.bridge

import ar.driverai.bridge.capture.DiagnosticExport
import ar.driverai.bridge.capture.LatencyStats
import ar.driverai.bridge.capture.OcrAssistGate
import ar.driverai.bridge.capture.OcrReason
import ar.driverai.bridge.capture.OfferDedupe
import ar.driverai.bridge.capture.ReadingTrace
import ar.driverai.bridge.capture.ReadingTraceLog
import ar.driverai.bridge.capture.ScanPolicy
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.OfferTextParser
import ar.driverai.bridge.engine.OfferTextParser.Recognition
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.engine.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regresión del lector con fragmentos sintéticos y anonimizados, inspirados en tarjetas de varias apps.
 * Importante: estas pruebas validan las reglas del parser; NO demuestran que Uber, DiDi, Cabify o inDrive
 * expongan estos textos en un teléfono real. Eso requiere el kit de validación física (docs/VALIDACION_FISICA.md).
 */
class OfferReaderRegressionTest {
    private fun acc(vararg f: String) = OfferTextParser.parse(f.toList(), DataSource.ACCESSIBILITY)
    private fun ocr(vararg f: String) = OfferTextParser.parse(f.toList(), DataSource.OCR)

    // ---------- Positivos ----------

    @Test fun uber_conBoton_reconocida() {
        val r = acc("UberX", "$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Toca para aceptar")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(8540.0, r.offer.fare.value!!, 0.0)
        assertEquals(1.2, r.offer.pickupKm.value!!, 1e-9)
        assertEquals(9.3, r.offer.tripKm.value!!, 1e-9)
        assertTrue(r.missingFields.isEmpty())
    }

    @Test fun uber_sinBotonEnArbol_peroRotulada_reconocidaPorEstructura() {
        val r = acc("UberX", "$ 7.200", "A 5 min (1,8 km) de distancia", "Viaje: 22 min (8,4 km)")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals("estructural_recogida_y_viaje_rotulados", r.rule)
    }

    @Test fun didi_ordenDistinto_distanciaAntesQueTiempo() {
        val r = acc("DiDi Express", "Nueva solicitud", "Recogida 2,3 km · 6 min", "Destino 11,5 km · 27 min", "ARS 9.900", "Aceptar")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(9900.0, r.offer.fare.value!!, 0.0)
        assertEquals(11.5, r.offer.tripKm.value!!, 1e-9)
        assertEquals(27.0, r.offer.tripMin.value!!, 0.0)
    }

    @Test fun indrive_meInteresa_conCamposSeparados() {
        val r = acc("inDrive", "$", "6.300", "Para buscar", "4 min", "1,1 km", "Con pasajero", "15 min", "5,9 km", "Me interesa")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(6300.0, r.offer.fare.value!!, 0.0)
        assertEquals(5.9, r.offer.tripKm.value!!, 1e-9)
    }

    @Test fun cabify_codigoArsAlFinal_conOCR() {
        val r = ocr("Cabify Lite", "Nuevo viaje", "10.250 ARS", "A 3 min (0,9 km)", "Viaje 31 min (14,2 km)", "Aceptar")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(14.2, r.offer.tripKm.value!!, 1e-9)
    }

    @Test fun precioPorKmVisible_noSeConfundeConLaTarifa() {
        val r = acc("UberX", "$ 6.950", "515 ARS/km est.", "A 4 min (1,0 km)", "Viaje de 16 min (6,6 km)", "Aceptar")
        assertEquals(6950.0, r.offer.fare.value!!, 0.0)
    }

    @Test fun tarifaFiable_produceDecisionEconomicaNoInventada() {
        val r = acc("UberX", "$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Aceptar")
        val e = OfferEvaluator.evaluate(r.offer, DriverSettings(minGrossPerKm = 500.0))
        assertEquals(Verdict.CONVIENE, e.verdict)
        assertEquals(8540.0 / 10.5, e.metrics.grossPerKm!!, 1e-6)
    }

    // ---------- Incompletas: no se decide, se revisa ----------

    @Test fun ofertaParcialmenteVisible_sinTiempoDelViaje_esIncompleta() {
        val r = acc("UberX", "$ 8.540", "Toca para aceptar")
        assertEquals(Recognition.INCOMPLETA, r.recognition)
        assertFalse(r.isLikelyOffer)
        assertTrue("min_viaje" in r.missingFields && "km_viaje" in r.missingFields)
    }

    @Test fun sinBotonNiRotulos_dosParesNoRotulados_esIncompletaNoOferta() {
        val r = acc("$ 7.000", "5 min (1,3 km)", "20 min (8,0 km)")
        assertEquals(Recognition.INCOMPLETA, r.recognition)
        assertFalse(r.isLikelyOffer)
    }

    @Test fun textoIlegibleOCR_noInventaValores() {
        val r = ocr("Ub3r", "$ ?.5?0", "A ? min", "Toca para aceptar")
        assertFalse(r.isLikelyOffer)
        assertFalse(r.offer.tripKm.isPresent)
        assertFalse(r.offer.tripMin.isPresent)
    }

    @Test fun incompleta_alEvaluarse_nuncaDaConviene() {
        val r = acc("UberX", "$ 8.540", "Viaje de 18 min (9,3 km)", "Aceptar")
        val e = OfferEvaluator.evaluate(r.offer, DriverSettings(minGrossPerKm = 100.0))
        // Sin recogida los números son optimistas: un umbral que pasa no alcanza para CONVIENE.
        assertEquals(Verdict.REVISAR, e.verdict)
    }

    // ---------- Negativos / falsos positivos ----------

    @Test fun arbolVacio_noEsOferta() {
        assertEquals(Recognition.NO_ES_OFERTA, acc().recognition)
        assertEquals(Recognition.NO_ES_OFERTA, acc("", "  ").recognition)
    }

    @Test fun historialDeViajes_noEsOferta() {
        val r = acc("Mis viajes", "Ayer 21:40", "$ 7.200", "A 5 min (1,8 km) de distancia", "Viaje: 22 min (8,4 km)")
        assertEquals(Recognition.NO_ES_OFERTA, r.recognition)
        assertFalse(r.isLikelyOffer)
    }

    @Test fun pantallaDeGanancias_noEsOferta() {
        val r = acc("Ganancias", "Esta semana", "$ 154.300", "32 viajes", "Viaje de 18 min (9,3 km)", "A 4 min (1,2 km)")
        assertEquals(Recognition.NO_ES_OFERTA, r.recognition)
        assertTrue(r.missing.any { it.contains("ganancias") })
    }

    @Test fun mapaSinTarjeta_noEsOferta() {
        val r = acc("Estás en línea", "Buscando viajes", "Zona con alta demanda", "Av. Calchaquí")
        assertEquals(Recognition.NO_ES_OFERTA, r.recognition)
    }

    @Test fun ofertaReal_conPalabraViajeEnTarjeta_noSeDescartaPorFiltroNegativo() {
        // El filtro negativo solo actúa si NO hay contexto de solicitud.
        val r = acc("Nueva solicitud", "Actividad: alta", "$ 9.100", "A 3 min (1,0 km)", "Viaje de 20 min (9,0 km)", "Aceptar")
        assertEquals(Recognition.OFERTA, r.recognition)
    }

    // ---------- Duplicados ----------

    @Test fun mismaOfertaPorAccesibilidadYOCR_esDuplicado() {
        val a = acc("UberX", "$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Aceptar").offer
        val o = ocr("UberX", "$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,4 km)", "Aceptar").offer
        assertTrue(OfferDedupe.isSameOffer(a, o, "UBER", "UBER"))
    }

    @Test fun otraTarifa_noEsDuplicado() {
        val a = acc("$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Aceptar").offer
        val b = acc("$ 9.100", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Aceptar").offer
        assertFalse(OfferDedupe.isSameOffer(a, b, "UBER", "UBER"))
        assertFalse("otra app", OfferDedupe.isSameOffer(a, a, "UBER", "DIDI"))
    }

    // ---------- Política de escaneo / OCR ----------

    @Test fun ocr_soloConMotivoConcreto() {
        assertEquals(OcrReason.INDICIOS_DE_OFERTA, ScanPolicy.ocrReason(false, false, offerHints = true, offerOnScreen = false))
        assertEquals(OcrReason.VENTANA_NUEVA, ScanPolicy.ocrReason(true, false, false, false))
        assertEquals(OcrReason.CAMBIO_DE_CONTENIDO, ScanPolicy.ocrReason(false, true, false, false))
        assertNull("con una oferta ya mostrada, un cambio de contenido no tapa la tarjeta", ScanPolicy.ocrReason(false, true, false, true))
        assertNull(ScanPolicy.ocrReason(false, false, false, false))
    }

    @Test fun ocr_cambiosDeContenidoRepetidos_esperaCrecienteSinBucle() {
        val gate = OcrAssistGate()
        var now = 0L
        assertTrue(gate.tryAcquire(now, OcrReason.CAMBIO_DE_CONTENIDO)); gate.onResult(false)
        now += 8_000
        assertFalse("tras un fallo la espera se duplica (16 s)", gate.tryAcquire(now, OcrReason.CAMBIO_DE_CONTENIDO))
        now += 8_000
        assertTrue(gate.tryAcquire(now, OcrReason.CAMBIO_DE_CONTENIDO)); gate.onResult(false)
        // Simular un minuto de eventos de contenido cada 250 ms: pocos OCR, nunca uno por evento.
        var attempts = 0
        repeat(240) { now += 250; if (gate.tryAcquire(now, OcrReason.CAMBIO_DE_CONTENIDO)) { attempts++; gate.onResult(false) } }
        assertTrue("como mucho 2 OCR por minuto con contenido cambiante y sin oferta: $attempts", attempts <= 2)
        assertTrue(gate.cooldownFor(OcrReason.CAMBIO_DE_CONTENIDO) <= OcrAssistGate.MAX_COOLDOWN_MS)
    }

    @Test fun ocr_indiciosYManual_noQuedanBloqueadosPorElBackoff() {
        val gate = OcrAssistGate()
        repeat(6) { gate.tryAcquire(it * 100_000L, OcrReason.CAMBIO_DE_CONTENIDO); gate.onResult(false) }
        val t = 1_000_000L
        assertTrue(gate.tryAcquire(t, OcrReason.INDICIOS_DE_OFERTA))
        assertFalse(gate.tryAcquire(t + 1_000, OcrReason.INDICIOS_DE_OFERTA))
        assertTrue("manual siempre", gate.tryAcquire(t + 1_000, OcrReason.MANUAL))
        gate.onResult(true)
        assertEquals(0, gate.consecutiveMisses)
    }

    @Test fun tarjeta_seOcultaCuandoLaOfertaDesapareceDentroDeLaMismaVentana() {
        // Causa raíz de la prueba instrumentada intermitente: antes solo se ocultaba con ventana nueva.
        assertFalse(ScanPolicy.shouldClearOffer(true, false, contentChanged = true, offerHints = false, consecutiveMisses = 1))
        assertTrue(ScanPolicy.shouldClearOffer(true, false, contentChanged = true, offerHints = false, consecutiveMisses = 2))
        assertTrue(ScanPolicy.shouldClearOffer(true, windowChanged = true, contentChanged = false, offerHints = false, consecutiveMisses = 0))
        assertFalse("con indicios puede ser la misma tarjeta a medias", ScanPolicy.shouldClearOffer(true, true, true, offerHints = true, consecutiveMisses = 5))
        assertFalse(ScanPolicy.shouldClearOffer(false, true, true, false, 5))
        // Lectura de confirmación: sin nuevos eventos, la tarjeta no queda colgada.
        assertTrue(ScanPolicy.shouldConfirmMiss(offerOnScreen = true, contentChanged = true, offerHints = false, consecutiveMisses = 1))
        assertFalse("con indicios se espera", ScanPolicy.shouldConfirmMiss(true, true, offerHints = true, consecutiveMisses = 1))
        assertFalse("ya se ocultó", ScanPolicy.shouldConfirmMiss(true, true, false, consecutiveMisses = 2))
        assertFalse(ScanPolicy.shouldConfirmMiss(false, true, false, 1))
    }

    // ---------- Latencia y diagnóstico ----------

    @Test fun latencia_p50yp95() {
        val l = LatencyStats()
        assertEquals("sin mediciones", l.summary())
        (1..100).forEach { l.add(it * 10L) }
        assertEquals(50, l.count())
        assertEquals(750L, l.percentile(50.0)) // muestras 510..1000, índice redondeado 24
        assertEquals(980L, l.percentile(95.0))
        l.add(-5); l.add(500_000)
        assertEquals("valores imposibles se descartan", 50, l.count())
    }

    @Test fun diagnosticoExportable_noIncluyeTextoDePantalla() {
        val fragments = listOf("UberX", "$ 8.540", "Av. Siempreviva 742", "Juan Pérez", "Toca para aceptar")
        val r = OfferTextParser.parse(fragments, DataSource.ACCESSIBILITY)
        val log = ReadingTraceLog()
        log.add(ReadingTrace(0L, DataSource.ACCESSIBILITY, "UBER", r.recognition, r.rule, r.foundFields, r.missingFields, r.missing,
            fragments.size, 3, null, "app=driver raiz=true textosArbol=5", "incompleta_sin_decision"))
        val text = DiagnosticExport.build("0.2.0", "Emu", mapOf("accesibilidad" to true), log.all(), LatencyStats(), OcrAssistGate(), 1, 0, 0)
        assertTrue(text.contains("INCOMPLETA"))
        assertTrue(text.contains("faltan=min_recogida,km_recogida,min_viaje,km_viaje"))
        assertFalse(text.contains("Siempreviva"))
        assertFalse(text.contains("Juan"))
        assertFalse(text.contains("8.540"))
    }

    @Test fun lecturaManualSigueFuncionandoSinParser() {
        val e = OfferEvaluator.evaluate(
            ar.driverai.bridge.engine.OfferData(Reading.manual(8000.0), Reading.manual(2.0), Reading.manual(5.0), Reading.manual(8.0), Reading.manual(20.0)),
            DriverSettings(minGrossPerKm = 500.0),
        )
        assertEquals(Verdict.CONVIENE, e.verdict)
    }
}
