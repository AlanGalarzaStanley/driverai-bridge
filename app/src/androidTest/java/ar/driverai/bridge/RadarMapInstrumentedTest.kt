package ar.driverai.bridge

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.RadarForecast
import ar.driverai.bridge.intel.RadarGeoPoint
import ar.driverai.bridge.intel.RadarMapLayout
import ar.driverai.bridge.intel.RadarMapStatus
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.ZoneWindow
import ar.driverai.bridge.ui.DriverTheme
import ar.driverai.bridge.ui.RadarColors
import ar.driverai.bridge.ui.RadarMapCard
import ar.driverai.bridge.ui.RadarMapTestHook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Pruebas del mapa del Radar con datos sintéticos FIJOS (no dependen de la red ni del reloj).
 * Todos los chequeos de píxeles se hacen sobre la imagen del lienzo (captureToImage), no sobre la
 * pantalla completa, y en las coordenadas que calcula RadarMapLayout: las mismas que usa el toque.
 */
@RunWith(AndroidJUnit4::class)
class RadarMapInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val city = Cities.AMBA
    private val slot = 30 * 60_000L
    private val t0 = (System.currentTimeMillis() / slot) * slot

    private fun shot(name: String) = device.takeScreenshot(java.io.File(ctx.filesDir, "$name.png"))

    /** Índices fijos para tener los cuatro niveles; cambian por franja para verificar el selector. */
    private fun index(zoneId: String, k: Int): Int = when (zoneId) {
        "palermo" -> if (k == 0) 88 else 40
        "microcentro" -> if (k == 0) 70 else 85
        "caballito" -> 45
        "la_boca" -> 66
        "quilmes" -> 30
        else -> (abs(zoneId.hashCode()) % 30) + 5
    }

    private fun forecast(withWindows: Boolean = true) = RadarForecast(
        cityId = "amba", generatedAt = t0, slotMinutes = 30,
        windows = if (!withWindows) emptyList() else (0 until 12).flatMap { k ->
            city.zones.map { z -> ZoneWindow(z.id, z.name, t0 + k * slot, t0 + (k + 1) * slot, index(z.id, k), 0.7, emptyList()) }
        },
        signalsUsed = emptyList(), warnings = emptyList(),
    )

    // Horarios elegidos para que la ventana de impacto (salida del público: fin −10 min … fin +70 min)
    // cubra la franja "Ahora". Partido: 110 min desde t0−100 → termina t0+10. Show: termina t0+20.
    private val signals = listOf(
        DemandSignal("ev_bomb", SignalKind.EVENTO_DEPORTIVO, SignalOrigin.API_PUBLICA, "Boca vs Racing", "la_boca", t0 - 100 * 60_000L,
            null, 0.9, 0.8, "Fuente de prueba", null, t0, "bombonera", 54_000),
        DemandSignal("ev_luna", SignalKind.EVENTO_SHOW, SignalOrigin.CONDUCTOR, "Show Luna Park", "microcentro", t0 - 30 * 60_000L,
            t0 + 20 * 60_000L, 0.6, 0.7, "Cargada por vos", null, t0, "luna_park", 8_000),
    )

    private fun setMap(f: RadarForecast, s: List<DemandSignal>) {
        RadarMapTestHook.lastLayout = null
        compose.setContent {
            DriverTheme {
                Surface {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                        RadarMapCard(f, s, city, "Caballito", now = t0)
                    }
                }
            }
        }
        compose.waitUntil(5_000) { RadarMapTestHook.lastLayout != null }
        compose.waitForIdle()
    }

    private fun layout(): RadarMapLayout.Layout = assertNotNullAndGet(RadarMapTestHook.lastLayout)
    private fun <T> assertNotNullAndGet(v: T?): T { assertNotNull(v); return v!! }

    private fun colorNear(px: Color, expected: Color, tol: Float = 0.12f): Boolean =
        abs(px.red - expected.red) < tol && abs(px.green - expected.green) < tol && abs(px.blue - expected.blue) < tol

    @Test fun mapa_dibujaAguaZonasEventosYLeyendaDentroDelLienzo() {
        setMap(forecast(), signals)
        val l = layout()
        val img = compose.onNodeWithTag("radar_map_canvas").captureToImage().toPixelMap()
        assertEquals("el diseño usa el tamaño real del lienzo", img.width.toFloat(), l.frame.width, 1f)
        // Agua: un punto del río tiene el color del agua; un punto de tierra no.
        val rio = l.frame.project(RadarGeoPoint(-34.60, -58.25))
        assertTrue("agua visible", colorNear(img[rio.x.toInt(), rio.y.toInt()], RadarColors.water))
        val tierra = l.frame.project(RadarGeoPoint(-34.68, -58.50))
        assertTrue("tierra visible", colorNear(img[tierra.x.toInt(), tierra.y.toInt()], RadarColors.land, 0.2f))
        // Cada zona dibujada dentro del lienzo y con el color de su nivel en el centro.
        assertTrue(l.zones.size >= 20)
        l.zones.forEach { z ->
            assertTrue("${z.window.zoneId} dentro del lienzo", l.frame.contains(z.pos))
        }
        val palermo = l.zones.first { it.window.zoneId == "palermo" }
        val boca = l.zones.first { it.window.zoneId == "la_boca" }
        assertTrue("Muy alta en violeta claro", colorNear(img[palermo.pos.x.toInt(), palermo.pos.y.toInt()], RadarColors.muyAlta))
        val quilmes = l.zones.first { it.window.zoneId == "quilmes" }
        assertTrue("Baja en gris azulado", colorNear(img[quilmes.pos.x.toInt(), quilmes.pos.y.toInt()], RadarColors.baja))
        assertTrue(boca.window.index in 60..79)
        // Marcador de evento: cuadrado con el color de evento en el centro (ubicación exacta = relleno).
        val ev = l.events.first { it.signal.id == "ev_bomb" }
        assertTrue("marca de evento", colorNear(img[ev.pos.x.toInt(), ev.pos.y.toInt()], RadarColors.event))
        // Etiquetas sin solapes, dentro del lienzo.
        for (i in l.labels.indices) for (j in i + 1 until l.labels.size) assertTrue(!l.labels[i].rect.intersects(l.labels[j].rect))
        assertTrue(l.labels.all { it.rect.inside(l.frame.width, l.frame.height) })
        assertTrue(l.labels.any { it.text.endsWith("· tu zona") })
        compose.onNodeWithTag("radar_map_legend").assertExists()
        compose.onNodeWithText("Muy alta ≥80").assertExists()
        compose.onNodeWithText("Evento").assertExists()
        shot("radar-mapa")
    }

    @Test fun mapa_tocarZonaYEventoAbreFichaYVacioLaCierra() {
        setMap(forecast(), signals)
        val palermo = layout().zones.first { it.window.zoneId == "palermo" }
        compose.onNodeWithTag("radar_map_canvas").performTouchInput { click(Offset(palermo.pos.x, palermo.pos.y)) }
        compose.waitForIdle()
        compose.onNodeWithTag("radar_zone_sheet").performScrollTo().assertExists()
        compose.onNodeWithText("Palermo", substring = true).assertExists()
        shot("radar-ficha-zona")

        compose.onNodeWithTag("radar_map_canvas").performScrollTo()
        val ev = layout().events.first { it.signal.id == "ev_bomb" }
        compose.onNodeWithTag("radar_map_canvas").performTouchInput { click(Offset(ev.pos.x, ev.pos.y)) }
        compose.waitForIdle()
        compose.onNodeWithTag("radar_event_sheet").performScrollTo().assertExists()
        compose.onNodeWithText("Boca vs Racing", substring = true).assertExists()
        compose.onNodeWithText("no es asistencia confirmada", substring = true).assertExists()
        compose.onNodeWithText("Posible aumento de demanda", substring = true).assertExists()
        shot("radar-ficha-evento")

        compose.onNodeWithTag("radar_map_canvas").performScrollTo()
        val rio = layout().frame.project(RadarGeoPoint(-34.60, -58.25))
        compose.onNodeWithTag("radar_map_canvas").performTouchInput { click(Offset(rio.x, rio.y)) }
        compose.waitForIdle()
        assertTrue("tocar vacío cierra la ficha", compose.onAllNodesWithTag("radar_event_sheet").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("radar_zone_sheet").fetchSemanticsNodes().isEmpty())
    }

    @Test fun mapa_cambiarFranjaCambiaLaInformacion() {
        setMap(forecast(), signals)
        val antes = layout().zones.first { it.window.zoneId == "palermo" }.window
        compose.onNodeWithTag("radar_time_proxima").performClick()
        compose.waitForIdle()
        val despues = layout().zones.first { it.window.zoneId == "palermo" }.window
        assertNotEquals("la franja cambia", antes.slotStart, despues.slotStart)
        assertNotEquals("el índice cambia con la franja", antes.index, despues.index)
        compose.onNodeWithTag("radar_time_mas_tarde").assertExists()
        shot("radar-selector-franja")
    }

    @Test fun mapa_sinDatosMuestraEstadoExplicito() {
        setMap(forecast(withWindows = false), emptyList())
        compose.onNodeWithText(RadarMapStatus.SIN_DATOS).assertExists()
        assertTrue(layout().zones.isEmpty())
        // Sin datos igual se ve la base del mapa (costa y agua): no debe quedar un rectángulo vacío.
        val rio = layout().frame.project(RadarGeoPoint(-34.60, -58.25))
        compose.waitUntil(5_000) {
            val img = compose.onNodeWithTag("radar_map_canvas").captureToImage().toPixelMap()
            colorNear(img[rio.x.toInt(), rio.y.toInt()], RadarColors.water)
        }
        device.waitForIdle()
        Thread.sleep(300) // la captura de UiAutomator lee la pantalla compuesta, que puede ir un cuadro atrás
        shot("radar-sin-datos")
    }

    @Test fun mapa_sinEventosAvisaQueEsSoloPatronHorario() {
        setMap(forecast(), emptyList())
        compose.onNodeWithText(RadarMapStatus.SIN_EVENTOS).assertExists()
    }
}
