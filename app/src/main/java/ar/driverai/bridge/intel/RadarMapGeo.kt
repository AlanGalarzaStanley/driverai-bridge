package ar.driverai.bridge.intel

/** Coordenadas aproximadas para la vista esquemática offline del Radar. No son navegación ni cartografía en tiempo real. */
data class RadarGeoPoint(val lat: Double, val lon: Double)

object RadarMapGeo {
    // Ventana que incluye AMBA, Ezeiza y La Plata sin aplastar La Plata contra el borde.
    const val MIN_LON = -58.70
    const val MAX_LON = -57.90
    const val NORTH_LAT = -34.42
    const val SOUTH_LAT = -34.98

    val zoneGeo: Map<String, RadarGeoPoint> = mapOf(
        "microcentro" to RadarGeoPoint(-34.604, -58.382),
        "puerto_madero" to RadarGeoPoint(-34.612, -58.362),
        "retiro" to RadarGeoPoint(-34.592, -58.375),
        "recoleta" to RadarGeoPoint(-34.589, -58.393),
        "palermo" to RadarGeoPoint(-34.573, -58.423),
        "aeroparque" to RadarGeoPoint(-34.558, -58.416),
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
    )

    fun zonePoint(zoneId: String?): RadarGeoPoint? = zoneGeo[zoneId]

    fun venuePoint(venueId: String?, zoneId: String?): RadarGeoPoint? =
        venueId?.let(venueGeo::get) ?: zoneGeo[zoneId]

    fun hasPointForVenue(venueId: String, zoneId: String?): Boolean =
        venueGeo.containsKey(venueId) || zoneGeo.containsKey(zoneId)

    fun isInsideMap(point: RadarGeoPoint): Boolean =
        point.lat in SOUTH_LAT..NORTH_LAT && point.lon in MIN_LON..MAX_LON
}
