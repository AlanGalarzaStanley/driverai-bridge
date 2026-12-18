package ar.driverai.bridge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.driverai.bridge.engine.Verdict

/**
 * Lenguaje visual único de DriverAI (ver docs/LENGUAJE_VISUAL.md).
 *
 * Un color, un significado:
 * - Decisión (verde/ámbar/rojo): solo el veredicto de una oferta y las métricas contra tus mínimos.
 * - Oportunidad (violeta, más claro = más movida): solo zonas del mapa y su índice.
 * - Acento (celeste): solo lo que se toca (botón primario, pestaña, link) y "tu zona".
 * - Procedencia (Observado, Programado, Histórico, Estimado): neutra, con forma y palabra.
 */
object DriverPalette {
    // Base
    val background = Color(0xFF0A0F0D)
    val surface = Color(0xFF121A16)
    val surfaceRaised = Color(0xFF1A241F)
    val surfaceHighlight = Color(0xFF222E28)
    val outline = Color(0xFF2A3530)
    val text = Color(0xFFF2F5F3)
    val text2 = Color(0xFFB4C0BA)
    val text3 = Color(0xFF8E9A94)
    val textMuted = text2

    // A. Decisión
    val decConviene = Color(0xFF5FE3A1)
    val decRevisar = Color(0xFFFFC266)
    val decNoConviene = Color(0xFFFF7B82)
    val onDecConviene = Color(0xFF05200F)
    val onDecRevisar = Color(0xFF2A1A00)

    // B. Oportunidad (secuencial, una sola tinta)
    val opp1 = Color(0xFF737E98)
    val opp2 = Color(0xFF8A82E8)
    val opp3 = Color(0xFFA99BFF)
    val opp4 = Color(0xFFE0D9FF)

    // D. Acento
    val accent = Color(0xFF7CC4FA)
    val onAccent = Color(0xFF06131F)

    // Alias heredados: apuntan al token semántico correcto.
    val success = decConviene
    val warning = decRevisar
    val danger = decNoConviene
    val mint = accent
    val blue = accent
    val gold = decRevisar
    val forest = surfaceRaised
    val onMint = onAccent
}

object DriverSpace {
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
    val screen: Dp = 16.dp
}

object DriverRadius {
    val control: Dp = 12.dp
    val card: Dp = 16.dp
    val hero: Dp = 20.dp
}

// Alias semánticos usados por pantallas existentes.
val Green = DriverPalette.decConviene
val Red = DriverPalette.decNoConviene
val Amber = DriverPalette.decRevisar
/** Acento de interacción. Ya no es verde: el verde quedó reservado para "conviene". */
val AccentMint = DriverPalette.accent
val AccentBlue = DriverPalette.accent
val TextMuted = DriverPalette.text2

fun verdictColor(v: Verdict) = when (v) {
    Verdict.CONVIENE -> DriverPalette.decConviene
    Verdict.NO_CONVIENE -> DriverPalette.decNoConviene
    Verdict.REVISAR -> DriverPalette.decRevisar
}

/** Estilo del número héroe de una tarjeta de decisión. */
val HeroNumber = TextStyle(fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum")
/** Veredicto o acción en mayúsculas. */
val VerdictStyle = TextStyle(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)

@Composable
fun DriverTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = DriverPalette.accent,
        onPrimary = DriverPalette.onAccent,
        primaryContainer = DriverPalette.surfaceHighlight,
        onPrimaryContainer = DriverPalette.text,
        secondary = DriverPalette.accent,
        onSecondary = DriverPalette.onAccent,
        secondaryContainer = DriverPalette.surfaceHighlight,
        onSecondaryContainer = DriverPalette.text,
        tertiary = DriverPalette.accent,
        error = DriverPalette.decNoConviene,
        background = DriverPalette.background,
        surface = DriverPalette.surface,
        surfaceVariant = DriverPalette.surface,
        surfaceContainer = DriverPalette.surfaceRaised,
        surfaceContainerHigh = DriverPalette.surfaceRaised,
        surfaceContainerHighest = DriverPalette.surfaceHighlight,
        onBackground = DriverPalette.text,
        onSurface = DriverPalette.text,
        onSurfaceVariant = DriverPalette.text2,
        outline = DriverPalette.outline,
        outlineVariant = DriverPalette.outline,
    )
    val base = Typography()
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(DriverRadius.control),
            small = RoundedCornerShape(DriverRadius.control),
            medium = RoundedCornerShape(DriverRadius.card),
            large = RoundedCornerShape(DriverRadius.card),
            extraLarge = RoundedCornerShape(DriverRadius.hero),
        ),
        // Mínimo absoluto 13 sp: se lee manejando.
        typography = base.copy(
            bodyLarge = base.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
            bodyMedium = base.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
            bodySmall = base.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
            labelSmall = base.labelSmall.copy(fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.1.sp, fontWeight = FontWeight.Medium),
            labelMedium = base.labelMedium.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
            labelLarge = base.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp, fontWeight = FontWeight.SemiBold),
            titleSmall = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
            titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
            titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, fontFeatureSettings = "tnum"),
            headlineMedium = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
        ),
        content = content,
    )
}

/** Tarjeta secundaria con título. Sin adornos de color: el título ya ordena. */
@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.padding(vertical = 6.dp),
        shape = RoundedCornerShape(DriverRadius.card),
        border = BorderStroke(1.dp, DriverPalette.outline),
        colors = CardDefaults.cardColors(containerColor = DriverPalette.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            Modifier.padding(DriverSpace.md),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium, color = DriverPalette.text)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** Métrica: etiqueta en frase normal arriba, valor abajo. */
@Composable
fun MetricCard(
    label: String,
    value: String,
    caption: String? = null,
    modifier: Modifier = Modifier,
    valueColor: Color = DriverPalette.text,
) {
    Column(
        modifier.background(DriverPalette.surfaceRaised, RoundedCornerShape(DriverRadius.control)).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DriverPalette.text2, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleLarge, color = valueColor, maxLines = 1)
        caption?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DriverPalette.text3, maxLines = 1) }
    }
}

/** Título de pantalla. El parámetro eyebrow se conserva por compatibilidad pero ya no se dibuja. */
@Composable
fun ScreenTitle(@Suppress("UNUSED_PARAMETER") eyebrow: String, title: String, subtitle: String? = null) {
    Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = DriverPalette.text)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DriverPalette.text2, modifier = Modifier.padding(top = 2.dp)) }
    }
}

/** Chip con punto de color. Solo para estados con significado (veredicto, nivel de oportunidad). */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun SectionCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = DriverPalette.text2, modifier = modifier)
}

// ---------------------------------------------------------------------------------------------
// Componentes canónicos
// ---------------------------------------------------------------------------------------------

/** De dónde viene un dato. Cuatro palabras fijas en toda la app. */
enum class Provenance(val label: String, val mark: String) {
    OBSERVADO("Observado", "●"),
    PROGRAMADO("Programado", "■"),
    HISTORICO("Histórico", "◷"),
    ESTIMADO("Estimado", "≈"),
}

@Composable
fun ProvenanceChip(p: Provenance, detail: String? = null, modifier: Modifier = Modifier) {
    val label = p.label + (detail?.let { " · $it" } ?: "")
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(DriverPalette.surfaceHighlight)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics { contentDescription = "Dato $label" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(p.mark, style = MaterialTheme.typography.labelSmall, color = if (p == Provenance.OBSERVADO || p == Provenance.PROGRAMADO) DriverPalette.text else DriverPalette.text2)
        Text(label, style = MaterialTheme.typography.labelSmall, color = DriverPalette.text, maxLines = 1)
    }
}

/** Nivel de confianza en palabra (alta, media, baja) más tres rayitas. Sin porcentajes. */
@Composable
fun ConfidenceChip(confidence: Double, modifier: Modifier = Modifier) {
    val level = when { confidence >= 0.65 -> 3; confidence >= 0.45 -> 2; else -> 1 }
    val word = when (level) { 3 -> "alta"; 2 -> "media"; else -> "baja" }
    Row(
        modifier.semantics { contentDescription = "Confianza $word" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            (1..3).forEach { i ->
                Box(Modifier.width(4.dp).height((6 + i * 3).dp).clip(RoundedCornerShape(1.dp))
                    .background(if (i <= level) DriverPalette.text else DriverPalette.outline))
            }
        }
        Text("Confianza $word", style = MaterialTheme.typography.labelSmall, color = DriverPalette.text2, maxLines = 1)
    }
}

/** Forma del bloque de decisión: además del color, cada veredicto se distingue por forma. */
enum class DecisionTone { CONVIENE, REVISAR, NO_CONVIENE, ACCENT, NEUTRAL }

fun toneOf(v: Verdict): DecisionTone = when (v) {
    Verdict.CONVIENE -> DecisionTone.CONVIENE
    Verdict.REVISAR -> DecisionTone.REVISAR
    Verdict.NO_CONVIENE -> DecisionTone.NO_CONVIENE
}

fun toneColor(t: DecisionTone): Color = when (t) {
    DecisionTone.CONVIENE -> DriverPalette.decConviene
    DecisionTone.REVISAR -> DriverPalette.decRevisar
    DecisionTone.NO_CONVIENE -> DriverPalette.decNoConviene
    DecisionTone.ACCENT -> DriverPalette.accent
    DecisionTone.NEUTRAL -> DriverPalette.text2
}

/** Etiqueta del veredicto con su forma: Conviene relleno, Revisar borde + tinte, No conviene solo borde. */
@Composable
fun VerdictTag(text: String, tone: DecisionTone, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    val shape = RoundedCornerShape(8.dp)
    val base = modifier.clip(shape)
    val styled = when (tone) {
        DecisionTone.CONVIENE -> base.background(c)
        DecisionTone.REVISAR -> base.background(c.copy(alpha = 0.14f)).border(2.dp, c, shape)
        DecisionTone.NO_CONVIENE -> base.border(2.dp, c, shape)
        DecisionTone.ACCENT -> base.background(c.copy(alpha = 0.16f))
        DecisionTone.NEUTRAL -> base.border(1.dp, DriverPalette.outline, shape)
    }
    val fg = when (tone) {
        DecisionTone.CONVIENE -> DriverPalette.onDecConviene
        DecisionTone.NEUTRAL -> DriverPalette.text
        else -> c
    }
    Text(
        text.uppercase(),
        style = VerdictStyle,
        color = fg,
        maxLines = 2,
        modifier = styled.padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/**
 * Tarjeta de decisión: una sola gramática para oferta, zona y ficha del mapa.
 * QUÉ (veredicto) · CUÁNTO (un número) · POR QUÉ (un motivo) · QUÉ HAGO (acciones).
 */
@Composable
fun DecisionCard(
    verdict: String,
    tone: DecisionTone,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    number: String? = null,
    numberSide: String? = null,
    numberColor: Color = DriverPalette.text,
    title: String? = null,
    reason: String? = null,
    chips: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    verdictModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(DriverRadius.hero))
            .background(DriverPalette.surfaceRaised)
            .padding(DriverSpace.md),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // FlowRow: si el veredicto es largo, la confianza baja de línea en vez de cortarse.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VerdictTag(verdict, tone, verdictModifier.align(Alignment.CenterVertically))
            trailing?.let { Box(Modifier.align(Alignment.CenterVertically)) { it() } }
        }
        if (number != null) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(number, style = HeroNumber, color = numberColor, maxLines = 1)
                numberSide?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = DriverPalette.text2, maxLines = 1, modifier = Modifier.padding(bottom = 5.dp)) }
            }
        }
        title?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = DriverPalette.text, maxLines = 3, modifier = titleModifier) }
        reason?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = DriverPalette.text2, maxLines = 3) }
        chips?.let { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = it) }
        actions?.let { Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = it) }
    }
}

/** Botón primario: uno por pantalla o tarjeta. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(DriverRadius.control), modifier = modifier.heightIn(min = 56.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(DriverRadius.control),
        border = BorderStroke(1.dp, DriverPalette.outline),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = DriverPalette.text, maxLines = 1)
    }
}

/** Aviso del sistema: neutro, sin color de decisión. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null, actionModifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp)
            .clip(RoundedCornerShape(DriverRadius.control))
            .background(DriverPalette.surfaceRaised)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("i", style = MaterialTheme.typography.labelLarge, color = DriverPalette.text,
            modifier = Modifier.size(22.dp).clip(CircleShape).border(1.5.dp, DriverPalette.text2, CircleShape).padding(top = 1.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = DriverPalette.text, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            androidx.compose.material3.TextButton(onClick = onAction, modifier = actionModifier) { Text(action, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

/** Estado vacío: título, qué hacer y, si corresponde, un botón. */
@Composable
fun EmptyState(title: String, hint: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = DriverPalette.text)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = DriverPalette.text2)
        if (action != null && onAction != null) SecondaryButton(action, onAction, Modifier.fillMaxWidth())
    }
}

/** El descargo se dice una sola vez por pantalla, siempre con las mismas palabras. */
const val HONESTY_LINE = "El índice compara zonas entre sí. No promete viajes ni plata. Vos decidís."

@Composable
fun HonestyFooter(text: String = HONESTY_LINE, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = DriverPalette.text3, modifier = modifier.fillMaxWidth().padding(vertical = 8.dp))
}

/** Fila de navegación de 56 dp para listas como Más. */
@Composable
fun NavRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clip(RoundedCornerShape(DriverRadius.control))
            .background(DriverPalette.surface)
            .border(1.dp, DriverPalette.outline, RoundedCornerShape(DriverRadius.control))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = DriverPalette.text)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DriverPalette.text2, maxLines = 1) }
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = DriverPalette.text2)
    }
}
