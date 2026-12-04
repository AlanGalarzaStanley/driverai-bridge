package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.RadarMapGeo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarMapGeoTest {
    @Test fun everyCatalogZoneHasOneValidMapPoint() {
        val zones = Cities.AMBA.zones
        assertEquals("no deben faltar zonas del catálogo", zones.map { it.id }.toSet(), RadarMapGeo.zoneGeo.keys)
        zones.forEach { zone ->
            val point = RadarMapGeo.zonePoint(zone.id)
            assertNotNull("zona sin coordenadas: ${zone.id}", point)
            assertTrue("coordenadas fuera del marco: ${zone.id}", RadarMapGeo.isInsideMap(point!!))
        }
    }

    @Test fun everyCatalogVenueResolvesToItsOwnPointOrZoneFallback() {
        Cities.AMBA.venues.forEach { venue ->
            assertTrue(
                "recinto sin coordenada propia ni zona de respaldo: ${venue.id} (${venue.zoneId})",
                RadarMapGeo.hasPointForVenue(venue.id, venue.zoneId),
            )
            val point = RadarMapGeo.venuePoint(venue.id, venue.zoneId)
            assertNotNull("recinto no resoluble: ${venue.id}", point)
            assertTrue("recinto fuera del marco: ${venue.id}", RadarMapGeo.isInsideMap(point!!))
        }
    }

    @Test fun quilmesYLaPlataNoQuedanPegadosAlBordePorRecorte() {
        val quilmes = RadarMapGeo.zonePoint("quilmes")!!
        val laPlata = RadarMapGeo.zonePoint("la_plata")!!
        assertTrue("Quilmes debe quedar al oeste del límite oriental del mapa", quilmes.lon < -58.20)
        assertTrue("La Plata debe estar dentro del marco geográfico", RadarMapGeo.isInsideMap(laPlata))
        assertTrue("La Plata debe quedar al este de Quilmes", laPlata.lon > quilmes.lon)
    }

    @Test fun aliasesDeRecintosDeTransporteCoincidenConCatalogo() {
        val venueIds = Cities.AMBA.venues.map { it.id }.toSet()
        assertTrue("Aeroparque usa el ID del catálogo", "aep" in venueIds && RadarMapGeo.venueGeo.containsKey("aep"))
        assertTrue("Ezeiza usa el ID del catálogo", "eze" in venueIds && RadarMapGeo.venueGeo.containsKey("eze"))
        assertTrue("Terminal de cruceros usa el ID del catálogo", "puerto_cruceros" in venueIds && RadarMapGeo.venueGeo.containsKey("puerto_cruceros"))
    }
}
