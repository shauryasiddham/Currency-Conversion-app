package app.glint.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.glint.BuildConfig
import app.glint.ai.ModelState
import app.glint.currency.CurrencyCatalog
import app.glint.settings.AiBackend
import app.glint.settings.Settings
import app.glint.update.UpdateState
import app.glint.ui.common.CurrencyPickerSheet
import app.glint.ui.common.LocalContainer
import app.glint.ui.common.ToggleRow
import app.glint.ui.common.relativeTime
import app.glint.ui.glass.AuroraBackground
import app.glint.ui.glass.Glass
import app.glint.ui.glass.GlassCircleButton
import app.glint.ui.glass.LocalBackdrop
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(settings: Settings, onBack: () -> Unit, onManageModel: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val rates by c.rates.snapshot.collectAsState()
    val model by c.modelManager.state.collectAsState(initial = null)
    val update by c.updater.state.collectAsState()
    var picker by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { AuroraBackground(intensity = 0.7f) }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp),
            ) {
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassCircleButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = GlintColors.Text) }
                    Spacer(Modifier.width(14.dp))
                    Text("Settings", style = GlintType.title, color = GlintColors.Text)
                }

                Section("CURRENCIES") {
                    ValueRow("Home currency", "What prices are converted into", CurrencyCatalog[settings.homeCurrency]!!.let { "${it.flag} ${it.code}" }) { picker = "home" }
                    ValueRow("Scanning currency", "Used when a tag has no symbol, or an ambiguous one like \$", CurrencyCatalog[settings.scanCurrency]!!.let { "${it.flag} ${it.code}" }) { picker = "scan" }
                    ToggleRow("Detect when abroad", "Switch scanning currency from your mobile network's country — works offline", settings.autoDetectScanCurrency) {
                        scope.launch { c.settings.setAutoDetect(it) }
                    }
                }
                Section("FEEL") {
                    ToggleRow("Haptics", "A tick when a price locks on, a swell for the verdict", settings.haptics) { scope.launch { c.settings.setHaptics(it) } }
                    ToggleRow("Sounds", "Soft glass taps and chimes", settings.sounds) { scope.launch { c.settings.setSounds(it) } }
                }
                Section("ON-DEVICE AI") {
                    ValueRow(
                        c.modelManager.spec.displayName,
                        when (model) {
                            ModelState.Ready -> "Installed · fully offline"
                            is ModelState.Downloading, is ModelState.Waiting, is ModelState.Verifying -> "Downloading…"
                            is ModelState.Paused -> "Download paused"
                            else -> "Not installed"
                        },
                        "Manage",
                    ) { onManageModel() }
                    ToggleRow("Think harder", "The AI reasons step by step first. Better verdicts, ~2x slower.", settings.deepThinking) {
                        scope.launch { c.settings.setDeepThinking(it) }
                    }
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Text("Processor", style = GlintType.heading, color = GlintColors.Text)
                        Text("Auto uses the GPU and falls back to CPU if needed", style = GlintType.label, color = GlintColors.TextDim)
                        Spacer(Modifier.height(10.dp))
                        Segmented(AiBackend.entries.map { it.name.lowercase().replaceFirstChar(Char::uppercase) }, settings.aiBackend.ordinal) {
                            scope.launch { c.settings.setAiBackend(AiBackend.entries[it]); c.judge.release() }
                        }
                    }
                    if (model == ModelState.Ready) {
                        ValueRow("Delete model", "Frees ${"%.1f".format(c.modelManager.spec.sizeBytes / 1e9)} GB", "Delete", danger = true) {
                            c.judge.release(); c.modelManager.delete()
                        }
                    }
                }
                Section("EXCHANGE RATES") {
                    ValueRow("Last updated", "${rates.source} · refreshes automatically when online", relativeTime(rates.updatedEpochSec * 1000))
                    ValueRow("Refresh now", "Needs internet", if (refreshing) "…" else "Refresh") {
                        refreshing = true
                        scope.launch { c.rates.refresh(); refreshing = false }
                    }
                }
                Section("UPDATES") {
                    ToggleRow("Check automatically", "Looks for new versions on GitHub twice a day", settings.autoUpdate) { scope.launch { c.settings.setAutoUpdate(it) } }
                    ValueRow(
                        "Version ${BuildConfig.VERSION_NAME}",
                        when (val u = update) {
                            UpdateState.Checking -> "Checking…"
                            UpdateState.UpToDate -> "You're on the latest version"
                            is UpdateState.Available -> "Version ${u.info.versionName} is available"
                            is UpdateState.Failed -> u.message
                            else -> "Build ${BuildConfig.VERSION_CODE}"
                        },
                        "Check",
                    ) { scope.launch { c.updater.check() } }
                }
                Section("PRIVACY") {
                    Text(
                        "Scanning and the AI run entirely on this phone. The internet is used only to refresh exchange rates, " +
                            "check for app updates, and download the AI model once. Your scans and photos never leave the device.",
                        style = GlintType.label, color = GlintColors.TextDim, modifier = Modifier.padding(18.dp),
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        picker?.let { which ->
            CurrencyPickerSheet(
                title = if (which == "home") "Home currency" else "Scanning currency",
                selected = if (which == "home") settings.homeCurrency else settings.scanCurrency,
                onPick = { code ->
                    scope.launch { if (which == "home") c.settings.setHomeCurrency(code) else c.settings.setScanCurrency(code) }
                    picker = null
                },
                onDismiss = { picker = null },
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = GlintType.caps, color = GlintColors.TextFaint, modifier = Modifier.padding(start = 8.dp, top = 18.dp, bottom = 8.dp))
    Glass(Modifier.fillMaxWidth(), refraction = 12.dp) { Column(Modifier.padding(vertical = 6.dp), content = content) }
}

@Composable
private fun ValueRow(title: String, subtitle: String?, value: String, danger: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = GlintType.heading, color = if (danger) GlintColors.Ripoff else GlintColors.Text)
            if (subtitle != null) Text(subtitle, style = GlintType.label, color = GlintColors.TextDim)
        }
        Spacer(Modifier.width(12.dp))
        Text(value, style = GlintType.label, color = if (danger) GlintColors.Ripoff else if (onClick != null) GlintColors.Cyan else GlintColors.TextDim)
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.06f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50))
                    .background(if (i == selected) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = GlintType.label, color = if (i == selected) GlintColors.Text else GlintColors.TextDim) }
        }
    }
}
