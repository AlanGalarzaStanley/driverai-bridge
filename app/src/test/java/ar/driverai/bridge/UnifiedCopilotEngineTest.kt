package ar.driverai.bridge

import ar.driverai.bridge.copilot.PositioningAction
import ar.driverai.bridge.copilot.UnifiedCopilotEngine
import ar.driverai.bridge.copilot.UnifiedCopilotInput
import ar.driverai.bridge.engine.DriverSettings
import ar.driverai.bridge.engine.OfferData
import ar.driverai.bridge.engine.OfferEvaluator
import ar.driverai.bridge.engine.Reading
import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.intel.DestinationOutlook
import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.ZoneWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedCopilotEngineTest {
    private fun zone(id: String, name: String, index: Int, confidence: Double = 0.8) = ZoneWindow(
        zoneId = id,
        zoneName = name,
        slotStart = 1_800_000_000_000L,
        slotEnd = 1_800_001_800_000L,
        index = index,
        confidence = confidence,
        contributions = emptyList(),
    )

    @Test fun noInventarZonaActualSiNoHayReferencia() {
        val result = UnifiedCopilotEngine.build(UnifiedCopilotInput())
        assertEquals(PositioningAction.NO_BASELINE, result.positioning.action)
        assertTrue(result.positioning.candidateZoneId == null)
    }

    @Test fun ventajaPequenaNoJustificaMoverse() {
        val result = UnifiedCopilotEngine.build(
            UnifiedCopilotInput(currentZone = zone("a", "Centro", 50), alternatives = listOf(zone("b", "Palermo", 60))),
        )
        assertEquals(PositioningAction.STAY, result.positioning.action)
    }

    @Test fun ventajaAltaPeroConfianzaBajaNoDaOrdenDeMovimiento() {
        val result = UnifiedCopilotEngine.build(
            UnifiedCopilotInput(
                currentZone = zone("a", "Centro", 35, 0.8),
                alternatives = listOf(zone("b", "Palermo", 80, 0.3)),
            ),
        )
        assertEquals(PositioningAction.INSUFFICIENT_EVIDENCE, result.positioning.action)
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test fun sinCostoYTiempoDeTrasladoSoloPideComparar() {
        val result = UnifiedCopilotEngine.build(
            UnifiedCopilotInput(
                currentZone = zone("a", "Centro", 30),
                alternatives = listOf(zone("b", "Palermo", 75)),
            ),
        )
        assertEquals(PositioningAction.COMPARE_BEFORE_MOVING, result.positioning.action)
        assertTrue(result.positioning.explanation.contains("falta estimar"))
    }

    @Test fun conDatosDeTrasladoZonaQuedaComoCandidataNoGarantizada() {
        val result = UnifiedCopilotEngine.build(
            UnifiedCopilotInput(
                currentZone = zone("a", "Centro", 30),
                alternatives = listOf(zone("b", "Palermo", 75)),
                relocationMinutes = 12.0,
                relocationCostArs = 450.0,
            ),
        )
        assertEquals(PositioningAction.CANDIDATE_TO_COMPARE, result.positioning.action)
        assertTrue(result.warnings.any { it.contains("no garantía") })
        assertTrue(result.positioning.explanation.contains("no predice ingresos"))
    }

    @Test fun elRadarNuncaCambiaElVeredictoEconomico() {
        val evaluation = OfferEvaluator.evaluate(
            OfferData(
                fare = Reading.manual(1000.0),
                pickupKm = Reading.manual(2.0),
                pickupMin = Reading.manual(5.0),
                tripKm = Reading.manual(20.0),
                tripMin = Reading.manual(45.0),
            ),
            DriverSettings(minFare = 5000.0),
        )
        val result = UnifiedCopilotEngine.build(
            UnifiedCopilotInput(
                evaluation = evaluation,
                currentZone = zone("a", "Centro", 20),
                alternatives = listOf(zone("b", "Palermo", 90)),
                relocationMinutes = 10.0,
                relocationCostArs = 200.0,
            ),
        )
        assertEquals(Verdict.NO_CONVIENE, result.offerVerdict)
        assertFalse(result.offerReason.isNullOrBlank())
        assertEquals(PositioningAction.CANDIDATE_TO_COMPARE, result.positioning.action)
    }

    @Test fun destinoDudosoSeAdvierteSinInventarDemanda() {
        val destination = DestinationOutlook(
            zoneId = "quilmes",
            zoneName = "Quilmes",
            arrivalAt = 1_800_000_000_000L,
            index = null,
            level = null,
            confidence = null,
            reason = null,
            matchConfidence = 0.55,
        )
        val result = UnifiedCopilotEngine.build(UnifiedCopilotInput(destination = destination))
        assertEquals("Quilmes", result.destinationZoneName)
        assertEquals(null, result.destinationDemandIndex)
        assertTrue(result.warnings.any { it.contains("destino es dudosa") })
    }
}
