package ar.driverai.bridge.intel

/** Coordenadas aproximadas para la vista esquemática offline del Radar. No son navegación ni cartografía en tiempo real. */
data class RadarGeoPoint(val lat: Double, val lon: Double)

/**
 * Única fuente de geografía del Radar (zonas, recintos, costa). Todo dibujo y prueba del mapa
 * usa estos datos; no hay una segunda implementación (ver docs/DECISIONS.md, D-F2-01).
 */
object RadarMapGeo {
    // Encuadre núcleo: CABA y primer cordón. Lo que queda afuera se muestra en el borde con dirección.
    const val CORE_NORTH = -34.50
    const val CORE_SOUTH = -34.74
    const val CORE_WEST = -58.56
    const val CORE_EAST = -58.20

    /** Costa del Río de la Plata de norte a sur (aproximada, suficiente para un mapa esquemático). */
    val coast: List<RadarGeoPoint> = listOf(
        RadarGeoPoint(-34.420, -58.535), // hacia San Isidro / Tigre (fuera del encuadre)
        RadarGeoPoint(-34.500, -58.472), // Olivos
        RadarGeoPoint(-34.543, -58.443), // Ciudad Universitaria
        RadarGeoPoint(-34.5575, -58.4165), // Aeroparque
        RadarGeoPoint(-34.585, -58.368), // Retiro
        RadarGeoPoint(-34.606, -58.352), // Puerto Madero
        RadarGeoPoint(-34.652, -58.322), // Dock Sud
        RadarGeoPoint(-34.720, -58.232), // Quilmes
        RadarGeoPoint(-34.800, -58.110), // hacia Berazategui / La Plata (fuera del encuadre)
    )

    /** Polígono de agua: la costa cerrada hacia el este, más allá de cualquier encuadre posible. */
    val water: List<RadarGeoPoint> = coast + listOf(
        RadarGeoPoint(-35.20, -57.40),
        RadarGeoPoint(-34.00, -57.40),
        RadarGeoPoint(-34.00, -58.535),
    )

    fun isWater(p: RadarGeoPoint): Boolean {
        var inside = false
        var j = water.size - 1
        for (i in water.indices) {
            val a = water[i]; val b = water[j]
            if ((a.lat > p.lat) != (b.lat > p.lat) &&
                p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon
            ) inside = !inside
            j = i
        }
        return inside
    }

    fun isInCore(p: RadarGeoPoint): Boolean =
        p.lat <= CORE_NORTH && p.lat >= CORE_SOUTH && p.lon >= CORE_WEST && p.lon <= CORE_EAST

    val zoneGeo: Map<String, RadarGeoPoint> = mapOf(
        "microcentro" to RadarGeoPoint(-34.604, -58.382),
        "puerto_madero" to RadarGeoPoint(-34.612, -58.362),
        "retiro" to RadarGeoPoint(-34.592, -58.375),
        "recoleta" to RadarGeoPoint(-34.589, -58.393),
        "palermo" to RadarGeoPoint(-34.573, -58.423),
        "aeroparque" to RadarGeoPoint(-34.562, -58.423),
        "belgrano" to RadarGeoPoint(-34.562, -58.456),
        "nunez" to RadarGeoPoint(-34.545, -58.449),
        "villa_urquiza" to RadarGeoPoint(-34.571, -58.488),
        "villa_crespo" to RadarGeoPoint(-34.599, -58.436),
        "almagro" to RadarGeoPoint(-34.608, -58.421),
        "caballito" to RadarGeoPoint(-34.620, -58.442),
        "flores" to RadarGeoPoint(-34.635, -58.463),
        "liniers" to RadarGeoPoint(-34.643, -58.520),
        "devoto" to RadarGeoPoint(-34.600, -58.512),
        "san_telmo" to RadarGeoPoint(-34.621, -58.373),
        "la_boca" to RadarGeoPoint(-34.634, -58.363),
        "avellaneda" to RadarGeoPoint(-34.662, -58.365),
        "lanus" to RadarGeoPoint(-34.706, -58.392),
        "lomas" to RadarGeoPoint(-34.761, -58.402),
        "quilmes" to RadarGeoPoint(-34.720, -58.255),
        "vicente_lopez" to RadarGeoPoint(-34.526, -58.475),
        "san_isidro" to RadarGeoPoint(-34.470, -58.510),
        "moron" to RadarGeoPoint(-34.650, -58.620),
        "ezeiza" to RadarGeoPoint(-34.822, -58.535),
        "la_plata" to RadarGeoPoint(-34.920, -57.953),
    )

    /** Coordenadas propias de recintos relevantes. Los restantes heredan el centro de su zona catalogada. */
    val venueGeo: Map<String, RadarGeoPoint> = mapOf(
        "monumental" to RadarGeoPoint(-34.5457, -58.4498),
        "movistar_arena" to RadarGeoPoint(-34.6034, -58.4420),
        "bombonera" to RadarGeoPoint(-34.6356, -58.3649),
        "cilindro" to RadarGeoPoint(-34.6673, -58.3681),
        "libertadores" to RadarGeoPoint(-34.6701, -58.3717),
        "amalfitani" to RadarGeoPoint(-34.6355, -58.5207),
        "gasometro" to RadarGeoPoint(-34.6524, -58.4400),
        "luna_park" to RadarGeoPoint(-34.6005, -58.3699),
        "gran_rex" to RadarGeoPoint(-34.6032, -58.3831),
        "teatro_flores" to RadarGeoPoint(-34.6352, -58.4621),
        "aep" to RadarGeoPoint(-34.5592, -58.4156),
        "eze" to RadarGeoPoint(-34.8222, -58.5353),
        "puerto_cruceros" to RadarGeoPoint(-34.5940, -58.3660),
        "retiro_terminal" to RadarGeoPoint(-34.5835, -58.3745),
        "constitucion" to RadarGeoPoint(-34.6270, -58.3810),
        "once" to RadarGeoPoint(-34.6080, -58.4060),
        "obras" to RadarGeoPoint(-34.5470, -58.4560),
        "colon" to RadarGeoPoint(-34.6010, -58.3830),
        "hipodromo_palermo" to RadarGeoPoint(-34.5680, -58.4230),
        "campo_polo" to RadarGeoPoint(-34.5660, -58.4250),
        "la_rural" to RadarGeoPoint(-34.5830, -58.3930),
        "tecnopolis" to RadarGeoPoint(-34.5630, -58.5070),
        "costa_salguero" to RadarGeoPoint(-34.5770, -58.3970),
        // Coordenadas aproximadas (±500 m) de estadios; suficientes para un mapa esquemático.
        "duco" to RadarGeoPoint(-34.6435, -58.3966),
        "lanus_stadium" to RadarGeoPoint(-34.7155, -58.3900),
        "florencio_sola" to RadarGeoPoint(-34.7523, -58.3920),
        "maradona_ajs" to RadarGeoPoint(-34.6064, -58.4762),
        "vicente_lopez_stadium" to RadarGeoPoint(-34.5389, -58.4867),
        "tigre_stadium" to RadarGeoPoint(-34.4553, -58.5525),
        "unico_lp" to RadarGeoPoint(-34.9145, -57.9893),
        "uno_lp" to RadarGeoPoint(-34.9135, -57.9389),
        "bosque_lp" to RadarGeoPoint(-34.9118, -57.9440),
        "defensa_stadium" to RadarGeoPoint(-34.8110, -58.2770),
        "quilmes_stadium" to RadarGeoPoint(-34.7365, -58.2602),
        "barracas_stadium" to RadarGeoPoint(-34.6447, -58.3740),
    )

    fun zonePoint(zoneId: String?): RadarGeoPoint? = zoneGeo[zoneId]

    /** Punto propio del recinto, si existe. No cae al centro de la zona: eso lo decide quien dibuja. */
    fun ownVenuePoint(venueId: String?): RadarGeoPoint? = venueId?.let(venueGeo::get)

    fun venuePoint(venueId: String?, zoneId: String?): RadarGeoPoint? =
        ownVenuePoint(venueId) ?: zoneGeo[zoneId]
}
