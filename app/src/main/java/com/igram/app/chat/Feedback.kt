package com.igram.app.chat

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Haptics, in one place.
 *
 * performHapticFeedback() is what this port used before, and it is unreliable: it
 * depends on the view having haptic feedback enabled, on the window having focus and on
 * the OEM not swallowing the constant. A tick that silently does nothing is exactly what
 * "long press gives no feedback" feels like, so the predefined VibrationEffect shapes are
 * used directly, with the old call kept as the fallback.
 */
object Feedback {

    private var vibrator: Vibrator? = null
    private var ready = false

    fun init(context: Context) {
        if (ready) return
        vibrator = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (t: Throwable) {
            Log.w("iGram", "haptics: ${t.message}")
            null
        }
        ready = true
    }

    /** A key press: the caret moving, a tap on a row. */
    fun tick() = buzz(VibrationEffect.EFFECT_TICK, 8L)

    /** A committed action: message sent, reaction added. */
    fun commit() = buzz(VibrationEffect.EFFECT_HEAVY_CLICK, 14L)

    /** Opening a menu. iOS holds a continuous, slightly longer buzz here. */
    fun longPress() = buzz(VibrationEffect.EFFECT_CLICK, 20L)

    private fun buzz(effectId: Int, fallbackMs: Long) {
        val v = vibrator ?: return
        try {
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(effectId))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(fallbackMs)
            }
        } catch (t: Throwable) {
            Log.w("iGram", "vibrate: ${t.message}")
        }
    }
}
