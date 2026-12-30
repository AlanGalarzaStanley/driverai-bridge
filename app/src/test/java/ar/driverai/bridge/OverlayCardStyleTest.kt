package ar.driverai.bridge

import ar.driverai.bridge.overlay.OverlayCardStyle
import ar.driverai.bridge.overlay.OverlayHidePolicy
import ar.driverai.bridge.overlay.OverlayMetricColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class OverlayCardStyleTest {
    @Test fun jerarquia_veredictoYHeroMasGrandesQueElMotivo() {
        assertTrue(OverlayCardStyle.VERDICT_SP > OverlayCardStyle.FARE_SP)
        assertTrue(OverlayCardStyle.VERDICT_COMPACT_SP > OverlayCardStyle.FARE_COMPACT_SP)
        assertTrue(OverlayCardStyle.VERDICT_MIN_SP >= OverlayCardStyle.MIN_TEXT_SP)
        assertTrue(OverlayCardStyle.VERDICT_MIN_SP < OverlayCardStyle.VERDICT_COMPACT_SP)
        assertTrue(OverlayCardStyle.HERO_SP >= 28f)
        assertTrue(OverlayCardStyle.HERO_COMPACT_SP >= 28f)
        assertTrue(OverlayCardStyle.HERO_SP > OverlayCardStyle.DECISIVE_SP)
        assertTrue(OverlayCardStyle.METRIC_VALUE_SP >= 20f)
        assertTrue(OverlayCardStyle.LABEL_SP >= OverlayCardStyle.MIN_TEXT_SP)
        assertTrue(OverlayCardStyle.DETAIL_SP >= OverlayCardStyle.MIN_TEXT_SP)
        assertTrue(OverlayCardStyle.BODY_SP >= OverlayCardStyle.MIN_TEXT_SP)
        assertTrue(OverlayCardStyle.MIN_TEXT_SP >= 14f)
    }

    @Test fun toques_cumplenMinimoDe48dpYAccionDe52dp() {
        assertTrue(OverlayCardStyle.TOUCH_DP >= 48)
        assertTrue(OverlayCardStyle.ACTION_DP >= 52)
        assertTrue(OverlayCardStyle.CARD_MAX_HEIGHT_FRACTION <= 0.50f)
        assertTrue(OverlayCardStyle.CARD_MAX_HEIGHT_FRACTION >= 0.40f)
    }

    @Test fun ocultado_evaluacionNoSeCortaALos25sPeroElMensajeSi() {
        assertEquals(25_000L, OverlayHidePolicy.MESSAGE_MS)
        assertEquals(OverlayHidePolicy.MESSAGE_MS, OverlayHidePolicy.hideDelayMs(isOfferEvaluation = false))
        assertEquals(OverlayHidePolicy.EVALUATION_BACKUP_MS, OverlayHidePolicy.hideDelayMs(isOfferEvaluation = true))
        assertTrue(OverlayHidePolicy.EVALUATION_BACKUP_MS > OverlayHidePolicy.MESSAGE_MS)
        // El lector oculta a los 8 s de desaparecer la oferta; el respaldo tiene que ser más largo.
        assertTrue(OverlayHidePolicy.EVALUATION_BACKUP_MS > 8_000L)
    }

    @Test fun contraste_textoYVeredictoSobreLaTarjetaPasanWcagAa() {
        val card = OverlayCardStyle.CARD_BOTTOM or 0xFF000000.toInt()
        val tile = OverlayCardStyle.TILE
        assertTrue(contrast(OverlayCardStyle.TEXT, card) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.TEXT2, card) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.TEXT2, tile) >= 4.5)
        assertTrue(contrast(OverlayMetricColor.GREEN, tile) >= 4.5)
        assertTrue(contrast(OverlayMetricColor.AMBER, tile) >= 4.5)
        assertTrue(contrast(OverlayMetricColor.RED, tile) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.ON_VERDICT, OverlayMetricColor.GREEN) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.ON_VERDICT, OverlayMetricColor.AMBER) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.ON_VERDICT, OverlayMetricColor.RED) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.REVISAR, card) >= 4.5)
        assertTrue(contrast(OverlayCardStyle.ON_ACCENT, OverlayCardStyle.ACCENT) >= 4.5)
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
