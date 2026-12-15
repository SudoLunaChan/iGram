package com.igram.app.chat

import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.igram.app.framework.CGAffineTransform
import com.igram.app.framework.UIView

/**
 * UIKit animations are springs, not curves: a bubble that lifts under a long press
 * overshoots a little and settles, and a reacted bubble pops. Interpolating a scale with a
 * bezier (what this port did) gets the timing right but never that last 3%.
 *
 * Springs animate a float; the value is written back into the framework's own transform so
 * it works with the dp-space drawing (View.scaleX is not read by UIView).
 */
object Springs {

    /** The bubble lifting under a finger (iOS holds it at ~1.02 with almost no bounce). */
    fun lift(view: UIView, to: Float, damping: Float = 0.82f, stiffness: Float = 520f) {
        run(view, from = currentScale(view), to = to, damping = damping, stiffness = stiffness)
    }

    /** A short pop: starts under 1 and overshoots back up. */
    fun pop(view: UIView, from: Float = 0.94f, to: Float = 1f, damping: Float = 0.45f) {
        run(view, from = from, to = to, damping = damping, stiffness = 900f)
    }

    private fun currentScale(view: UIView): Float =
        view.transform.a.takeIf { it > 0.01f } ?: 1f

    private fun run(view: UIView, from: Float, to: Float, damping: Float, stiffness: Float) {
        view.transform = CGAffineTransform.makeScale(from, from)
        val holder = FloatValueHolder(from)
        val force = SpringForce(to)
        force.setDampingRatio(damping)
        force.setStiffness(stiffness)

        val animation = SpringAnimation(holder)
        animation.setSpring(force)
        animation.addUpdateListener { _, value, _ ->
            view.transform = CGAffineTransform.makeScale(value, value)
        }
        // The frame callback holds the animation alive until it settles; no reference needed.
        animation.start()
    }
}
