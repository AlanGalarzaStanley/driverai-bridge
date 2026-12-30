package ar.driverai.bridge.intel

/**
 * Vuelos (AEP/EZE) y cruceros: fuentes citadas, conteos solo si la fuente los publica,
 * y ausencia de dato nunca se convierte en cero.
 *
 * No hay feed automático: AA2000 y AGP no publican una API con licencia clara para
 * redistribuir. Un proveedor comercial queda detrás de [FeedConfig], sin clave en el repo.
 */
object FlightCruiseIntel {
    const val AA2000_FLIGHTS = "https://www.aeropuertosargentina.com/es/vuelos"
    const val ANAC_STATS = "https://datos.transporte.gob.ar/"
    const val AGP_CRUISES = "https://www.argentina.gob.ar/economia/administracion-general-de-puertos-sau/puertos/buques/informes-de-cruceros-por-temporada"
    const val AGP_SEASON_PDF = "https://www.argentina.gob.ar/sites/default/files/2018/08/listado_26-27_actualizado_22-9.pdf"

    enum class Coverage { VERIFICADO, ESTIMADO, NO_DISPONIBLE }

    data class Volume(
        val airportOrPort: String?,
        val arrivals: Int?,
        val departures: Int?,
        val passengers: Int?,
        val windowLabel: String?,
        val coverage: Coverage,
        val note: String,
    ) {
        val hasAnyCount: Boolean get() = arrivals != null || departures != null || passengers != null
    }

    /** Configuración del feed automático. Sin clave o apagado: no se consulta nada. */
    data class FeedConfig(
        val enabled: Boolean = false,
        val apiKeyPresent: Boolean = false,
    ) {
        val canFetch: Boolean get() = enabled && apiKeyPresent
        fun unavailableReason(): String? = when {
            !enabled -> "Feed automático de vuelos/cruceros apagado. Hace falta licencia o clave del propietario."
            !apiKeyPresent -> "Falta la clave del proveedor. No se inventan conteos."
            else -> null
        }
    }

    fun officialSources(): List<Pair<String, String>> = listOf(
        "Aeropuertos Argentina (tablero, sin API pública verificada)" to AA2000_FLIGHTS,
        "ANAC / datos.transporte.gob.ar (estadística mensual, no es el día de hoy)" to ANAC_STATS,
        "AGP: informes de cruceros por temporada (agenda planificada)" to AGP_CRUISES,
    )

    fun promptAppendix(): String = """
FUENTES CITADAS PARA VUELOS Y CRUCEROS
- Vuelos AEP y EZE: tablero de Aeropuertos Argentina ($AA2000_FLIGHTS). No hay API pública verificada; no hagas scraping. Si no podés contar una lista concreta, el conteo es no disponible, nunca cero.
- Estadística histórica ANAC: $ANAC_STATS. Sirve de contexto mensual, no como horario de hoy.
- Cruceros: agenda de la Administración General de Puertos ($AGP_CRUISES). El PDF de temporada es planificación, no atraque observado.
- Separá llegadas y partidas. Pasajeros de crucero solo si la fuente los publica para esa escala. Cantidad de buques no es cantidad de pasajeros.
- En cada señal de vuelos o cruceros citá fuente y URL https. Indicá aeropuerto o terminal, franja, hora local y si el dato es programado, estimado o no disponible.
""".trimIndent()

    /**
     * Lee conteos publicados. Un campo ausente queda null.
     * No interpreta un texto vacío ni "no disponible" como cero.
     */
    fun parseVolume(
        kind: SignalKind,
        volumeDetails: String?,
        arrivals: Int? = null,
        departures: Int? = null,
        passengers: Int? = null,
        airportOrPort: String? = null,
        windowLabel: String? = null,
        factType: SignalFactType = SignalFactType.NO_VERIFICADO,
        sourceUrl: String? = null,
    ): Volume {
        if (kind != SignalKind.VUELOS && kind != SignalKind.CRUCERO) {
            return Volume(null, null, null, null, null, Coverage.NO_DISPONIBLE, "No es una señal de vuelos ni cruceros.")
        }
        val text = volumeDetails.orEmpty()
        val unavailableText = text.contains("no disponible", ignoreCase = true) ||
            text.contains("sin dato", ignoreCase = true)
        val parsedArrivals = arrivals ?: if (unavailableText) null else countNear(text, ARRIVAL_WORDS)
        val parsedDepartures = departures ?: if (unavailableText) null else countNear(text, DEPARTURE_WORDS)
        val parsedPassengers = passengers ?: if (unavailableText) null else countNear(text, PASSENGER_WORDS)
        val place = airportOrPort ?: detectPlace(text, kind)
        val window = windowLabel ?: detectWindow(text)
        val any = parsedArrivals != null || parsedDepartures != null || parsedPassengers != null
        val coverage = when {
            !any -> Coverage.NO_DISPONIBLE
            factType == SignalFactType.CONFIRMADO && !sourceUrl.isNullOrBlank() -> Coverage.VERIFICADO
            else -> Coverage.ESTIMADO
        }
        val note = when (coverage) {
            Coverage.NO_DISPONIBLE -> "Conteo no disponible: no se toma como cero."
            Coverage.VERIFICADO -> "Conteo publicado por la fuente citada."
            Coverage.ESTIMADO -> "Conteo estimado o importado: verificá la fuente. No es demanda de viajes."
        }
        return Volume(place, parsedArrivals, parsedDepartures, parsedPassengers, window, coverage, note)
    }

    fun displayLine(signal: DemandSignal): String? {
        if (signal.kind != SignalKind.VUELOS && signal.kind != SignalKind.CRUCERO) return null
        val v = parseVolume(
            kind = signal.kind,
            volumeDetails = signal.volumeDetails,
            airportOrPort = signal.venueId,
            factType = signal.factType,
            sourceUrl = signal.sourceUrl,
        )
        val counts = buildList {
            v.arrivals?.let { add("$it llegadas") }
            v.departures?.let { add("$it partidas") }
            v.passengers?.let { add("$it pasajeros publicados") }
        }
        val place = v.airportOrPort ?: if (signal.kind == SignalKind.VUELOS) "AEP/EZE" else "puerto"
        val window = v.windowLabel?.let { " · $it" }.orEmpty()
        val body = if (counts.isEmpty()) "conteo no disponible" else counts.joinToString(", ")
        return "$place$window · $body · ${v.coverage.name.lowercase().replace('_', ' ')} · ${signal.sourceName}"
    }

    private val ARRIVAL_WORDS = listOf("llegadas", "llegada", "arribos", "arribo", "arrivals", "arrival")
    private val DEPARTURE_WORDS = listOf("partidas", "partida", "salidas", "salida", "departures", "departure")
    private val PASSENGER_WORDS = listOf("pasajeros", "pasajero", "pax")

    private fun countNear(text: String, words: List<String>): Int? {
        if (text.isBlank()) return null
        val folded = CityPack.fold(text)
        for (w in words) {
            val word = CityPack.fold(w)
            Regex("""(\d{1,5})\s+$word""").find(folded)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 0..20_000 }?.let { return it }
            Regex("""$word\s*[:=]?\s*(\d{1,5})""").find(folded)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 0..20_000 }?.let { return it }
        }
        return null
    }

    private fun detectPlace(text: String, kind: SignalKind): String? {
        val f = CityPack.fold(text)
        return when {
            f.contains("ezeiza") || f.contains(" eze") || f.startsWith("eze") -> "EZE"
            f.contains("aeroparque") || f.contains(" aep") || f.startsWith("aep") -> "AEP"
            f.contains("quinquela") || f.contains("crucero") || kind == SignalKind.CRUCERO -> "Puerto Buenos Aires"
            else -> null
        }
    }

    private fun detectWindow(text: String): String? =
        Regex("""\d{1,2}:\d{2}\s*[-–a]\s*\d{1,2}:\d{2}""").find(text)?.value
}
