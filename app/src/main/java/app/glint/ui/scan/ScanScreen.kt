package app.glint.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.glint.AppContainer
import app.glint.Capture
import app.glint.currency.CurrencyCatalog
import app.glint.currency.MoneyFormat
import app.glint.currency.RatesSnapshot
import app.glint.data.ScanRecord
import app.glint.scan.LiveScanner
import app.glint.scan.TrackedPrice
import app.glint.settings.Settings
import app.glint.ui.common.AnimatedMoney
import app.glint.ui.common.AuroraButton
import app.glint.ui.common.CurrencyChip
import app.glint.ui.common.CurrencyPickerSheet
import app.glint.ui.common.LocalContainer
import app.glint.ui.common.Pill
import app.glint.ui.common.ThinkingOrb
import app.glint.ui.common.relativeTime
import app.glint.ui.glass.AuroraBackground
import app.glint.ui.glass.Glass
import app.glint.ui.glass.GlassButton
import app.glint.ui.glass.GlassCircleButton
import app.glint.ui.glass.GlassShapes
import app.glint.ui.glass.LocalBackdrop
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintType
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ScanScreen(
    active: Boolean,
    settings: Settings,
    onOpenResult: (Long) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) {
        CameraPermission { launcher.launch(Manifest.permission.CAMERA) }
        return
    }
    LiveScan(active, settings, onOpenResult, onOpenHistory, onOpenSettings)
}

@Composable
private fun LiveScan(
    active: Boolean,
    settings: Settings,
    onOpenResult: (Long) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val scanner = remember { LiveScanner(context) }
    DisposableEffect(Unit) { onDispose { scanner.close() } }

    val prices by scanner.prices.collectAsState()
    val rates by c.rates.snapshot.collectAsState()
    var torch by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<String?>(null) } // "from" | "to"
    var banner by remember { mutableStateOf<String?>(null) }
    var bound by remember { mutableStateOf(false) }

    scanner.fallbackCurrency = settings.scanCurrency
    c.feedback.hapticsEnabled = settings.haptics
    c.feedback.soundsEnabled = settings.sounds

    LaunchedEffect(active, bound) {
        if (!bound) return@LaunchedEffect
        if (active) scanner.wake(owner) else { scanner.sleep(); torch = false }
    }
    LaunchedEffect(Unit) { scanner.locks.collect { if (active) c.feedback.lock() } }
    LaunchedEffect(Unit) {
        c.settings.applyLocationHint()?.let { code ->
            val cur = CurrencyCatalog[code]
            banner = "Looks like you're abroad — scanning in ${cur?.flag} ${cur?.code}"
            delay(4200); banner = null
        }
    }

    val from = CurrencyCatalog[settings.scanCurrency] ?: CurrencyCatalog["USD"]!!
    val to = CurrencyCatalog[settings.homeCurrency] ?: CurrencyCatalog["SGD"]!!
    val primary = prices.firstOrNull { it.primary }

    fun capture(p: TrackedPrice) {
        val bmp = scanner.snapshot()
        c.feedback.capture()
        scope.launch {
            val id = saveCapture(c, p, bmp, to.code, rates)
            if (bmp != null) c.lastCapture = Capture(id, bmp, p.box)
            onOpenResult(id)
        }
    }

    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // The camera feed is the "backdrop" every glass element refracts.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        // TextureView-based so Compose can sample it for the glass effect.
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }.also { scanner.bind(it, owner); bound = true }
                },
            )
            // Soft vignette so white UI reads well over bright scenes.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.22f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))
                )
            )
        }

        androidx.compose.runtime.CompositionLocalProvider(LocalBackdrop provides backdrop) {
            FocusOutlines(prices)
            prices.forEach { p ->
                key(p.id) {
                    PriceTag(p, settings, rates, onClick = { capture(p) })
                }
            }

            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                TopBar(
                    from = from.code, to = to.code,
                    onFrom = { picker = "from" }, onTo = { picker = "to" },
                    onSwap = { c.feedback.tap(); scope.launch { c.settings.swapCurrencies() } },
                    onHistory = onOpenHistory, onSettings = onOpenSettings,
                )
                AnimatedVisibility(banner != null, enter = fadeIn() + slideInVertically(), exit = fadeOut() + slideOutVertically()) {
                    Glass(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth(), shape = GlassShapes.capsule) {
                        Text(banner ?: "", style = GlintType.label, color = GlintColors.Text, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                HeroCard(
                    primary = primary, settings = settings, rates = rates, torch = torch,
                    onTorch = { torch = !torch; scanner.setTorch(torch); c.feedback.tap() },
                    onJudge = { primary?.let(::capture) },
                )
            }
        }

        picker?.let { which ->
            CurrencyPickerSheet(
                title = if (which == "from") "Prices are in…" else "Convert to…",
                selected = if (which == "from") settings.scanCurrency else settings.homeCurrency,
                onPick = { code ->
                    scope.launch {
                        if (which == "from") { c.settings.setScanCurrency(code); c.settings.setAutoDetect(false) }
                        else c.settings.setHomeCurrency(code)
                    }
                    picker = null
                },
                onDismiss = { picker = null },
            )
        }
    }
}

/** Saves the scan to history right away (with a small JPEG), so nothing is lost if the AI step is skipped. */
private suspend fun saveCapture(c: AppContainer, p: TrackedPrice, bmp: Bitmap?, home: String, rates: RatesSnapshot): Long =
    withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val path = bmp?.let {
            val dir = c.scansDir.apply { mkdirs() }
            val f = File(dir, "$now.jpg")
            val scale = 1024f / maxOf(it.width, it.height)
            val small = if (scale < 1f) Bitmap.createScaledBitmap(it, (it.width * scale).toInt(), (it.height * scale).toInt(), true) else it
            f.outputStream().use { o -> small.compress(Bitmap.CompressFormat.JPEG, 82, o) }
            f.absolutePath
        }
        val rate = rates.rate(p.currency, home) ?: 0.0
        c.db.scans().insert(
            ScanRecord(
                createdAt = now, amount = p.amount, fromCode = p.currency, toCode = home,
                converted = p.amount * rate, rate = rate, imagePath = path, contextText = p.context,
            )
        )
    }

@Composable
internal fun TopBar(from: String, to: String, onFrom: () -> Unit, onTo: () -> Unit, onSwap: () -> Unit, onHistory: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassCircleButton(onHistory) { Icon(Icons.Rounded.History, "History", tint = GlintColors.Text) }
        Spacer(Modifier.weight(1f))
        Glass(shape = GlassShapes.capsule, refraction = 14.dp) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                CurrencyChip(CurrencyCatalog[from]!!, onFrom)
                Box(Modifier.size(30.dp).clip(GlassShapes.capsule).clickable(onClick = onSwap), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.SwapHoriz, "Swap", tint = GlintColors.TextDim, modifier = Modifier.size(20.dp))
                }
                CurrencyChip(CurrencyCatalog[to]!!, onTo)
            }
        }
        Spacer(Modifier.weight(1f))
        GlassCircleButton(onSettings) { Icon(Icons.Rounded.Tune, "Settings", tint = GlintColors.Text) }
    }
}

/** Glowing rounded outline around every recognised price — brighter on the main one. */
@Composable
internal fun FocusOutlines(prices: List<TrackedPrice>) {
    val glow = remember { Animatable(0f) }
    LaunchedEffect(prices.isNotEmpty()) { glow.animateTo(if (prices.isNotEmpty()) 1f else 0f, tween(300)) }
    Canvas(Modifier.fillMaxSize()) {
        prices.forEach { p ->
            val pad = 6.dp.toPx()
            val tl = Offset(p.box.left - pad, p.box.top - pad)
            val sz = Size(p.box.width + pad * 2, p.box.height + pad * 2)
            val r = CornerRadius(12.dp.toPx())
            val brush = Brush.linearGradient(GlintColors.auroraColors, tl, Offset(tl.x + sz.width, tl.y + sz.height))
            val a = glow.value * if (p.primary) 1f else 0.55f
            drawRoundRect(brush, tl, sz, r, style = Stroke(7.dp.toPx()), alpha = 0.18f * a)
            drawRoundRect(brush, tl, sz, r, style = Stroke(1.6.dp.toPx()), alpha = 0.95f * a)
        }
    }
}

/** A floating glass tag pinned just above a detected price, showing it in your currency. */
@Composable
internal fun PriceTag(p: TrackedPrice, settings: Settings, rates: RatesSnapshot, onClick: () -> Unit) {
    val density = LocalDensity.current
    val from = CurrencyCatalog[p.currency] ?: return
    val to = CurrencyCatalog[settings.homeCurrency] ?: return
    val converted = rates.convert(p.amount, p.currency, to.code) ?: return
    var size by remember { mutableStateOf(IntSize.Zero) }
    val gap = with(density) { 10.dp.roundToPx() }
    val above = p.box.top - size.height - gap > with(density) { 120.dp.toPx() }
    val target = IntOffset(
        (p.box.cx - size.width / 2f).toInt(),
        if (above) (p.box.top - size.height - gap).toInt() else (p.box.bottom + gap).toInt(),
    )
    val offset by animateIntOffsetAsState(target, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "tag")
    val appear = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 500f)) }
    val emphasis by animateFloatAsState(if (p.primary) 1f else 0.86f, label = "emph")

    GlassButton(
        onClick = onClick,
        modifier = Modifier
            .onSizeChanged { size = it }
            .graphicsLayer {
                translationX = offset.x.toFloat(); translationY = offset.y.toFloat()
                val s = appear.value * emphasis
                scaleX = s; scaleY = s; alpha = ((appear.value - 0.6f) / 0.4f).coerceIn(0f, 1f) * (0.55f + 0.45f * emphasis)
            },
        // Dark-tinted glass: tags often sit on white paper, where pale glass would wash out the text.
        tint = if (p.primary) Color(0xFF0B0C14).copy(alpha = 0.55f) else Color(0xFF0B0C14).copy(alpha = 0.42f),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (from.code == to.code) {
                Text(MoneyFormat.format(p.amount, from), style = GlintType.pill, color = GlintColors.Text)
            } else {
                Text(MoneyFormat.format(converted, to), style = GlintType.pill, color = GlintColors.Text)
                Spacer(Modifier.width(8.dp))
                Text(MoneyFormat.format(p.amount, from, compact = true), style = GlintType.label, color = GlintColors.TextDim)
            }
        }
    }
}

@Composable
internal fun HeroCard(
    primary: TrackedPrice?,
    settings: Settings,
    rates: RatesSnapshot,
    torch: Boolean,
    onTorch: () -> Unit,
    onJudge: () -> Unit,
) {
    val to = CurrencyCatalog[settings.homeCurrency]!!
    val scanCur = CurrencyCatalog[settings.scanCurrency]!!
    Glass(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).fillMaxWidth(), shape = GlassShapes.rounded(34.dp), tint = Color.White.copy(alpha = 0.09f), refraction = 22.dp) {
        Column(Modifier.padding(22.dp)) {
            AnimatedContent(
                targetState = primary != null,
                transitionSpec = { (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f)) togetherWith (fadeOut(tween(160)) + scaleOut(targetScale = 0.98f)) },
                label = "hero",
            ) { locked ->
                if (locked && primary != null) {
                    val from = CurrencyCatalog[primary.currency]!!
                    val converted = rates.convert(primary.amount, from.code, to.code) ?: 0.0
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${from.flag}  ${MoneyFormat.format(primary.amount, from)}", style = GlintType.heading, color = GlintColors.TextDim)
                            Spacer(Modifier.weight(1f))
                            Pill("LOCKED", GlintColors.Cyan)
                        }
                        Spacer(Modifier.height(2.dp))
                        AnimatedMoney(converted, to, GlintType.hero)
                        RateLine(from.code, to.code, rates)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ThinkingOrb(size = 46.dp, active = false)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Point at a price", style = GlintType.title, color = GlintColors.Text)
                            Text(
                                if (scanCur.code == to.code) "Both currencies are ${to.code} — tap the pair above to change."
                                else "Tags, menus, receipts. Read on-device, offline.",
                                style = GlintType.label, color = GlintColors.TextDim,
                            )
                            Spacer(Modifier.height(6.dp))
                            RateLine(scanCur.code, to.code, rates)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AuroraButton("Is it worth it?", onJudge, Modifier.weight(1f), enabled = primary != null, leading = "✦")
                GlassCircleButton(onTorch, size = 52.dp) {
                    Icon(if (torch) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, "Torch", tint = if (torch) GlintColors.Amber else GlintColors.Text)
                }
            }
        }
    }
}

@Composable
internal fun RateLine(from: String, to: String, rates: RatesSnapshot) {
    if (from == to) return
    // Express the rate so the number is ≥ 1: "1 SGD = 65.43 INR" rather than "1 INR = 0.0153 SGD".
    val r = rates.rate(to, from) ?: return
    val (a, b, v) = if (r >= 1) Triple(to, from, r) else Triple(from, to, 1 / r)
    Text(
        "1 $a = ${MoneyFormat.format(v, CurrencyCatalog[b]!!, withSymbol = false)} $b  ·  rates ${relativeTime(rates.updatedEpochSec * 1000)}",
        style = GlintType.label, color = GlintColors.TextFaint,
    )
}

@Composable
private fun CameraPermission(onAllow: () -> Unit) {
    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { AuroraBackground() }
        androidx.compose.runtime.CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Glass(Modifier.align(Alignment.Center).padding(24.dp).fillMaxWidth()) {
                Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ThinkingOrb(size = 72.dp)
                    Spacer(Modifier.height(18.dp))
                    Text("Glint needs your camera", style = GlintType.title, color = GlintColors.Text)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Everything it sees is read on your phone and never uploaded.",
                        style = GlintType.body, color = GlintColors.TextDim,
                    )
                    Spacer(Modifier.height(22.dp))
                    AuroraButton("Allow camera", onAllow, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
