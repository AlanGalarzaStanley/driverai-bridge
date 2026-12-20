package ar.driverai.bridge.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.round

/**
 * Aritmética de dinero en centavos (Long). Los importes se siguen guardando como `amountArs: Double`
 * para no romper datos ni copias existentes, pero toda suma, resta y comparación se hace en centavos.
 *
 * Por qué alcanza: con el tope de [MoneyAmountParser.MAX_AMOUNT_ARS] (1e8 ARS = 1e10 centavos, muy por
 * debajo de 2^53) un Double con hasta dos decimales se recupera exacto con `round(x * 100)`.
 */
object MoneyCents {
    const val MAX_CENTS: Long = 10_000_000_000L // MoneyAmountParser.MAX_AMOUNT_ARS * 100

    /** Centavos de un importe válido para la billetera (positivo, finito, ≤ tope, hasta 2 decimales); si no, null. */
    fun ofValid(amountArs: Double): Long? {
        if (!amountArs.isFinite() || amountArs <= 0.0 || amountArs > MoneyAmountParser.MAX_AMOUNT_ARS) return null
        val raw = amountArs * 100.0
        val cents = round(raw)
        if (abs(raw - cents) >= 1e-6) return null
        return cents.toLong().takeIf { it in 1..MAX_CENTS }
    }

    fun isValid(amountArs: Double): Boolean = ofValid(amountArs) != null

    /** Importe canónico: el Double más cercano a los centavos exactos. */
    fun toArs(cents: Long): Double = cents / 100.0

    /** Normaliza un importe válido a su representación canónica (p. ej. 100.00000001 → 100.0). */
    fun canonical(amountArs: Double): Double? = ofValid(amountArs)?.let(::toArs)

    /** Centavos de un monto estimado (tarifa ofrecida): no exige 2 decimales; descarta NaN, infinito y negativos. */
    fun ofEstimate(amountArs: Double?): Long {
        val v = amountArs ?: return 0L
        if (!v.isFinite() || v <= 0.0 || v > MoneyAmountParser.MAX_AMOUNT_ARS) return 0L
        return round(v * 100.0).toLong()
    }

    /** Texto para un campo de edición en formato es-AR sin miles: 12500.5 → "12500,50"; 10000000.0 → "10000000". */
    fun editText(amountArs: Double): String {
        val cents = ofValid(amountArs) ?: return ""
        val plain = BigDecimal.valueOf(cents).movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY)
        val text = plain.toPlainString()
        return if (text.endsWith(".00")) text.removeSuffix(".00") else text.replace('.', ',')
    }
}

/**
 * Zona horaria de la billetera. Todos los cortes de día (cobrado hoy, semana, mes, CSV) usan la hora de
 * Buenos Aires, no la del teléfono: el ledger es en ARS y la única ciudad soportada es AMBA. Así un teléfono
 * con la zona mal configurada no corre los cobros de día.
 */
object MoneyTime {
    val ZONE: ZoneId = ZoneId.of("America/Argentina/Buenos_Aires")

    /** Un turno abierto hace más de esto no extiende la jornada (probablemente se olvidó de cerrarlo). */
    const val MAX_SHIFT_MS: Long = 20L * 3_600_000L

    fun today(now: Long = System.currentTimeMillis(), zone: ZoneId = ZONE): LocalDate =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    /**
     * Primer día de la jornada: si hay un turno abierto que empezó ayer (cruza la medianoche) y no es viejo,
     * la jornada arranca el día del inicio del turno; si no, es el día calendario de hoy.
     */
    fun workdayStart(shiftStart: Long?, now: Long = System.currentTimeMillis(), zone: ZoneId = ZONE): LocalDate {
        val today = today(now, zone)
        if (shiftStart == null || shiftStart > now || now - shiftStart > MAX_SHIFT_MS) return today
        val startDay = Instant.ofEpochMilli(shiftStart).atZone(zone).toLocalDate()
        return if (startDay.isBefore(today)) startDay else today
    }
}

/**
 * Doble confirmación de importes sospechosos (un cero de más al tipear). No bloquea: pide un segundo «sí».
 */
object PaymentSanity {
    /** Un solo movimiento desde este importe pide confirmar de nuevo. */
    const val LARGE_SINGLE_ARS = 1_000_000.0
    /** Un cobro de viaje mayor o igual a este múltiplo de la tarifa ofrecida pide confirmar de nuevo. */
    const val FARE_MULTIPLE = 3.0

    /** Motivo de la segunda confirmación, o null si el importe es razonable. */
    fun secondConfirmationReason(amountArs: Double, offeredFareArs: Double? = null): String? {
        val cents = MoneyCents.ofValid(amountArs) ?: return null
        val fareCents = MoneyCents.ofEstimate(offeredFareArs)
        return when {
            fareCents > 0 && cents >= (fareCents * FARE_MULTIPLE).toLong() ->
                "es ${if (cents >= fareCents * 10) "más de 10 veces" else "más del triple de"} la tarifa ofrecida"
            amountArs >= LARGE_SINGLE_ARS -> "es un importe muy alto para un solo movimiento"
            else -> null
        }
    }
}
