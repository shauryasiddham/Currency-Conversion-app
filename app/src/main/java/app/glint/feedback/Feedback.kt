package app.glint.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.glint.R

/**
 * Haptics + sound design. Uses rich haptic "primitives" (crisp ticks, rising swells) on phones
 * whose vibration motor supports them, and falls back to simple predefined effects otherwise.
 */
class Feedback(context: Context) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    private val pool = SoundPool.Builder()
        .setMaxStreams(3)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build()
    private val lockSound = pool.load(context, R.raw.glint_lock, 1)
    private val captureSound = pool.load(context, R.raw.glint_capture, 1)
    private val verdictSound = pool.load(context, R.raw.glint_verdict, 1)

    var hapticsEnabled = true
    var soundsEnabled = true

    @android.annotation.SuppressLint("WrongConstant") // values are always VibrationEffect.Composition primitives
    private fun supports(vararg p: Int) =
        vibrator?.hasVibrator() == true && vibrator.areAllPrimitivesSupported(*p)

    private fun play(id: Int, volume: Float) { if (soundsEnabled) pool.play(id, volume, volume, 1, 0, 1f) }

    /** A price just locked on in the viewfinder. */
    fun lock() {
        if (hapticsEnabled) {
            if (supports(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                vibrator!!.vibrate(VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f).compose())
            } else vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
        play(lockSound, 0.35f)
    }

    /** The user froze the frame on a price. */
    fun capture() {
        if (hapticsEnabled) {
            if (supports(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                vibrator!!.vibrate(VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.8f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.4f, 40)
                    .compose())
            } else vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        }
        play(captureSound, 0.5f)
    }

    /** The AI has delivered its verdict. Good deals get a rising swell, bad ones a soft thud. */
    fun verdict(positive: Boolean) {
        if (hapticsEnabled) {
            val p = if (positive) VibrationEffect.Composition.PRIMITIVE_QUICK_RISE else VibrationEffect.Composition.PRIMITIVE_THUD
            if (supports(p, VibrationEffect.Composition.PRIMITIVE_TICK)) {
                vibrator!!.vibrate(VibrationEffect.startComposition()
                    .addPrimitive(p, 0.7f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f, 60)
                    .compose())
            } else vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK))
        }
        play(verdictSound, 0.45f)
    }

    /** Light tick for UI toggles and chips. */
    fun tap() {
        if (!hapticsEnabled) return
        if (supports(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
            vibrator!!.vibrate(VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.6f).compose())
        } else vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }
}
