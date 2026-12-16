package app.glint.ui.model

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.glint.ai.ModelSpec
import app.glint.ai.ModelState
import app.glint.settings.Settings
import app.glint.ui.common.AuroraButton
import app.glint.ui.common.LocalContainer
import app.glint.ui.common.ProgressRing
import app.glint.ui.common.ThinkingOrb
import app.glint.ui.common.ToggleRow
import app.glint.ui.glass.AuroraBackground
import app.glint.ui.glass.Glass
import app.glint.ui.glass.GlassButton
import app.glint.ui.glass.GlassCircleButton
import app.glint.ui.glass.LocalBackdrop
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

private fun gb(b: Long) = "%.2f GB".format(b / 1_073_741_824.0)
private fun mb(b: Long) = "%.0f MB".format(b / 1_048_576.0)

@Composable
fun ModelSetupScreen(settings: Settings, onBack: () -> Unit, onReady: () -> Unit) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mm = c.modelManager
    val state by mm.state.collectAsState(initial = if (mm.isReady) ModelState.Ready else ModelState.Missing)
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { mm.start(settings.modelOnMobileData) }
    fun start() {
        if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS) else mm.start(settings.modelOnMobileData)
    }
    LaunchedEffect(state) { if (state == ModelState.Ready) c.judge.warmUp(settings.aiBackend) }

    val ram = ModelSpec.totalRamGb(context)
    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { AuroraBackground() }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    GlassCircleButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = GlintColors.Text) }
                }
                Spacer(Modifier.height(8.dp))
                Text("Glint's on-device brain", style = GlintType.title, color = GlintColors.Text, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${mm.spec.displayName} by Google · Apache 2.0 · runs entirely on your phone",
                    style = GlintType.label, color = GlintColors.TextDim, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))

                val (progress, indeterminate) = when (val s = state) {
                    is ModelState.Downloading -> s.done.toFloat() / s.total to false
                    is ModelState.Verifying -> s.done.toFloat() / s.total to false
                    is ModelState.Paused -> s.done.toFloat() / s.total to false
                    is ModelState.Waiting -> s.done.toFloat() / s.total to true
                    ModelState.Ready -> 1f to false
                    else -> 0f to false
                }
                ProgressRing(progress, size = 210.dp, indeterminate = indeterminate) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        when (val s = state) {
                            ModelState.Ready -> { ThinkingOrb(size = 70.dp); Text("Ready", style = GlintType.heading, color = GlintColors.Text) }
                            is ModelState.Verifying -> { Text("${(progress * 100).toInt()}%", style = GlintType.big, color = GlintColors.Text); Text("VERIFYING", style = GlintType.caps, color = GlintColors.TextFaint) }
                            is ModelState.Downloading, is ModelState.Paused, is ModelState.Waiting -> {
                                Text("${(progress * 100).toInt()}%", style = GlintType.big, color = GlintColors.Text)
                                Text(gb((progress * mm.spec.sizeBytes).toLong()), style = GlintType.label, color = GlintColors.TextDim)
                            }
                            else -> ThinkingOrb(size = 96.dp, active = s !is ModelState.Failed)
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(statusLine(state, mm.spec.sizeBytes), style = GlintType.label, color = GlintColors.TextDim, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))

                Glass(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Feature("👁", "Sees the product", "Reads the photo + price tag and works out what you're looking at.")
                        Feature("⚖️", "Judges the price", "Compares against typical prices where you are, and tells you straight.")
                        Feature("🔒", "Private and offline", "Nothing is uploaded. Works in airplane mode once downloaded.")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Glass(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Check("Download size", gb(mm.spec.sizeBytes), true)
                        Check("Free space", gb(mm.freeBytes()), mm.isReady || mm.hasEnoughSpace())
                        Check("Phone memory", "%.0f GB RAM".format(ram), ram >= mm.spec.minRamGb)
                        ToggleRow("Allow mobile data", "Otherwise it waits for Wi-Fi", settings.modelOnMobileData) {
                            scope.launch { c.settings.setModelOnMobileData(it) }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                when (state) {
                    ModelState.Ready -> AuroraButton("Start judging prices", onReady, Modifier.fillMaxWidth(), leading = "✦")
                    is ModelState.Downloading, is ModelState.Waiting, is ModelState.Verifying ->
                        GlassButton({ mm.pause() }, Modifier.fillMaxWidth().height(54.dp)) { Text("Pause", style = GlintType.heading, color = GlintColors.Text) }
                    is ModelState.Paused -> AuroraButton("Resume download", ::start, Modifier.fillMaxWidth())
                    else -> AuroraButton(
                        if (mm.hasEnoughSpace()) "Download ${gb(mm.spec.sizeBytes)}" else "Not enough free space",
                        ::start, Modifier.fillMaxWidth(), enabled = mm.hasEnoughSpace(),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "You can leave this screen — the download continues in the background and resumes if interrupted.",
                    style = GlintType.label, color = GlintColors.TextFaint, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private fun statusLine(s: ModelState, total: Long): String = when (s) {
    ModelState.Missing -> "Not downloaded yet"
    ModelState.Ready -> "Installed · works offline"
    is ModelState.Failed -> s.message
    is ModelState.Paused -> "Paused at ${mb(s.done)} of ${mb(s.total)}"
    is ModelState.Waiting -> s.reason
    is ModelState.Verifying -> "Checking the file is intact…"
    is ModelState.Downloading -> {
        val left = if (s.bytesPerSec > 0) (s.total - s.done) / s.bytesPerSec else -1
        val eta = when { left < 0 -> ""; left < 60 -> " · <1 min left"; else -> " · ~${left / 60} min left" }
        "${mb(s.done)} of ${mb(total)} · ${"%.1f".format(s.bytesPerSec / 1_048_576.0)} MB/s$eta"
    }
}

@Composable
private fun Feature(icon: String, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Text(icon, style = GlintType.heading)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = GlintType.heading, color = GlintColors.Text)
            Text(body, style = GlintType.label, color = GlintColors.TextDim)
        }
    }
}

@Composable
private fun Check(label: String, value: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = GlintType.heading, color = GlintColors.Text)
        Text((if (ok) "✓  " else "⚠  ") + value, style = GlintType.label, color = if (ok) GlintColors.Steal else GlintColors.Pricey)
    }
}
