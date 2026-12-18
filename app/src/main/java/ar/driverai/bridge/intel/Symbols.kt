package ar.driverai.bridge.intel

/**
 * Lenguaje simbólico común de la app. Sin emojis: el veredicto se dice con palabra y forma del bloque,
 * y los eventos usan la misma letra que su marcador en el mapa.
 */
object Symbols {
    /** El veredicto ya no lleva símbolo propio: palabra + forma del bloque (ver Theme.VerdictTag). */
    fun verdict(name: String): String = when (name) {
        "CONVIENE" -> "CONVIENE"
        "NO_CONVIENE" -> "NO CONVIENE"
        else -> "REVISAR"
    }

    fun level(level: DemandLevel): String = when (level) {
        DemandLevel.MUY_ALTA -> "▲▲"
        DemandLevel.ALTA -> "▲"
        DemandLevel.MEDIA -> "●"
        DemandLevel.BAJA -> "▽"
    }

    /** Letra del marcador de evento (igual en el mapa y en las listas). */
    fun kind(kind: SignalKind): String = when (kind) {
        SignalKind.EVENTO_DEPORTIVO -> "P"
        SignalKind.EVENTO_SHOW -> "S"
        SignalKind.VUELOS -> "V"
        SignalKind.CRUCERO -> "C"
        SignalKind.PARO_TRANSPORTE -> "X"
        SignalKind.CLIMA -> "L"
        SignalKind.FERIADO -> "F"
        SignalKind.OTRO -> "·"
    }

    /** Ejemplo: "CONVIENE". Se conserva la firma; el símbolo dejó de usarse. */
    fun verdictText(@Suppress("UNUSED_PARAMETER") name: String, label: String): String = label
}
