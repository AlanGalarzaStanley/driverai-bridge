package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.RadarMapGeo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarMapGeoTest {
    @Test fun todasLasZonasDelCatalogoAMBATienenPuntoCartografiable() {
        val missing = Cities.AMBA.zones.map { it.id }.filter { RadarMapGeo.zonePoint(it) == null }
        assertTrue("zonas sin coordenadas: $missing", missing.isEmpty())
    }

    @Test fun todosLosRecintosDelCatalogoResuelvenPuntoPropioODeSuZona() {
        val missing = Cities.AMBA.venues.filter {
            RadarMapGeo.venuePoint(it.id, it.zoneId) == null
        }.map { it.id }
        assertTrue("recintos sin punto cartografiable: $missing", missing.isEmpty())
    }

    @Test fun coordenadasCartografiablesQuedanDentroDeLaVentanaDelMapa() {
        val points = RadarMapGeo.zoneGeo.values + RadarMapGeo.venueGeo.values
        val outside = points.filterNot(RadarMapGeo::isInsideMap)
        assertTrue("coordenadas fuera del encuadre: $outside", outside.isEmpty())
    }

    @Test fun aeropuertoYRecintosSinPuntoPropioCaenEnSuZonaCatalogada() {
        val aep = RadarMapGeo.venuePoint("aep", "aeroparque")
        val eze = RadarMapGeo.venuePoint("eze", "ezeiza")
        val fallback = RadarMapGeo.venuePoint("recinto_nuevo", "quilmes")
        assertNotNull(aep)
        assertNotNull(eze)
        assertNotNull(fallback)
        assertEquals(RadarMapGeo.zonePoint("quilmes"), fallback)
    }
}
