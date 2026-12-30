package ar.driverai.bridge

import ar.driverai.bridge.overlay.OverlayCardStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Contraste de la paleta de marca sobre asfalto.
 * El ámbar de acción y el de REVISAR se distinguen por tono y por forma.
 */
class BrandPaletteContrastTest {
    @Test fun textoYAcentoSobreAsfaltoPasanWcagAa() {
        val bg = 0xFF0E1210.toInt()
        val surface = 0xFF161C19.toInt()
        val raised = 0xFF1C2420.toInt()
        val text = 0xFFF3F6F1.toInt()
        val text2 = 0xFFB4C0BA.toInt()
        val text3 = 0xFF8E9A94.toInt()
        val amber = 0xFFF0B429.toInt()
        val onAmber = 0xFF1A1200.toInt()
        assertTrue(contrast(text, bg) >= 4.5)
        assertTrue(contrast(text, surface) >= 4.5)
        assertTrue(contrast(text2, bg) >= 4.5)
        assertTrue(contrast(text2, raised) >= 4.5)
        assertTrue(contrast(text3, bg) >= 4.5)
        assertTrue(contrast(amber, bg) >= 4.5)
        assertTrue(contrast(amber, raised) >= 4.5)
        assertTrue(contrast(onAmber, amber) >= 4.5)
        assertTrue(contrast(onAmber, 0xFFF6C85A.toInt()) >= 4.5)
    }

    @Test fun veredictoYOportunidadSiguenLegiblesSobreAsfalto() {
        val bg = 0xFF0E1210.toInt()
        assertTrue(contrast(0xFF5FE3A1.toInt(), bg) >= 4.5)
        assertTrue(contrast(0xFFFFC266.toInt(), bg) >= 4.5)
        assertTrue(contrast(0xFFFF7B82.toInt(), bg) >= 4.5)
        assertTrue(contrast(0xFF737E98.toInt(), bg) >= 4.5)
        assertTrue(contrast(0xFF8A82E8.toInt(), bg) >= 4.5)
        assertTrue(contrast(0xFFA99BFF.toInt(), bg) >= 4.5)
    }

    @Test fun ambarDeMarcaYAmbarDeRevisarSonTokensDistintos() {
        assertTrue(0xFFF0B429.toInt() != 0xFFFFC266.toInt())
        assertEquals(0xFFFFC266.toInt(), OverlayCardStyle.REVISAR)
        assertEquals(0xFFF0B429.toInt(), OverlayCardStyle.ACCENT)
        assertTrue(OverlayCardStyle.REVISAR != OverlayCardStyle.ACCENT)
        // REVISAR se lee como texto ámbar sobre la tarjeta, no como bloque relleno.
        val card = OverlayCardStyle.CARD_BOTTOM or 0xFF000000.toInt()
        assertTrue(contrast(OverlayCardStyle.REVISAR, card) >= 4.5)
    }

    @Test fun tarjetaFlotanteUsaLaMismaMarcaYSigueLegible() {
        val card = OverlayCardStyle.CARD_BOTTOM or 0xFF000000.toInt()
        assertEquals(0xFFF3F6F1.toInt(), OverlayCardStyle.TEXT)
        assertEquals(0xFFF0B429.toInt(), OverlayCardStyle.ACCENT)
        assertEquals(0xFF0E1210.toInt(), card)
        assertTrue(contrast(OverlayCardStyle.TEXT, card) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.TEXT2, card) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.TEXT2, OverlayCardStyle.TILE) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.ON_ACCENT, OverlayCardStyle.ACCENT) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.ON_ACCENT, OverlayCardStyle.ACCENT_HI) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.ON_VERDICT, 0xFFFFC266.toInt()) >= 4.5)
    }

    private fun contrast(fg: Int, bg: Int): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((color shr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
