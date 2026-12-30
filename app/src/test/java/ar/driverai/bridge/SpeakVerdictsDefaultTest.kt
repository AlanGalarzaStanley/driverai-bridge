package ar.driverai.bridge

import ar.driverai.bridge.engine.DriverSettings
import org.junit.Assert.assertFalse
import org.junit.Test

class SpeakVerdictsDefaultTest {
    @Test fun elVeredictoHabladoSigueApagadoHastaQueElConductorLoPida() {
        val s = DriverSettings()
        assertFalse(s.speakVerdicts)
        assertFalse(s.speakVerdictsPrompted)
    }
}
