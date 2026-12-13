package com.igram.app.framework

import android.animation.ValueAnimator
import com.igram.app.chat.Curves
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * CASpringAnimation equivalent: analytic damped-spring solver (the same closed form
 * CoreAnimation uses). `valueAt` returns normalized progress 0→1 (with possible
 * overshoot > 1 for under-damped springs), matching the JS/CASpring port in Curves.
 */
class CASpringAnimation(
    var stiffness: Double = 200.0,
    var damping: Double = 20.0,
    var mass: Double = 1.0
) {
    var duration: Double = 0.5

    fun valueAt(tSeconds: Double): Double {
        if (tSeconds <= 0.0) return 0.0
        val w0 = sqrt(stiffness / mass)
        val zeta = damping / (2.0 * sqrt(stiffness * mass))
        return if (zeta < 1.0) {
            val wd = w0 * sqrt(1.0 - zeta * zeta)
            val e = exp(-zeta * w0 * tSeconds)
            1.0 - e * (kotlin.math.cos(wd * tSeconds) + ((zeta * w0) / wd) * kotlin.math.sin(wd * tSeconds))
        } else {
            val e = exp(-w0 * tSeconds)
            1.0 - e * (1.0 + w0 * tSeconds)
        }
    }
}

/** Animates a view's alpha with a curve (UIView.animateWithDuration-lite). */
fun animateAlpha(
    view: UIView,
    toAlpha: Float,
    durationMs: Long,
    curve: (Float) -> Float = Curves::system,
    completion: (() -> Unit)? = null
) {
    val from = view.alpha
    val animator = ValueAnimator.ofFloat(0f, 1f)
    animator.duration = durationMs
    animator.addUpdateListener { anim ->
        val t = anim.animatedValue as Float
        view.alpha = from + (toAlpha - from) * curve(t)
    }
    if (completion != null) {
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                completion()
            }
        })
    }
    animator.start()
}

/** Animates a view's scale about its center (the send-button pop-in). */
fun animateScale(
    view: UIView,
    toScale: Float,
    durationMs: Long,
    fromScale: Float,
    curve: (Float) -> Float = Curves::system,
    completion: (() -> Unit)? = null
) {
    val animator = ValueAnimator.ofFloat(0f, 1f)
    animator.duration = durationMs
    animator.addUpdateListener { anim ->
        val t = anim.animatedValue as Float
        val s = fromScale + (toScale - fromScale) * curve(t)
        view.transform = CGAffineTransform.makeScale(s, s)
    }
    if (completion != null) {
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                completion()
            }
        })
    }
    animator.start()
}
