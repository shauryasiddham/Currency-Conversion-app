package app.glint.ui.common

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.glint.update.UpdateState
import app.glint.ui.glass.Glass
import app.glint.ui.glass.GlassButton
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType
import kotlinx.coroutines.launch

/** Bottom glass card offering a new version. Android shows its own install confirmation after this. */
@Composable
fun UpdateSheet() {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by c.updater.state.collectAsState()
    val visible = state is UpdateState.Available || state is UpdateState.Downloading || state is UpdateState.NeedsPermission || state is UpdateState.Installing

    Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            Glass(Modifier.padding(14.dp).fillMaxWidth().background(Color(0xFF12141F), app.glint.ui.glass.GlassShapes.card), tint = Color(0xFF151827).copy(alpha = 0.55f)) {
                Column(Modifier.padding(22.dp)) {
                    val info = when (val s = state) {
                        is UpdateState.Available -> s.info; is UpdateState.Downloading -> s.info
                        is UpdateState.NeedsPermission -> s.info; is UpdateState.Installing -> s.info; else -> null
                    }
                    Text("NEW VERSION", style = GlintType.caps, color = GlintColors.Cyan)
                    Text("Glint ${info?.versionName ?: ""}", style = GlintType.title, color = GlintColors.Text)
                    if (!info?.notes.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(info!!.notes, style = GlintType.label, color = GlintColors.TextDim, modifier = Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState()))
                    }
                    Spacer(Modifier.height(16.dp))
                    when (val s = state) {
                        is UpdateState.Downloading -> {
                            LinearProgressIndicator(progress = { s.progress }, Modifier.fillMaxWidth(), color = GlintColors.Violet, trackColor = Color.White.copy(alpha = 0.1f))
                            Spacer(Modifier.height(8.dp))
                            Text("Downloading ${(s.progress * 100).toInt()}%", style = GlintType.label, color = GlintColors.TextDim)
                        }
                        is UpdateState.Installing -> Text("Handing over to Android's installer…", style = GlintType.label, color = GlintColors.TextDim)
                        is UpdateState.NeedsPermission -> {
                            Text("Allow Glint to install its own updates (one-time).", style = GlintType.label, color = GlintColors.TextDim)
                            Spacer(Modifier.height(12.dp))
                            AuroraButton("Open setting", { context.startActivity(c.updater.permissionIntent()); c.updater.dismiss() }, Modifier.fillMaxWidth())
                        }
                        is UpdateState.Available -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassButton({ scope.launch { c.settings.skipVersion(s.info.versionCode) }; c.updater.dismiss() }, Modifier.weight(1f).height(52.dp)) {
                                Text("Later", style = GlintType.heading, color = GlintColors.Text)
                            }
                            AuroraButton("Update", { scope.launch { c.updater.downloadAndInstall(s.info) } }, Modifier.weight(1.4f))
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}
