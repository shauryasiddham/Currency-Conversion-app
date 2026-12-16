package app.glint.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.glint.CrashReporter
import app.glint.ui.glass.Glass
import app.glint.ui.glass.GlassButton
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType

/** Shown on launch after Glint closed unexpectedly: the error report, ready to copy or share. */
@Composable
fun CrashSheet() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashReporter.pending(context)) }
    fun close() { CrashReporter.dismiss(context); report = null }

    if (report != null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
    Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(report != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            val text = report.orEmpty()
            Glass(Modifier.padding(14.dp).fillMaxWidth().background(Color(0xFF12141F), app.glint.ui.glass.GlassShapes.card), tint = Color(0xFF151827).copy(alpha = 0.96f)) {
                Column(Modifier.padding(22.dp)) {
                    Text("SOMETHING WENT WRONG", style = GlintType.caps, color = GlintColors.Pink)
                    Text("Glint closed unexpectedly", style = GlintType.title, color = GlintColors.Text)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Here's what happened. Copy it and send it to whoever is fixing Glint. It stays on your phone otherwise.",
                        style = GlintType.label, color = GlintColors.TextDim,
                    )
                    Spacer(Modifier.height(12.dp))
                    SelectionContainer {
                        Text(
                            text,
                            fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, lineHeight = 14.sp, color = GlintColors.TextDim,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                                .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(::close, Modifier.weight(1f).height(52.dp)) {
                            Text("Dismiss", style = GlintType.heading, color = GlintColors.Text)
                        }
                        GlassButton({
                            context.startActivity(Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share crash report",
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }, Modifier.weight(1f).height(52.dp)) {
                            Text("Share", style = GlintType.heading, color = GlintColors.Text)
                        }
                        AuroraButton("Copy", {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("Glint crash report", text))
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
