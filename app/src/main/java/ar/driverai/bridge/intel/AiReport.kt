package ar.driverai.bridge.intel

// Temporary stub removed — see provenance. Rebuilding via CI on release/apk-final-2026-12-10.
object AiReport {
    const val MAX_CONFIDENCE = 0.55
    const val MAX_CONFIDENCE_NO_URL = 0.35
    const val MAX_SIGNALS = 25
    const val MAX_INPUT_CHARS = 60_000
    const val STALE_AFTER_MS = 6 * 3_600_000L
    fun isFresh(importedAt: Long?, now: Long): Boolean = false
}
