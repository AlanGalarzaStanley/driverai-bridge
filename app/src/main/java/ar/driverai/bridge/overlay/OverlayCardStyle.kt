package ar.driverai.bridge.overlay

/**
 * Tamaños y contraste de la tarjeta flotante para leerla de noche, de un vistazo.
 * Los valores de texto están en sp (respetan la escala de fuente del sistema).
 */
object OverlayCardStyle {
    const val MIN_TEXT_SP = 14f
    const val LABEL_SP = 14f
    const val BODY_SP = 16f
    const val DECISIVE_SP = 17f
    const val DETAIL_SP = 14f
    const val FARE_SP = 18f
    const val FARE_COMPACT_SP = 17f
    const val VERDICT_SP = 24f
    const val VERDICT_COMPACT_SP = 22f
    /** Piso si «NO CONVIENE» no entra junto a los botones de 48 dp. Sigue por encima del mínimo de 14 sp. */
    const val VERDICT_MIN_SP = 16f
    const val HERO_SP = 32f
    const val HERO_COMPACT_SP = 28f
    const val METRIC_VALUE_SP = 22f
    const val BUTTON_SP = 16f
    const val TOUCH_DP = 48
    const val ACTION_DP = 52
    const val CARD_MIN_WIDTH_DP = 300
    const val BODY_MAX_WIDTH_DP = 320
    /** Deja libre la parte baja: ahí Uber pone «Aceptar» y el simulador «Siguiente escenario». */
    const val CARD_MAX_HEIGHT_FRACTION = 0.48f

    const val TEXT = 0xFFF3F6F1.toInt()
    const val TEXT2 = 0xFFB4C0BA.toInt()
    const val ON_VERDICT = 0xFF06131F.toInt()
    /** Texto sobre el acento ámbar de marca. Distinto del texto sobre el veredicto. */
    const val ON_ACCENT = 0xFF1A1200.toInt()
    const val ACCENT = 0xFFF0B429.toInt()
    const val ACCENT_HI = 0xFFF6C85A.toInt()
    /** REVISAR: mismo ámbar de veredicto, distinto del acento de marca. */
    const val REVISAR = 0xFFFFC266.toInt()
    /** Tinte al 14 % sobre la tarjeta, igual que `VerdictTag` en Compose. */
    const val REVISAR_FILL = 0x24FFC266.toInt()
    const val CARD_TOP = 0xF71C2420.toInt()
    const val CARD_BOTTOM = 0xF70E1210.toInt()
    const val TILE = 0xFF1C2420.toInt()
}

/**
 * Cuánto permanece visible la tarjeta.
 * Una evaluación no se corta a los 25 s: la oferta de Uber puede seguir en pantalla
 * y el lector ya oculta la tarjeta 8 s después de que desaparece. El tope largo es
 * respaldo para lecturas por captura, que no avisan ese momento.
 */
object OverlayHidePolicy {
    const val MESSAGE_MS = 25_000L
    const val EVALUATION_BACKUP_MS = 60_000L

    fun hideDelayMs(isOfferEvaluation: Boolean): Long =
        if (isOfferEvaluation) EVALUATION_BACKUP_MS else MESSAGE_MS
}
