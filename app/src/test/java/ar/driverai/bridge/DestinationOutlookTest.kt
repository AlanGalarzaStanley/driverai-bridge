package ar.driverai.bridge

import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.DestinationOutlook
import org.junit.Assert.assertTrue
import org.junit.Test

class DestinationOutlookTest {
    @Test
    fun glanceLine_highDemand_isShortAndMarked() {
        val o = DestinationOutlook(
            zoneId = "palermo",
            zoneName = "Palermo",
            arrivalAt = 0L,
            index = 82,
            level = DemandLevel.MUY_ALTA,
            confidence = 0.6,
            reason = "salida de River vs Boca",
            matchConfidence = 0.8,
        )
        val line = o.glanceLine { "21:20" }
        assertTrue(line.contains("\u2B06"))
        assertTrue(line.contains("Palermo"))
        assertTrue(line.contains("21:20"))
        assertTrue(line.length < 90)
    }
}
