package ar.driverai.bridge.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private var tab by mutableStateOf("inicio")
    private var prefill by mutableStateOf(false)
    /** Texto compartido desde otra app (respuesta de una IA). Solo se muestra; se carga si el conductor confirma. */
    private var sharedText by mutableStateOf<String?>(null)
    private var aiReturn by mutableStateOf("inicio")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent { DriverTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND && i.type?.startsWith("text/") == true) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) { sharedText = text.take(ar.driverai.bridge.intel.AiReport.MAX_INPUT_CHARS); tab = "ia" }
            return
        }
        i?.getStringExtra(EXTRA_TAB)?.let { tab = it }
        prefill = i?.getBooleanExtra(EXTRA_PREFILL, false) == true
    }

    @Composable
    private fun Root() {
        BackHandler(enabled = tab == "copiloto" || tab == "evaluar") { tab = "inicio" }
        BackHandler(enabled = tab == "ia") { tab = aiReturn }
        BackHandler(enabled = tab in setOf("ajustes", "diag", "historial", "vehiculo", "informes")) { tab = "mas" }
        val tabs = listOf(
            Triple("inicio", "Ahora", DriverIcons.Now),
            Triple("radar", "Mapa", DriverIcons.Map),
            Triple("billetera", "Plata", DriverIcons.Wallet),
            Triple("mas", "Más", DriverIcons.More),
        )
        val selectedTab = when (tab) {
            "ajustes", "diag", "historial", "vehiculo", "informes" -> "mas"
            "evaluar", "copiloto" -> "inicio"
            "ia" -> aiReturn
            else -> tab
        }
        Box(
            Modifier.fillMaxSize().driverBackdrop(),
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                bottomBar = {
                    if (tab != "copiloto" && tab != "ia") {
                        DriverNavBar(tabs, selectedTab) { tab = it }
                    }
                },
            ) { pad ->
                Box(Modifier.fillMaxSize().padding(pad)) {
                    when (tab) {
                        "inicio" -> HomeScreen(this@MainActivity) { destination ->
                            if (destination == "evaluar") prefill = true
                            if (destination == "ia") aiReturn = "inicio"
                            tab = destination
                        }
                        "evaluar" -> EvaluateScreen(prefill) { prefill = false }
                        "billetera" -> WalletScreen(onHistory = { tab = "historial" })
                        "vehiculo" -> VehicleScreen()
                        "mas" -> ToolsScreen { destination -> tab = destination }
                        "copiloto" -> CopilotScreen(onOpenAi = { aiReturn = "inicio"; tab = "ia" }) { tab = "inicio" }
                        "ia" -> AiUpdateScreen(sharedText, onSharedConsumed = { sharedText = null }) { tab = aiReturn }
                        "ajustes" -> SettingsScreen()
                        "historial" -> HistoryScreen()
                        "diag" -> DiagnosticsScreen(this@MainActivity)
                        "radar" -> RadarScreen(onOpenAi = { aiReturn = "radar"; tab = "ia" })
                        "informes" -> InsightsScreen()
                        else -> HomeScreen(this@MainActivity)
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val EXTRA_PREFILL = "prefill"
    }
}

/** Barra inferior propia: hairline arriba, ícono dibujado y una rayita celeste sobre la pestaña activa. */
@Composable
private fun DriverNavBar(
    tabs: List<Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(DriverPalette.surface.copy(alpha = 0.96f), DriverPalette.background)))
            .navigationBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DriverPalette.hairline))
        Row(Modifier.fillMaxWidth().height(70.dp).padding(horizontal = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            tabs.forEach { (id, label, icon) ->
                val on = selected == id
                val tint by androidx.compose.animation.animateColorAsState(if (on) DriverPalette.accent else DriverPalette.text3, label = "tab_tint")
                val bar by androidx.compose.animation.core.animateDpAsState(if (on) 22.dp else 0.dp, label = "tab_bar")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .selectable(selected = on, onClick = { onSelect(id) }, role = androidx.compose.ui.semantics.Role.Tab)
                        .testTag("tab_$id"),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.width(bar).height(3.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp)).background(DriverPalette.accent))
                    Spacer(Modifier.height(7.dp))
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(label, maxLines = 1, softWrap = false, fontSize = 13.sp, color = tint,
                        fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium,
                        fontFamily = Manrope)
                }
            }
        }
    }
}
