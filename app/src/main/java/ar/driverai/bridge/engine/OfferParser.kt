package ar.driverai.bridge.engine

/**
 * Un parser de ofertas por app de conductor. La lectura sigue siendo solo texto visible:
 * ningún parser toca, acepta ni rechaza viajes.
 *
 * En esta entrega todos delegan en [OfferTextParser] para no cambiar el comportamiento.
 * Las reglas propias de DiDi, Cabify e inDrive se agregan en parsers posteriores, siempre
 * con `verified = false` hasta tener muestras reales.
 */
interface OfferParser {
    val platform: RidePlatform?
    fun parse(fragments: List<String>, source: DataSource): OfferTextParser.ParseResult
}

/** Parser de Uber: única plataforma con lectura real confirmada. Delega en las reglas actuales. */
object UberOfferParser : OfferParser {
    override val platform: RidePlatform = RidePlatform.UBER
    override fun parse(fragments: List<String>, source: DataSource): OfferTextParser.ParseResult =
        OfferTextParser.parse(fragments, source)
}

/**
 * Parser genérico para apps todavía sin reglas propias, para OCR sin paquete conocido
 * y para el simulador interno.
 */
object GenericOfferParser : OfferParser {
    override val platform: RidePlatform? = null
    override fun parse(fragments: List<String>, source: DataSource): OfferTextParser.ParseResult =
        OfferTextParser.parse(fragments, source)
}

/** Elige el parser según la app de origen. Sin plataforma conocida usa el genérico. */
object OfferParsers {
    fun forPlatform(platform: RidePlatform?): OfferParser = when (platform) {
        RidePlatform.UBER -> UberOfferParser
        RidePlatform.DIDI -> DidiOfferParser
        RidePlatform.CABIFY -> CabifyOfferParser
        else -> GenericOfferParser
    }

    fun parse(
        fragments: List<String>,
        source: DataSource,
        platform: RidePlatform?,
    ): OfferTextParser.ParseResult = forPlatform(platform).parse(fragments, source)
}
