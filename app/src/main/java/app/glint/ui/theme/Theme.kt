package app.glint.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.glint.R

object GlintColors {
    val Ink = Color(0xFF07080C)
    val Ink2 = Color(0xFF0E1018)
    val Text = Color(0xFFF7F8FC)
    val TextDim = Color(0xFFF7F8FC).copy(alpha = 0.62f)
    val TextFaint = Color(0xFFF7F8FC).copy(alpha = 0.38f)
    val Hairline = Color.White.copy(alpha = 0.14f)

    val Cyan = Color(0xFF67E8F9)
    val Violet = Color(0xFFA78BFA)
    val Pink = Color(0xFFF472B6)
    val Amber = Color(0xFFFCD34D)

    val Steal = Color(0xFF34D399)
    val Good = Color(0xFF86EFAC)
    val Fair = Color(0xFFFCD34D)
    val Pricey = Color(0xFFFB923C)
    val Ripoff = Color(0xFFFB7185)
    val Unsure = Color(0xFFA5B4CB)

    val aurora = Brush.linearGradient(listOf(Cyan, Violet, Pink))
    val auroraColors = listOf(Cyan, Violet, Pink)

    fun verdict(v: String?): Color = when (v) {
        "steal" -> Steal; "good" -> Good; "fair" -> Fair
        "pricey" -> Pricey; "ripoff" -> Ripoff; else -> Unsure
    }
}

val InterTight = FontFamily(
    Font(R.font.inter_tight_light, FontWeight.Light),
    Font(R.font.inter_tight_regular, FontWeight.Normal),
    Font(R.font.inter_tight_medium, FontWeight.Medium),
    Font(R.font.inter_tight_semibold, FontWeight.SemiBold),
    Font(R.font.inter_tight_bold, FontWeight.Bold),
)
val InstrumentSerif = FontFamily(
    Font(R.font.instrument_serif_regular, FontWeight.Normal),
    Font(R.font.instrument_serif_italic, FontWeight.Normal, FontStyle.Italic),
)

object GlintType {
    /** Huge converted amount. Tabular figures so digits don't jiggle while animating. */
    val hero = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Light, fontSize = 58.sp, letterSpacing = (-0.03).em, fontFeatureSettings = "tnum")
    val big = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Light, fontSize = 40.sp, letterSpacing = (-0.02).em, fontFeatureSettings = "tnum")
    val display = TextStyle(fontFamily = InstrumentSerif, fontStyle = FontStyle.Italic, fontSize = 44.sp, letterSpacing = (-0.01).em, lineHeight = 46.sp)
    val title = TextStyle(fontFamily = InstrumentSerif, fontSize = 30.sp, lineHeight = 34.sp)
    val heading = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, letterSpacing = (-0.01).em)
    val body = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val label = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.01.em, fontFeatureSettings = "tnum")
    val caps = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.14.em)
    val pill = TextStyle(fontFamily = InterTight, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, letterSpacing = (-0.01).em, fontFeatureSettings = "tnum")
}

@Composable
fun GlintTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = GlintColors.Violet,
        onPrimary = Color.Black,
        secondary = GlintColors.Cyan,
        background = GlintColors.Ink,
        surface = GlintColors.Ink2,
        onSurface = GlintColors.Text,
        onBackground = GlintColors.Text,
        surfaceContainerHigh = Color(0xFF171A26),
        outline = GlintColors.Hairline,
    )
    val base = Typography()
    val typography = Typography(
        bodyLarge = base.bodyLarge.copy(fontFamily = InterTight),
        bodyMedium = base.bodyMedium.copy(fontFamily = InterTight),
        labelLarge = base.labelLarge.copy(fontFamily = InterTight),
        titleMedium = base.titleMedium.copy(fontFamily = InterTight),
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
