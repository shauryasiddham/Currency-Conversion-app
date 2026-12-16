package app.glint.ui.history

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glint.currency.CurrencyCatalog
import app.glint.currency.MoneyFormat
import app.glint.data.ScanRecord
import app.glint.ui.common.LocalContainer
import app.glint.ui.common.Pill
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    val flow = remember(query) { if (query.isBlank()) c.db.scans().all() else c.db.scans().search(query.trim()) }
    val items by flow.collectAsState(initial = null)

    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { AuroraBackground(intensity = 0.8f) }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassCircleButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = GlintColors.Text) }
                    Spacer(Modifier.width(14.dp))
                    Text("History", style = GlintType.title, color = GlintColors.Text)
                }
                Glass(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = GlassShapes.capsule, refraction = 10.dp) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, tint = GlintColors.TextDim)
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            textStyle = GlintType.body.copy(color = GlintColors.Text), cursorBrush = SolidColor(GlintColors.Cyan),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner -> if (query.isEmpty()) Text("Search products, prices, verdicts", style = GlintType.body, color = GlintColors.TextFaint); inner() },
                        )
                    }
                }
                val list = items
                if (list != null && list.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(60.dp))
                        ThinkingOrb(size = 80.dp, active = false)
                        Spacer(Modifier.height(16.dp))
                        Text(if (query.isBlank()) "Nothing scanned yet" else "No matches", style = GlintType.title, color = GlintColors.Text)
                        Text("Prices you tap are saved here, on your phone only.", style = GlintType.label, color = GlintColors.TextDim)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
                        modifier = Modifier.navigationBarsPadding(),
                    ) {
                        items(list ?: emptyList(), key = { it.id }) { r ->
                            val dismiss = rememberSwipeToDismissBoxState()
                            if (dismiss.currentValue == SwipeToDismissBoxValue.EndToStart) {
                                androidx.compose.runtime.LaunchedEffect(r.id) {
                                    withContext(Dispatchers.IO) { r.imagePath?.let { File(it).delete() }; c.db.scans().delete(r.id) }
                                }
                            }
                            SwipeToDismissBox(
                                state = dismiss, enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    Box(Modifier.fillMaxSize().padding(vertical = 5.dp).clip(GlassShapes.tile).background(GlintColors.Ripoff.copy(alpha = 0.25f)), contentAlignment = Alignment.CenterEnd) {
                                        Text("Delete  ", style = GlintType.heading, color = GlintColors.Ripoff, modifier = Modifier.padding(end = 20.dp))
                                    }
                                },
                            ) { HistoryRow(r) { onOpen(r.id) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryRow(r: ScanRecord, onClick: () -> Unit) {
    val thumb by produceState<ImageBitmap?>(null, r.imagePath) {
        value = withContext(Dispatchers.IO) {
            r.imagePath?.let { p -> BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() }
        }
    }
    val from = CurrencyCatalog[r.fromCode]!!
    val to = CurrencyCatalog[r.toCode]!!
    Glass(Modifier.padding(vertical = 5.dp).fillMaxWidth().clip(GlassShapes.tile).clickable(onClick = onClick), shape = GlassShapes.tile, refraction = 10.dp) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))) {
                thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    r.product?.takeIf { it.isNotBlank() } ?: r.contextText.substringBefore(" · ").ifBlank { "Scanned price" },
                    style = GlintType.heading, color = GlintColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text("${MoneyFormat.format(r.amount, from)}  →  ${MoneyFormat.format(r.converted, to)}", style = GlintType.label, color = GlintColors.TextDim)
                Text(relativeTime(r.createdAt), style = GlintType.label, color = GlintColors.TextFaint)
            }
            if (r.verdict != null) Pill(verdictWord(r.verdict).trimEnd('.').uppercase(), GlintColors.verdict(r.verdict))
        }
    }
}
