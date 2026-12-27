package ar.driverai.bridge

import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.predict.BusySpan
import ar.driverai.bridge.predict.Backtest
import ar.driverai.bridge.predict.CellEvidence
import ar.driverai.bridge.predict.DemandFactor
import ar.driverai.bridge.predict.DemandFactorCalc
import ar.driverai.bridge.predict.DemandLearning
import ar.driverai.bridge.predict.EvidenceTrust
import ar.driverai.bridge.predict.Exposure
import ar.driverai.bridge.predict.FactorMode
import ar.driverai.bridge.predict.IdleWindow
import ar.driverai.bridge.predict.IndexCalibration
import ar.driverai.bridge.predict.IndexCalibrator
import ar.driverai.bridge.predict.IndexObs
import ar.driverai.bridge.predict.OfferObs
import ar.driverai.bridge.predict.RatePosterior
import ar.driverai.bridge.predict.Skill
import ar.driverai.bridge.predict.SourceRecord
import ar.driverai.bridge.predict.WaitModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp

class PredictTest {
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L

    private fun poisson(r: Random, mu: Double): Int {
        val l = exp(-mu); var k = 0; var p = 1.0
        do { k++; p *= r.nextDouble() } while (p > l)
        return k - 1
    }

    private fun synthetic(seed: Long, n: Int, hetero: Boolean): List<IdleWindow> {
        val r = Random(seed)
        val mult = mapOf("A" to 0.4, "B" to 1.0, "C" to 2.0)
        var t = 0L
        return (0 until n).map {
            val z = listOf("A", "B", "C")[r.nextInt(3)]
            val lam = 1.2 * (if (hetero) mult.getValue(z) else 1.0)
            val hours = 0.15 + r.nextDouble() * 0.6
            t += 3_600_000L
            IdleWindow(t, z, 8 + r.nextInt(14), hours, poisson(r, lam * hours))
        }
    }

    @Test fun elRangoDeEsperaContieneLaEsperaEsperada() {
        val p = RatePosterior(13.0, 11.0)
        val (lo, hi) = p.waitRangeMin()
        assertEquals(1.18, p.meanRate, 0.01)
        assertEquals(55.0, p.expectedWaitMin(), 0.01)
        assertTrue(lo <= p.expectedWaitMin() && p.expectedWaitMin() <= hi)
    }

    @Test fun sinEvidenciaLaEsperaSeTopa() {
        assertEquals(WaitModel.WAIT_CAP_MIN, RatePosterior(1.0, 1.0).expectedWaitMin(), 1e-9)
    }

    @Test fun masEvidenciaDeOfertasBajaLaEspera() {
        val g = WaitModel.global(CellEvidence(10.0, 10.0))
        val z = WaitModel.zone(g, CellEvidence.EMPTY)
        val rapida = WaitModel.cell(z, CellEvidence(8.0, 2.0), 1.0).expectedWaitMin()
        val lenta = WaitModel.cell(z, CellEvidence(0.0, 4.0), 1.0).expectedWaitMin()
        assertTrue("rápida=$rapida lenta=$lenta", rapida < lenta)
    }

    @Test fun elMultiplicadorDelRadarSeAtenuaConLaConfianza() {
        val c = IndexCalibration.PRIOR
        assertEquals(1.0, c.multiplier(100, 0.0), 1e-9)
        assertEquals(1.0, c.multiplier(null, 1.0), 1e-9)
        assertEquals(exp(0.5), c.multiplier(100, 1.0), 1e-9)
        assertTrue(c.multiplier(100, 0.5) < c.multiplier(100, 1.0))
        assertTrue(c.multiplier(0, 1.0) < 1.0)
    }

    @Test fun elCalibradorSinDatosSuficientesUsaElPrior() {
        val few = (0 until 10).map { IndexObs(it * 10, 0.4, 1) }
        val c = IndexCalibrator.fit(few)
        assertFalse(c.learned)
        assertEquals(IndexCalibrator.PRIOR_SLOPE, c.slope, 1e-12)
    }

    @Test fun elCalibradorRecuperaLaPendienteConMuchosDatos() {
        val r = Random(11)
        val obs = (0 until 400).map {
            val idx = r.nextInt(101); val hrs = 0.2 + r.nextDouble() * 0.6
            IndexObs(idx, hrs, poisson(r, hrs * exp(0.2 + 0.9 * (idx - 50) / 50.0)))
        }
        val c = IndexCalibrator.fit(obs)
        assertTrue(c.learned)
        assertEquals(0.9, c.slope, 0.2)
    }

    @Test fun laExposicionDescuentaLosViajesAceptados() {
        val offers = listOf(
            OfferObs(t0, "A", false), OfferObs(t0 + 10 * min, "A", true), OfferObs(t0 + 40 * min, "A", false),
            OfferObs(t0 + 200 * min, "A", true), OfferObs(t0 + 215 * min, null, true), OfferObs(t0 + 230 * min, "B", true),
        )
        val w = Exposure.windows(offers, listOf(BusySpan(t0 + 10 * min, t0 + 30 * min)))
        // El hueco de 160 min se descarta, el de zona nula no aporta y el de 15 min hacia B sí.
        assertEquals(3, w.size)
        assertEquals(10.0 / 60.0, w[1].hours, 1e-9)   // 30 min de hueco menos 20 min ocupado
        assertEquals(1, w[0].goodOffers)
        assertEquals(0, w[1].goodOffers)
        assertEquals("B", w[2].zoneId)
    }

    @Test fun elIndiceDelRadarPasaDeLaOfertaALaVentana() {
        val offers = listOf(OfferObs(t0, "A", false, 40), OfferObs(t0 + 10 * min, "A", true, 75), OfferObs(t0 + 20 * min, "A", false))
        val w = Exposure.windows(offers, emptyList())
        assertEquals(2, w.size)
        assertEquals(75, w[0].radarIndex)
        assertNull(w[1].radarIndex)
    }

    private fun offersConIndice(n: Int, slope: Double): List<OfferObs> {
        val r = Random(21)
        var t = t0
        return (0 until n).map {
            val idx = r.nextInt(101)
            val ratePerHour = 9.0 * exp(slope * (idx - 50) / 50.0)
            t += (-Math.log(1.0 - r.nextDouble()) / ratePerHour * 3_600_000.0).toLong() + 1_000L
            OfferObs(t, "Z", r.nextDouble() < 0.5, idx)
        }
    }

    @Test fun elAprendizajeCalibraElIndiceConLosPropiosDatos() {
        val l = DemandLearning.build(offersConIndice(700, 0.9), emptyList())
        assertTrue(l.calibration.learned)
        assertTrue("pendiente=${l.calibration.slope}", l.calibration.slope > 0.65 && l.calibration.slope < 1.15)
    }

    @Test fun sinIndiceGuardadoLaCalibracionQuedaEnElPrior() {
        val sinIndice = offersConIndice(700, 0.9).map { it.copy(radarIndex = null) }
        val l = DemandLearning.build(sinIndice, emptyList())
        assertFalse(l.calibration.learned)
        assertEquals(IndexCalibrator.PRIOR_SLOPE, l.calibration.slope, 1e-12)
    }

    @Test fun elAciertoNoSeDemuestraCuandoNoHayNadaQueAprender() {
        val demostrados = (1L..40L).count { Skill.evaluate(Backtest.walkForward(synthetic(it, 150, hetero = false))).proven }
        assertTrue("falsos positivos: $demostrados/40", demostrados <= 2)
    }

    @Test fun elAciertoSeDemuestraCuandoLasZonasDifierenDeVerdad() {
        val demostrados = (1L..40L).count { Skill.evaluate(Backtest.walkForward(synthetic(it, 400, hetero = true))).proven }
        assertTrue("detectados: $demostrados/40", demostrados >= 36)
    }

    @Test fun sinHistorialSuficienteNoHayFactor() {
        val l = DemandLearning.build(emptyList(), emptyList())
        assertNull(DemandFactorCalc.compute(l, 6000.0, 35.0, "X", "X", t0, null, null, 0.8))
        assertNull(DemandFactorCalc.compute(null, 6000.0, 35.0, "X", "X", t0, null, null, 0.8))
    }

    @Test fun laZonaCalienteEsperaMenosQueLaMuerta() {
        val r = Random(3)
        val offers = ArrayList<OfferObs>()
        var t = t0
        repeat(160) {
            val hot = r.nextInt(3) != 0
            t += (if (hot) 8 else 40) * min + r.nextInt(5) * min
            offers += OfferObs(t, if (hot) "HOT" else "DEAD", r.nextDouble() < (if (hot) 0.6 else 0.25))
        }
        val l = DemandLearning.build(offers, emptyList())
        val hot = DemandFactorCalc.compute(l, 6000.0, 35.0, "HOT", "Hot", t + 30 * min, null, null, 0.8)
        val dead = DemandFactorCalc.compute(l, 6000.0, 35.0, "DEAD", "Dead", t + 30 * min, null, null, 0.8)
        assertNotNull(hot); assertNotNull(dead)
        assertTrue("hot=${hot!!.waitMin} dead=${dead!!.waitMin}", hot.waitMin < dead.waitMin)
        assertTrue(hot.deltaPct > 0.0 && dead.deltaPct < 0.0)
        assertTrue(hot.waitLowMin <= hot.waitMin && hot.waitMin <= hot.waitHighMin)
        assertTrue(hot.line().contains("Hot"))
    }

    private fun conviene() = OfferEvaluator.evaluate(
        OfferData(Reading.manual(10000.0), Reading.manual(2.0), Reading.manual(5.0), Reading.manual(8.0), Reading.manual(20.0)),
        DriverSettings(minGrossPerKm = 500.0, minGrossPerHour = 10000.0), nowMillis = t0,
    )

    private fun factor(mode: FactorMode, delta: Double) = DemandFactor(
        zoneName = "Z", mode = mode, waitMin = 80.0, waitLowMin = 50.0, waitHighMin = 90.0, refWaitMin = 30.0,
        effectiveArsPerHour = 5000.0, refArsPerHour = 7000.0, deltaPct = delta, confidence = 0.7, calibrated = false,
    )

    @Test fun soloUnFactorActivoBajaUnConvieneARevisar() {
        val e = conviene()
        assertEquals(Verdict.CONVIENE, e.verdict)
        val bajado = DemandFactorCalc.apply(e, factor(FactorMode.ACTIVO, -0.40))
        assertEquals(Verdict.REVISAR, bajado.verdict)
        assertEquals(e.reasons.size + 1, bajado.reasons.size)
        assertEquals(Verdict.CONVIENE, DemandFactorCalc.apply(e, factor(FactorMode.INFORMATIVO, -0.40)).verdict)
        assertEquals(Verdict.CONVIENE, DemandFactorCalc.apply(e, factor(FactorMode.ACTIVO, -0.10)).verdict)
        assertEquals(Verdict.CONVIENE, DemandFactorCalc.apply(e, null).verdict)
    }

    @Test fun elFactorNuncaSubeUnVeredicto() {
        val malo = OfferEvaluator.evaluate(
            OfferData(Reading.manual(2500.0), Reading.manual(3.0), Reading.manual(10.0), Reading.manual(6.0), Reading.manual(18.0)),
            DriverSettings(minGrossPerKm = 700.0), nowMillis = t0,
        )
        assertEquals(Verdict.NO_CONVIENE, malo.verdict)
        assertEquals(Verdict.NO_CONVIENE, DemandFactorCalc.apply(malo, factor(FactorMode.ACTIVO, 0.80)).verdict)
    }

    @Test fun laConfianzaCombinadaNoRepiteLaMismaFuenteYTienenTope() {
        assertEquals(0.0, EvidenceTrust.combine(emptyMap()), 1e-12)
        assertEquals(0.6, EvidenceTrust.combine(mapOf("oficial" to 0.6)), 1e-12)
        assertEquals(0.84, EvidenceTrust.combine(mapOf("oficial" to 0.6, "ia" to 0.6)), 1e-12)
        assertTrue(EvidenceTrust.combine(mapOf("a" to 0.9, "b" to 0.9, "c" to 0.9)) <= EvidenceTrust.MAX_COMBINED)
    }

    @Test fun laFuenteConFallosPierdePeso() {
        val sin = SourceRecord(0, 0)
        val mala = SourceRecord(1, 9)
        val buena = SourceRecord(9, 1)
        assertEquals(0.5, sin.reliability, 1e-12)
        assertTrue(mala.reliability < sin.reliability && sin.reliability < buena.reliability)
        assertTrue(EvidenceTrust.weighted(0.8, mala) < EvidenceTrust.weighted(0.8, sin))
        assertEquals(0.8, EvidenceTrust.weighted(0.8, buena), 1e-12)
    }
}
