package app.glint.ui.result

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.glint.AppContainer
import app.glint.ai.JudgeEvent
import app.glint.ai.JudgeRequest
import app.glint.ai.Verdict
import app.glint.currency.CurrencyCatalog
import app.glint.currency.MoneyFormat
import app.glint.data.ScanRecord
import app.glint.scan.Box as PriceBox
import app.glint.settings.Settings
import app.glint.ui.common.AnimatedMoney
import app.glint.ui.common.AuroraButton
import app.glint.ui.common.LocalContainer
import app.glint.ui.common.Pill
import app.glint.ui.common.ScoreGauge
import app.glint.ui.common.ThinkingOrb
import app.glint.ui.common.relativeTime
import app.glint.ui.common.verdictWord
import app.glint.ui.glass.AuroraBackground
import app.glint.ui.glass.Glass
import app.glint.ui.glass.GlassCircleButton
import app.glint.ui.glass.GlassShapes
import app.glint.ui.glass.LocalBackdrop
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AiUi {
    data object NeedsModel : AiUi
    data object Idle : AiUi
    data class Loading(val stage: String) : AiUi
    data class Streaming(val product: String?, val reasoning: String?, val chars: Int) : AiUi
    data class Done(val verdict: Verdict, val meta: String) : AiUi
    data class Failed(val message: String) : AiUi
}

/** Owns one result: loads the scan, runs the on-device AI, saves the verdict to history. */
class ResultController(private val c: AppContainer, private val id: Long, private val scope: CoroutineScope) {
    var record by mutableStateOf<ScanRecord?>(null); private set
    var image by mutableStateOf<Bitmap?>(null); private set
    var box by mutableStateOf<PriceBox?>(null); private set
    var ai by mutableStateOf<AiUi>(AiUi.Idle); private set
    private var job: Job? = null

    suspend fun load(autoJudge: Boolean) {
        val r = withContext(Dispatchers.IO) { c.db.scans().get(id) } ?: return
        record = r
        val cap = c.lastCapture?.takeIf { it.recordId == id }
        image = cap?.bitmap ?: withContext(Dispatchers.IO) { r.imagePath?.let { BitmapFactory.decodeFile(it) } }
        box = cap?.box
        ai = when {
            r.verdict != null -> AiUi.Done(r.toVerdict(), "Saved verdict")
            !c.modelManager.isReady -> AiUi.NeedsModel
            autoJudge -> { judge(null); ai }
            else -> AiUi.Idle
        }
    }

    fun judge(note: String?) {
        val r = record ?: return
        if (!c.modelManager.isReady) { ai = AiUi.NeedsModel; return }
        job?.cancel()
        job = scope.launch {
            val s = c.settings.current()
            val country = c.settings.networkCountryName()?.takeIf { c.settings.networkCurrency() == r.fromCode }
            val req = JudgeRequest(
                image = image, rawPrice = MoneyFormat.format(r.amount, CurrencyCatalog[r.fromCode]!!),
                amount = r.amount, currency = r.fromCode, converted = r.converted, homeCurrency = r.toCode,
                contextText = r.contextText, userNote = note, countryHint = country,
            )
            ai = AiUi.Loading("Waking up the on-device AI…")
            c.judge.judge(req, s.aiBackend, s.deepThinking).collect { ev ->
                when (ev) {
                    is JudgeEvent.Loading -> ai = AiUi.Loading(ev.stage)
                    is JudgeEvent.Streaming -> ai = AiUi.Streaming(ev.product, ev.reasoning, ev.text.length)
                    is JudgeEvent.Failed -> ai = AiUi.Failed(ev.message)
                    is JudgeEvent.Done -> {
                        val v = ev.verdict
                        ai = AiUi.Done(v, "Gemma 4 · on-device · ${ev.backend} · ${"%.1f".format(ev.seconds)}s")
                        c.feedback.verdict(v.positive)
                        val updated = r.copy(
                            product = v.product, verdict = v.verdict, score = v.score, reasoning = v.reasoning,
                            tip = v.tip, typicalLow = v.typicalLow, typicalHigh = v.typicalHigh, confidence = v.confidence,
                        )
                        record = updated
                        withContext(Dispatchers.IO) { c.db.scans().update(updated) }
                    }
                }
            }
        }
    }
}

private fun ScanRecord.toVerdict() = Verdict(
    product = product ?: "", verdict = verdict ?: "unsure", score = score ?: 50, typicalLow = typicalLow,
    typicalHigh = typicalHigh, confidence = confidence ?: "low", reasoning = reasoning ?: "", tip = tip ?: "",
)

@Composable
fun ResultScreen(id: Long, settings: Settings, onBack: () -> Unit, onSetupModel: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val ctl = remember(id) { ResultController(c, id, scope) }
    LaunchedEffect(id) { ctl.load(autoJudge = true) }
    val modelReady by c.modelManager.state.collectAsState(initial = null)
    LaunchedEffect(modelReady) { if (ctl.ai == AiUi.NeedsModel && c.modelManager.isReady) ctl.judge(null) }

    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().background(GlintColors.Ink)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            val img = ctl.image
            if (img != null && Build.VERSION.SDK_INT >= 31) {
                Image(img.asImageBitmap(), null, Modifier.fillMaxSize().blur(36.dp), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.7f)))))
            } else AuroraBackground()
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().imePadding()
                    .padding(horizontal = 16.dp),
            ) {
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassCircleButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = GlintColors.Text) }
                    Spacer(Modifier.width(14.dp))
                    Text(ctl.record?.let { relativeTime(it.createdAt) }?.replaceFirstChar { it.uppercase() } ?: "", style = GlintType.label, color = GlintColors.TextDim)
                }
                ctl.image?.let { PhotoCard(it, ctl.box) ; Spacer(Modifier.height(12.dp)) }
                ctl.record?.let { ConversionCard(it) }
                Spacer(Modifier.height(12.dp))
                AiCard(ctl, onSetupModel)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** The frozen frame, cropped around the chosen price, with the price outlined. */
@Composable
internal fun PhotoCard(bmp: Bitmap, box: PriceBox?) {
    val image = remember(bmp) { bmp.asImageBitmap() }
    Box(Modifier.fillMaxWidth().height(220.dp).clip(GlassShapes.card)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val srcW = bmp.width.toFloat()
            val srcH = minOf(bmp.height.toFloat(), srcW * h / w)
            val cy = box?.cy ?: (bmp.height / 2f)
            val top = (cy - srcH / 2).coerceIn(0f, bmp.height - srcH)
            drawImage(image, IntOffset(0, top.toInt()), IntSize(srcW.toInt(), srcH.toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
            if (box != null) {
                val s = w / srcW
                val pad = 6.dp.toPx()
                val tl = Offset(box.left * s - pad, (box.top - top) * s - pad)
                val sz = Size(box.width * s + pad * 2, box.height * s + pad * 2)
                drawRoundRect(GlintColors.aurora, tl, sz, CornerRadius(10.dp.toPx()), style = Stroke(6.dp.toPx()), alpha = 0.25f)
                drawRoundRect(GlintColors.aurora, tl, sz, CornerRadius(10.dp.toPx()), style = Stroke(1.8.dp.toPx()))
            }
        }
    }
}

@Composable
internal fun ConversionCard(r: ScanRecord) {
    val from = CurrencyCatalog[r.fromCode]!!
    val to = CurrencyCatalog[r.toCode]!!
    Glass(Modifier.fillMaxWidth(), tint = Color.White.copy(alpha = 0.08f)) {
        Column(Modifier.padding(22.dp)) {
            Text("${from.flag}  ${MoneyFormat.format(r.amount, from)}  ·  ${from.name}", style = GlintType.heading, color = GlintColors.TextDim)
            AnimatedMoney(r.converted, to, GlintType.hero)
            val r2 = if (r.rate >= 1) r.rate else 1 / r.rate
            val (a, b) = if (r.rate >= 1) from to to else to to from
            Text(
                "${to.flag}  ${to.name}  ·  1 ${a.code} = ${MoneyFormat.format(r2, b, withSymbol = false)} ${b.code}",
                style = GlintType.label, color = GlintColors.TextFaint,
            )
        }
    }
}

@Composable
private fun AiCard(ctl: ResultController, onSetupModel: () -> Unit) {
    var note by remember { mutableStateOf("") }
    Glass(Modifier.fillMaxWidth(), tint = Color.White.copy(alpha = 0.08f)) {
        Column(Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("IS IT WORTH IT?", style = GlintType.caps, color = GlintColors.TextFaint)
                Spacer(Modifier.weight(1f))
                Text("✦ on-device", style = GlintType.caps, color = GlintColors.Violet)
            }
            Spacer(Modifier.height(14.dp))
            AnimatedContent(
                targetState = ctl.ai,
                contentKey = { it::class },
                transitionSpec = { (fadeIn(tween(260)) + slideInVertically { it / 12 }) togetherWith fadeOut(tween(160)) },
                label = "ai",
            ) { state ->
                when (state) {
                    AiUi.NeedsModel -> NeedsModel(onSetupModel)
                    AiUi.Idle -> AuroraButton("Ask Glint", { ctl.judge(null) }, Modifier.fillMaxWidth(), leading = "✦")
                    is AiUi.Loading -> Thinking(state.stage, null, null)
                    is AiUi.Streaming -> Thinking(if (state.reasoning == null) "Sizing it up…" else "Writing its verdict…", state.product, state.reasoning)
                    is AiUi.Failed -> Column {
                        Text(state.message, style = GlintType.body, color = GlintColors.Ripoff)
                        Spacer(Modifier.height(12.dp))
                        AuroraButton("Try again", { ctl.judge(note.ifBlank { null }) }, Modifier.fillMaxWidth())
                    }
                    is AiUi.Done -> VerdictView(state.verdict, state.meta, ctl.record)
                }
            }
            if (ctl.ai is AiUi.Done || ctl.ai is AiUi.Failed || ctl.ai is AiUi.Idle) {
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f)).padding(start = 16.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = note, onValueChange = { note = it }, singleLine = true,
                        textStyle = GlintType.body.copy(color = GlintColors.Text),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(GlintColors.Cyan),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (note.isNotBlank()) ctl.judge(note) }),
                        modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                        decorationBox = { inner ->
                            if (note.isEmpty()) Text("Not quite? Tell Glint what it is…", style = GlintType.body, color = GlintColors.TextFaint)
                            inner()
                        },
                    )
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(if (note.isNotBlank()) GlintColors.Violet else Color.Transparent)
                            .clickable(enabled = note.isNotBlank()) { ctl.judge(note) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Rounded.Send, "Ask", tint = if (note.isNotBlank()) Color.Black else GlintColors.TextFaint, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
}

@Composable
internal fun NeedsModel(onSetup: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ThinkingOrb(size = 52.dp, active = false)
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Give Glint a brain", style = GlintType.title, color = GlintColors.Text)
                Text("One-time 3.5 GB download. Then it judges prices fully offline.", style = GlintType.label, color = GlintColors.TextDim)
            }
        }
        Spacer(Modifier.height(16.dp))
        AuroraButton("Set up on-device AI", onSetup, Modifier.fillMaxWidth(), leading = "✦")
    }
}

@Composable
internal fun Thinking(stage: String, product: String?, reasoning: String?) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ThinkingOrb(size = 56.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(product?.takeIf { it.isNotBlank() } ?: "Thinking", style = GlintType.title, color = GlintColors.Text)
                Text(stage, style = GlintType.label, color = GlintColors.TextDim)
            }
        }
        if (!reasoning.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(reasoning + " ▍", style = GlintType.body, color = GlintColors.TextDim)
        }
    }
}

@Composable
internal fun VerdictView(v: Verdict, meta: String, r: ScanRecord?) {
    val color = GlintColors.verdict(v.verdict)
    val cur = r?.let { CurrencyCatalog[it.fromCode] }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(verdictWord(v.verdict), style = GlintType.display, color = color)
                if (v.product.isNotBlank()) Text(v.product, style = GlintType.heading, color = GlintColors.Text)
                if (v.category.isNotBlank()) Text(v.category, style = GlintType.label, color = GlintColors.TextFaint)
            }
            ScoreGauge(v.score, color)
        }
        if (r != null && cur != null && v.typicalLow != null && v.typicalHigh != null && v.typicalHigh > 0) {
            Spacer(Modifier.height(18.dp))
            RangeBar(v.typicalLow, v.typicalHigh, r.amount, color) { MoneyFormat.format(it, cur, compact = true) }
        }
        if (v.reasoning.isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            Text(v.reasoning, style = GlintType.body, color = GlintColors.Text.copy(alpha = 0.86f))
        }
        if (v.tip.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.10f)).padding(14.dp)) {
                Text("💡", style = GlintType.body)
                Spacer(Modifier.width(10.dp))
                Text(v.tip, style = GlintType.body, color = GlintColors.Text)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("${v.confidence.uppercase()} CONFIDENCE", if (v.confidence == "high") GlintColors.Steal else if (v.confidence == "medium") GlintColors.Fair else GlintColors.Unsure)
            Text(meta, style = GlintType.label, color = GlintColors.TextFaint)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "AI estimate from training data — it can't see today's prices. Use it as a second opinion.",
            style = GlintType.label, color = GlintColors.TextFaint,
        )
    }
}

/** Where this price sits against the typical range: left = cheap, right = expensive. */
@Composable
private fun RangeBar(low: Double, high: Double, price: Double, color: Color, fmt: (Double) -> String) {
    val lo = minOf(low, high); val hi = maxOf(low, high)
    // The typical range occupies the middle 60% of the track; outside it the bar keeps going.
    val frac = if (hi > lo) (0.2 + 0.6 * (price - lo) / (hi - lo)).coerceIn(0.02, 0.98) else 0.5
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth().height(34.dp)) {
            val w = maxWidth
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                val y = size.height - 6.dp.toPx()
                val th = 6.dp.toPx()
                drawRoundRect(
                    Brush.horizontalGradient(listOf(GlintColors.Steal, GlintColors.Good, GlintColors.Fair, GlintColors.Pricey, GlintColors.Ripoff)),
                    Offset(0f, y - th / 2), Size(size.width, th), CornerRadius(th), alpha = 0.35f,
                )
                drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(size.width * 0.2f, y - th / 2), Size(size.width * 0.6f, th), CornerRadius(th))
                val x = size.width * frac.toFloat()
                drawCircle(Color.Black.copy(alpha = 0.4f), 10.dp.toPx(), Offset(x, y))
                drawCircle(color, 8.dp.toPx(), Offset(x, y))
                drawCircle(Color.White, 3.dp.toPx(), Offset(x, y))
            }
            Text(
                "You: ${fmt(price)}", style = GlintType.caps, color = color,
                modifier = Modifier.offset(x = (w * frac.toFloat() - 34.dp).coerceIn(0.dp, w - 80.dp)),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(0.13f))
            Text("Typical ${fmt(lo)}", style = GlintType.label, color = GlintColors.TextDim)
            Spacer(Modifier.weight(1f))
            Text(fmt(hi), style = GlintType.label, color = GlintColors.TextDim)
            Spacer(Modifier.weight(0.13f))
        }
    }
}
