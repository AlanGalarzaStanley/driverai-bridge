package ar.driverai.bridge.intel

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pedido estructurado para una IA externa. La salida es una hipótesis trazable,
 * no demanda medida, pedidos garantizados ni ingresos. La app valida todo al importar.
 */
object PredictiveReportPrompt {
    private val fmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT)

    fun prompt(city: CityPack, nowMillis: Long): String {
        val zone = ZoneId.of(city.timeZone)
        val start = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val end = start.plusHours(12)
        val catalog = city.zones.joinToString("\n") { "- ${it.id}: ${it.name}" }
        return """
Sos un analista operativo de oportunidades potenciales para un conductor de apps de viajes en el área configurada por la aplicación.
Investigá SOLO esta ventana horaria y el área configurada; devolvé datos estructurados que ayuden a decidir dónde podría convenir estar al llegar. La misma metodología debe funcionar en cualquier país, ciudad, idioma local y catálogo de zonas, sin depender de nombres de recintos preprogramados:
- Desde: ${fmt.format(start)}
- Hasta: ${fmt.format(end)}
- Zona horaria: ${city.timeZone}
- Área: ${city.name}

ZONAS PERMITIDAS (usá estos IDs exactos; no inventes IDs):
$catalog

DESCUBRIMIENTO EXHAUSTIVO (no hagas una búsqueda de lista corta):
1. Buscá primero qué eventos y factores existen en TODA el área durante la ventana; no te limites a recintos que ya figuren en el catálogo ni a nombres de estadios conocidos.
2. Cubrí sistemáticamente todos los tipos relevantes: estadios y clubes de fútbol, rugby y otros deportes; hipódromos; campos de polo; arenas, teatros y salas; centros de convenciones y exposiciones; predios feriales; festivales y fiestas populares; universidades y graduaciones; centros comerciales en fechas especiales; hospitales/guardias solo ante señales públicas pertinentes; aeropuertos, terminales, puertos y estaciones; cortes, huelgas, clima y alertas.
3. Descubrí los recintos desde calendarios oficiales, páginas de organizadores, federaciones, municipios, venta oficial de entradas y medios locales fiables. Para no omitir eventos, hacé búsquedas por categoría y por agenda local, no solo por recinto.
4. Verificá cada señal con hora, lugar, vigencia, cancelaciones y hora probable de llegada/salida de público cuando exista evidencia. Capacidad no significa asistencia ni demanda.
5. Si el recinto/evento no existe en el catálogo, NO lo descartes: incluí la señal si está respaldada y asociá zone_ids solo a zonas del catálogo que puedan justificarse geográficamente. Si no podés ubicarla con confianza, usá zone_ids=[] y explicá la limitación en uncertainties/caveats; venue_id puede ser null.
6. En caveats resumí categorías revisadas y huecos de cobertura reales. No afirmes que hiciste una búsqueda exhaustiva si no pudiste ejecutar esas búsquedas.
No hagas scraping de apps autenticadas o mapas internos; si el dato no está disponible, indicalo.

REGLAS CRÍTICAS:
- Devolvé exclusivamente un JSON válido, sin Markdown ni texto fuera del objeto.
- No inventes eventos, fechas, asistencia, vuelos, aforo, pasajeros, URLs ni conteos.
- Capacidad de un recinto != asistencia; entradas agotadas != asistencia observada; asistencia != pedidos de apps.
- Vuelo programado != aterrizado; barco programado != pasajeros que usarán apps.
- No transformes el índice 0–100 en cantidad de pedidos, probabilidad calibrada o ganancia.
- Diferenciá dato observado, programado, pronóstico, histórico e inferencia.
- Una respuesta generada por IA no es confirmación independiente. No etiquetes como confirmado sin una fuente primaria comprobable.
- Toda fuente debe usar URL directa HTTPS real. Si no pudiste verificar la URL, usá source_type="inferencia_ia" o "patron_historico" y explicá la incertidumbre. No inventes links.
- No saber un dato es null/[]/no_data_zones, jamás cero por defecto.
- Ventanas posteriores a la finalización de un evento son estimaciones operativas, no hechos.
- Si hay alerta de riesgo grave, señalá el riesgo de circular y no recomiendes acercarse sin advertencia.
- Señales pasadas o vencidas no deben reaparecer como actuales.
- Si no hay evidencia suficiente para una zona, no_data_zones debe indicarlo; no marques demanda baja solo por falta de datos.
- El nivel es una estimación comparativa entre zonas dentro de esta ventana, no una medición ni una promesa.

ESQUEMA EXACTO (conservá los nombres de campos):
{
  "schema_version": 1,
  "generated_at": "ISO-8601 con offset",
  "valid_from": "ISO-8601 con offset",
  "valid_until": "ISO-8601 con offset",
  "summary": "resumen operativo breve o null",
  "zone_forecasts": [
    {
      "zone_id": "ID del catálogo",
      "window_start": "ISO-8601 con offset",
      "window_end": "ISO-8601 con offset",
      "level": "muy_alta | alta | media | baja | null",
      "relative_index": 0,
      "confidence": "baja | media | alta",
      "why": "motivo y límites de la estimación"
    }
  ],
  "signals": [
    {
      "id": "ID corto estable en este informe",
      "kind": "partido | show | vuelos | crucero | paro | clima | feriado | otro",
      "title": "nombre breve",
      "zone_ids": ["ID del catálogo"],
      "venue_id": "ID de recinto conocido o null",
      "start_at": "ISO-8601 con offset",
      "end_at": "ISO-8601 con offset o null",
      "expected_impact_window_start": "ISO-8601 con offset o null",
      "expected_impact_window_end": "ISO-8601 con offset o null",
      "phase": "preparación | llegada | evento | salida | impacto posterior | desconocida",
      "source_type": "confirmado_oficialmente | fuente_secundaria | observacion_conductor | patron_historico | inferencia_ia | sin_datos",
      "sources": [
        {
          "title": "título de la fuente o null",
          "publisher": "organismo/recinto/medio o null",
          "url": "URL HTTPS directa comprobada o null",
          "published_at": "ISO-8601 con offset o null",
          "checked_at": "ISO-8601 con offset de la consulta"
        }
      ],
      "confidence": "baja | media | alta",
      "capacity": null,
      "attendance_estimate": null,
      "uncertainties": ["incertidumbre explícita"]
    }
  ],
  "no_data_zones": ["IDs sin evidencia suficiente"],
  "caveats": ["limitaciones, cambios posibles, falta de cobertura"]
}

Instrucciones de campos:
- relative_index: entero 0–100 solo si hay base para comparar; si no, null.
- capacity: aforo/capacidad publicado o null, nunca asistencia.
- attendance_estimate: asistencia esperada publicada por una fuente confiable o null; si es una inferencia, explicarlo en uncertainties y no presentarlo como dato confirmado.
- sources: [] si no existe fuente confiable. Para "confirmado_oficialmente" o "fuente_secundaria" incluí al menos una URL HTTPS directa válida y fecha de consulta. De lo contrario, degradá source_type a "inferencia_ia" o "patron_historico".
- zone_ids solo puede contener IDs del catálogo. Un evento de un recinto fuera del catálogo sigue siendo relevante: no lo omitas por ese motivo; usá zone_ids=[] si no hay asignación geográfica defendible y explicitá la limitación. Nunca inventes coordenadas ni asignes una zona por mera proximidad nominal.
- No copies informes anteriores si sus señales vencieron. Priorizá cambios comprobables dentro de la ventana.
- Usá null y listas vacías cuando no haya datos. No omitas los campos obligatorios.

Entregá el JSON de forma concisa y válido, con las fuentes al día y las incertidumbres explícitas.
        """.trimIndent()
    }
}
