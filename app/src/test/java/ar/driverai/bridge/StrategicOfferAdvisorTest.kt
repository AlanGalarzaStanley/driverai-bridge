package ar.driverai.bridge

import ar.driverai.bridge.copilot.StrategicOfferAdvisor
import ar.driverai.bridge.copilot.StrategicOfferInput
import ar.driverai.bridge.copilot.StrategicOfferStatus
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.intel.ZoneWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrategicOfferAdvisorTest {
    private fun zone(id: String, name: String, index: Int, confidence: Double = 0.8) = ZoneWindow(
        zoneId = id,
        zoneName = name,
        slotStart = 1_800_000_000_000L,
        slotEnd = 1_800_001_800_000L,
        index = index,
        confidence = confidence,
        contributions = emptyList(),
    )

    private fun evaluation(pickupMin: Double = 10.0) = OfferEvaluator.evaluate(
        OfferData(
            fare = Reading.manual(10000.0),
            pickupKm = Reading.manual(4.0),
            pickupMin = Reading.manual(pickupMin),
            tripKm = Reading.manual(18.0),
            tripMin = Reading.manual(40.0),
        ),
        DriverSettings(minFare = 5000.0, maxPickupMin = 8.0),
        nowMillis = 1_800_000_000_000L,
    )

    @Test fun limiteDeRecogidaSuperadoNoImpideEvaluarValorDePosicionamiento() {
        val result = StrategicOfferAdvisor.advise(
            StrategicOfferInput(
                evaluation = evaluation(),
                personalPickupLimitMinutes = 8.0,
                currentZone = zone("quilmes", "Quilmes", 20),
                destinationZone = zone("centro", "Centro", 75),
                destinationSignalFresh = true,
            ),
        )
        assertTrue(result.pickupOverLimit)
        assertEquals(StrategicOfferStatus.STRATEGIC_EXCEPTION_TO_CONSIDER, result.status)
        assertEquals(Verdict.NO_CONVIENE, result.economicVerdict)
        assertTrue(result.explanation.contains("no como garantía"))
    }

    @Test fun indiceAltoSinSenalVigenteNoJustificaExcepcion() {
        val result = StrategicOfferAdvisor.advise(
            StrategicOfferInput(
                evaluation = evaluation(),
                personalPickupLimitMinutes = 8.0,
                currentZone = zone("quilmes", "Quilmes", 20),
                destinationZone = zone("centro", "Centro", 75),
                destinationSignalFresh = false,
            ),
        )
        assertEquals(StrategicOfferStatus.PICKUP_LIMIT_WARNING, result.status)
    }

    @Test fun sinZonasComparablesNoInventaValorEstrategico() {
        val result = StrategicOfferAdvisor.advise(
            StrategicOfferInput(
                evaluation = evaluation(),
                personalPickupLimitMinutes = 8.0,
            ),
        )
        assertEquals(StrategicOfferStatus.INSUFFICIENT_EVIDENCE, result.status)
        assertEquals(null, result.indexAdvantage)
    }

    @Test fun recogidaDentroDelLimiteNoNecesitaExcepcion() {
        val withinLimit = evaluation(pickupMin = 7.0)
        val result = StrategicOfferAdvisor.advise(
            StrategicOfferInput(
                evaluation = withinLimit,
                personalPickupLimitMinutes = 8.0,
                currentZone = zone("quilmes", "Quilmes", 20),
                destinationZone = zone("centro", "Centro", 75),
                destinationSignalFresh = true,
            ),
        )
        assertEquals(StrategicOfferStatus.NO_EXCEPTION_NEEDED, result.status)
        // El asesor nunca altera el veredicto económico: devuelve el del motor, sea cual sea con estos umbrales.
        assertEquals(withinLimit.verdict, result.economicVerdict)
    }

    @Test fun datoDeRecogidaAusenteNoSeConfundeConExcepcionNoNecesaria() {
        val incomplete = OfferEvaluator.evaluate(
            OfferData(
                fare = Reading.manual(10000.0),
                pickupKm = Reading.manual(4.0),
                pickupMin = Reading.manual(null),
                tripKm = Reading.manual(18.0),
                tripMin = Reading.manual(40.0),
            ),
            DriverSettings(minFare = 5000.0),
            nowMillis = 1_800_000_000_000L,
        )
        val result = StrategicOfferAdvisor.advise(
            StrategicOfferInput(evaluation = incomplete, personalPickupLimitMinutes = 8.0),
        )
        assertEquals(StrategicOfferStatus.INSUFFICIENT_EVIDENCE, result.status)
        assertTrue(result.explanation.contains("Falta el tiempo"))
    }

    @Test fun paradaDeGncSeExponeComoNotaOperativa() {
        val result = StrategicOfferAdvisor.advise(
            StrategicOfferInput(evaluation = evaluation(), needsFuelStop = true),
        )
        assertTrue(result.operationalNotes.any { it.contains("GNC") })
    }
}
