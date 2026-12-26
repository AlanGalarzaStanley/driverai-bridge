package ar.driverai.bridge.copilot

/**
 * Dinámica que la app de viajes mostró en la pantalla del conductor fuera de una solicitud (típicamente el mapa).
 * Es un dato OBSERVADO, pero sin ubicación: DriverAI solo sabe que estaba visible en el teléfono mientras el
 * conductor estaba en [zoneId] (la zona que eligió, no GPS). No se guarda el texto, ni la captura, ni la
 * posición de cada etiqueta; vive solo en memoria y vence a los [TTL_MS].
 */
data class VisibleSurge(
    val at: Long,
    val platform: String?,
    val zoneId: String?,
    val maxArs: Double?,
    val maxMultiplier: Double?,
    val labels: Int,
    val confidence: Double,
) {
    fun isFresh(now: Long): Boolean = now - at in 0..TTL_MS

    fun minutesAgo(now: Long): Int = ((now - at) / 60_000L).toInt().coerceAtLeast(0)

    /** «+$ 5.800» o «x1,4», el valor más alto visible. */
    fun headline(ars: (Double) -> String): String? = when {
        maxArs != null -> "+${ars(maxArs)}"
        maxMultiplier != null -> "x" + String.format(java.util.Locale("es", "AR"), "%.1f", maxMultiplier)
        else -> null
    }

    companion object {
        /** La dinámica cambia en minutos: pasado este plazo deja de usarse. */
        const val TTL_MS = 12 * 60_000L
        /** Se ignoran dinámicas muy bajas para no reaccionar a ruido. */
        const val MIN_ARS = 150.0
        const val MIN_MULT = 1.2

        fun relevant(s: VisibleSurge?, now: Long, zoneId: String?): VisibleSurge? = s?.takeIf {
            it.isFresh(now) && (zoneId == null || it.zoneId == null || it.zoneId == zoneId) &&
                ((it.maxArs ?: 0.0) >= MIN_ARS || (it.maxMultiplier ?: 0.0) >= MIN_MULT)
        }
    }
}
