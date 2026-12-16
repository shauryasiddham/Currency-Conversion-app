package app.glint.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.glint.ui.common.AuroraButton
import app.glint.ui.common.ThinkingOrb
import app.glint.ui.glass.AuroraBackground
import app.glint.ui.glass.Glass
import app.glint.ui.glass.GlassButton
import app.glint.ui.glass.LocalBackdrop
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(onStart: () -> Unit, onSetupAi: () -> Unit) {
    val backdrop = rememberLayerBackdrop()
    val reveal = remember { List(5) { Animatable(0f) } }
    LaunchedEffect(Unit) { reveal.forEachIndexed { i, a -> launch { delay(120L + i * 110L); a.animateTo(1f, tween(650)) } } }
    fun Modifier.rise(i: Int) = graphicsLayer { alpha = reveal[i].value; translationY = (1 - reveal[i].value) * 40f }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { AuroraBackground(intensity = 1.2f) }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(22.dp)) {
                Spacer(Modifier.weight(0.6f))
                ThinkingOrb(Modifier.rise(0), size = 84.dp)
                Spacer(Modifier.height(22.dp))
                Text("See what it\nreally costs.", style = GlintType.display.copy(fontSize = 54.sp, lineHeight = 54.sp), color = GlintColors.Text, modifier = Modifier.rise(1))
                Spacer(Modifier.height(12.dp))
                Text(
                    "Point your camera at any price. Glint converts it instantly and tells you if it's worth it — all on your phone, even offline.",
                    style = GlintType.body, color = GlintColors.TextDim, modifier = Modifier.rise(2),
                )
                Spacer(Modifier.weight(1f))
                Glass(Modifier.fillMaxWidth().rise(3)) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Point("◎", "Live price scanning", "Tags, menus, receipts — any currency, read on-device.")
                        Point("✦", "An honest second opinion", "Gemma 4 runs on your phone to judge the price.")
                        Point("⟳", "Always current", "Fresh rates and app updates whenever you're online.")
                    }
                }
                Spacer(Modifier.height(18.dp))
                Column(Modifier.rise(4)) {
                    AuroraButton("Start scanning", onStart, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    GlassButton(onSetupAi, Modifier.fillMaxWidth().height(54.dp)) {
                        Text("Set up the AI first (3.5 GB, Wi-Fi)", style = GlintType.heading, color = GlintColors.Text)
                    }
                }
            }
        }
    }
}


@Composable
private fun Point(icon: String, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) { Text(icon, style = GlintType.title, color = GlintColors.Cyan) }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = GlintType.heading, color = GlintColors.Text)
            Text(body, style = GlintType.label, color = GlintColors.TextDim)
        }
    }
}
