package ar.driverai.bridge.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoicePickerTest {
    private fun v(
        name: String,
        country: String,
        quality: Int = 300,
        latency: Int = 200,
        network: Boolean = false,
        installed: Boolean = true,
        language: String = "es",
    ) = VoiceCandidate(name, language, country, quality, latency, network, !installed)

    @Test fun prefiereEsArAunqueHayaOtraVozMasNitida() {
        val picked = VoicePicker.pick(
            listOf(
                v("es-es-alta", "ES", quality = 500),
                v("es-ar-local", "AR", quality = 300),
            ),
        )
        assertEquals("es-ar-local", picked?.name)
    }

    @Test fun siNoHayArgentinaUsaLatinoamerica() {
        val picked = VoicePicker.pick(listOf(v("es-es", "ES"), v("es-419", "419"), v("en-us", "US", language = "en")))
        assertEquals("es-419", picked?.name)
    }

    @Test fun entreDosEsArPrefiereLaQueNoPideRed() {
        val picked = VoicePicker.pick(
            listOf(
                v("ar-red", "AR", quality = 500, network = true),
                v("ar-local", "AR", quality = 300, network = false),
            ),
        )
        assertEquals("ar-local", picked?.name)
    }

    @Test fun ignoraVocesNoInstaladasYOtrosIdiomas() {
        assertNull(VoicePicker.pick(listOf(v("en", "US", language = "en"), v("ar-falta", "AR", installed = false))))
    }
}
