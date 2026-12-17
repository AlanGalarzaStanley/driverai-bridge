package ar.driverai.bridge.intel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

data class PredictiveParseOutcome(val report: PredictiveReport?, val error: String?, val warnings: List<String>)

/**
 * Lee el informe predictivo que devuelve una IA externa (contrato en docs/DEMANDA_PREDICTIVA_IA_EXTERNA.md).
 * Es tolerante con el formato pero nunca inventa: lo que no se puede leer se descarta con un aviso.
 */
object PredictiveReportJson {
    private const val MAX_CHARS = 200_000
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val buenosAires = ZoneId.of("America/Argentina/Buenos_Aires")

    fun parse(raw: String): PredictiveParseOutcome {
        val block = extract(raw.take(MAX_CHARS)) ?: return fail("No encontré un bloque JSON en la respuesta.")
        val root = runCatching { json.parseToJsonElement(block) }.getOrNull() as? JsonObject
            ?: return fail("El JSON está incompleto o mal formado.")
        val warnings = mutableListOf<String>()
        val version = root.int("schema_version") ?: return fail("Falta schema_version.")
        val generated = root.time("generated_at") ?: return fail("Falta generated_at o no es una fecha válida.")

        val signals = (root["signals"] as? JsonArray).orEmpty().mapIndexedNotNull { i, el ->
            val o = el as? JsonObject
            if (o == null) { warnings += "Señal ${i + 1}: formato inválido."; return@mapIndexedNotNull null }
            val id = o.str("id") ?: "sig-${i + 1}"
            val start = o.time("start_at")
            if (start == null) { warnings += "Señal $id: fecha de inicio inválida; se descarta."; return@mapIndexedNotNull null }
            PredictiveSignal(
                id = id,
                kind = kindOf(o.str("kind")),
                title = (o.str("title") ?: "Señal sin título").take(80),
                zoneIds = o.strings("zone_ids"),
                venueId = o.str("venue_id"),
                startAt = start,
                endAt = o.time("end_at"),
                impactFrom = o.time("expected_impact_window_start"),
                impactTo = o.time("expected_impact_window_end"),
                phase = o.str("phase"),
                evidence = evidenceOf(o.str("source_type"), id, warnings),
                sources = sourcesOf(o),
                confidence = confidenceOf(o.str("confidence")),
                capacity = o.int("capacity"),
                attendanceEstimate = o.int("attendance_estimate"),
                uncertainties = o.strings("uncertainties"),
            )
        }

        val forecasts = (root["zone_forecasts"] as? JsonArray).orEmpty().mapIndexedNotNull { i, el ->
            val o = el as? JsonObject
            val zone = o?.str("zone_id")
            val from = o?.time("window_start")
            val to = o?.time("window_end")
            if (o == null || zone == null || from == null || to == null) { warnings += "Pronóstico ${i + 1}: faltan zona o ventana; se descarta."; return@mapIndexedNotNull null }
            ZoneForecast(zone, from, to, levelOf(o.str("level")), o.int("relative_index"), confidenceOf(o.str("confidence")), o.str("why")?.take(160))
        }

        val report = PredictiveReport(
            schemaVersion = version, generatedAt = generated, validFrom = root.time("valid_from"), validUntil = root.time("valid_until"),
            summary = root.str("summary")?.take(280), signals = signals, forecasts = forecasts,
            noDataZones = root.strings("no_data_zones"), caveats = root.strings("caveats"),
        )
        return PredictiveParseOutcome(report, null, warnings)
    }

    private fun fail(msg: String) = PredictiveParseOutcome(null, msg, emptyList())

    private fun extract(text: String): String? {
        val a = text.indexOf('{')
        val b = text.lastIndexOf('}')
        return if (a in 0 until b) text.substring(a, b + 1) else null
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()

    private fun JsonObject.time(key: String): Long? = str(key)?.let(::parseTime)

    private fun JsonObject.strings(key: String): List<String> = when (val v = this[key]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
        is JsonPrimitive -> listOfNotNull(v.contentOrNull?.trim()?.takeIf { it.isNotEmpty() })
        else -> emptyList()
    }

    private fun parseTime(s: String): Long? =
        runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(s).atZone(buenosAires).toInstant().toEpochMilli() }.getOrNull()

    private fun fold(s: String?): String =
        Normalizer.normalize((s ?: "").lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z]"), "")

    private fun kindOf(raw: String?): SignalKind {
        val k = fold(raw)
        return when {
            listOf("deport", "partido", "futbol", "sport").any { k.contains(it) } -> SignalKind.EVENTO_DEPORTIVO
            listOf("show", "concierto", "recital", "teatro", "festival", "evento").any { k.contains(it) } -> SignalKind.EVENTO_SHOW
            listOf("vuelo", "flight", "aeropuerto").any { k.contains(it) } -> SignalKind.VUELOS
            listOf("crucero", "cruise").any { k.contains(it) } -> SignalKind.CRUCERO
            listOf("paro", "strike", "transporte", "corte").any { k.contains(it) } -> SignalKind.PARO_TRANSPORTE
            listOf("clima", "weather", "alerta", "lluvia").any { k.contains(it) } -> SignalKind.CLIMA
            k.contains("feriado") -> SignalKind.FERIADO
            else -> SignalKind.OTRO
        }
    }

    private fun evidenceOf(raw: String?, id: String, warnings: MutableList<String>): EvidenceType {
        val k = fold(raw)
        return when {
            k.contains("sindatos") || k == "nodata" -> EvidenceType.NO_DATA
            k.contains("secundaria") || k == "secondary" -> EvidenceType.SECONDARY
            k.contains("historico") || k == "historical" -> EvidenceType.HISTORICAL
            k.contains("conductor") || k == "driverreported" -> EvidenceType.DRIVER_REPORTED
            k.contains("inferencia") || k == "aiinference" -> EvidenceType.AI_INFERENCE
            k.contains("confirmado") || k.contains("oficial") || k == "confirmed" || k == "official" -> EvidenceType.CONFIRMED
            else -> {
                warnings += "Señal $id: tipo de evidencia desconocido (${raw ?: "vacío"}); se trata como inferencia de IA."
                EvidenceType.AI_INFERENCE
            }
        }
    }

    private fun confidenceOf(raw: String?): CategoricalConfidence {
        val k = fold(raw)
        return when {
            k == "alta" || k == "high" -> CategoricalConfidence.ALTA
            k == "media" || k == "medium" -> CategoricalConfidence.MEDIA
            else -> CategoricalConfidence.BAJA
        }
    }

    private fun levelOf(raw: String?): DemandLevel? = when (fold(raw)) {
        "muyalta" -> DemandLevel.MUY_ALTA
        "alta" -> DemandLevel.ALTA
        "media" -> DemandLevel.MEDIA
        "baja", "muybaja" -> DemandLevel.BAJA
        else -> null
    }

    private fun safeHttpsUrl(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.length in 9..300 && !it.any(Char::isWhitespace) } ?: return null
        val uri = runCatching { java.net.URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank() || uri.userInfo != null) return null
        return uri.toASCIIString()
    }

    private fun sourcesOf(o: JsonObject): List<SourceRef> = (o["sources"] as? JsonArray).orEmpty().mapNotNull { el ->
        val source = when (el) {
            is JsonObject -> SourceRef(
                el.str("title"), el.str("publisher"), safeHttpsUrl(el.str("url")),
                el.time("published_at"), el.time("checked_at"),
            )
            is JsonPrimitive -> el.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                if (it.startsWith("http", ignoreCase = true)) SourceRef(null, null, safeHttpsUrl(it), null, null)
                else SourceRef(it, null, null, null, null)
            }
            else -> null
        }
        source?.takeIf { !it.title.isNullOrBlank() || !it.publisher.isNullOrBlank() || !it.url.isNullOrBlank() }
    }
}
