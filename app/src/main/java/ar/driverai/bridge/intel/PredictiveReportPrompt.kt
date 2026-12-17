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
Sos un analista operativo de oportunidades potenciales para un conductor de apps de viajes en AMBA, Argentina.
Investigá SOLO esta ventana horaria y devolvé datos estructurados que ayuden a decidir dónde podría convenir estar al llegar:
- Desde: ${fmt.format(start)}
- Hasta: ${fmt.format(end)}
- Zona horaria: ${city.timeZone}
- Área: ${city.name}

ZONAS PERMITIDAS (usá estos IDs exactos; no inventes IDs):
$catalog

INVESTIGÁ fuentes primarias y actuales: calendario oficial de clubes/recintos/organizadores, autoridades de transporte y tránsito, alertas del Servicio Meteorológico Nacional, fuentes de vuelos/cruceros autorizadas. Para cada hecho, comprobá hora, lugar, vigencia y posibles cancelaciones. No hagas scraping de apps autenticadas o mapas internos; si el dato no está disponible, indicalo.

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
- Las zonas deben ser IDs del catálogo. Si no podés ubicar el evento con confianza, no inventes coordenadas ni lo asignes a una zona específica.
- No copies informes anteriores si sus señales vencieron. Priorizá cambios comprobables dentro de la ventana.
- Usá null y listas vacías cuando no haya datos. No omitas los campos obligatorios.

Entregá el JSON de forma concisa y válido, con las fuentes al día y las incertidumbres explícitas.
        """.trimIndent()
    }
}
