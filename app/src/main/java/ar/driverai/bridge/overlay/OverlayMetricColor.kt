package ar.driverai.bridge.overlay

/** Colores de semáforo para una métrica frente al umbral personal del conductor. */
internal object OverlayMetricColor {
    val GREEN = 0xFF5FE3A1.toInt()
    val RED = 0xFFFF7B82.toInt()
    val AMBER = 0xFFFFC266.toInt()
    val NEUTRAL = 0xFFB4C0BA.toInt()

    fun forThreshold(value: Double?, limit: Double?, higherIsBetter: Boolean): Int = when {
        limit == null -> NEUTRAL
        value == null -> AMBER
        !value.isFinite() || !limit.isFinite() || limit < 0.0 -> AMBER
        (if (higherIsBetter) value >= limit else value <= limit) -> GREEN
        else -> RED
    }
}
