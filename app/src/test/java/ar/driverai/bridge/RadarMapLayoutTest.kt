package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.RadarGeoPoint
import ar.driverai.bridge.intel.RadarMapGeo
import ar.driverai.bridge.intel.RadarMapLayout
import ar.driverai.bridge.intel.RadarMapLayout.Hit
import ar.driverai.bridge.intel.RadarMapLayout.Pt
import ar.driverai.bridge.intel.RadarMapStatus
import ar.driverai.bridge.intel.RadarSheetText
import ar.driverai.bridge.intel.RadarTimeChoices
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.ZoneWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot

class RadarMapLayoutTest {
    private val city = Cities.AMBA
    private val dp = 2.75f
    private val frame = RadarMapLayout.Frame(330 * dp, 300 * dp, dp)
    private val measure: (String, Float) -> Float = { t, size -> t.length * size * 0.56f * dp }
    private val t0 = 1_800_000_000_000L

    private fun windows(indexOf: (String) -> Int = { id -> (id.hashCode() and 0x7fffffff) % 100 }, conf: Double = 0.6) =
        city.zones.map { z -> ZoneWindow(z.id, z.name, t0, t0 + 30 * 60_000L, indexOf(z.id), conf, emptyList()) }

    private fun signal(id: String, venueId: String?, zoneId: String?, kind: SignalKind = SignalKind.EVENTO_DEPORTIVO, fetchedAt: Long = t0, endAt: Long? = null, origin: SignalOrigin = SignalOrigin.API_PUBLICA) =
        DemandSignal(id, kind, origin, "Evento $id", zoneId, t0, endAt, 0.8, 0.7, "Fuente", null, fetchedAt, venueId)

    private fun kmBetween(a: RadarGeoPoint, b: RadarGeoPoint): Double {
        val dy = (a.lat - b.lat) * 111.0
        val dx = (a.lon - b.lon) * 111.0 * cos(Math.toRadians(a.lat))
        return hypot(dx, dy)
    }

    // --- Geografía ---

    @Test fun quilmesYTodasLasZonasQuedanEnTierra() {
        assertFalse("Quilmes en el agua", RadarMapGeo.isWater(RadarMapGeo.zonePoint("quilmes")!!))
        val enAgua = RadarMapGeo.zoneGeo.filter { RadarMapGeo.isWater(it.value) }.keys
        assertTrue("zonas en el agua: $enAgua", enAgua.isEmpty())
    }

    @Test fun todosLosRecintosQuedanEnTierra() {
        val enAgua = RadarMapGeo.venueGeo.filter { RadarMapGeo.isWater(it.value) }.keys
        assertTrue("recintos en el agua: $enAgua", enAgua.isEmpty())
    }

    @Test fun elRioEstaAlEsteDeLaCosta() {
        assertTrue(RadarMapGeo.isWater(RadarGeoPoint(-34.58, -58.30)))
        assertTrue(RadarMapGeo.isWater(RadarGeoPoint(-34.52, -58.42)))
        assertFalse(RadarMapGeo.isWater(RadarGeoPoint(-34.60, -58.45)))
    }

    // --- Catálogo ---

    @Test fun catalogo_clavesCoincidenYCadaRecintoTieneUbicacionPropia() {
        val zoneIds = city.zones.map { it.id }.toSet()
        val venueIds = city.venues.map { it.id }.toSet()
        assertEquals("zonas del mapa vs catálogo", zoneIds, RadarMapGeo.zoneGeo.keys)
        val sobrantes = RadarMapGeo.venueGeo.keys - venueIds
        assertTrue("coordenadas de recintos que no existen en el catálogo: $sobrantes", sobrantes.isEmpty())
        val sinUbicacion = venueIds - RadarMapGeo.venueGeo.keys
        assertTrue("recintos sin ubicación propia (caerían al centro de la zona): $sinUbicacion", sinUbicacion.isEmpty())
        val zonasInvalidas = city.venues.filter { it.zoneId !in zoneIds }.map { it.id }
        assertTrue("recintos con zona inexistente: $zonasInvalidas", zonasInvalidas.isEmpty())
    }

    @Test fun catalogo_cadaRecintoEstaCercaDeSuZona() {
        val lejos = city.venues.filter { v -> kmBetween(RadarMapGeo.ownVenuePoint(v.id)!!, RadarMapGeo.zonePoint(v.zoneId)!!) > 15.0 }.map { it.id }
        assertTrue("recintos a más de 15 km del centro de su zona: $lejos", lejos.isEmpty())
    }

    @Test fun catalogo_todosLosRecintosSeDibujanYNingunoQuedaEnCentroGenerico() {
        val signals = city.venues.map { v -> signal("s_${v.id}", v.id, v.zoneId) }
        val l = RadarMapLayout.build(frame, windows(), signals, city, null, null, measure)
        assertTrue("sin ubicación: ${l.unmapped.map { it.id }}", l.unmapped.isEmpty())
        assertEquals("eventos no dibujados", signals.size, l.events.size)
        val genericos = l.events.filter { it.placement != RadarMapLayout.Placement.EXACTA }.map { it.signal.id }
        assertTrue("eventos en el centro genérico de la zona: $genericos", genericos.isEmpty())
        val fuera = l.events.filterNot { frame.contains(it.pos) }.map { it.signal.id }
        assertTrue("eventos fuera del lienzo: $fuera", fuera.isEmpty())
    }

    // --- Proyección y zonas ---

    @Test fun encuadreNucleoEntraCompletoYConservaProporcion() {
        val nw = frame.project(RadarGeoPoint(RadarMapGeo.CORE_NORTH, RadarMapGeo.CORE_WEST))
        val se = frame.project(RadarGeoPoint(RadarMapGeo.CORE_SOUTH, RadarMapGeo.CORE_EAST))
        assertTrue(frame.contains(nw) && frame.contains(se))
        val kmW = kmBetween(RadarGeoPoint(-34.62, RadarMapGeo.CORE_WEST), RadarGeoPoint(-34.62, RadarMapGeo.CORE_EAST))
        val kmH = kmBetween(RadarGeoPoint(RadarMapGeo.CORE_NORTH, -58.4), RadarGeoPoint(RadarMapGeo.CORE_SOUTH, -58.4))
        assertEquals("proporción km/px igual en ambos ejes", kmW / kmH, ((se.x - nw.x) / (se.y - nw.y)).toDouble(), 0.03)
        val back = frame.unproject(frame.project(RadarGeoPoint(-34.6, -58.4)))
        assertEquals(-34.6, back.lat, 1e-6); assertEquals(-58.4, back.lon, 1e-6)
    }

    @Test fun zonasExterioresVanAlBordeConDireccionYValor() {
        val l = RadarMapLayout.build(frame, windows(), emptyList(), city, null, null, measure)
        val byId = l.zones.associateBy { it.window.zoneId }
        listOf("san_isidro", "moron", "lomas", "ezeiza", "la_plata").forEach { id ->
            val z = byId.getValue(id)
            assertTrue("$id debe ir al borde", z.pinned)
            assertTrue("$id dentro del lienzo", frame.contains(z.pos))
            val text = RadarMapLayout.zoneLabelText(z)
            assertTrue("$id con flecha y valor: $text", text.startsWith(z.arrow) && text.endsWith(z.window.index.toString()))
        }
        assertEquals("↘", byId.getValue("la_plata").arrow)
        assertEquals("←", byId.getValue("moron").arrow)
        assertTrue(byId.getValue("san_isidro").arrow in setOf("↖", "↑"))
        assertFalse(byId.getValue("palermo").pinned)
        assertFalse(byId.getValue("quilmes").pinned)
    }

    @Test fun zonasSeDibujanDeMenorAMayorIndice() {
        val l = RadarMapLayout.build(frame, windows(), emptyList(), city, null, null, measure)
        val idx = l.zones.map { it.window.index }
        assertEquals(idx.sorted(), idx)
    }

    // --- Eventos ---

    @Test fun eventosCoUbicadosSeSeparanAlMenos14dp() {
        val s = (1..4).map { signal("m$it", "monumental", "nunez") } + (1..3).map { signal("u$it", "unico_lp", "la_plata") }
        val l = RadarMapLayout.build(frame, windows(), s, city, null, null, measure)
        assertEquals(7, l.events.size)
        for (i in l.events.indices) for (j in i + 1 until l.events.size) {
            val d = l.events[i].pos.dist(l.events[j].pos) / dp
            assertTrue("eventos ${l.events[i].signal.id}/${l.events[j].signal.id} a $d dp", d >= RadarMapLayout.MIN_EVENT_SEPARATION_DP)
        }
        assertTrue(l.events.all { frame.contains(it.pos) })
    }

    @Test fun eventoSinUbicacionNoSeInventaYSeCuenta() {
        val s = listOf(signal("x", "recinto_desconocido", null), signal("lluvia", null, null, SignalKind.CLIMA), signal("ok", "bombonera", "la_boca"))
        val l = RadarMapLayout.build(frame, windows(), s, city, null, null, measure)
        assertEquals(listOf("x"), l.unmapped.map { it.id })
        assertEquals(listOf("lluvia"), l.cityWide.map { it.id })
        assertEquals(listOf("ok"), l.events.map { it.signal.id })
    }

    @Test fun eventoSoloConZonaQuedaMarcadoComoAproximado() {
        val l = RadarMapLayout.build(frame, windows(), listOf(signal("z", null, "palermo")), city, null, null, measure)
        assertEquals(RadarMapLayout.Placement.APROXIMADA_ZONA, l.events.single().placement)
    }

    // --- Toque ---

    @Test fun toqueUsaLasMismasCoordenadasYEventosTienenPreferencia() {
        val l = RadarMapLayout.build(frame, windows(), listOf(signal("bomb", "bombonera", "la_boca")), city, null, null, measure)
        val ev = l.events.single()
        assertEquals(Hit.Event("bomb"), l.hitTest(ev.pos))
        // 12 dp de distancia sigue dentro del área táctil mínima de 26 dp.
        assertEquals(Hit.Event("bomb"), l.hitTest(Pt(ev.pos.x + 12 * dp, ev.pos.y)))
        val palermo = l.zones.first { it.window.zoneId == "palermo" }
        assertEquals(Hit.Zone("palermo"), l.hitTest(palermo.pos))
        val rio = frame.project(RadarGeoPoint(-34.60, -58.25))
        assertNull("tocar el agua vacía limpia la selección", l.hitTest(rio))
    }

    @Test fun zonaPequenaTieneAreaTactilMinima() {
        val l = RadarMapLayout.build(frame, windows(indexOf = { 0 }), emptyList(), city, null, null, measure)
        val z = l.zones.first { it.window.zoneId == "liniers" }
        assertEquals(Hit.Zone("liniers"), l.hitTest(Pt(z.pos.x, z.pos.y + 12.5f * dp)))
    }

    // --- Etiquetas ---

    @Test fun etiquetasSinSolapesDentroDelLienzoYConPrioridades() {
        // Anchos de teléfono habituales (dp útiles del lienzo) y densidades distintas.
        listOf(280f to 2.0f, 330f to 2.75f, 400f to 3.5f).forEach { (wDp, d) -> checkLabels(RadarMapLayout.Frame(wDp * d, 300 * d, d), d) }
    }

    private fun checkLabels(frame: RadarMapLayout.Frame, dp: Float) {
        val measure: (String, Float) -> Float = { t, size -> t.length * size * 0.56f * dp }
        val s = listOf(signal("bomb", "bombonera", "la_boca"), signal("mon", "monumental", "nunez"))
        val l = RadarMapLayout.build(frame, windows(), s, city, "caballito", Hit.Zone("palermo"), measure)
        for (i in l.labels.indices) for (j in i + 1 until l.labels.size) {
            assertFalse("${l.labels[i].text} pisa ${l.labels[j].text}", l.labels[i].rect.intersects(l.labels[j].rect))
        }
        assertTrue(l.labels.all { it.rect.inside(frame.width, frame.height) })
        assertTrue(l.labels.none { lab -> l.fixedObstacles.any { it.intersects(lab.rect) } })
        assertTrue("seleccionado", l.labels.any { it.kind == RadarMapLayout.LabelKind.SELECCIONADO && it.text.startsWith("Palermo") })
        assertTrue("tu zona", l.labels.any { it.text.endsWith("· tu zona") })
        assertTrue("eventos", l.labels.count { it.kind == RadarMapLayout.LabelKind.EVENTO } == 2)
        assertTrue(l.labels.count { it.kind == RadarMapLayout.LabelKind.ZONA } <= RadarMapLayout.MAX_ZONE_LABELS)
    }

    @Test fun abreviaTitulosLargos() {
        assertEquals("River vs Boca", RadarMapLayout.abbreviate("River vs Boca"))
        val a = RadarMapLayout.abbreviate("Superclásico River Plate vs Boca Juniors")
        assertTrue(a.length <= 16 && a.endsWith("…"))
    }

    // --- Estados, franjas y fichas ---

    @Test fun estadosExplicitos() {
        assertEquals(listOf(RadarMapStatus.SIN_DATOS), RadarMapStatus.messages(emptyList(), emptyList(), 0, t0))
        val base = RadarMapStatus.messages(windows(), emptyList(), 0, t0)
        assertEquals(listOf(RadarMapStatus.SIN_EVENTOS), base)
        val vieja = signal("v", "bombonera", "la_boca", fetchedAt = t0 - 25 * 3_600_000L)
        val m = RadarMapStatus.messages(windows(conf = 0.3), listOf(vieja), 2, t0)
        assertTrue(RadarMapStatus.SENALES_VIEJAS in m)
        assertTrue(RadarMapStatus.CONFIANZA_BAJA in m)
        assertTrue("2 eventos sin ubicación" in m)
        assertFalse(RadarMapStatus.SIN_EVENTOS in m)
    }

    @Test fun selectorDeFranjaConHoraReal() {
        val slots = (0 until 12).map { t0 + it * 30 * 60_000L }
        val c = RadarTimeChoices.from(slots) { "h${(it - t0) / 60_000L}" }
        assertEquals(listOf("Ahora · h0", "En 1 h · h60", "Después · h180"), c.map { it.label })
        val solo = RadarTimeChoices.from(listOf(t0)) { "x" }
        assertEquals(t0, solo[0].slotStart); assertNull(solo[1].slotStart); assertNull(solo[2].slotStart)
    }

    @Test fun fichaDeEventoDistingueFinInformadoEstimadoEIA() {
        assertEquals("estimada por duración típica", RadarSheetText.endInfo(signal("a", "bombonera", "la_boca")).second)
        assertEquals("informada por la fuente", RadarSheetText.endInfo(signal("b", "bombonera", "la_boca", endAt = t0 + 1)).second)
        assertEquals("según informe IA (verificar)", RadarSheetText.endInfo(signal("c", "bombonera", "la_boca", endAt = t0 + 1, origin = SignalOrigin.IA_EXTERNA)).second)
        assertTrue(RadarSheetText.CAPACIDAD_AVISO.contains("no es asistencia confirmada"))
    }

    @Test fun fichaDeEventoSeparaCapacidadDelCatalogoDelAforoPublicado() {
        val fmt: (Int) -> String = { it.toString() }
        val both = RadarSheetText.capacityLines(catalogCapacity = 54_000, reportedCapacity = 49_000, format = fmt)
        assertTrue(both.any { it.contains("catálogo") && it.contains("54000") })
        assertTrue(both.any { it.contains("publicado por la fuente") && it.contains("49000") })
        assertFalse("no se mezclan en una misma línea", both.any { it.contains("54000") && it.contains("49000") })
        assertEquals(RadarSheetText.CAPACIDAD_AVISO, both.last())
        val onlyReported = RadarSheetText.capacityLines(null, 15_000, fmt)
        assertTrue(onlyReported.none { it.contains("catálogo DriverAI") })
        assertTrue(onlyReported.first().contains("publicado por la fuente"))
        val same = RadarSheetText.capacityLines(15_000, 15_000, fmt)
        assertEquals(2, same.size)
        assertTrue(same.first().contains("coinciden"))
        assertTrue(RadarSheetText.capacityLines(null, null, fmt).isEmpty())
        assertTrue(RadarSheetText.capacityLines(0, 0, fmt).isEmpty())
        assertTrue("ninguna línea habla de asistencia como dato", both.dropLast(1).none { it.contains("asistencia", ignoreCase = true) })
    }
}
