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

    fun prompt(city: CityPack, now: Long, horizonHours: Int = 18): String {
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
2. Recitales, shows, festivales, ferias y eventos masivos: recinto, capacidad/aforo, entradas agotadas si se confirma, asistencia estimada y horario de finalización/salida.
3. Paros, medidas de fuerza o interrupciones de colectivos, subte o trenes: alcance y vigencia.
4. Alertas meteorológicas oficiales (lluvia, tormenta, calor extremo), con zona y horario.
5. Vuelos en Aeroparque (AEP) y Ezeiza (EZE): contá por franja si podés; si no, igual devolvé señal con cobertura incompleta en detalle_volumen.
6. Cruceros: arribos/partidas solo si fuente primaria portuaria.
7. Cortes de calles o manifestaciones grandes confirmadas.

REGLAS DE EVIDENCIA
- No inventes nada. Nunca presentes un dato faltante como cero.
- Priorizá fuentes primarias. Confianza = calidad de evidencia, NO probabilidad de viaje.
- actualizado_fuente solo si la fuente lo declara; si no, null.
- valido_hasta conservador.
- "zona" debe ser un id del catálogo o "ciudad" si es AMBA-wide.

REGLAS PARA NO DEJAR senales VACÍO SIN NECESIDAD
- Preferí una señal con estado_evidencia="programado_oficial" o "estimado" y confianza baja/media antes que meter todo en "resumen".
- Un show o partido ANUNCIADO para la noche (aunque empiece fuera de la ventana diurna) SÍ va como señal si el inicio está dentro de las próximas 18 h o el fin de salida cae en horario de chofer; marcá inicio/fin reales y confianza según la fuente.
- Vuelos: si no podés contar por franja de 30–60 min, igual cargá UNA señal por aeropuerto con detalle_volumen="cobertura incompleta: panel visto, sin conteo por intervalo" e intensidad baja. No uses solo el resumen.
- Cruceros/paros/clima: solo señal si hay fuente primaria; si no, no inventes.
- senales: [] solo cuando realmente no hay ni programado verificable ni panel consultable. El resumen debe decir qué fuentes faltan, no "no hay demanda".

ZONAS (id = nombre, referencias)
$zones

ESTADIOS Y LUGARES CONOCIDOS (lugar → id de zona)
$venues

FORMATO DE RESPUESTA
Respondé con un único bloque de código JSON con exactamente esta estructura:
```json
{
  "driverai": 1,
  "ciudad": "${city.id}",
  "generado": "${iso.format(local.withSecond(0).withNano(0))}",
  "senales": [
    {
      "tipo": "partido | show | paro | clima | vuelos | crucero | corte | otro",
      "titulo": "texto corto",
      "lugar": "nombre del estadio o lugar, si aplica",
      "zona": "id de zona o ciudad",
      "inicio": "ISO-8601 con zona horaria",
      "fin": "ISO-8601 con zona horaria o null",
      "actualizado_fuente": "ISO-8601 o null",
      "valido_hasta": "ISO-8601; vencimiento conservador",
      "estado_evidencia": "confirmado_oficial | programado_oficial | estimado | historico | no_verificado",
      "aforo_reportado": null,
      "asistencia_confirmada": null,
      "asistencia_esperada": null,
      "entradas_agotadas": null,
      "modos_afectados": [],
      "flujo_probable": "inferencia; no es hecho confirmado",
      "nota_impacto": "mecanismo probable y límites",
      "intensidad": "baja | media | alta",
      "confianza": "baja | media | alta",
      "detalle_volumen": "opcional",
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
     */
    fun googleQuery(city: CityPack, now: Long): String {
        val tz = ZoneId.of(city.timeZone)
        val local = Instant.ofEpochMilli(now).atZone(tz)
        val day = DateTimeFormatter.ofPattern("d MMMM yyyy", es).format(local)
        return buildString {
            append("partidos recitales eventos hoy ")
            append(city.name)
            append(" ")
            append(day)
            append(" horarios estadio; paro colectivo subte; alerta SMN; vuelos llegadas Aeroparque Ezeiza hoy; cruceros Buenos Aires terminal")
        }
    }

    data class Rejected(val title: String, val reason: String)

    data class Result(
        val signals: List<DemandSignal>,
        val rejected: List<Rejected>,
        val summary: String?,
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
            val validUntilRaw = o.str("valido_hasta") ?: o.str("validUntil")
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
                else -> null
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
            )
        }
        val list = accepted.filter { it.isValid }.sortedBy { it.startAt }.take(MAX_SIGNALS)
        return Result(list, rejected, clean(obj.str("resumen") ?: obj.str("summary")).take(280).ifBlank { null })
    }

    internal fun extractJson(text: String): String? {
        Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)```").findAll(text).map { it.groupValues[1].trim() }
            .firstOrNull { it.startsWith("{") || it.startsWith("[") }?.let { return it }
        val start = text.indexOfFirst { it == '{' || it == '[' }.takeIf { it >= 0 } ?: return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until text.length) {
            val c = text[i]
            when {
                escape -> escape = false
                inString && c == '\\' -> escape = true
                c == '"' -> inString = !inString
                !inString && (c == '{' || c == '[') -> depth++
                !inString && (c == '}' || c == ']') -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun kindOf(raw: String?): SignalKind? = when (CityPack.fold(raw ?: return null)) {
        "partido", "deportivo", "futbol", "evento_deportivo" -> SignalKind.EVENTO_DEPORTIVO
        "show", "recital", "concierto", "festival", "evento_show", "evento" -> SignalKind.EVENTO_SHOW
        "paro", "huelga", "paro_transporte" -> SignalKind.PARO_TRANSPORTE
        "clima", "lluvia", "tormenta", "alerta" -> SignalKind.CLIMA
        "vuelos", "vuelo", "aeropuerto" -> SignalKind.VUELOS
        "crucero", "cruceros", "barco" -> SignalKind.CRUCERO
        "corte", "manifestacion", "corte_calle", "otro" -> SignalKind.OTRO
        else -> null
    }

    private val CITY_WIDE = setOf("ciudad", "amba", "caba", "todo", "toda", "general")
    private val CITY_WIDE_KINDS = setOf(SignalKind.PARO_TRANSPORTE, SignalKind.CLIMA, SignalKind.FERIADO, SignalKind.OTRO)

    private fun resolveZone(city: CityPack, raw: String?): CityZone? {
        if (raw.isNullOrBlank()) return null
        val f = CityPack.fold(raw)
        if (f in CITY_WIDE) return null
        return city.zone(f) ?: city.zones.firstOrNull { CityPack.fold(it.name) == f || it.aliases.any { a -> CityPack.fold(a) == f } }
    }

    private fun factTypeOf(raw: String?): SignalFactType = when (CityPack.fold(raw ?: "")) {
        "confirmado_oficial", "confirmado", "oficial" -> SignalFactType.CONFIRMADO
        "programado_oficial", "programado" -> SignalFactType.PROGRAMADO
        "estimado" -> SignalFactType.ESTIMADO
        "historico", "histórico" -> SignalFactType.HISTORICO
        "observado" -> SignalFactType.OBSERVADO
        "pronostico", "pronóstico" -> SignalFactType.PRONOSTICO
        else -> SignalFactType.NO_VERIFICADO
    }

    private fun level(el: JsonElement?, default: Double): Double {
        when (el) {
            is JsonPrimitive -> {
                el.doubleOrNull?.let { return it.coerceIn(0.0, 1.0) }
                when (CityPack.fold(el.contentOrNull ?: "")) {
                    "alta", "high" -> return 0.8
                    "media", "medium" -> return 0.55
                    "baja", "low" -> return 0.3
                }
            }
            else -> Unit
        }
        return default
    }

    private fun time(raw: String?, tz: ZoneId, now: Long): Long? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        runCatching { return Instant.parse(s).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(s).toInstant().toEpochMilli() }
        runCatching { return ZonedDateTime.parse(s).toInstant().toEpochMilli() }
        runCatching {
            val ldt = LocalDateTime.parse(s, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            return ldt.atZone(tz).toInstant().toEpochMilli()
        }
        runCatching {
            val ld = LocalDate.parse(s, DateTimeFormatter.ISO_LOCAL_DATE)
            return ld.atStartOfDay(tz).toInstant().toEpochMilli()
        }
        return null
    }

    private fun clean(s: String?): String = s?.replace(Regex("\\s+"), " ")?.trim().orEmpty()

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotBlank() && it != "null" }
}
