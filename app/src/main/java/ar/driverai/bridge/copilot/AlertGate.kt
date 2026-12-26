package ar.driverai.bridge.copilot

/**
 * Decide si un aviso del copiloto (notificación + voz) debe sonar. Evita repetir el mismo consejo cuando la
 * recomendación oscila (MOVERSE ↔ QUEDARSE en el umbral) o cuando llega una oferta y se corta el «seco».
 * Función pura: el estado lo guarda quien la llama.
 */
object AlertGate {
    /** Mismo destino: no se repite el aviso antes de este plazo. */
    const val COOLDOWN_MS = 20 * 60_000L

    data class Alert(val key: String, val targetZoneId: String?, val text: String, val speak: String)

    /** [lastByTarget]: última vez que se avisó por cada destino (y por clave de salida). */
    fun shouldAlert(alert: Alert, now: Long, lastByTarget: Map<String, Long>): Boolean {
        val slot = slotOf(alert)
        val last = lastByTarget[slot] ?: return true
        return now - last >= COOLDOWN_MS
    }

    fun slotOf(alert: Alert): String = (alert.targetZoneId ?: alert.key) + if (alert.key.endsWith("@salida")) "@salida" else ""

    /** Qué aviso corresponde a este brief, si alguno. */
    fun alertFor(m: ShiftMove, now: Long): Alert? {
        val leaveSoon = m.action == ShiftAction.PREPARARSE && m.leaveAt != null && now >= m.leaveAt - 5 * 60_000L
        if (m.action != ShiftAction.MOVERSE && !leaveSoon) return null
        return if (leaveSoon) Alert(
            m.key + "@salida", m.targetZoneId,
            "Hora de salir hacia ${m.targetZoneName}. ${m.reasons.firstOrNull() ?: ""}".trim(),
            "Hora de salir hacia ${m.targetZoneName}",
        ) else Alert(m.key, m.targetZoneId, "${m.title}. ${m.reasons.firstOrNull() ?: ""}".trim(), m.title)
    }
}
