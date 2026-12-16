package app.glint.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.glint.ai.Verdict
import app.glint.currency.RatesSnapshot
import app.glint.data.ScanRecord
import app.glint.scan.Box as PBox
import app.glint.scan.TrackedPrice
import app.glint.settings.AiBackend
import app.glint.settings.Settings
import app.glint.ui.glass.AuroraBackground
import app.glint.ui.glass.Glass
import app.glint.ui.glass.LocalBackdrop
import app.glint.ui.history.HistoryRow
import app.glint.ui.onboarding.OnboardingScreen
import app.glint.ui.result.ConversionCard
import app.glint.ui.result.NeedsModel
import app.glint.ui.result.PhotoCard
import app.glint.ui.result.Thinking
import app.glint.ui.result.VerdictView
import app.glint.ui.scan.FocusOutlines
import app.glint.ui.scan.HeroCard
import app.glint.ui.scan.PriceTag
import app.glint.ui.scan.TopBar
import app.glint.ui.theme.GlintColors
import app.glint.ui.theme.GlintTheme
import app.glint.ui.theme.GlintType
import com.github.takahirom.roborazzi.captureRoboImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders real screens to PNG (build/outputs/roborazzi) so the design can be reviewed without a phone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val scene by lazy {
        BitmapFactory.decodeStream(javaClass.classLoader!!.getResourceAsStream("scene.jpg"))
    }
    private val settings = Settings("SGD", "INR", true, true, true, false, AiBackend.AUTO, true, false, true)
    private val rates = RatesSnapshot("USD", System.currentTimeMillis() / 1000 - 7200, "test", mapOf("USD" to 1.0, "SGD" to 1.29, "INR" to 84.6))
    private val priceBox = PBox(400f, 1317f, 805f, 1439f)
    private val price = TrackedPrice(1, 1299.0, "INR", priceBox, 0.95f, "₹1,299", "boAt Airdopes 141 TWS", true, true)
    private val record = ScanRecord(
        id = 1, createdAt = System.currentTimeMillis() - 60_000, amount = 1299.0, fromCode = "INR", toCode = "SGD",
        converted = 1299.0 * 1.29 / 84.6, rate = 1.29 / 84.6, imagePath = null, contextText = "boAt Airdopes 141 TWS",
        product = "boAt Airdopes 141 TWS earbuds", verdict = "fair", score = 58,
    )
    private val verdict = Verdict(
        product = "boAt Airdopes 141 TWS earbuds", category = "Electronics · Audio", verdict = "fair", score = 58,
        typicalLow = 999.0, typicalHigh = 1499.0, confidence = "medium",
        reasoning = "This is boAt's popular budget earbud line. The MRP is ₹1,299, but they're routinely discounted to around ₹1,000–1,100 online and in big electronics chains.",
        tip = "Fine to buy here, but ask for ₹1,099 — that's the usual sale price.",
    )

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { GlintTheme { content() } }
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    @Test fun scan() = shoot("1_scan") {
        val backdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Image(scene.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.22f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))))
            }
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                FocusOutlines(listOf(price))
                PriceTag(price, settings, rates) {}
                Column(Modifier.fillMaxSize().padding(top = 28.dp, bottom = 16.dp)) {
                    TopBar("INR", "SGD", {}, {}, {}, {}, {})
                    Spacer(Modifier.weight(1f))
                    HeroCard(price, settings, rates, false, {}, {})
                }
            }
        }
    }

    @Test fun scanEmpty() = shoot("2_scan_empty") {
        val backdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Image(scene.asImageBitmap(), null, Modifier.fillMaxSize().blur(6.dp), contentScale = ContentScale.Crop)
            }
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                Column(Modifier.fillMaxSize().padding(top = 28.dp, bottom = 16.dp)) {
                    TopBar("INR", "SGD", {}, {}, {}, {}, {})
                    Spacer(Modifier.weight(1f))
                    HeroCard(null, settings, rates, false, {}, {})
                }
            }
        }
    }

    @Composable
    private fun ResultFrame(content: @Composable () -> Unit) {
        val backdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize().background(GlintColors.Ink)) {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Image(scene.asImageBitmap(), null, Modifier.fillMaxSize().blur(36.dp), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.7f)))))
            }
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 36.dp)) {
                    content()
                }
            }
        }
    }

    @Composable
    private fun AiGlass(content: @Composable () -> Unit) = Glass(Modifier.fillMaxWidth(), tint = Color.White.copy(alpha = 0.08f)) {
        Column(Modifier.padding(22.dp)) {
            Text("IS IT WORTH IT?", style = GlintType.caps, color = GlintColors.TextFaint)
            Spacer(Modifier.height(14.dp))
            content()
        }
    }

    @Test fun result() = shoot("3_result_verdict") {
        ResultFrame {
            PhotoCard(scene, priceBox)
            Spacer(Modifier.height(12.dp))
            ConversionCard(record)
            Spacer(Modifier.height(12.dp))
            AiGlass { VerdictView(verdict, "Gemma 4 · on-device · GPU · 6.4s", record) }
        }
    }

    @Test fun thinking() = shoot("4_result_thinking") {
        ResultFrame {
            PhotoCard(scene, priceBox)
            Spacer(Modifier.height(12.dp))
            ConversionCard(record)
            Spacer(Modifier.height(12.dp))
            AiGlass { Thinking("Writing its verdict…", "boAt Airdopes 141 TWS", "This is boAt's popular budget earbud line. The MRP is ₹1,299, but") }
            Spacer(Modifier.height(12.dp))
            AiGlass { NeedsModel {} }
        }
    }

    @Test fun onboarding() = shoot("5_onboarding") { OnboardingScreen({}, {}) }

    @Test fun history() = shoot("6_history_rows") {
        val backdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { AuroraBackground(intensity = 0.8f) }
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                Column(Modifier.padding(16.dp, 60.dp)) {
                    Text("History", style = GlintType.title, color = GlintColors.Text)
                    Spacer(Modifier.height(12.dp))
                    HistoryRow(record) {}
                    HistoryRow(record.copy(id = 2, product = "Masala chai, 1 cup", amount = 30.0, converted = 0.46, verdict = "steal")) {}
                    HistoryRow(record.copy(id = 3, product = "Taj Mahal entry ticket", amount = 1100.0, converted = 16.77, verdict = "pricey")) {}
                    HistoryRow(record.copy(id = 4, product = null, verdict = null, contextText = "Fresh lime soda")) {}
                }
            }
        }
    }
}
