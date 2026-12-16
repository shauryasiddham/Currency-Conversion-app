package app.glint.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glint.AppContainer
import app.glint.currency.Currency
import app.glint.currency.CurrencyCatalog
import app.glint.currency.MoneyFormat
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType
import kotlin.math.cos
import kotlin.math.sin

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("no container") }

/** An amount that rolls smoothly to new values instead of snapping. */
@Composable
fun AnimatedMoney(value: Double, currency: Currency, style: TextStyle, modifier: Modifier = Modifier, color: Color = GlintColors.Text) {
    val anim = remember { Animatable(value.toFloat()) }
    LaunchedEffect(value) { anim.animateTo(value.toFloat(), tween(420, easing = FastOutSlowInEasing)) }
    Text(
        MoneyFormat.format(anim.value.toDouble(), currency),
        style = style, color = color, modifier = modifier, maxLines = 1, overflow = TextOverflow.Visible,
    )
}

@Composable
fun CurrencyChip(currency: Currency, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(currency.flag, style = GlintType.heading)
        Spacer(Modifier.width(6.dp))
        Text(currency.code, style = GlintType.heading, color = GlintColors.Text)
        Text(" ▾", style = GlintType.label, color = GlintColors.TextFaint)
    }
}

/** Searchable currency list, popular ones first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencyPickerSheet(title: String, selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val popular = CurrencyCatalog.popular.mapNotNull { CurrencyCatalog[it] }
    val list = if (q.isEmpty()) popular + CurrencyCatalog.all.filter { it.code !in CurrencyCatalog.popular }
    else CurrencyCatalog.all.filter { q in it.code.lowercase() || q in it.name.lowercase() || q == it.symbol.lowercase() }

    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheet,
        containerColor = Color(0xF2101320), scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { Box(Modifier.padding(top = 10.dp).size(40.dp, 4.dp).clip(CircleShape).background(GlintColors.Hairline)) },
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(title, style = GlintType.title, color = GlintColors.Text, modifier = Modifier.padding(vertical = 8.dp))
            BasicTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                textStyle = GlintType.body.copy(color = GlintColors.Text), cursorBrush = SolidColor(GlintColors.Cyan),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f)).padding(14.dp),
                decorationBox = { inner -> if (query.isEmpty()) Text("Search 160+ currencies", style = GlintType.body, color = GlintColors.TextFaint); inner() },
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.height(520.dp)) {
                items(list, key = { it.code }) { c ->
                    val isSel = c.code == selected
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (isSel) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable { onPick(c.code) }.padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c.flag.ifEmpty { "🏳" }, style = GlintType.heading)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.code, style = GlintType.heading, color = GlintColors.Text)
                            Text(c.name, style = GlintType.label, color = GlintColors.TextDim)
                        }
                        Text(c.symbol, style = GlintType.label, color = GlintColors.TextFaint)
                        if (isSel) Text("  ✓", style = GlintType.heading, color = GlintColors.Cyan)
                    }
                }
            }
        }
    }
}

/** 0–100 value gauge: an arc that sweeps in, coloured by verdict. */
@Composable
fun ScoreGauge(score: Int, color: Color, modifier: Modifier = Modifier, size: Dp = 112.dp) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(score) { sweep.animateTo(score / 100f, tween(1100, easing = FastOutSlowInEasing)) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(Color.White.copy(alpha = 0.10f), 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(
                Brush.sweepGradient(listOf(color.copy(alpha = 0.55f), color, color)),
                135f, 270f * sweep.value, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(sweep.value * 100).toInt()}", style = GlintType.big, color = GlintColors.Text)
            Text("VALUE", style = GlintType.caps, color = GlintColors.TextFaint)
        }
    }
}

/** Download progress ring with an aurora gradient. */
@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier, size: Dp = 180.dp, indeterminate: Boolean = false, content: @Composable () -> Unit) {
    val t = rememberInfiniteTransition(label = "ring")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "spin")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 10.dp.toPx()
            val s = Size(this.size.width - stroke, this.size.height - stroke)
            val o = Offset(stroke / 2, stroke / 2)
            drawArc(Color.White.copy(alpha = 0.08f), 0f, 360f, false, o, s, style = Stroke(stroke))
            rotate(if (indeterminate) spin else -90f) {
                drawArc(
                    Brush.sweepGradient(GlintColors.auroraColors + GlintColors.Cyan),
                    0f, if (indeterminate) 90f else 360f * progress.coerceIn(0f, 1f), false, o, s,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/** The AI "thinking" orb: layered gradient blobs that swirl and breathe. */
@Composable
fun ThinkingOrb(modifier: Modifier = Modifier, size: Dp = 64.dp, active: Boolean = true) {
    val t = rememberInfiniteTransition(label = "orb")
    val a by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(if (active) 3200 else 9000, easing = LinearEasing)), label = "a")
    val breathe by t.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2 * breathe
        val c = center
        drawCircle(Brush.radialGradient(listOf(GlintColors.Violet.copy(alpha = 0.55f), Color.Transparent), c, r * 1.25f), r * 1.25f, c)
        listOf(GlintColors.Cyan to 0f, GlintColors.Pink to 2.1f, GlintColors.Violet to 4.2f).forEach { (col, off) ->
            val p = Offset(c.x + cos(a + off) * r * 0.32f, c.y + sin(a * 1.3f + off) * r * 0.32f)
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.9f), col.copy(alpha = 0f)), p, r * 0.75f), r * 0.75f, p)
        }
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), Offset(c.x - r * 0.25f, c.y - r * 0.3f), r * 0.35f), r * 0.35f, Offset(c.x - r * 0.25f, c.y - r * 0.3f))
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = GlintType.heading, color = GlintColors.Text)
            if (subtitle != null) Text(subtitle, style = GlintType.label, color = GlintColors.TextDim)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = GlintColors.Violet, checkedThumbColor = Color.White,
                uncheckedTrackColor = Color.White.copy(alpha = 0.1f), uncheckedBorderColor = GlintColors.Hairline,
                uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
            ),
        )
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text, style = GlintType.caps, color = color,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** Primary call-to-action: a capsule filled with the aurora gradient. */
@Composable
fun AuroraButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leading: String? = null) {
    Row(
        modifier.clip(RoundedCornerShape(50))
            .drawBehind { drawRect(if (enabled) GlintColors.aurora else SolidColor(Color.White.copy(alpha = 0.12f))) }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (leading != null) { Text(leading, style = GlintType.heading, color = Color(0xFF0B0B12)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = GlintType.heading, color = if (enabled) Color(0xFF0B0B12) else GlintColors.TextFaint)
    }
}

fun relativeTime(epochMs: Long, now: Long = System.currentTimeMillis()): String {
    val s = (now - epochMs) / 1000
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        s < 86400 * 7 -> "${s / 86400} d ago"
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(epochMs))
    }
}

fun verdictWord(v: String?): String = when (v) {
    "steal" -> "A steal."
    "good" -> "Good deal."
    "fair" -> "Fair price."
    "pricey" -> "Bit pricey."
    "ripoff" -> "Rip-off."
    else -> "Hard to say."
}
