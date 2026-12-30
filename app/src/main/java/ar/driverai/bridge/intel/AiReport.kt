package ar.driverai.bridge.intel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Actualizar con IA": DriverAI no navega la web ni llama a un LLM. Arma un pedido para que el
 * conductor lo pegue en la IA de su confianza (con búsqueda web) y luego importa la respuesta.
 *
 * Reglas de seguridad del import:
 * - Solo se lee un bloque JSON con un esquema cerrado; el texto libre se ignora (no se ejecuta nada).
 * - Cada señal exige fuente, horario parseable dentro de la ventana y zona del catálogo (salvo
 *   tipos que afectan a toda la ciudad).
 * - La confianza se limita a [MAX_CONFIDENCE] (sin URL: [MAX_CONFIDENCE_NO_URL]): una IA externa
 *   puede equivocarse y la app no lo verificó.
 * - El prompt no incluye ubicación GPS, nombres, teléfonos ni capturas.
 */
object AiReport {
    const val MAX_CONFIDENCE = 0.55
    const val MAX_CONFIDENCE_NO_URL = 0.35
    const val MAX_SIGNALS = 25
    const val MAX_INPUT_CHARS = 60_000
    /** Pasado este tiempo el informe se marca como viejo en la UI. */
    const val STALE_AFTER_MS = 6 * 3_600_000L

    /** A report is usable only while recent and not timestamped in the future. */
    fun isFresh(importedAt: Long?, now: Long): Boolean = importedAt?.let { now >= it && now - it < STALE_AFTER_MS } == true

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val es = Locale.forLanguageTag("es-AR")

    fun prompt(city: CityPack, now: Long, horizonHours: Int = 12): String {
        val tz = ZoneId.of(city.timeZone)
        val local = Instant.ofEpochMilli(now).atZone(tz)
        val until = local.plusHours(horizonHours.toLong())
        val human = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy, HH:mm", es)
        val iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        val zones = city.zones.joinToString("\n") { z ->
            "- ${z.id} = ${z.name}" + if (z.aliases.isNotEmpty()) " (${z.aliases.take(5).joinToString(", ")})" else ""
        }
        val venues = city.venues.joinToString("\n") { v -> "- ${v.name} → ${v.zoneId}" }
        return """Sos un asistente de investigación para un conductor de aplicaciones (Uber, DiDi, Cabify, inDrive) en ${city.name}.
Buscá en la web información VIGENTE que pueda mover la demanda de viajes entre ${human.format(local)} y ${human.format(until)} (hora local, ${city.timeZone}).

OBJETIVO OPERATIVO
No escribas un resumen genérico de noticias. Buscá evidencia que ayude a anticipar flujos de personas por zona y franja horaria para que DriverAI la cruce con una oferta concreta. La predicción es de oportunidad relativa, no de pedidos reales ni de ganancias.

Buscá y verificá con fuentes actuales:
1. Partidos de fútbol y otros deportes: hora, estadio, capacidad aproximada y convocatoria esperada si hay fuente.
2. Recitales, shows, festivales, ferias y eventos masivos: recinto, capacidad/aforo, entradas agotadas si se confirma, asistencia estimada y horario de finalización/salida. Compará el impacto probable según escala real; no jerarquices solo por fama del lugar.
3. Paros, medidas de fuerza o interrupciones de colectivos, subte o trenes: alcance y vigencia.
4. Alertas meteorológicas oficiales (lluvia, tormenta, calor extremo), con zona y horario.
5. Vuelos en Aeroparque (AEP) y Ezeiza (EZE): contá por franja horaria las llegadas y partidas publicadas, separadas; indicá dirección, aeropuerto, ventana, cantidad y fuente. No inventes conteos ni confundas vuelos programados con vuelos operados. No presentes partidas como arribos ni afirmes demanda terrestre a partir del número de vuelos.
6. Cruceros: cantidad de arribos y partidas por fecha/franja, terminal y pasajeros estimados solo si una fuente lo publica. No conviertas una cantidad de buques en pasajeros.
7. Cortes de calles o manifestaciones grandes confirmadas, con impacto y vigencia.
8. Señales combinadas que coincidan en zona/horario y puedan aumentar la congestión o la demanda potencial.

REGLAS DE EVIDENCIA Y DECISIÓN
- No inventes nada. Si no encontrás datos confiables para un punto, indicá el dato como no disponible en el resumen; nunca lo presentes como cero.
- Priorizá fuentes primarias: organismo público, operador, club, organizador, recinto, ticketera o autoridad portuaria. Usá medios secundarios solo si citan una fuente y enlazá también la fuente primaria cuando exista.
- Para cada señal distinguí: confirmado por fuente, programado, estimado, histórico o no verificado. La confianza expresa la calidad de la evidencia, NO la probabilidad de conseguir un viaje.
- Si la fuente publica la hora de actualización, devolvela en actualizado_fuente. Si no la publica, usá null; jamás reemplaces ese dato con la hora de búsqueda. Indicá valido_hasta conservador; no uses señales vencidas.
- En eventos, el aforo es capacidad del lugar, no asistencia. “Entradas agotadas” solo se declara si la fuente lo dice explícitamente. Aun con agotado confirmado, NO concluyas que habrá viajes “sí o sí”: asistencia, modo de transporte, tráfico, clima y oferta de conductores cambian el resultado.
- Para shows y deportes, buscá horario de finalización publicado; si no existe, usá una estimación identificada como tal y calculá una ventana de salida escalonada, no una hora exacta inventada. Comprobá accesos, transporte alternativo y otros eventos cercanos.
- Para vuelos, contá por intervalos de 30–60 minutos las llegadas y partidas solo cuando puedas inspeccionar una lista concreta. Separá programado, retrasado, aterrizado y cancelado; informa la cobertura y la hora del dato. No deduzcas pasajeros desde cantidad de vuelos.
- Para cruceros, separá agenda programada de atraque observado. Cantidad de barcos no equivale a pasajeros ni a viajes; pasajeros solo si una fuente los publica para esa escala.
- Para paros/cortes, especificá operador/líneas/área, inicio, fin y estado de confirmación. No asumas que toda interrupción aumenta la demanda de apps: puede desplazar viajes, cancelar movilidad o aumentar los tiempos.
- Para clima, priorizá alertas oficiales y pronóstico horario/espacial. Indicá zona, vigencia y tipo de fenómeno; no extrapoles una alerta a todo el AMBA si no cubre esa área.
- Para cada señal, describí el flujo probable de personas que podría importar al conductor: por ejemplo terminal→CABA, zona de evento→transporte/hoteles, o zona afectada por paro→corredores alternativos. Marcá siempre ese flujo como inferencia, separada del hecho. No inventes perfiles personales, destinos ni cantidades que la fuente no publica.
- Si varias noticias repiten el mismo evento, devolvé una sola señal y elegí la fuente primaria.
- La capacidad de un recinto, una agenda de vuelos, un calendario de cruceros y un índice histórico son contexto, no una medición de pedidos de Uber/DiDi/Cabify/inDrive.
- No afirmes que podés ver el mapa privado de calor de Uber Driver de esta cuenta ni leer sus datos en vivo. Esa observación debe registrarse por separado por el conductor dentro de DriverAI; no uses APIs privadas, scraping ni supongas acceso al teléfono.
- No propongas aceptar/rechazar viajes automáticamente. El conductor decide; el veredicto económico local no debe ser reemplazado por una inferencia del chatbot.
- Cada señal debe tener una fuente concreta (medio, organismo, club, ticketera) y su enlace.
- Separá hechos confirmados de estimaciones. La capacidad del recinto no equivale a asistencia real.
- Usá horarios en ISO-8601 con zona horaria (ejemplo: ${iso.format(local.withMinute(0).withSecond(0).withNano(0))}).
- "zona" debe ser uno de los ids de la lista. Usá "ciudad" si afecta a todo el AMBA (paro, clima).
- Para eventos, priorizá por convocatoria esperada, horario de salida, ubicación, accesos y coincidencia con otros eventos.
- Para vuelos/cruceros, poné cantidades concretas y la franja horaria en "detalle_volumen"; si solo hay programación parcial, declaralo explícitamente.
${FlightCruiseIntel.promptAppendix()}

ZONAS (id = nombre, referencias)
$zones

ESTADIOS Y LUGARES CONOCIDOS (lugar → id de zona)
$venues

FORMATO DE RESPUESTA
Respondé con un único bloque de código JSON con exactamente esta estructura, y después, si querés, un resumen de 3 líneas:
```json
{
  "driverai": 1,
  "ciudad": "${city.id}",
  "generado": "${iso.format(local.withSecond(0).withNano(0))}",
  "senales": [
    {
      "tipo": "partido | show | paro | clima | vuelos | crucero | corte | otro",
      "direccion_vuelo": "arribo | partida | desconocido (solo para tipo vuelos; obligatorio)",
      "titulo": "texto corto, por ejemplo: River vs Boca",
      "lugar": "nombre del estadio o lugar, si aplica",
      "zona": "id de zona o ciudad",
      "inicio": "ISO-8601 con zona horaria",
      "fin": "ISO-8601 con zona horaria o null",
      "actualizado_fuente": "ISO-8601 con zona horaria o null si la fuente no lo declara",
      "valido_hasta": "ISO-8601 con zona horaria; vencimiento conservador de esta señal",
      "estado_evidencia": "confirmado_oficial | programado_oficial | estimado | historico | no_verificado",
      "aforo_reportado": null,
      "asistencia_confirmada": null,
      "asistencia_esperada": null,
      "entradas_agotadas": null,
      "modos_afectados": [],
      "flujo_probable": "inferencia de dirección/ventana de movimiento; no es hecho confirmado",
      "nota_impacto": "mecanismo probable y límites; no equivale a demanda medida",
      "intensidad": "baja | media | alta",
      "confianza": "baja | media | alta",
      "detalle_volumen": "opcional: AEP 18 llegadas y 14 partidas entre 18:00-20:00; fuente y cobertura",
      "fuente": "nombre de la fuente",
      "url": "https://..."
    }
  ],
  "resumen": "una frase con lo más importante"
}
```
Si no encontrás nada confiable, devolvé "senales": [] y explicalo en "resumen"."""
    }

    /**
     * Consulta corta para el buscador del teléfono (Google u otro).
     * No reemplaza el prompt de IA: sirve para que el conductor vea fuentes en segundos
     * sin depender de otra app de chat.
     */
    fun googleQuery(city: CityPack, now: Long): String {
        val tz = ZoneId.of(city.timeZone)
        val local = Instant.ofEpochMilli(now).atZone(tz)
        val day = DateTimeFormatter.ofPattern("d MMMM yyyy", es).format(local)
        return buildString {
            append("eventos partidos conciertos paros transporte alertas clima ")
            append(city.name)
            append(" hoy ")
            append(day)
            append(" horarios")
        }
    }

    data class Rejected(val title: String, val reason: String)

    data class Result(
        val signals: List<DemandSignal>,
        val rejected: List<Rejected>,
        val summary: String?,
        /** Error global (no se encontró JSON, ciudad equivocada…). Si no es null, [signals] está vacío. */
        val error: String? = null,
    ) {
        val ok: Boolean get() = error == null
    }

    fun parse(raw: String, city: CityPack, now: Long): Result {
        val text = raw.take(MAX_INPUT_CHARS)
        val block = extractJson(text) ?: return Result(emptyList(), emptyList(), null, "No encontré el bloque JSON en la respuesta. Pedile a la IA que responda con el formato del pedido.")
        val root = runCatching { json.parseToJsonElement(block) }.getOrNull()
        val obj = when (root) {
            is JsonObject -> root
            is JsonArray -> JsonObject(mapOf("senales" to root))
            else -> null
        } ?: return Result(emptyList(), emptyList(), null, "El JSON de la respuesta está incompleto o mal formado.")
        val declaredCity = obj.str("ciudad")
        if (declaredCity != null && declaredCity.isNotBlank() && CityPack.fold(declaredCity) != city.id && !CityPack.fold(city.name).contains(CityPack.fold(declaredCity))) {
            return Result(emptyList(), emptyList(), null, "El informe es de otra ciudad ($declaredCity).")
        }
        val items = (obj["senales"] ?: obj["señales"] ?: obj["signals"]) as? JsonArray
            ?: return Result(emptyList(), emptyList(), obj.str("resumen")?.take(280), "El informe no tiene la lista \"senales\".")
        val tz = ZoneId.of(city.timeZone)
        val accepted = mutableListOf<DemandSignal>()
        val rejected = mutableListOf<Rejected>()
        items.forEach { el ->
            val o = el as? JsonObject
            if (o == null) { rejected += Rejected("(sin datos)", "formato inválido"); return@forEach }
            val title = clean(o.str("titulo") ?: o.str("title")).take(80)
            val label = title.ifBlank { "(sin título)" }
            val kind = kindOf(o.str("tipo") ?: o.str("kind"))
            val source = clean(o.str("fuente") ?: o.str("source")).take(60)
            val url = (o.str("url") ?: o.str("sourceUrl"))?.trim()?.takeIf { it.startsWith("https://") && it.length <= 300 && !it.any(Char::isWhitespace) }
            val start = time(o.str("inicio") ?: o.str("startAt"), tz, now)
            val end = time(o.str("fin") ?: o.str("endAt"), tz, now)
            val sourceUpdatedRaw = o.str("actualizado_fuente") ?: o.str("sourceUpdatedAt")
            val sourceUpdatedAt = time(sourceUpdatedRaw, tz, now)
            val validUntilRaw = o.str("valido_hasta") ?: o.str("vigencia_hasta") ?: o.str("validUntil")
            val validUntil = time(validUntilRaw, tz, now)
            val reason = when {
                title.isBlank() -> "sin título"
                source.isBlank() -> "sin fuente"
                kind == null -> "tipo desconocido"
                start == null -> "horario ilegible"
                start < now - 12 * 3_600_000L || start > now + 48 * 3_600_000L -> "fuera de la ventana de 48 h"
                !sourceUpdatedRaw.isNullOrBlank() && sourceUpdatedAt == null -> "fecha de actualización de fuente ilegible"
                sourceUpdatedAt != null && sourceUpdatedAt > now + 5 * 60_000L -> "actualización de fuente en el futuro"
                !validUntilRaw.isNullOrBlank() && validUntil == null -> "vigencia ilegible"
                validUntil != null && validUntil < now -> "señal vencida"
                end != null && end < start -> "fin anterior al inicio"
                else -> null
            }
            if (reason != null) { rejected += Rejected(label, reason); return@forEach }
            val venue = city.matchVenue(o.str("lugar") ?: o.str("venue"), null)
                ?: city.matchVenue(title, null)
            val zoneRaw = o.str("zona") ?: o.str("zoneId")
            val zone = resolveZone(city, zoneRaw) ?: venue?.let { city.zone(it.zoneId) }
            val cityWide = zoneRaw == null || CityPack.fold(zoneRaw) in CITY_WIDE
            if (zone == null && !(cityWide && kind in CITY_WIDE_KINDS)) {
                rejected += Rejected(label, "zona fuera del catálogo")
                return@forEach
            }
            val conf = level(o["confianza"] ?: o["confidence"], 0.45)
                .coerceAtMost(if (url == null) MAX_CONFIDENCE_NO_URL else MAX_CONFIDENCE)
                // La hora de consulta no sustituye la actualización de la fuente ni su vigencia.
                .coerceAtMost(if (sourceUpdatedAt == null || validUntil == null) 0.40 else MAX_CONFIDENCE)
            val intensity = level(o["intensidad"] ?: o["intensity"], 0.6)
            fun boundedCount(vararg keys: String): Int? = keys.asSequence()
                .mapNotNull { o.str(it)?.toIntOrNull() }
                .firstOrNull { it in 0..1_000_000 }
            val factType = factTypeOf(o.str("estado_evidencia") ?: o.str("tipo_dato"))
            val affectedModes = (o["modos_afectados"] as? JsonArray)?.mapNotNull { el ->
                (el as? JsonPrimitive)?.contentOrNull?.let(::clean)?.take(24)?.takeIf { it.isNotBlank() }
            }?.distinct()?.take(8).orEmpty()
            val ticketStatus = when (o.str("entradas_agotadas")?.lowercase()) {
                "true", "agotadas_confirmadas" -> "agotadas_confirmadas"
                "false" -> "no_agotadas_confirmadas"
                // Formato del informe de PR #30: solo valores conocidos, nunca texto libre de la IA.
                else -> when (o.str("estado_entradas")?.lowercase()) {
                    "agotadas_confirmadas" -> "agotadas_confirmadas"
                    "venta_activa" -> "venta_activa"
                    else -> null
                }
            }
            val id = "ia-" + Integer.toHexString("${kind!!.name}|${CityPack.fold(title)}|$start|${zone?.id}".hashCode())
            if (accepted.any { it.id == id }) return@forEach
            accepted += DemandSignal(
                id = id,
                kind = kind,
                origin = SignalOrigin.IA_EXTERNA,
                title = title,
                zoneId = zone?.id,
                startAt = start!!,
                endAt = end,
                intensity = intensity,
                confidence = conf,
                sourceName = "IA · $source",
                sourceUrl = url,
                fetchedAt = now,
                venueId = venue?.takeIf { it.zoneId == zone?.id }?.id,
                capacity = venue?.takeIf { it.zoneId == zone?.id }?.capacity?.takeIf { it > 0 },
                volumeDetails = clean(o.str("detalle_volumen") ?: o.str("detalle") ?: o.str("volumen"))
                    .take(160).ifBlank { null },
                sourceUpdatedAt = sourceUpdatedAt,
                validUntil = validUntil,
                factType = factType,
                reportedCapacity = boundedCount("aforo_reportado", "aforo_publicado"),
                reportedAttendance = boundedCount("asistencia_confirmada", "asistencia_reportada"),
                expectedAttendance = boundedCount("asistencia_esperada"),
                ticketStatus = ticketStatus,
                affectedModes = affectedModes,
                impactNote = listOfNotNull(
                    clean(o.str("nota_impacto")).take(100).ifBlank { null },
                    clean(o.str("flujo_probable")).take(100).ifBlank { null },
                ).joinToString(" · ").take(160).ifBlank { null },
                flightMovement = if (kind == SignalKind.VUELOS) flightMovementOf(o.str("direccion_vuelo") ?: o.str("flight_direction")) else FlightMovement.UNKNOWN,
            )
        }
        val list = accepted.filter { it.isValid }.sortedBy { it.startAt }.take(MAX_SIGNALS)
        return Result(list, rejected, clean(obj.str("resumen") ?: obj.str("summary")).take(280).ifBlank { null })
    }

    /** Toma el primer bloque ```json …```; si no hay, el primer objeto/array balanceado. */
    internal fun extractJson(text: String): String? {
        Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)```").findAll(text).map { it.groupValues[1].trim() }
            .firstOrNull { it.startsWith("{") || it.startsWith("[") }?.let { return it }
        val start = text.indexOfFirst { it == '{' || it == '[' }.takeIf { it >= 0 } ?: return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                if (escape) escape = false
                else if (c == '\\') escape = true
                else if (c == '"') inString = false
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> depth++
                '}', ']' -> { depth--; if (depth == 0) return text.substring(start, i + 1) }
            }
        }
        return null
    }

    private val CITY_WIDE = setOf("ciudad", "amba", "todas", "toda la ciudad", "general", "")
    private val CITY_WIDE_KINDS = setOf(SignalKind.PARO_TRANSPORTE, SignalKind.CLIMA, SignalKind.OTRO)

    internal fun kindOf(raw: String?): SignalKind? {
        val k = raw?.let(CityPack::fold) ?: return null
        return when {
            listOf("partido", "futbol", "deport", "match", "basquet", "rugby").any { k.contains(it) } -> SignalKind.EVENTO_DEPORTIVO
            listOf("show", "recital", "concierto", "festival", "evento", "teatro", "feria", "expo").any { k.contains(it) } -> SignalKind.EVENTO_SHOW
            listOf("paro", "huelga", "medida de fuerza", "transporte").any { k.contains(it) } -> SignalKind.PARO_TRANSPORTE
            listOf("clima", "lluvia", "tormenta", "alerta", "calor", "meteo").any { k.contains(it) } -> SignalKind.CLIMA
            listOf("vuelo", "aeropuerto", "aeroparque", "arribo").any { k.contains(it) } -> SignalKind.VUELOS
            listOf("crucero", "buque", "barco", "puerto").any { k.contains(it) } -> SignalKind.CRUCERO
            listOf("corte", "manifest", "marcha", "piquete", "transito", "otro").any { k.contains(it) } -> SignalKind.OTRO
            else -> null
        }
    }

    private fun factTypeOf(raw: String?): SignalFactType = when (CityPack.fold(raw.orEmpty()).replace('_', ' ')) {
        "observado", "observada", "observado por el conductor" -> SignalFactType.OBSERVADO
        "confirmado oficial", "confirmado por fuente", "confirmado" -> SignalFactType.CONFIRMADO
        "programado oficial", "programado", "publicado", "agendado" -> SignalFactType.PROGRAMADO
        "estimado", "estimacion", "estimacion meteorologica" -> SignalFactType.ESTIMADO
        "pronostico", "forecast" -> SignalFactType.PRONOSTICO
        "historico", "patron historico" -> SignalFactType.HISTORICO
        else -> SignalFactType.NO_VERIFICADO
    }

    private fun flightMovementOf(raw: String?): FlightMovement = when (CityPack.fold(raw.orEmpty())) {
        "arribo", "arribos", "llegada", "llegadas", "arrival", "arrivals" -> FlightMovement.ARRIVAL
        "partida", "partidas", "salida", "salidas", "departure", "departures" -> FlightMovement.DEPARTURE
        else -> FlightMovement.UNKNOWN
    }

    private fun resolveZone(city: CityPack, raw: String?): CityZone? {
        if (raw.isNullOrBlank()) return null
        city.zone(raw.trim().lowercase())?.let { return it }
        return city.zoneByName(raw)
    }

    private fun level(el: JsonElement?, default: Double): Double {
        val p = el as? JsonPrimitive ?: return default
        if (p is JsonNull) return default
        p.doubleOrNull?.let { v -> return (if (v > 1.0) v / 100.0 else v).takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: default }
        return when (CityPack.fold(p.contentOrNull.orEmpty())) {
            "muy baja" -> 0.15
            "baja" -> 0.35
            "media", "moderada" -> 0.6
            "alta" -> 0.85
            "muy alta" -> 1.0
            else -> default
        }
    }

    internal fun time(raw: String?, tz: ZoneId, now: Long): Long? {
        val s = raw?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        runCatching { return OffsetDateTime.parse(s).toInstant().toEpochMilli() }
        runCatching { return ZonedDateTime.parse(s).toInstant().toEpochMilli() }
        runCatching { return LocalDateTime.parse(s.replace(' ', 'T')).atZone(tz).toInstant().toEpochMilli() }
        runCatching {
            val t = LocalTime.parse(if (s.length == 4) "0$s" else s)
            val today = Instant.ofEpochMilli(now).atZone(tz).toLocalDate()
            var at = t.atDate(today).atZone(tz)
            if (at.toInstant().toEpochMilli() < now - 6 * 3_600_000L) at = at.plusDays(1)
            return at.toInstant().toEpochMilli()
        }
        runCatching { return LocalDate.parse(s).atStartOfDay(tz).plusHours(12).toInstant().toEpochMilli() }
        return null
    }

    /** Quita controles y marcas: el texto se muestra tal cual y nunca se interpreta como instrucciones. */
    private fun clean(s: String?): String =
        s.orEmpty().replace(Regex("[\\p{Cntrl}<>`]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
}
