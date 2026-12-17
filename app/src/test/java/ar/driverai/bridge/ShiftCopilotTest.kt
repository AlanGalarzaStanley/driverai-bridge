package ar.driverai.bridge

import ar.driverai.bridge.copilot.CopilotFeedback
import ar.driverai.bridge.copilot.CopilotLogEntry
import ar.driverai.bridge.copilot.CopilotLogStats
import ar.driverai.bridge.copilot.OfferPulse
import ar.driverai.bridge.copilot.OfferPulseCalc
import ar.driverai.bridge.copilot.ShiftAction
import ar.driverai.bridge.copilot.VisibleSurge
import ar.driverai.bridge.copilot.AlertGate
import ar.driverai.bridge.copilot.ShiftMove
import ar.driverai.bridge.copilot.RemoteCopilotContract
import ar.driverai.bridge.data.TripStatus
import ar.driverai.bridge.copilot.ZoneLearning
import ar.driverai.bridge.data.HistoryEntry
import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.copilot.ShiftCopilot
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.Contribution
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.RadarForecast
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.ZoneWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ShiftCopilotTest {
    private val tz = ZoneId.of("America/Argentina/Buenos_Aires")
    private val city = Cities.AMBA
    private val min = 60_000L
    // Miércoles 11:00: velocidad supuesta 24 km/h (fuera de hora pico).
    private val now = LocalDateTime.of(2026, 11, 25, 11, 0).atZone(tz).toInstant().toEpochMilli()
    private val fmt: (Long) -> String = { t -> val z = java.time.Instant.ofEpochMilli(t).atZone(tz); "%02d:%02d".format(z.hour, z.minute) }

    private fun pattern(p: Double) = Contribution("Patrón de la hora", p, 0.7, SignalOrigin.PATRON_GENERAL)
    private fun event(p: Double) = Contribution("Show en el estadio", p, 0.75, SignalOrigin.API_PUBLICA, "s1", "fuente-test")

    /** Pronóstico sintético: cada zona tiene un índice por franja (función de la franja 0..11). */
    private fun forecast(conf: Double = 0.7, zones: Map<String, (Int) -> Pair<Int, Boolean>>): RadarForecast {
        val ws = zones.flatMap { (id, fn) ->
            (0 until 12).map { i ->
                val (idx, concrete) = fn(i)
                val start = now + i * 30 * min
                ZoneWindow(id, city.zone(id)!!.name, start, start + 30 * min, idx, conf,
                    if (concrete) listOf(pattern(20.0), event(idx - 20.0)) else listOf(pattern(idx.toDouble())))
            }
        }
        return RadarForecast(city.id, now, 30, ws, emptyList(), emptyList())
    }

    @Test fun zonaCercanaMuchoMasAlta_recomiendaMoverseConMotivoYTraslado() {
        val f = forecast(zones = mapOf("palermo" to { _ -> 30 to false }, "villa_crespo" to { _ -> 80 to true }))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.MOVERSE, b.move.action)
        assertEquals("villa_crespo", b.move.targetZoneId)
        assertNotNull(b.move.travel)
        assertTrue(b.move.travel!!.minutes in 3..20)
        assertTrue((b.move.netGainPct ?: 0) >= 15)
        assertTrue(b.move.reasons.any { it.contains("viaje vacío") })
    }

    @Test fun zonaLejana_elViajeVacioSeComeLaVentaja() {
        val f = forecast(zones = mapOf("palermo" to { _ -> 60 to false }, "la_plata" to { _ -> 95 to true }))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertNotEquals(ShiftAction.MOVERSE, b.move.action)
    }

    @Test fun costoDelTrasladoEnMinutos_puedeVolverQuedarseLaMejorOpcion() {
        val zones = mapOf<String, (Int) -> Pair<Int, Boolean>>("palermo" to { _ -> 50 to false }, "caballito" to { _ -> 75 to true })
        val sinCosto = ShiftCopilot.build(forecast(zones = zones), city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.MOVERSE, sinCosto.move.action)
        // Costo por km muy alto contra un $/h bajo: el traslado equivale a muchos minutos de trabajo.
        val conCosto = ShiftCopilot.build(forecast(zones = zones), city, "palermo", now, costPerKm = 2_000.0, referenceGrossPerHour = 6_000.0, fmt = fmt)
        assertNotEquals(ShiftAction.MOVERSE, conCosto.move.action)
    }

    @Test fun sinZonaActual_pideReferenciaYMuestraLaMejor() {
        val f = forecast(zones = mapOf("palermo" to { _ -> 30 to false }, "recoleta" to { _ -> 70 to true }))
        val b = ShiftCopilot.build(f, city, null, now, fmt = fmt)
        assertEquals(ShiftAction.SIN_REFERENCIA, b.move.action)
        assertEquals("recoleta", b.move.targetZoneId)
    }

    @Test fun picoConcretoMasTarde_indicaCuandoSalir() {
        // Núñez sube fuerte desde la franja 6 (3 h después); ahora está igual que Palermo.
        val f = forecast(zones = mapOf(
            "palermo" to { _ -> 40 to false },
            "nunez" to { i -> if (i >= 6) 85 to true else 40 to false },
        ))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.PREPARARSE, b.move.action)
        assertEquals("nunez", b.move.targetZoneId)
        val leave = b.move.leaveAt!!
        assertTrue(leave > now && leave < now + 180 * min)
        assertTrue(b.move.title.contains("salí a Núñez"))
    }

    @Test fun pocaConfianzaYSoloPatron_noRecomiendaTraslados() {
        val f = forecast(conf = 0.3, zones = mapOf("palermo" to { _ -> 40 to false }, "villa_crespo" to { _ -> 70 to false }))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.POCA_EVIDENCIA, b.move.action)
    }

    @Test fun pronosticoReal_conShow_armaMomentosConFuente() {
        val start = now + 3 * 60 * min
        val s = DemandSignal("x", SignalKind.EVENTO_SHOW, SignalOrigin.API_PUBLICA, "Show", "nunez", start, start + 150 * min, 0.8, 0.75, "fuente-test", null, start, "monumental")
        val f = DemandRadar.forecast(city, listOf(s), now, horizonHours = 12)
        val b = ShiftCopilot.build(f, city, "caballito", now, costPerKm = 150.0, referenceGrossPerHour = 12_000.0, fmt = fmt)
        assertTrue(b.moments.any { it.concrete && it.detail.contains("fuente-test") })
        assertTrue(b.bestNow.isNotEmpty())
        assertTrue(b.move.reasons.isNotEmpty())
    }

    @Test fun velocidadSupuesta_horaPicoMasLenta() {
        val pico = LocalDateTime.of(2026, 11, 25, 18, 0).atZone(tz).toInstant().toEpochMilli()
        val noche = LocalDateTime.of(2026, 11, 25, 2, 0).atZone(tz).toInstant().toEpochMilli()
        assertTrue(ShiftCopilot.speedKmh(pico, tz) < ShiftCopilot.speedKmh(now, tz))
        assertTrue(ShiftCopilot.speedKmh(noche, tz) > ShiftCopilot.speedKmh(now, tz))
    }

    private fun offer(at: Long, conviene: Boolean, zone: String? = "palermo", source: DataSource = DataSource.ACCESSIBILITY, gph: Double = 15_000.0) =
        HistoryEntry(at = at, verdict = if (conviene) "CONVIENE" else "NO_CONVIENE", fare = 5000.0, totalKm = 8.0, totalMin = 20.0,
            grossPerKm = 625.0, grossPerHour = gph, source = source, id = "o$at", originZoneId = zone)

    @Test fun pulso_cuentaSoloOfertasLeidasEnElTurnoYLaZona() {
        val shift = now - 60 * min
        val e = listOf(
            offer(now - 5 * min, true), offer(now - 10 * min, true), offer(now - 20 * min, false),
            offer(now - 8 * min, true, zone = "recoleta"),            // otra zona
            offer(now - 6 * min, true, source = DataSource.MANUAL),   // cargada a mano
            offer(now - 90 * min, true),                              // antes del turno
        )
        val p = OfferPulseCalc.pulse(e, now, shift, "palermo")!!
        assertEquals(3, p.offers)
        assertEquals(2, p.convienen)
        assertEquals(5, p.minutesSinceLast)
        assertTrue(p.hot)
        assertEquals(null, OfferPulseCalc.pulse(e, now, null, "palermo"))
    }

    @Test fun pulsoSeco_cuentaDesdeElInicioDelTurno() {
        val p = OfferPulseCalc.pulse(emptyList(), now, now - 25 * min, "palermo")!!
        assertEquals(25, p.minutesSinceLast)
        assertTrue(p.dry)
    }

    @Test fun zonaCaliente_observadoGanaAlPronosticoYNoTeMueve() {
        val zones = mapOf<String, (Int) -> Pair<Int, Boolean>>("palermo" to { _ -> 30 to false }, "villa_crespo" to { _ -> 80 to true })
        val hot = OfferPulse(30, offers = 5, convienen = 3, minutesSinceLast = 2, medianGrossPerHour = 16_000.0)
        // Sin pulso se mueve (ver primer test); con trabajo entrando, el factor +25 % no alcanza para 30 vs 80,
        // así que comprobamos el caso más justo: zona cercana algo mejor.
        val near = mapOf<String, (Int) -> Pair<Int, Boolean>>("palermo" to { _ -> 50 to false }, "villa_crespo" to { _ -> 66 to true })
        val sin = ShiftCopilot.build(forecast(zones = near), city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.MOVERSE, sin.move.action)
        val con = ShiftCopilot.build(forecast(zones = near), city, "palermo", now, pulse = hot, fmt = fmt)
        assertEquals(ShiftAction.QUEDARSE, con.move.action)
        assertTrue(con.move.observed)
        assertTrue(con.move.reasons.first().startsWith("Observado: 5 ofertas"))
        assertTrue(zones.isNotEmpty())
    }

    @Test fun zonaSeca_bajaElUmbralYSugiereMoverse() {
        val near = mapOf<String, (Int) -> Pair<Int, Boolean>>("palermo" to { _ -> 50 to false }, "villa_crespo" to { _ -> 56 to false })
        val sin = ShiftCopilot.build(forecast(zones = near), city, "palermo", now, fmt = fmt)
        assertNotEquals(ShiftAction.MOVERSE, sin.move.action)
        val dry = OfferPulse(30, offers = 0, convienen = 0, minutesSinceLast = 28, medianGrossPerHour = null)
        val con = ShiftCopilot.build(forecast(zones = near), city, "palermo", now, pulse = dry, fmt = fmt)
        assertEquals(ShiftAction.MOVERSE, con.move.action)
        assertTrue(con.move.reasons.first().contains("28 min sin ofertas"))
    }

    @Test fun aprendizaje_requiereMuestrasYAcotaElFactor() {
        val tzLocal = tz
        val e = (1..6).map { offer(now - it * 86_400_000L, conviene = true, zone = "palermo") } +
            (1..6).map { offer(now - it * 86_400_000L - 1000, conviene = false, zone = "recoleta") } +
            (1..3).map { offer(now - it * 86_400_000L - 2000, conviene = true, zone = "belgrano") }
        val l = OfferPulseCalc.learning(e, now, tzLocal)
        assertEquals(setOf("palermo", "recoleta"), l.keys)
        val f = ShiftCopilot.learningFactors(l)
        assertEquals(1.2, f["palermo"]!!, 1e-9)
        assertEquals(0.85, f["recoleta"]!!, 1e-9)
        assertTrue("con una sola zona no se corrige", ShiftCopilot.learningFactors(mapOf("x" to ZoneLearning("x", 10, 0.5, null))).isEmpty())
        assertTrue(ShiftCopilot.learningFactors(mapOf("x" to ZoneLearning("x", 0, 0.5, null), "y" to ZoneLearning("y", 0, 0.5, null))).isEmpty())
    }

    @Test fun bitacora_resultadosYCsvSinDatosPersonales() {
        val e1 = CopilotLogEntry("a", now - 90 * min, ShiftAction.MOVERSE.name, "Movete a Palermo", "recoleta", "palermo", 30, 0.7, true, false, false, CopilotFeedback.VOY.name)
        val e2 = CopilotLogEntry("b", now - 50 * min, ShiftAction.QUEDARSE.name, "Quedate en Palermo", "palermo", "palermo", null, 0.6, false, true, false)
        val h = listOf(offer(now - 80 * min, true), offer(now - 75 * min, true), offer(now - 40 * min, false))
        val out = CopilotLogStats.outcomes(listOf(e1, e2), h)
        assertEquals(2, out[0].convienen30)
        assertEquals(10, out[0].firstOfferMin)
        val st = CopilotLogStats.stats(out, now)
        assertEquals(1, st.followedMoves)
        assertEquals(2.0, st.convienenAfterFollowedMove!!, 1e-9)
        assertEquals(0.0, st.convienenAfterStay!!, 1e-9)
        val csv = CopilotLogStats.csv(out, tz, "Chofer, 7")
        assertTrue(csv.lines().first().startsWith("conductor,hora,accion"))
        assertTrue(csv.contains("Chofer  7,"))
        assertEquals(3, csv.trim().lines().size)
    }

    @Test fun extraIncluidoEnLasTarjetas_esSenalObservadaDeDemanda() {
        val shift = now - 60 * min
        val e = listOf(
            offer(now - 5 * min, false).copy(includedExtraArs = 685.0),
            offer(now - 12 * min, false).copy(includedExtraArs = 1_434.0),
        )
        val p = OfferPulseCalc.pulse(e, now, shift, "palermo")!!
        assertEquals(2, p.withExtra)
        assertEquals(1_434.0, p.maxExtraArs!!, 1e-9)
        assertTrue(p.extraOnOffers && p.hot && !p.ritmo && !p.dry)
        val near = mapOf<String, (Int) -> Pair<Int, Boolean>>("palermo" to { _ -> 50 to false }, "villa_crespo" to { _ -> 66 to true })
        val b = ShiftCopilot.build(forecast(zones = near), city, "palermo", now, pulse = p, fmt = fmt)
        assertEquals(ShiftAction.QUEDARSE, b.move.action)
        assertEquals("Quedate en Palermo: están pagando extra", b.move.title)
        assertTrue(b.move.reasons.first().contains("hasta +$1.434"))
    }

    @Test fun dinamicaVisible_venceYSeAtribuyeSoloALaZonaElegida() {
        val s = VisibleSurge(now - 3 * min, "UBER", "palermo", 5_800.0, null, 2, 0.85)
        val p = OfferPulseCalc.pulse(emptyList(), now, now - 40 * min, "palermo", s)!!
        assertNotNull(p.visibleSurge)
        assertTrue("con dinámica visible no es zona seca aunque no lleguen ofertas", p.hot && !p.dry)
        val near = mapOf<String, (Int) -> Pair<Int, Boolean>>("palermo" to { _ -> 50 to false }, "villa_crespo" to { _ -> 66 to true })
        val b = ShiftCopilot.build(forecast(zones = near), city, "palermo", now, pulse = p, fmt = fmt)
        assertEquals("Quedate en Palermo: hay dinámica cerca tuyo", b.move.title)
        assertTrue(b.move.reasons.first().startsWith("Observado: Uber marca dinámica de hasta +$5.800"))
        assertTrue(b.move.reasons.first().contains("no ve en qué punto"))
        // Vencida, de otra zona o demasiado baja: no se usa.
        assertEquals(null, VisibleSurge.relevant(s.copy(at = now - 13 * min), now, "palermo"))
        assertEquals(null, VisibleSurge.relevant(s, now, "recoleta"))
        assertEquals(null, VisibleSurge.relevant(s.copy(maxArs = 100.0), now, "palermo"))
    }

    @Test fun conTrabajoEntrando_noTeMandaASalirAunqueHayaPicoCerca() {
        val f = forecast(zones = mapOf(
            "palermo" to { _ -> 40 to false },
            "nunez" to { i -> if (i >= 1) 85 to true else 40 to false },
        ))
        val hot = OfferPulse(30, offers = 5, convienen = 3, minutesSinceLast = 2, medianGrossPerHour = 16_000.0)
        val con = ShiftCopilot.build(f, city, "palermo", now, pulse = hot, fmt = fmt)
        assertNotEquals(ShiftAction.MOVERSE, con.move.action)
    }

    @Test fun seco_noCuentaElTrasladoNiElViajeEnCurso() {
        val shift = now - 180 * min
        // Recién eligió la zona: no está seco aunque el turno lleve 3 h sin ofertas acá.
        val p1 = OfferPulseCalc.pulse(emptyList(), now, shift, "palermo", zoneSetAt = now - 5 * min)!!
        assertEquals(5, p1.minutesSinceLast)
        assertTrue(!p1.dry)
        // Aceptó un viaje de 40 min hace 45 min: cuenta desde que terminó (~5 min).
        val trip = offer(now - 45 * min, true, zone = "recoleta").copy(tripStatus = TripStatus.ACCEPTED, totalMin = 40.0)
        val p2 = OfferPulseCalc.pulse(listOf(trip), now, shift, "palermo")!!
        assertEquals(5, p2.minutesSinceLast)
    }

    @Test fun alertas_noSeRepitenSiLaRecomendacionOscila() {
        val move = ShiftMove(ShiftAction.MOVERSE, "Movete a Palermo", listOf("Motivo"), targetZoneId = "palermo", targetZoneName = "Palermo")
        val a = AlertGate.alertFor(move, now)!!
        val sent = mutableMapOf<String, Long>()
        assertTrue(AlertGate.shouldAlert(a, now, sent))
        sent[AlertGate.slotOf(a)] = now
        // Vuelve a QUEDARSE y otra vez a MOVERSE a los 6 min: no suena.
        assertEquals(null, AlertGate.alertFor(move.copy(action = ShiftAction.QUEDARSE), now + 3 * min))
        assertTrue(!AlertGate.shouldAlert(AlertGate.alertFor(move, now + 6 * min)!!, now + 6 * min, sent))
        assertTrue(AlertGate.shouldAlert(a, now + 21 * min, sent))
        // La hora de salida es otro aviso distinto del «movete».
        val prep = move.copy(action = ShiftAction.PREPARARSE, leaveAt = now + 3 * min)
        val salida = AlertGate.alertFor(prep, now)!!
        assertTrue(salida.key.endsWith("@salida"))
        assertTrue(AlertGate.shouldAlert(salida, now, sent))
    }

    @Test fun iaRemota_tapaTelefonosMailsYDirecciones() {
        val r = RemoteCopilotContract.redact("Llevo a alguien a Av. Corrientes 1234, tel 11 5555-1234 o juan@mail.com. ¿Conviene $ 8.500 por 12 km a las 18 hs?")
        assertTrue(r, !r.contains("1234"))
        assertTrue(r, !r.contains("5555"))
        assertTrue(r, !r.contains("juan@"))
        assertTrue(r, r.contains("8.500") && r.contains("12 km") && r.contains("18 hs"))
        assertEquals("¿Conviene ir a Palermo ahora?", RemoteCopilotContract.redact("¿Conviene ir a Palermo ahora?"))
        val r2 = RemoteCopilotContract.redact("Dejé un pasajero en Santa Fe 3200 y estoy libre")
        assertTrue(r2, !r2.contains("3200"))
    }
}
