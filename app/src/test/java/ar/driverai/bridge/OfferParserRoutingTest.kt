package ar.driverai.bridge

import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.CabifyOfferParser
import ar.driverai.bridge.engine.DidiOfferParser
import ar.driverai.bridge.engine.GenericOfferParser
import ar.driverai.bridge.engine.IndriveOfferParser
import ar.driverai.bridge.engine.OfferParsers
import ar.driverai.bridge.engine.OfferTextParser
import ar.driverai.bridge.engine.RidePlatform
import ar.driverai.bridge.engine.UberOfferParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Enrutado por plataforma. En esta entrega el resultado tiene que ser idéntico al parser genérico:
 * no hay cambio de comportamiento, solo el punto de extensión.
 */
class OfferParserRoutingTest {

    private val uberOffer = listOf(
        "UberX", "$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Toca para aceptar",
    )

    @Test fun uber_usaUberOfferParser() {
        assertSame(UberOfferParser, OfferParsers.forPlatform(RidePlatform.UBER))
    }

    @Test fun otrasAppsYDesconocida_siguenEnParserGenerico() {
        assertSame(DidiOfferParser, OfferParsers.forPlatform(RidePlatform.DIDI))
        assertSame(CabifyOfferParser, OfferParsers.forPlatform(RidePlatform.CABIFY))
        assertSame(IndriveOfferParser, OfferParsers.forPlatform(RidePlatform.INDRIVE))
        assertSame(GenericOfferParser, OfferParsers.forPlatform(RidePlatform.BOLT))
        assertSame(GenericOfferParser, OfferParsers.forPlatform(null))
        assertSame(GenericOfferParser, OfferParsers.forPlatform(RidePlatform.OTRA))
    }

    @Test fun uber_mismoResultadoQueOfferTextParser() {
        val directo = OfferTextParser.parse(uberOffer, DataSource.ACCESSIBILITY)
        val viaRegistro = OfferParsers.parse(uberOffer, DataSource.ACCESSIBILITY, RidePlatform.UBER)
        assertEquals(directo.recognition, viaRegistro.recognition)
        assertEquals(directo.isLikelyOffer, viaRegistro.isLikelyOffer)
        assertEquals(directo.rule, viaRegistro.rule)
        assertEquals(directo.offer.fare.value, viaRegistro.offer.fare.value)
        assertEquals(directo.offer.pickupKm.value, viaRegistro.offer.pickupKm.value)
        assertEquals(directo.offer.tripKm.value, viaRegistro.offer.tripKm.value)
        assertEquals(directo.offer.tripMin.value, viaRegistro.offer.tripMin.value)
        assertTrue(viaRegistro.isLikelyOffer)
        assertEquals(8540.0, viaRegistro.offer.fare.value!!, 0.0)
    }

    @Test fun uber_ocr_mismoResultadoQueOfferTextParser() {
        val directo = OfferTextParser.parse(uberOffer, DataSource.OCR)
        val viaRegistro = OfferParsers.parse(uberOffer, DataSource.OCR, RidePlatform.UBER)
        assertEquals(directo.recognition, viaRegistro.recognition)
        assertEquals(directo.offer.fare.confidence, viaRegistro.offer.fare.confidence, 1e-9)
        assertEquals(0.9, viaRegistro.offer.fare.confidence, 1e-9)
    }

    @Test fun didiSintetico_sigueParseandoIgualQueAntes() {
        val lines = listOf("DiDi Express", "Nueva solicitud", "Recogida 2,3 km · 6 min", "Destino 11,5 km · 27 min", "ARS 9.900", "Aceptar")
        val directo = OfferTextParser.parse(lines, DataSource.ACCESSIBILITY)
        val viaRegistro = OfferParsers.parse(lines, DataSource.ACCESSIBILITY, RidePlatform.DIDI)
        assertEquals(directo.recognition, viaRegistro.recognition)
        assertEquals(directo.offer.fare.value, viaRegistro.offer.fare.value)
        assertEquals(directo.offer.tripKm.value, viaRegistro.offer.tripKm.value)
        assertTrue(viaRegistro.notes.any { it.contains("NO VALIDADAS") })
    }

    @Test fun plataformasNoUber_siguenSinVerificar() {
        assertTrue(RidePlatform.UBER.verified)
        RidePlatform.READABLE.filter { it != RidePlatform.UBER }.forEach {
            assertFalse("${it.label} no puede marcarse verificada sin muestras reales", it.verified)
        }
    }

    @Test fun accessibilityConfig_packageNamesCoincidenConRidePlatform() {
        val xml = readProjectFile("src/main/res/xml/accessibility_service_config.xml")
        val declared = Regex("""android:packageNames="([^"]+)"""").find(xml)!!.groupValues[1]
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val expected = RidePlatform.READABLE.mapNotNull { it.packageName }.toSet()
        assertEquals(expected, declared)
        assertFalse("el servicio no puede ejecutar gestos", xml.contains("android:canPerformGestures"))
        assertTrue(xml.contains("canRetrieveWindowContent=\"true\""))
    }

    @Test fun manifestQueries_incluyeLosMismosPaquetes() {
        val xml = readProjectFile("src/main/AndroidManifest.xml")
        RidePlatform.READABLE.mapNotNull { it.packageName }.forEach { pkg ->
            assertTrue("falta queries para $pkg", xml.contains("""android:name="$pkg""""))
        }
    }

    @Test fun avisoDeAccesibilidad_nombraLasAppsYDejaClaroQueSoloLee() {
        val disclosure = readProjectFile("src/main/java/ar/driverai/bridge/ui/HomeScreen.kt")
        val description = readProjectFile("src/main/res/values/strings.xml")
        listOf("Uber Driver", "DiDi Conductor", "Cabify Driver", "inDrive", "Bolt Driver").forEach { name ->
            assertTrue("aviso sin $name", disclosure.contains(name))
            assertTrue("descripción del servicio sin $name", description.contains(name))
        }
        assertTrue(disclosure.contains("no acepta ni rechaza viajes"))
        assertTrue(description.contains("No toca la pantalla, no acepta ni rechaza viajes"))
    }

    private fun readProjectFile(relative: String): String {
        val candidates = listOf(
            File(relative),
            File("app/$relative"),
            File("../app/$relative"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("No encontré $relative (cwd=${File(".").canonicalPath})")
        return file.readText()
    }
}
