package ar.driverai.bridge

import ar.driverai.bridge.intel.CategoricalConfidence
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.EvidenceType
import ar.driverai.bridge.intel.PredictiveReport
import ar.driverai.bridge.intel.PredictiveReportMapper
import ar.driverai.bridge.intel.PredictiveReportValidator
import ar.driverai.bridge.intel.PredictiveSignal
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.SignalFactType
import ar.driverai.bridge.intel.SourceRef
import ar.driverai.bridge.intel.ZoneForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveReportTest {
    private val now = 1_800_000_000_000L
    private val h = 3_600_000L
    private val zones = setOf("nunez", "almagro", "palermo", "aeroparque")
    private val src = SourceRef("Agenda oficial", "Club X", "https://ejemplo.test/e", now - h, now - 10 * 60_000L)

    private fun sig(
        id: String = "s1", evidence: EvidenceType = EvidenceType.CONFIRMED, zoneIds: List<String> = listOf("nunez"),
        start: Long = now + h, end: Long? = now + 3 * h, sources: List<SourceRef> = listOf(src),
        conf: CategoricalConfidence = CategoricalConfidence.ALTA, capacity: Int? = 85_000, attendance: Int? = null,
        kind: SignalKind = SignalKind.EVENTO_DEPORTIVO, venue: String? = "monumental", title: String = "Partido X",
    ) = PredictiveSignal(id, kind, title, zoneIds, venue, start, end, null, null, "salida", evidence, sources, conf, capacity, attendance, emptyList())

    private fun report(signals: List<PredictiveSignal> = listOf(sig()), forecasts: List<ZoneForecast> = emptyList(), version: Int = 1,
                       validUntil: Long? = now + 6 * h, noData: List<String> = emptyList()) =
        PredictiveReport(version, now - 5 * 60_000L, now, validUntil, "resumen", signals, forecasts, noData, emptyList())

    private fun validate(r: PredictiveReport) = PredictiveReportValidator.validate(r, now, zones)

    @Test fun informeValido_seAceptaConConfianzaLimitadaPorEvidencia() {
        val r = validate(report())
        assertTrue(r.usable)
        assertEquals(1, r.signals.size)
        assertEquals(0.75, r.signals[0].confidence, 1e-9)           // ALTA y oficial: 0.75 < tope 0.90
        val ia = validate(report(listOf(sig(evidence = EvidenceType.AI_INFERENCE, sources = emptyList()))))
        assertEquals(0.45, ia.signals[0].confidence, 1e-9)           // inferencia de IA: tope 0.45
        assertTrue(ia.signals[0].notes.any { it.contains("no verificada") })
    }

    @Test fun versionNoSoportadaOVencido_noSeUsa() {
        assertFalse(validate(report(version = 2)).usable)
        val old = validate(report(validUntil = now - 1))
        assertFalse(old.usable)
        assertTrue(old.warnings.any { it.contains("vencido") })
    }

    @Test fun cuarentena_conMotivoParaCadaCaso() {
        val r = validate(report(listOf(
            sig("a", evidence = EvidenceType.NO_DATA),
            sig("b", zoneIds = listOf("narnia")),
            sig("c", zoneIds = emptyList(), venue = null),
            sig("d", start = now + 2 * h, end = now + h),
            sig("e", start = now - 10 * h, end = now - 8 * h),
            sig("f", sources = emptyList()),
            sig("ok"),
        )))
        val byId = r.quarantined.associate { it.id to it.reason }
        assertEquals("Sin datos: no se usa como señal.", byId["a"])
        assertEquals("Zona desconocida.", byId["b"])
        assertEquals("Sin ubicación.", byId["c"])
        assertEquals("El fin es anterior al inicio.", byId["d"])
        assertEquals("Vencida.", byId["e"])
        assertTrue(byId["f"]!!.startsWith("Sin fuente"))
        assertEquals(listOf("ok"), r.signals.map { it.signal.id })
    }

    @Test fun recintoFueraDelCatalogoSinZona_noSeVuelveSenalDeCiudad() {
        // Regresión Campo Argentino de Polo: un evento real cuyo recinto la IA no puede mapear a una zona
        // no debe desaparecer en silencio ni sumar puntos a todas las zonas como si fuera de toda la ciudad.
        val polo = sig("polo", zoneIds = emptyList(), venue = "recinto_nuevo", title = "Final Abierto de Polo")
        val r = PredictiveReportValidator.validate(report(listOf(polo)), now, zones, setOf("monumental"))
        assertTrue(r.signals.isEmpty())
        val q = r.quarantined.single()
        assertEquals("Final Abierto de Polo", q.title)
        assertTrue(q.reason.startsWith("Recinto fuera del catálogo"))
        // Sin catálogo de recintos (llamadas antiguas), el mapper igual impide convertirla en señal de ciudad.
        val legacy = PredictiveReportValidator.validate(report(listOf(polo)), now, zones)
        assertEquals(1, legacy.signals.size)
        assertTrue(PredictiveReportMapper.toDemandSignals(legacy, Cities.AMBA, now).isEmpty())
        // Un recinto conocido sin zona explícita se resuelve por catálogo.
        val known = sig("polo2", zoneIds = emptyList(), venue = "campo_polo", title = "Final Abierto de Polo")
        val ok = PredictiveReportValidator.validate(report(listOf(known)), now, zones, Cities.AMBA.venues.map { it.id }.toSet())
        assertEquals("palermo", PredictiveReportMapper.toDemandSignals(ok, Cities.AMBA, now).single().zoneId)
        // Clima sin lugar sí es de toda la ciudad.
        val clima = sig("clima", kind = SignalKind.CLIMA, zoneIds = emptyList(), venue = null, capacity = null, title = "Alerta por tormentas")
        val c = validate(report(listOf(clima)))
        assertEquals(listOf("clima"), c.signals.map { it.signal.id })
    }

    @Test fun fuenteSinFechaDeVerificacion_bajaLaConfianza() {
        val sinFecha = src.copy(checkedAt = null)
        val r = validate(report(listOf(sig(sources = listOf(sinFecha)))))
        assertEquals(0.50, r.signals[0].confidence, 1e-9)
        assertTrue(r.signals[0].notes.any { it.contains("verificación") })
    }

    @Test fun evidenciaConfirmadaSinUrlHttps_vaACuarentena() {
        val noUrl = src.copy(url = null)
        val r = validate(report(listOf(sig(sources = listOf(noUrl)))))
        assertTrue(r.signals.isEmpty())
        assertTrue(r.quarantined.single().reason.contains("URL HTTPS"))
    }

    @Test fun asistenciaMayorQueAforo_seDescarta() {
        val r = validate(report(listOf(sig(capacity = 10_000, attendance = 50_000))))
        assertNull(r.signals[0].attendance)
        assertTrue(r.warnings.any { it.contains("supera el aforo") })
        val ok = validate(report(listOf(sig(capacity = 85_000, attendance = 60_000))))
        assertEquals(60_000, ok.signals[0].attendance)
    }

    @Test fun duplicados_quedaLaEvidenciaMasFuerte() {
        val r = validate(report(listOf(
            sig("ia", evidence = EvidenceType.AI_INFERENCE, sources = emptyList()),
            sig("of", evidence = EvidenceType.CONFIRMED),
        )))
        assertEquals(listOf("of"), r.signals.map { it.signal.id })
        assertTrue(r.warnings.any { it.contains("Duplicado fusionado") })
    }

    @Test fun pronosticos_nivelDesdeIndiceYSinDatosNoEsCero() {
        val f = ZoneForecast("nunez", now, now + 2 * h, null, 82, CategoricalConfidence.ALTA, "salida de estadio")
        val sinNada = ZoneForecast("almagro", now, now + 2 * h, null, null, CategoricalConfidence.MEDIA, null)
        val fuera = ZoneForecast("palermo", now, now + 2 * h, null, 140, CategoricalConfidence.MEDIA, null)
        val vencido = ZoneForecast("aeroparque", now - 3 * h, now - 2 * h, DemandLevel.ALTA, 70, CategoricalConfidence.MEDIA, null)
        val r = validate(report(signals = emptyList(), forecasts = listOf(f, sinNada, fuera, vencido), noData = listOf("palermo", "narnia")))
        assertEquals(DemandLevel.MUY_ALTA, r.forecasts.first { it.forecast.zoneId == "nunez" }.level)
        assertEquals(0.55, r.forecasts.first { it.forecast.zoneId == "nunez" }.confidence, 1e-9)   // tope de pronóstico de IA
        assertTrue(r.quarantined.any { it.id == "pronóstico:almagro" && it.reason == "Sin nivel ni índice." })
        assertTrue(r.quarantined.any { it.id == "pronóstico:aeroparque" && it.reason == "Vencido." })
        assertTrue(r.forecasts.none { it.forecast.zoneId == "palermo" })                           // índice 140 y sin nivel: cuarentena
        assertEquals(listOf("palermo"), r.noDataZones)                                              // zona desconocida se filtra
    }

    @Test fun nivelesDelIndice_coincidenConLosDelMotor() {
        for (i in listOf(0, 34, 35, 59, 60, 79, 80, 100)) {
            assertEquals(ar.driverai.bridge.intel.ZoneWindow("z", "Z", 0, 1, i, 0.5, emptyList()).level, PredictiveReportValidator.levelForIndex(i))
        }
    }

    @Test fun aSenalDeRadar_usaEvidenciaYNoConvierteAforoEnViajes() {
        val city = Cities.AMBA
        val r = validate(report(listOf(sig(attendance = 60_000))))
        val ds = PredictiveReportMapper.toDemandSignals(r, city, now)
        assertEquals(1, ds.size)
        assertEquals(SignalOrigin.IA_EXTERNA, ds[0].origin)
        assertEquals("Club X", ds[0].sourceName)
        assertEquals(60_000 / 85_000.0, ds[0].intensity, 1e-9)
        assertEquals(0.40, ds[0].confidence, 1e-9) // Una IA externa no se convierte en fuente verificada por su propia etiqueta.
        assertEquals(85_000, ds[0].reportedCapacity)
        assertEquals(60_000, ds[0].expectedAttendance)
        assertEquals(Cities.AMBA.venue("monumental")?.capacity, ds[0].capacity)
        assertEquals(now + 6 * h, ds[0].validUntil)
        assertEquals(SignalFactType.NO_VERIFICADO, ds[0].factType)
        assertTrue(ds[0].sourceUrl!!.startsWith("https://"))
        assertTrue(ds[0].volumeDetails!!.contains("no equivale a viajes"))
        assertEquals(now - 10 * 60_000L, ds[0].fetchedAt)
    }
}
