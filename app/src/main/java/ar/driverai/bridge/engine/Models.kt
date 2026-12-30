package ar.driverai.bridge.engine

import kotlinx.serialization.Serializable

/** Origen de un dato de la oferta. */
@Serializable
enum class DataSource { ACCESSIBILITY, OCR, MANUAL, DEFAULT_SETTING }

/** Combustible del auto. El consumo se guarda siempre cada 100 km (litros o m³). */
@Serializable
enum class FuelKind(val label: String, val unit: String, val consumptionLabel: String, val priceLabel: String) {
    NAFTA("Nafta", "litro", "Consumo (litros cada 100 km)", "Precio nafta (\$/litro)"),
    GNC("GNC", "m³", "Consumo (m³ cada 100 km)", "Precio GNC (\$/m³)"),
}

/**
 * Un valor leído con su nivel de confianza (0.0 a 1.0).
 * value == null significa "no se pudo leer"; nunca se rellena con valores inventados.
 */
@Serializable
data class Reading(
    val value: Double? = null,
    val confidence: Double = 0.0,
    val source: DataSource = DataSource.MANUAL,
    val raw: String? = null,
) {
    val isPresent: Boolean get() = value != null

    companion object {
        val MISSING = Reading()
        fun manual(v: Double?) = if (v == null) MISSING else Reading(v, 1.0, DataSource.MANUAL)
    }
}

/** Datos de una oferta de viaje. Distancias en km, tiempos en minutos, importes en ARS. */
@Serializable
data class OfferData(
    val fare: Reading = Reading.MISSING,
    val pickupKm: Reading = Reading.MISSING,
    val pickupMin: Reading = Reading.MISSING,
    val tripKm: Reading = Reading.MISSING,
    val tripMin: Reading = Reading.MISSING,
    val product: String? = null,
    /**
     * Rating del pasajero: etiquetado explícitamente, o con el formato de tarjeta de Uber «4,92 (348)»
     * (calificación + cantidad de viajes calificados) dentro de una tarjeta de solicitud reconocible.
     */
    val passengerRating: Reading = Reading.MISSING,
    /**
     * Suma de los importes «+X ARS incluido» de la tarjeta (dinámica, promoción o bono que la app ya
     * sumó a la tarifa). Nunca se suma a la tarifa: es parte de ella. Sirve para explicar la tarifa y
     * como señal observada de demanda.
     */
    val includedExtra: Reading = Reading.MISSING,
)

/** Exigencia de confianza mínima para aceptar datos leídos automáticamente. */
@Serializable
enum class UncertaintyTolerance(val minConfidence: Double, val label: String) {
    ESTRICTA(0.85, "Estricta"),
    NORMAL(0.70, "Normal"),
    FLEXIBLE(0.50, "Flexible"),
}

/**
 * Umbrales configurados por el conductor. Los mínimos de tarifa siguen vacíos hasta que los carga.
 * Consumo, precio de combustible y desgaste pueden venir como **estimados editables** (ver
 * [EstimatedOperatingCosts]); no son precios oficiales.
 */
@Serializable
data class DriverSettings(
    val minFare: Double? = null,
    val minGrossPerKm: Double? = null,
    val minGrossPerHour: Double? = null,
    val costPerKm: Double? = null,
    val fuelLitersPer100Km: Double? = null,
    val fuelPricePerLiter: Double? = null,
    val fuelPriceUpdatedAt: Long? = null,
    val fuelKind: FuelKind = FuelKind.NAFTA,
    /** True si consumo, precio y/o desgaste son los estimados iniciales, no valores que el chofer confirmó. */
    val operatingCostsAreEstimates: Boolean = false,
    val defaultPickupKm: Double? = null,
    val defaultPickupMin: Double? = null,
    /** Fracción del viaje que se estima volver vacío (0.0 = no se cuenta retorno, 1.0 = vuelta completa). */
    val emptyReturnFraction: Double = 0.0,
    /** Margen mínimo (0..100 %) = (tarifa - costo variable) / tarifa. */
    val minMarginPct: Double? = null,
    val tolerance: UncertaintyTolerance = UncertaintyTolerance.NORMAL,
    // Preferencias de la app (no afectan el cálculo)
    val voiceEnabled: Boolean = true,
    val voiceVolume: Float = 0.8f,
    val speakVerdicts: Boolean = false,
    /** Ya se le preguntó al conductor si quiere oír el veredicto. El default sigue apagado. */
    val speakVerdictsPrompted: Boolean = false,
    val historyEnabled: Boolean = true,
    val homeZone: String? = null,
    val currentZone: String? = null,
    /** Cuándo el conductor eligió [currentZone]. Pasadas unas horas se considera vencida (no es GPS). */
    val currentZoneSetAt: Long? = null,
    val overlayCompact: Boolean = true,
    /** Umbral opcional de calificación del pasajero, en escala 1–5. */
    val minPassengerRating: Double? = null,
    /** Objetivo diario elegido por el conductor; solo se compara con ingresos anotados en la billetera. */
    val dailyTargetArs: Double? = null,
    /** Máximo aceptable hasta el pasajero (km leídos de la oferta). */
    val maxPickupKm: Double? = null,
    /** Máximo aceptable hasta el pasajero (minutos leídos de la oferta). */
    val maxPickupMin: Double? = null,
    /** Ciudad del radar de demanda (catálogo de zonas y recintos). */
    val cityId: String = "amba",
    /** Clave propia de TheSportsDB; sin clave se usa la de prueba (solo build privada). */
    val sportsApiKey: String? = null,
    /** Apps de conductor que el lector puede observar. */
    val enabledPlatforms: List<String> = RidePlatform.READABLE.map { it.name },
    /** Mostrar en la tarjeta la demanda prevista en la zona de destino. */
    val showDestinationDemand: Boolean = true,
    /** Aviso (notificación y, si la voz está activa durante el turno, por voz) antes de un pico concreto. */
    val peakAlerts: Boolean = true,
    /** Piloto de flota: nombre de la flota y alias del conductor/vehículo. Solo locales; se comparten a mano. */
    val fleetName: String? = null,
    val fleetDriverAlias: String? = null,
    val fleetVehicleAlias: String? = null,
    /** El conductor cerró la guía de primeros pasos. */
    val onboardingDismissed: Boolean = false,
    /** Primera vez que el lector automático reconoció una oferta en este teléfono (prueba del onboarding). */
    val readerVerifiedAt: Long? = null,
    /** Copiloto con IA en servidor (P3). Apagado por defecto; solo funciona si la función está desplegada. */
    val remoteCopilotEnabled: Boolean = true,
) {
    val hasPickupLimit: Boolean get() = maxPickupKm != null || maxPickupMin != null

    fun platformEnabled(p: RidePlatform): Boolean = p.name in enabledPlatforms

    val hasAnyThreshold: Boolean
        get() = hasEconomicThreshold || minPassengerRating != null

    val hasEconomicThreshold: Boolean
        get() = minFare != null || minGrossPerKm != null || minGrossPerHour != null || minMarginPct != null

    /** Costo de combustible por km, si consumo y precio están configurados. */
    val fuelCostPerKm: Double?
        get() = if (fuelLitersPer100Km != null && fuelPricePerLiter != null)
            fuelLitersPer100Km * fuelPricePerLiter / 100.0 else null

    /** Costo variable por km combinando costo propio + combustible, si están configurados. */
    val effectiveCostPerKm: Double?
        get() {
            val fuel = fuelCostPerKm
            return when {
                costPerKm == null && fuel == null -> null
                else -> (costPerKm ?: 0.0) + (fuel ?: 0.0)
            }
        }
}

enum class Verdict(val label: String) { CONVIENE("CONVIENE"), NO_CONVIENE("NO CONVIENE"), REVISAR("REVISAR") }

enum class ReasonKind { PASA, FALLA, AVISO, INFO }

data class Reason(val kind: ReasonKind, val text: String)

data class Metrics(
    val fare: Double?,
    val pickupKm: Double?,
    val tripKm: Double?,
    val returnKm: Double?,
    val totalKm: Double?,
    val pickupMin: Double?,
    val tripMin: Double?,
    val returnMin: Double?,
    val totalMin: Double?,
    val grossPerKm: Double?,
    val grossPerHour: Double?,
    val variableCost: Double?,
    /** Ganancia estimada ANTES de costos fijos e impuestos. No es ganancia neta real. */
    val estimatedProfitBeforeFixed: Double?,
    val marginPct: Double?,
    val pickupAssumed: Boolean,
    /** Combustible estimado del recorrido (incluye recogida y retorno vacío). */
    val fuelCost: Double? = null,
    /** Desgaste y mantenimiento estimados del recorrido (costo propio por km). */
    val wearCost: Double? = null,
    /** Neto estimado por km: (tarifa − combustible − desgaste) / km totales. */
    val netPerKm: Double? = null,
    /** Neto estimado por hora: (tarifa − combustible − desgaste) / horas totales. */
    val netPerHour: Double? = null,
)

data class Evaluation(
    val verdict: Verdict,
    val metrics: Metrics,
    val reasons: List<Reason>,
    val offer: OfferData,
    val fareAlternative: FareAlternative? = null,
) {
    val headline: String get() = reasons.firstOrNull { it.kind == ReasonKind.FALLA }?.text
        ?: reasons.firstOrNull { it.kind == ReasonKind.AVISO }?.text
        ?: reasons.firstOrNull()?.text ?: ""
}

/** Tarifa piso calculada para alcanzar los umbrales personales con el mismo recorrido. */
data class FareAlternative(
    val minimumFare: Double,
    val pickupAssumed: Boolean,
    val emptyReturnFraction: Double,
    val assumedPickupKm: Double? = null,
    val assumedPickupMin: Double? = null,
)
