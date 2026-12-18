package ar.driverai.bridge.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DestinationArrivalTest {
    @Test fun llegada_requiereAmbosTiemposYUsaLaSuma() {
        val now = 1_000_000L
        assertEquals(now + 30 * 60_000L, estimateDestinationArrivalAt(now, 10.0, 20.0))
        assertNull(estimateDestinationArrivalAt(now, null, 20.0))
        assertNull(estimateDestinationArrivalAt(now, 10.0, null))
    }

    @Test fun llegada_rechazaDuracionesInvalidas() {
        assertNull(estimateDestinationArrivalAt(0L, -1.0, 20.0))
        assertNull(estimateDestinationArrivalAt(0L, Double.NaN, 20.0))
        assertNull(estimateDestinationArrivalAt(0L, Double.POSITIVE_INFINITY, 20.0))
        assertNull(estimateDestinationArrivalAt(Long.MAX_VALUE - 1, 1.0, 0.0))
    }
}
