package ar.driverai.bridge

import ar.driverai.bridge.engine.*
import org.junit.Assert.*
import org.junit.Test

class OfferTextParserTest {
    private fun p(vararg f: String, src: DataSource = DataSource.ACCESSIBILITY) = OfferTextParser.parse(f.toList(), src)

    @Test fun importesArgentinos() {
        assertEquals(8540.0, OfferTextParser.parseArsAmount("8.540")!!.value, 0.0)
        assertEquals(8540.5, OfferTextParser.parseArsAmount("8.540,50")!!.value, 1e-9)
        assertEquals(1234567.0, OfferTextParser.parseArsAmount("1.234.567")!!.value, 0.0)
        assertEquals(8540.0, OfferTextParser.parseArsAmount("8540")!!.value, 0.0)
        assertEquals(12.5, OfferTextParser.parseArsAmount("12,50")!!.value, 1e-9)
        assertEquals(8540.0, OfferTextParser.parseArsAmount("8,540")!!.value, 0.0)
        val amb = OfferTextParser.parseArsAmount("12.50")!!
        assertTrue("12.50 es ambiguo", amb.confidence < 0.7)
        assertNull(OfferTextParser.parseArsAmount("abc"))
        assertNull(OfferTextParser.parseArsAmount("8..5"))
    }

    @Test fun formatoOfertaConCodigoARSAlFinal_enAccesibilidadYOCR() {
        val lines = listOf("Comfort", "Nueva solicitud", "11.405 ARS", "35 min · 12.2 km", "A 6 min (2.1 km)", "Viaje: 29 min (10.1 km)")
        val accessibility = OfferTextParser.parse(lines, DataSource.ACCESSIBILITY)
        val ocr = OfferTextParser.parse(lines, DataSource.OCR)

        assertTrue(accessibility.isLikelyOffer)
        assertTrue(ocr.isLikelyOffer)
        assertEquals(11_405.0, accessibility.offer.fare.value!!, 0.0)
        assertEquals(10.1, accessibility.offer.tripKm.value!!, 1e-9)
        assertEquals(29.0, accessibility.offer.tripMin.value!!, 0.0)
        assertEquals(2.1, accessibility.offer.pickupKm.value!!, 1e-9)
        assertEquals(6.0, accessibility.offer.pickupMin.value!!, 0.0)
        assertEquals(0.9, ocr.offer.fare.confidence, 1e-9)
    }

    @Test fun ofertaUberPriority_resumenCompactoYDetalleExplicito() {
        val lines = listOf(
            "Uber Priority",
            "Exclusiva",
            "15.723 ARS",
            "32 min · 24.2 km · 650 ARS/km est.",
            "+2.115,00 ARS incluido para inicio",
            "A 6 min (2.0 km) de distancia",
            "Viaje: 26 min (22.2 km)",
            "Aceptar",
        )
        val r = OfferTextParser.parse(lines, DataSource.ACCESSIBILITY)
        assertTrue(r.isLikelyOffer)
        assertEquals(15_723.0, r.offer.fare.value!!, 0.0)
        assertEquals(2.0, r.offer.pickupKm.value!!, 1e-9)
        assertEquals(6.0, r.offer.pickupMin.value!!, 0.0)
        assertEquals(22.2, r.offer.tripKm.value!!, 1e-9)
        assertEquals(26.0, r.offer.tripMin.value!!, 0.0)
        assertEquals("Uber Priority", r.offer.product)
        assertNotEquals(650.0, r.offer.fare.value)
    }

    @Test fun resumenCompactoSinDetalle_seMantieneEnRevisar() {
        val r = p("$ 8.540", "18 min · 9,3 km", "Toca para aceptar")
        assertEquals(9.3, r.offer.tripKm.value!!, 1e-9)
        assertEquals(18.0, r.offer.tripMin.value!!, 0.0)
        assertEquals(0.45, r.offer.tripKm.confidence, 1e-9)
        assertTrue(r.notes.any { it.contains("resumen total") })

        val evaluation = OfferEvaluator.evaluate(
            r.offer,
            DriverSettings(minGrossPerKm = 100.0, tolerance = UncertaintyTolerance.FLEXIBLE),
        )
        assertEquals(Verdict.REVISAR, evaluation.verdict)
    }

    @Test fun ofertaClara_espanol() {
        val r = p("UberX", "$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Av. Siempre Viva 742", "Toca para aceptar")
        assertTrue(r.isLikelyOffer)
        val o = r.offer
        assertEquals(8540.0, o.fare.value!!, 0.0)
        assertEquals(1.2, o.pickupKm.value!!, 1e-9); assertEquals(4.0, o.pickupMin.value!!, 0.0)
        assertEquals(9.3, o.tripKm.value!!, 1e-9); assertEquals(18.0, o.tripMin.value!!, 0.0)
        assertTrue(o.fare.confidence >= 0.95 && o.tripKm.confidence >= 0.9 && o.pickupKm.confidence >= 0.9)
        assertEquals("UberX", o.product)
    }

    /** Formato real de Uber Driver Argentina (captura nov 2026): moneda después del número. */
    @Test fun ofertaReal_uberArgentina_arsDespuesDelNumero() {
        val r = p(
            "Uber Priority",
            "Exclusiva",
            "15.723 ARS",
            "32 min · 24.2 km · 650 ARS/km est.",
            "+2.115,00 ARS incluido para inicio",
            "A 6 min (2.0 km) de distancia",
            "Avenida Alicia Moreau de Justo, CABA",
            "Puerto Madero",
            "Viaje: 26 min (22.2 km)",
            "Avenida General San Martín 2991",
            "Lomas Del Mirador, La Matanza",
            "Aceptar",
        )
        assertTrue("Debe reconocer la oferta AR", r.isLikelyOffer)
        val o = r.offer
        assertEquals(15723.0, o.fare.value!!, 0.0)
        assertEquals(2.0, o.pickupKm.value!!, 1e-9)
        assertEquals(6.0, o.pickupMin.value!!, 0.0)
        assertEquals(22.2, o.tripKm.value!!, 1e-9)
        assertEquals(26.0, o.tripMin.value!!, 0.0)
        assertEquals("Uber Priority", o.product)
        // 650 ARS/km no debe usarse como tarifa
        assertNotEquals(650.0, o.fare.value)
    }

    @Test fun ofertaComfortCapturada_resumenYDetalleSeparanRecogidaDeViaje() {
        // Fixture anonimizada de la captura del conductor: se excluyeron las dos direcciones y el mapa.
        val lines = listOf(
            "Comfort",
            "Exclusiva",
            "23.913 ARS",
            "53 min · 42.3 km · 565 ARS/km est.",
            "5,00 (51)",
            "+430,00 ARS incluido",
            "A 5 min (1.1 km) de distancia",
            "Viaje: 48 min (41.2 km)",
            "Viaje largo (40+ min)",
            "Aceptar",
        )
        val accessible = OfferTextParser.parse(lines, DataSource.ACCESSIBILITY)
        val ocr = OfferTextParser.parse(lines, DataSource.OCR)

        assertTrue("debe reconocer la oferta con el botón Aceptar", accessible.isLikelyOffer)
        assertEquals(23_913.0, accessible.offer.fare.value!!, 0.0)
        assertEquals(1.1, accessible.offer.pickupKm.value!!, 1e-9)
        assertEquals(5.0, accessible.offer.pickupMin.value!!, 0.0)
        assertEquals(41.2, accessible.offer.tripKm.value!!, 1e-9)
        assertEquals(48.0, accessible.offer.tripMin.value!!, 0.0)
        assertEquals("formato de tarjeta Uber «5,00 (51)» dentro de una solicitud", 5.0, accessible.offer.passengerRating.value!!, 1e-9)
        assertEquals(0.85, accessible.offer.passengerRating.confidence, 1e-9)
        assertEquals("el extra incluido se informa aparte y no cambia la tarifa", 430.0, accessible.offer.includedExtra.value!!, 1e-9)
        assertTrue("OCR y accesibilidad usan el mismo formato numérico", ocr.isLikelyOffer)

        val evaluation = OfferEvaluator.evaluate(
            accessible.offer,
            DriverSettings(minGrossPerKm = 550.0, maxPickupKm = 1.5, maxPickupMin = 8.0),
        )
        assertEquals(42.3, evaluation.metrics.totalKm!!, 1e-9)
        assertEquals(53.0, evaluation.metrics.totalMin!!, 0.0)
        assertEquals(23_913.0 / 42.3, evaluation.metrics.grossPerKm!!, 1e-9)
        assertEquals(Verdict.CONVIENE, evaluation.verdict)
    }

    @Test fun ofertaListaUberPriority_meInteresaNoConfundeBonosConTarifa() {
        // Fixture anonimizada de una tarjeta elegible de la lista; no conserva mapa ni direcciones.
        val lines = listOf(
            "Uber Priority",
            "7.575 ARS",
            "29 min · 7.3 km · 1.038 ARS/km est.",
            "4,92 (348)",
            "+685,00 ARS incluido",
            "+749,00 ARS incluido para inicio",
            "A 7 min (1.1 km) de distancia",
            "Viaje: 22 min (6.2 km)",
            "Me interesa",
        )
        val accessibility = OfferTextParser.parse(lines, DataSource.ACCESSIBILITY)
        val ocr = OfferTextParser.parse(lines, DataSource.OCR)

        assertTrue("la tarjeta elegible de lista también es una oferta", accessibility.isLikelyOffer)
        assertTrue("el mismo texto debe funcionar con OCR local", ocr.isLikelyOffer)
        assertEquals(7_575.0, accessibility.offer.fare.value!!, 0.0)
        assertEquals("no sumar bonos ni el ARS/km estimado a la tarifa", 7_575.0, ocr.offer.fare.value!!, 0.0)
        assertEquals(1.1, accessibility.offer.pickupKm.value!!, 1e-9)
        assertEquals(7.0, accessibility.offer.pickupMin.value!!, 0.0)
        assertEquals(6.2, accessibility.offer.tripKm.value!!, 1e-9)
        assertEquals(22.0, accessibility.offer.tripMin.value!!, 0.0)
        assertEquals("Uber Priority", accessibility.offer.product)
        assertEquals("formato de tarjeta Uber «4,92 (348)»", 4.92, accessibility.offer.passengerRating.value!!, 1e-9)
        assertEquals("suma los dos «+X ARS incluido»", 1_434.0, accessibility.offer.includedExtra.value!!, 1e-9)

        val evaluation = OfferEvaluator.evaluate(accessibility.offer, DriverSettings())
        assertEquals(7.3, evaluation.metrics.totalKm!!, 1e-9)
        assertEquals(29.0, evaluation.metrics.totalMin!!, 0.0)
        assertEquals(7_575.0 / 7.3, evaluation.metrics.grossPerKm!!, 1e-9)
    }

    @Test fun ofertaClara_ingles_millas() {
        val o = p("UberX", "$12", "5 mins (1.6 mi) away", "12 mins (5.1 mi) trip").offer
        assertEquals(1.6 * 1.609344, o.pickupKm.value!!, 1e-6)
        assertEquals(5.1 * 1.609344, o.tripKm.value!!, 1e-6)
        assertEquals(12.0, o.tripMin.value!!, 0.0)
    }

    @Test fun horasYMinutos() {
        val o = p("$ 25.000", "A 3 min (800 m)", "Viaje de 1 h 5 min (42,7 km)").offer
        assertEquals(65.0, o.tripMin.value!!, 0.0)
        assertEquals(0.8, o.pickupKm.value!!, 1e-9)
    }

    @Test fun sinEtiquetas_porOrden_confianzaMedia() {
        val o = p("$ 8.540", "4 min (1,2 km)", "18 min (9,3 km)").offer
        assertEquals(1.2, o.pickupKm.value!!, 1e-9)
        assertEquals(9.3, o.tripKm.value!!, 1e-9)
        assertTrue(o.tripKm.confidence in 0.6..0.8)
    }

    @Test fun unSoloPar_ambiguo_bajaConfianza() {
        val o = p("$ 8.540", "18 min (9,3 km)").offer
        assertTrue(o.tripKm.confidence < 0.5)
        val e = OfferEvaluator.evaluate(o, DriverSettings(minGrossPerKm = 100.0))
        assertEquals(Verdict.REVISAR, e.verdict)
    }

    @Test fun textoParcial_soloTarifaNoSePresentaComoOfertaEntendida() {
        val r = p("Comfort", "$ 12.300", "Solicitud nueva", "Toca para aceptar")
        assertFalse(r.isLikelyOffer)
        assertEquals(12300.0, r.offer.fare.value!!, 0.0)
        assertNull(r.offer.tripKm.value)
        assertNull(r.offer.tripMin.value)
    }

    @Test fun faltanteTarifaKmOMinutosNoSeCompletaNiSeDeclaraOfertaEntendida() {
        assertFalse(p("Solicitud nueva", "Viaje de 18 min (9,3 km)").isLikelyOffer)
        assertFalse(p("$ 8.540", "Solicitud nueva", "Viaje de 18 min").isLikelyOffer)
        assertFalse(p("$ 8.540", "Solicitud nueva", "Viaje de 9,3 km").isLikelyOffer)
        val reverseFragments = p("Solicitud nueva", "$ 8.540", "Viaje", "9,3 km", "18 min")
        assertTrue(reverseFragments.isLikelyOffer)
        assertEquals(9.3, reverseFragments.offer.tripKm.value!!, 1e-9)
        assertEquals(18.0, reverseFragments.offer.tripMin.value!!, 0.0)
    }

    @Test fun noEsOferta() {
        assertFalse(p("Estás en línea", "Buscando viajes").isLikelyOffer)
        assertFalse(p("Ganancias de hoy", "Ver detalles").isLikelyOffer)
        assertFalse(p("Viaje completado", "UberX", "$ 8.540", "Viaje: 18 min (9,3 km)").isLikelyOffer)
    }

    @Test fun bonosYTarifasPorUnidadSeIgnoran() {
        val o = p("$ 8.540", "+$ 500 incluido por promoción", "$ 1.200/h", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)").offer
        assertEquals(8540.0, o.fare.value!!, 0.0)
        assertTrue(o.fare.confidence >= 0.9)
    }

    @Test fun variosImportes_ambiguo() {
        val o = p("$ 8.540", "$ 9.100", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)").offer
        assertTrue(o.fare.confidence < 0.7)
    }

    @Test fun ocr_correccionesYFactor() {
        val o = p("S 8.540", "A 4 rnin (1,2 krn)", "Viaje de 18 min (9,3 km)", src = DataSource.OCR).offer
        assertEquals(8540.0, o.fare.value!!, 0.0)
        assertEquals(1.2, o.pickupKm.value!!, 1e-9)
        assertEquals(DataSource.OCR, o.fare.source)
        assertTrue("OCR reduce confianza", o.fare.confidence < 1.0)
    }

    @Test fun ocr_lineasEnDistintoOrdenYFormatoDistanciaPrimero() {
        val o = p("Recogida", "1,2 km · 4 min", "$8.540", "Viaje", "9,3 km · 18 min", src = DataSource.OCR).offer
        assertEquals(1.2, o.pickupKm.value!!, 1e-9)
        assertEquals(9.3, o.tripKm.value!!, 1e-9)
        assertEquals(18.0, o.tripMin.value!!, 0.0)
    }

    @Test fun espaciosNoSeparables() {
        val o = p("$\u00A08.540", "A\u00A04\u00A0min (1,2\u00A0km)", "Viaje de 18 min (9,3 km)").offer
        assertEquals(8540.0, o.fare.value!!, 0.0)
        assertEquals(1.2, o.pickupKm.value!!, 1e-9)
    }

    @Test fun ratingPasajeroSoloConEtiquetaExplicita() {
        val r = p("Comfort", "$ 13.358", "Solicitud nueva", "Calificación del pasajero: 4,92", "Viaje: 18 min (9,3 km)")
        assertTrue(r.isLikelyOffer)
        assertEquals(4.92, r.offer.passengerRating.value!!, 1e-9)
        assertEquals(DataSource.ACCESSIBILITY, r.offer.passengerRating.source)
        assertNull(p("UberX", "$ 8.540", "Solicitud nueva", "Tu calificación 4,98", "Conductor 4,9").offer.passengerRating.value)
        assertEquals(4.92, p("UberX", "$ 8.540", "Solicitud nueva", "Calificación del pasajero 4,92", "Calificación del usuario 4,80").offer.passengerRating.value!!, 1e-9)
        assertNull(p("UberX", "$ 8.540", "Solicitud nueva", "User rating 4.90").offer.passengerRating.value)
        assertNull(p("UberX", "$ 8.540", "Solicitud nueva", "Calificación del pasajero 5,2").offer.passengerRating.value)
    }

    @Test fun tarifaYParDeRutaFragmentadosEnEventosDeAccesibilidad() {
        val r = p("UberX", "$", "13.358", "Solicitud nueva", "Viaje", "18 min", "9,3 km")
        assertTrue(r.isLikelyOffer)
        assertEquals(13_358.0, r.offer.fare.value!!, 0.0)
        assertEquals(9.3, r.offer.tripKm.value!!, 1e-9)
        assertEquals(18.0, r.offer.tripMin.value!!, 0.0)
    }

    @Test fun ofertasDeOtrasApps_palabrasDeContexto() {
        val indrive = p("inDrive", "Ofrecé tu tarifa", "$ 6.500", "A 4 min (1,8 km)", "Viaje: 22 min (9,3 km)")
        assertTrue(indrive.isLikelyOffer)
        assertEquals(6_500.0, indrive.offer.fare.value!!, 0.0)
        val didi = p("DiDi Express", "Nuevo pedido", "$ 7.200", "A 5 min (2,0 km)", "Viaje: 25 min (10,0 km)")
        assertTrue(didi.isLikelyOffer)
        assertEquals("DiDi Express", didi.offer.product)
    }

    @Test fun ratingFormatoUber_soloDentroDeUnaSolicitud() {
        // En la pantalla principal la calificación visible es la del conductor: no se toma.
        assertNull(p("Conectado", "4,95 (1200)", "Buscando viajes").offer.passengerRating.value)
        // Sin tarifa tampoco.
        assertNull(p("Solicitud nueva", "4,95 (120)").offer.passengerRating.value)
        // Dos calificaciones distintas: ambigua, no se elige.
        assertNull(p("UberX", "$ 8.540", "Solicitud nueva", "4,95 (120)", "4,80 (33)").offer.passengerRating.value)
        // La etiqueta explícita manda sobre el formato «(N)».
        assertEquals(4.7, p("UberX", "$ 8.540", "Solicitud nueva", "Calificación del pasajero 4,70", "4,95 (120)").offer.passengerRating.value!!, 1e-9)
    }

    @Test fun dinamicaVisibleEnElMapa_soloNumerosYSinOfertas() {
        val map = OfferTextParser.readVisibleSurge(listOf("Conectado", "+$230", "+$ 5.800", "Buscando viajes"), DataSource.OCR)!!
        assertEquals(5_800.0, map.maxArs!!, 1e-9)
        assertEquals(2, map.labels)
        val ars = OfferTextParser.readVisibleSurge(listOf("+5.800 ARS", "+ARS 900"), DataSource.ACCESSIBILITY)!!
        assertEquals(5_800.0, ars.maxArs!!, 1e-9)
        val mult = OfferTextParser.readVisibleSurge(listOf("Estás en línea", "1,4x", "x1.8"), DataSource.ACCESSIBILITY)!!
        assertEquals(1.8, mult.maxMultiplier!!, 1e-9)
        assertNull(mult.maxArs)
        // Ganancias, tarjetas de solicitud y extras incluidos no son dinámica del mapa.
        assertNull(OfferTextParser.readVisibleSurge(listOf("Ganancias", "+$5.800"), DataSource.ACCESSIBILITY))
        assertNull(OfferTextParser.readVisibleSurge(listOf("UberX", "$ 8.540", "+$230", "Aceptar"), DataSource.ACCESSIBILITY))
        assertNull(OfferTextParser.readVisibleSurge(listOf("+430,00 ARS incluido"), DataSource.ACCESSIBILITY))
        // Sin «+» o fuera de rango no cuenta.
        assertNull(OfferTextParser.readVisibleSurge(listOf("$5.800", "Conectado"), DataSource.ACCESSIBILITY))
        assertNull(OfferTextParser.readVisibleSurge(listOf("+$20"), DataSource.ACCESSIBILITY))
    }
}
