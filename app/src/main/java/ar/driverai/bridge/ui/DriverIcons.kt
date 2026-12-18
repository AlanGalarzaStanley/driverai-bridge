package ar.driverai.bridge.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Iconografía propia de DriverAI: trazo de 1,75 sobre grilla de 24, puntas redondeadas.
 * Dibujada a mano para que la app no se vea como una plantilla de Material.
 * Se tiñe con `tint` en Icon(), por eso el color base es negro.
 */
object DriverIcons {
    private fun icon(name: String, vararg paths: String, stroke: Float = 1.75f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { p ->
                addPath(
                    pathData = addPathNodes(p),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = stroke,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    /** Ahora: mira de enfoque con punto central. */
    val Now = icon("now", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0 -18Z", "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0 -8Z", "M12 12h.01", stroke = 1.9f)
    /** Mapa plegado. */
    val Map = icon("map", "M3.5 6.6L9 4.3l6 2.3 5.5-2.3v13.1L15 19.7l-6-2.3-5.5 2.3Z", "M9 4.3v13.1", "M15 6.6v13.1", stroke = 1.9f)
    /** Plata: billetera. */
    val Wallet = icon("wallet", "M4 7.5A2.5 2.5 0 0 1 6.5 5H17v2.5", "M4 7.5V17a2 2 0 0 0 2 2h13a1 1 0 0 0 1-1V8.5a1 1 0 0 0-1-1H6.5A2.5 2.5 0 0 1 4 7.5Z", "M16 13.25h.01", stroke = 1.9f)
    /** Más: cuatro módulos. */
    val More = icon("more", "M5 4h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1Z", "M15 4h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1Z",
        "M5 14h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1Z", "M15 14h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1Z", stroke = 1.9f)
    val ChevronRight = icon("chevron_right", "M9.5 6l6 6-6 6", stroke = 2f)
    val ChevronDown = icon("chevron_down", "M6 9.5l6 6 6-6", stroke = 2f)
    val Info = icon("info", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0 -18Z", "M12 11v5", "M12 7.75h.01")
    /** IA: chispa. */
    val Spark = icon("spark", "M12 3.5l1.7 4.8 4.8 1.7-4.8 1.7L12 16.5l-1.7-4.8L5.5 10l4.8-1.7Z", "M18.5 15.5l.6 1.6 1.6.6-1.6.6-.6 1.6-.6-1.6-1.6-.6 1.6-.6Z")
    /** Observado: ojo. */
    val Eye = icon("eye", "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z", "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6Z")
    /** Programado: calendario. */
    val Calendar = icon("calendar", "M5.5 5.5h13a1.5 1.5 0 0 1 1.5 1.5v11a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18V7a1.5 1.5 0 0 1 1.5-1.5Z", "M4 10h16", "M8.5 3.5v4", "M15.5 3.5v4")
    /** Histórico: reloj con vuelta atrás. */
    val History = icon("history", "M3.5 12a8.5 8.5 0 1 0 2.6-6.1", "M3.5 4.5V9H8", "M12 8v4.5l3 2")
    /** Estimado: ondas (≈). */
    val Approx = icon("approx", "M5 9.5c2.3-2 4.4-2 7 0s4.7 2 7 0", "M5 15c2.3-2 4.4-2 7 0s4.7 2 7 0")
    val Pin = icon("pin", "M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11Z", "M12 7.7a2.3 2.3 0 1 0 0 4.6a2.3 2.3 0 1 0 0 -4.6Z")
    /** Turno: encendido. */
    val Power = icon("power", "M12 3.5v7.5", "M7.2 6.4a7.5 7.5 0 1 0 9.6 0", stroke = 2f)
    /** Preguntar: globo de diálogo. */
    val Chat = icon("chat", "M5.5 5h13A1.5 1.5 0 0 1 20 6.5v8A1.5 1.5 0 0 1 18.5 16H10l-4.5 3.5V16h0A1.5 1.5 0 0 1 4 14.5v-8A1.5 1.5 0 0 1 5.5 5Z", "M8.5 10.5h.01", "M12 10.5h.01", "M15.5 10.5h.01", stroke = 1.9f)
    val Gauge = icon("gauge", "M4 16a8 8 0 1 1 16 0", "M12 16l3.5-4.5", "M12 16h.01")
    val Car = icon("car", "M5 16.5h14", "M6.5 16.5V19", "M17.5 16.5V19", "M4.5 16.5v-3.2l1.8-4.7A2 2 0 0 1 8.2 7.3h7.6a2 2 0 0 1 1.9 1.3l1.8 4.7v3.2", "M4.5 13.3h15", "M7.5 15h.01", "M16.5 15h.01")
    val Chart = icon("chart", "M4 19.5h16", "M7 16v-4", "M12 16V7", "M17 16v-7")
    val List = icon("list", "M8.5 7h11", "M8.5 12h11", "M8.5 17h11", "M4.5 7h.01", "M4.5 12h.01", "M4.5 17h.01", stroke = 1.9f)
    val Wrench = icon("wrench", "M14.5 5.5a4 4 0 0 0 4.9 4.9l-8.6 8.6a2 2 0 0 1-2.8-2.8l8.6-8.6a4 4 0 0 1-2.1-2.1Z")
    val Check = icon("check", "M5 12.5l4.5 4.5L19 7.5", stroke = 2.2f)
    val Plus = icon("plus", "M12 5v14", "M5 12h14", stroke = 2f)
}
