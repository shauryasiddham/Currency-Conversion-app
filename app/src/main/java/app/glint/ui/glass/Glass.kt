package app.glint.ui.glass

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import app.glint.ui.theme.GlintColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import kotlin.math.cos
import kotlin.math.sin

/** Whatever is behind the glass on the current screen (camera feed, frozen photo, or aurora). */
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Real refraction needs Android 13 (AGSL shaders); blur needs Android 12. Your Reno 13 Pro has both. */
private val supportsLens = Build.VERSION.SDK_INT >= 33
private val supportsBlur = Build.VERSION.SDK_INT >= 31

object GlassShapes {
    val capsule: Shape = Capsule()
    fun rounded(r: Dp): Shape = RoundedRectangle(r)
    val card: Shape = RoundedRectangle(32.dp)
    val tile: Shape = RoundedRectangle(22.dp)
}

/**
 * A pane of liquid glass: it blurs, saturates and *refracts* the content behind it at its
 * edges (like Apple's Liquid Glass), with a specular rim highlight. Degrades to frosted
 * translucency on older Android versions.
 */
@Composable
fun Glass(
    modifier: Modifier = Modifier,
    shape: Shape = GlassShapes.card,
    tint: Color = Color.White.copy(alpha = 0.07f),
    blur: Dp = 14.dp,
    refraction: Dp = 18.dp,
    depth: Boolean = true,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val backdrop = LocalBackdrop.current
    val glassModifier = if (backdrop != null && supportsBlur) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(blur.toPx())
                if (supportsLens && refraction > 0.dp) lens(refraction.toPx(), refraction.toPx() * 1.8f, depthEffect = depth)
            },
            onDrawSurface = { drawRect(tint) },
        )
    } else {
        Modifier.clip(shape).background(Color(0xFF1A1D2B).copy(alpha = 0.86f)).border(1.dp, GlintColors.Hairline, shape)
    }
    Box(modifier.then(glassModifier), contentAlignment = contentAlignment, content = content)
}

/** A glass button that squishes on press. */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = GlassShapes.capsule,
    tint: Color = Color.White.copy(alpha = 0.08f),
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    Glass(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = shape,
        tint = if (pressed) tint.copy(alpha = tint.alpha + 0.08f) else tint,
        refraction = 12.dp,
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun GlassCircleButton(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp, content: @Composable BoxScope.() -> Unit) =
    GlassButton(onClick, modifier.size(size), shape = GlassShapes.capsule, content = content)

/**
 * Slowly drifting aurora blobs on near-black. Used behind non-camera screens so the
 * glass has something beautiful to refract.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, intensity: Float = 1f) {
    val t = rememberInfiniteTransition(label = "aurora")
    val phase by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(28_000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Canvas(modifier.fillMaxSize().background(GlintColors.Ink)) {
        val w = size.width; val h = size.height
        fun blob(cx: Float, cy: Float, r: Float, c: Color, a: Float) = drawCircle(
            Brush.radialGradient(listOf(c.copy(alpha = a * intensity), c.copy(alpha = 0f)), center = Offset(cx, cy), radius = r),
            radius = r, center = Offset(cx, cy),
        )
        blob(w * (0.25f + 0.12f * cos(phase)), h * (0.22f + 0.06f * sin(phase * 2)), w * 0.85f, GlintColors.Violet, 0.42f)
        blob(w * (0.85f + 0.1f * sin(phase)), h * (0.45f + 0.08f * cos(phase)), w * 0.75f, GlintColors.Cyan, 0.30f)
        blob(w * (0.35f + 0.15f * sin(phase + 1.3f)), h * (0.82f + 0.05f * cos(phase * 1.5f)), w * 0.9f, GlintColors.Pink, 0.30f)
        blob(w * (0.7f + 0.1f * cos(phase + 2f)), h * (0.1f + 0.05f * sin(phase)), w * 0.5f, GlintColors.Amber, 0.12f)
    }
}
