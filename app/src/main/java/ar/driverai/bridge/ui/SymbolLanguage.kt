package ar.driverai.bridge.ui

import ar.driverai.bridge.engine.Verdict
import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.SignalKind

/**
 * Lenguaje simbólico universal del cockpit.
 * Color + símbolo + texto corto. El color nunca es el único canal.
 */
object SymbolLanguage {
    fun verdictMark(v: Verdict): String = when (v) {
        Verdict.CONVIENE -> "\u2713"
        Verdict.NO_CONVIENE -> "\u2715"
        Verdict.REVISAR -> "?"
    }

    fun demandMark(level: DemandLevel): String = when (level) {
        DemandLevel.MUY_ALTA -> "\u2B06\u2B06"
        DemandLevel.ALTA -> "\u2B06"
        DemandLevel.MEDIA -> "\u2192"
        DemandLevel.BAJA -> "\u2B07"
    }

    fun signalMark(kind: SignalKind): String = when (kind) {
        SignalKind.EVENTO_DEPORTIVO -> "\u26BD"
        SignalKind.EVENTO_SHOW -> "\u266A"
        SignalKind.VUELOS -> "\u2708"
        SignalKind.CRUCERO -> "\uD83D\uDEA2"
        SignalKind.PARO_TRANSPORTE -> "\u26A0"
        SignalKind.CLIMA -> "\u2601"
        SignalKind.FERIADO -> "\uD83D\uDCC5"
        SignalKind.OTRO -> "\u00B7"
    }

    fun heatmapMark(): String = "\uD83D\uDC41"
}
