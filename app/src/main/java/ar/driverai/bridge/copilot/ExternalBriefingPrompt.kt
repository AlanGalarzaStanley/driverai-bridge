package ar.driverai.bridge.copilot

import ar.driverai.bridge.engine.Evaluation
import ar.driverai.bridge.engine.Fmt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Construye un encargo versionado para búsqueda manual en una IA externa con navegación. */
object ExternalBriefingPrompt {
    const val CONTRACT_VERSION = "driverai.external-radar/1"

    fun build(
        now: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        selectedWorkZone: String?,
        dailyTargetArs: Double?,
        shiftStart: Long?,
        lastEvaluation: Evaluation?,
    ): String {
        val timestamp = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy, HH:mm z", Locale.forLanguageTag("es-AR"))
            .format(Instant.ofEpochMilli(now).atZone(zoneId))
        val area = selectedWorkZone?.let {
            "Zona de trabajo elegida manualmente: $it. Es solo la zona inicial aproximada; no es GPS, ubicación actual ni destino de una oferta."
        } ?: "Zona de trabajo: no elegida. No infieras ciudad, ubicación actual ni destino."
        val target = dailyTargetArs?.let {
            "Meta de ingresos registrada por el conductor: ${Fmt.ars(it)} ARS. Es una meta, no un resultado ni ganancia neta."
        } ?: "Meta diaria: no configurada."
        val shift = shiftStart?.let {
            val started = DateTimeFormatter.ofPattern("HH:mm z", Locale.forLanguageTag("es-AR"))
                .format(Instant.ofEpochMilli(it).atZone(zoneId))
            "Inicio de turno registrado: $started. No confirma conexión continua ni descuenta pausas."
        } ?: "No hay un turno activo registrado."
        val offer = lastEvaluation?.let { evaluation ->
            val m = evaluation.metrics
            buildString {
                append("Última oferta evaluada en el teléfono (no confirma aceptación, finalización ni cobro): ")
                append("veredicto económico determinístico ${evaluation.verdict.label}; tarifa ${m.fare?.let(Fmt::ars) ?: "no disponible"} ARS; ")
                append("distancia total usada por el motor ${m.totalKm?.let { Fmt.num(it) + " km" } ?: "no disponible"}; ")
                append("tiempo total usado por el motor ${m.totalMin?.let { Fmt.num(it, 0) + " min" } ?: "no disponible"}; ")
                append("bruto/h ${m.grossPerHour?.let(Fmt::ars) ?: "no disponible"}; bruto/km ${m.grossPerKm?.let(Fmt::ars) ?: "no disponible"}. ")
                append("La oferta no contiene una zona destino. No la deduzcas ni la relaciones con eventos.")
            }
        } ?: "No hay evaluación de oferta disponible ni zona destino."

        return """Prepará un briefing operativo para un conductor de apps de transporte en Argentina, usando búsqueda web ahora.

CONTEXTO LOCAL APORTADO POR DRIVERAI
- Momento local del dispositivo: $timestamp
- $area
- $target
- $shift
- $offer

LÍMITE DE CAPACIDADES
DriverAI no hizo esta búsqueda, no consultó fuentes web y no recibe tu respuesta automáticamente. El conductor debe usar el resultado fuera de DriverAI; la app no lo importa ni valida todavía. No afirmes sincronización, alertas push ni acceso al mapa de Uber.

INVESTIGACIÓN Y EVIDENCIA
Busca solo señales útiles para la zona y la ventana del turno. Prioriza fuentes primarias oficiales: SMN y autoridades de transporte; organizadores/recintos y calendarios oficiales; Aeropuertos Argentina, aerolíneas o autoridad aeronáutica; Administración General de Puertos o Prefectura; autoridad de tránsito y operadores oficiales. Cita enlaces directos a la página o documento que respalda cada señal. No uses una nota periodística como sustituto de una fuente primaria.

Incluye estas categorías, aunque alguna termine como no disponible:
1. Eventos musicales y deportivos, sede, horario oficial y hora oficial de finalización. Informa aforo o entradas agotadas solo si la fuente oficial lo dice expresamente; no infieras ocupación.
2. Vuelos de AEP/EZE: distingue horario programado, estado observado y hora de actualización. Un arribo no confirma pedidos de apps, disponibilidad de conductores, acceso a la parada ni permiso para recoger.
3. Cruceros: distingue itinerario planificado, arribo confirmado y atraque/desembarque observado. No presentes una lista de temporada como movimiento en vivo.
4. Alertas oficiales del SMN y pronóstico meteorológico con fuente y actualización. Separa alerta oficial de modelo meteorológico.
5. Paros, cortes y desvíos solo con aviso vigente de una autoridad, operador o sindicato responsable. Distingue anunciado de observado.
6. Patrones por día y hora solo si existe una serie con periodo, geografía y licencia identificables. No los llames demanda de Uber.
7. Mapa de demanda, zonas dinámicas o Radar de Uber solo si encuentras una función o fuente pública oficial utilizable por el conductor. No automatices sesión, scraping ni lectura de la app; si no hay API o permiso documentado, informa no disponible.

REGLAS DE INTERPRETACIÓN
- Separa estado de evidencia: OBSERVADO, PROGRAMADO, PRONÓSTICO, PATRÓN_HISTÓRICO o NO_DISPONIBLE.
- Registra por señal la fecha/hora de publicación o actualización si la fuente la expone, cuándo consultaste la página y el intervalo de validez publicado. Si falta un dato, usa null y explica la ausencia; nunca reemplaces la hora de actualización por la hora de consulta.
- La confianza describe calidad de la evidencia, cobertura geográfica y frescura. No es probabilidad de recibir un viaje.
- Un evento lleno, vuelo, crucero, lluvia o corte es contexto potencial, no demanda observada ni garantía de viajes o ingresos. Explica mecanismos alternativos y límites cuando importen.
- No produzcas índice 0–100 ni probabilidad de demanda sin una serie histórica representativa y una metodología reproducible. En esta versión, si falta esa base, usa "not_calculated".
- La zona elegida es inicial, no destino. La app no conserva una dirección ni zona de destino de la oferta; por eso "offer_match.status" debe ser "not_possible" y debes explicar el dato faltante. No inventes cercanía.
- No cambies el veredicto económico local ni recomiendes aceptar una oferta solo por una señal de evento.
- No expongas nombres de pasajeros, direcciones particulares ni identificadores de viaje.

FORMATO DE RESPUESTA: JSON VÁLIDO, SIN MARKDOWN
Devuelve exactamente un objeto JSON, sin bloques de código, comentarios, comas finales ni texto fuera del objeto. Todas las claves del esquema son obligatorias. Las fechas deben ser ISO 8601 con zona horaria. Usa JSON `null` para valores desconocidos; no escribas "o null" dentro de un string. Los textos entre `<...>` son marcadores de formato, no hechos: reemplázalos. `primary_source` solo es true cuando la URL citada es una fuente primaria.

Enums permitidos: `category` = `event`, `flight`, `cruise`, `weather_alert`, `weather_forecast`, `disruption`, `historical_pattern` o `uber_live_demand`; `evidence_state` = `OBSERVADO`, `PROGRAMADO`, `PRONÓSTICO`, `PATRÓN_HISTÓRICO` o `NO_DISPONIBLE`; `confidence` = `HIGH`, `MEDIUM`, `LOW` o `UNKNOWN`; `context_level` = `possible_activity`, `no_confirmed_signal` o `insufficient_data`.

Usa exactamente esta estructura. Copia `requested_work_zone` de la zona que aporta el contexto; si no hay zona, déjalo en null:

{
  "contract_version": "$CONTRACT_VERSION",
  "generated_at": "<fecha y hora real de generación ISO-8601>",
  "city": null,
  "requested_work_zone": null,
  "coverage_note": "<área y principal límite de cobertura>",
  "signals": [
    {
      "id": "<identificador corto único>",
      "category": "event",
      "evidence_state": "PROGRAMADO",
      "title": "<descripción breve>",
      "claim": "<hecho respaldado por la fuente; motivo si no disponible>",
      "area": null,
      "valid_from": null,
      "valid_to": null,
      "source": {
        "name": "<organismo u operador oficial>",
        "url": "<enlace directo>",
        "source_updated_at": null,
        "checked_at": "<fecha y hora real de consulta ISO-8601>",
        "primary_source": true
      },
      "potential_driver_relevance": "<posible efecto y mecanismo, o desconocido>",
      "confidence": "UNKNOWN",
      "confidence_reason": "<calidad, frescura y cobertura; nunca probabilidad de viaje>"
    }
  ],
  "zone_windows": [
    {
      "zone": null,
      "from": "<fecha y hora ISO-8601>",
      "to": "<fecha y hora ISO-8601>",
      "signal_ids": ["<id de señal incluida>"],
      "context_level": "insufficient_data",
      "demand_index": "not_calculated",
      "confidence": "UNKNOWN",
      "reason": "<contexto y límites; sin prometer viajes>"
    }
  ],
  "offer_match": {
    "status": "not_possible",
    "reason": "DriverAI no aporta una zona destino en esta versión"
  },
  "short_action": "<acción prudente basada en señales citadas o falta de datos>"
}

Si no se identifica la ciudad, deja `city` en null; no elijas Buenos Aires por defecto. Si una categoría no tiene una fuente vigente, incluye una señal `NO_DISPONIBLE`: URL, nombre y horarios en null; `primary_source` false; y explica el motivo en `claim`. Si no hay ventanas defendibles, usa `zone_windows: []`. Los campos horarios no confirmados deben ser null. Este JSON es un informe externo manual; DriverAI no lo importa todavía y no tiene un feed automático.
""".trimIndent()
    }
}
