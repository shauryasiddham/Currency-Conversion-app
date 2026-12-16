package app.glint.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.glint.GlintApp
import app.glint.MainActivity
import app.glint.R
import app.glint.currency.CurrencyCatalog
import app.glint.currency.MoneyFormat
import kotlinx.coroutines.flow.first
import java.text.DateFormat
import java.util.Date

/** Home-screen widget: live-ish rate for your currency pair, and one tap straight into the scanner. */
class RateWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = (context.applicationContext as GlintApp).container
        val s = c.settings.settings.first()
        val snap = c.rates.snapshot.value
        val from = CurrencyCatalog[s.scanCurrency]!!
        val to = CurrencyCatalog[s.homeCurrency]!!
        // Show whichever direction gives a readable number: 1 SGD = 65.43 INR, not 1 INR = 0.0153 SGD.
        val r = snap.rate(to.code, from.code) ?: 0.0
        val (base, quote, rate) = if (r >= 1.0) Triple(to, from, r) else Triple(from, to, 1 / r)
        val updated = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(snap.updatedEpochSec * 1000))
        provideContent { Content(base.flag, base.code, quote.flag, MoneyFormat.format(rate, quote), updated) }
    }

    @Composable
    private fun Content(fromFlag: String, fromCode: String, toFlag: String, value: String, updated: String) {
        val white = ColorProvider(Color.White)
        val dim = ColorProvider(Color.White.copy(alpha = 0.62f))
        Box(
            GlanceModifier.fillMaxSize()
                .background(ImageProvider(R.drawable.widget_glass))
                .cornerRadius(28.dp)
                .clickable(actionStartActivity<MainActivity>())
                .padding(16.dp)
        ) {
            Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.Vertical.CenterVertically) {
                Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                    Text("$fromFlag 1 $fromCode", style = TextStyle(color = dim, fontSize = 13.sp, fontWeight = FontWeight.Medium))
                    Spacer(GlanceModifier.width(6.dp))
                    Text("→ $toFlag", style = TextStyle(color = dim, fontSize = 13.sp))
                }
                Spacer(GlanceModifier.height(4.dp))
                Text(value, style = TextStyle(color = white, fontSize = 30.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.height(10.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
                    Text("Updated $updated", style = TextStyle(color = dim, fontSize = 11.sp), modifier = GlanceModifier.defaultWeight())
                    Box(
                        GlanceModifier.size(width = 74.dp, height = 30.dp)
                            .background(ImageProvider(R.drawable.widget_pill))
                            .cornerRadius(15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("◉ Scan", style = TextStyle(color = white, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    }
                }
            }
        }
    }

    companion object {
        suspend fun refreshAll(context: Context) {
            if (GlanceAppWidgetManager(context).getGlanceIds(RateWidget::class.java).isNotEmpty()) {
                RateWidget().updateAll(context)
            }
        }
    }
}

class RateWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RateWidget()
}
