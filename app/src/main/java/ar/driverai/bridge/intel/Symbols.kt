package ar.driverai.bridge.intel

/** Lenguaje simbólico común de la app: verde = ok, rojo = no ok, siempre símbolo + palabra (nunca solo color). */
object Symbols {
    fun verdict(name: String): String = when (name) {
        "CONVIENE" -> "✔"
        "NO_CONVIENE" -> "✖"
        else -> "!"
    }

    fun level(level: DemandLevel): String = when (level) {
        DemandLevel.MUY_ALTA -> "▲▲"
        DemandLevel.ALTA -> "▲"
        DemandLevel.MEDIA -> "●"
        DemandLevel.BAJA -> "▽"
    }

    fun kind(kind: SignalKind): String = when (kind) {
        SignalKind.EVENTO_DEPORTIVO -> "⚽"
        SignalKind.EVENTO_SHOW -> "🎤"
        SignalKind.VUELOS -> "✈"
        SignalKind.CRUCERO -> "🚢"
        SignalKind.PARO_TRANSPORTE -> "⛔"
        SignalKind.CLIMA -> "☔"
        SignalKind.FERIADO -> "📅"
        SignalKind.OTRO -> "•"
    }

    /** Ejemplo: "✔ CONVIENE". */
    fun verdictText(name: String, label: String): String = "${verdict(name)} $label"
}
