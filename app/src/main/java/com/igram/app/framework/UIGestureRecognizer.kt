package com.igram.app.framework

import android.os.SystemClock
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.hypot

enum class UIGestureRecognizerState { POSSIBLE, BEGAN, CHANGED, ENDED, CANCELLED, FAILED }

/**
 * UIGestureRecognizer equivalent. Targets are ObjCObjects; actions are selector
 * strings — firing sends performSelector(action, recognizer), as in UIKit.
 * handleTouch receives events in the attached view's local coordinates (px);
 * returns true when the recognizer claims the event.
 */
open class UIGestureRecognizer {

    var state: UIGestureRecognizerState = UIGestureRecognizerState.POSSIBLE
        protected set

    var isEnabled: Boolean = true

    internal var attachedView: UIView? = null

    private val targets = mutableListOf<Pair<ObjCObject, String>>()

    fun addTarget(target: ObjCObject, action: String) {
        targets.add(target to action)
    }

    fun removeTarget(target: ObjCObject, action: String) {
        targets.removeAll { it.first === target && it.second == action }
    }

    internal fun attachToView(view: UIView) {
        attachedView = view
        view.internalRecognizers.add(this)
    }

    /** Sends action selectors to all targets (internal: UIScrollView mirrors state here). */
    internal fun fireActions() {
        for ((target, action) in targets) {
            if (target.respondsToSelector(action)) {
                target.performSelector(action, this)
            }
        }
    }

    protected fun setState(newState: UIGestureRecognizerState, fire: Boolean) {
        state = newState
        if (fire) fireActions()
    }

    protected val density: Float get() = attachedView?.densityFx ?: 1f

    /** Latest touch point in the attached view, dp. */
    var currentPoint: CGPoint = CGPoint.zero
        protected set

    open fun locationInView(view: UIView?): CGPoint = currentPoint

    open fun handleTouch(ev: MotionEvent): Boolean = false

    protected fun evPointDp(ev: MotionEvent): CGPoint =
        CGPoint(ev.x / density, ev.y / density)

    protected fun resetState() {
        state = UIGestureRecognizerState.POSSIBLE
    }
}

class UITapGestureRecognizer : UIGestureRecognizer() {

    var numberOfTapsRequired: Int = 1

    private var downTimeMs = 0L
    private var downPoint = CGPoint.zero
    private var tapCount = 0
    private var lastTapEndMs = 0L

    private val resetRunnable = Runnable {
        tapCount = 0
        resetState()
    }

    override fun handleTouch(ev: MotionEvent): Boolean {
        if (!isEnabled) return false
        val p = evPointDp(ev)
        currentPoint = p
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val view = attachedView
                view?.removeCallbacks(resetRunnable)
                downTimeMs = SystemClock.uptimeMillis()
                downPoint = p
                if (tapCount > 0 && downTimeMs - lastTapEndMs > 350L) tapCount = 0
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(p.x - downPoint.x, p.y - downPoint.y) > 12f) {
                    tapCount = 0
                    resetState()
                }
            }
            MotionEvent.ACTION_UP -> {
                val dt = SystemClock.uptimeMillis() - downTimeMs
                if (dt < 350L && hypot(p.x - downPoint.x, p.y - downPoint.y) <= 12f) {
                    tapCount += 1
                    lastTapEndMs = SystemClock.uptimeMillis()
                    if (tapCount >= numberOfTapsRequired) {
                        tapCount = 0
                        setState(UIGestureRecognizerState.ENDED, fire = true)
                        resetState()
                    } else {
                        attachedView?.postDelayed(resetRunnable, 350L)
                    }
                } else {
                    tapCount = 0
                    resetState()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                tapCount = 0
                resetState()
            }
        }
        return false // taps never claim the event stream (scroll must keep working)
    }
}

class UILongPressGestureRecognizer : UIGestureRecognizer() {

    var minimumPressDurationSec: Double = 0.5
    var allowableMovementDp: Float = 10f

    private var downPoint = CGPoint.zero
    private var claimed = false

    private val fireRunnable = Runnable {
        if (state == UIGestureRecognizerState.POSSIBLE) {
            claimed = true
            setState(UIGestureRecognizerState.BEGAN, fire = true)
        }
    }

    override fun handleTouch(ev: MotionEvent): Boolean {
        if (!isEnabled) return false
        val p = evPointDp(ev)
        currentPoint = p
        val view = attachedView
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downPoint = p
                claimed = false
                resetState()
                view?.postDelayed(fireRunnable, (minimumPressDurationSec * 1000).toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val dist = hypot(p.x - downPoint.x, p.y - downPoint.y)
                if (state == UIGestureRecognizerState.POSSIBLE && dist > allowableMovementDp) {
                    view?.removeCallbacks(fireRunnable)
                    setState(UIGestureRecognizerState.FAILED, fire = false)
                    resetState()
                    return false
                }
                if (state == UIGestureRecognizerState.BEGAN || state == UIGestureRecognizerState.CHANGED) {
                    setState(UIGestureRecognizerState.CHANGED, fire = false)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                view?.removeCallbacks(fireRunnable)
                val wasClaimed = claimed
                if (state == UIGestureRecognizerState.BEGAN || state == UIGestureRecognizerState.CHANGED) {
                    setState(UIGestureRecognizerState.ENDED, fire = true)
                }
                claimed = false
                resetState()
                return wasClaimed
            }
        }
        return claimed
    }
}

/**
 * UIPanGestureRecognizer equivalent. With [claimHorizontalOnly] the recognizer claims
 * the stream only for horizontal-dominant pans (used for swipe-to-reply, so vertical
 * pans fall through to the scroll view — Telegram arbitrates the same way).
 */
class UIPanGestureRecognizer : UIGestureRecognizer() {

    var claimHorizontalOnly: Boolean = false
    var minimumMovementDp: Float = 7f

    private var initialPoint = CGPoint.zero
    private var lastPoint = CGPoint.zero
    private var lastTimeMs = 0L
    private var velocity = CGPoint.zero

    var translation: CGPoint = CGPoint.zero
        private set

    override fun handleTouch(ev: MotionEvent): Boolean {
        if (!isEnabled) return false
        val p = evPointDp(ev)
        currentPoint = p
        val now = ev.eventTime
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                initialPoint = p
                lastPoint = p
                lastTimeMs = now
                translation = CGPoint.zero
                velocity = CGPoint.zero
                resetState()
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                translation = CGPoint(p.x - initialPoint.x, p.y - initialPoint.y)
                val dt = maxOf(now - lastTimeMs, 1L).toFloat()
                val instVx = (p.x - lastPoint.x) / dt * 1000f
                val instVy = (p.y - lastPoint.y) / dt * 1000f
                if (lastTimeMs != 0L) {
                    velocity = CGPoint(
                        velocity.x * 0.72f + instVx * 0.28f,
                        velocity.y * 0.72f + instVy * 0.28f
                    )
                }
                lastPoint = p
                lastTimeMs = now
                val dx = translation.x
                val dy = translation.y
                if (claimHorizontalOnly) {
                    if (state == UIGestureRecognizerState.POSSIBLE) {
                        if (abs(dx) > minimumMovementDp && abs(dx) > abs(dy) * 1.25f) {
                            setState(UIGestureRecognizerState.BEGAN, fire = true)
                            return true
                        }
                        if (abs(dy) > 8f) {
                            setState(UIGestureRecognizerState.FAILED, fire = false)
                            resetState()
                        }
                        return false
                    }
                    setState(UIGestureRecognizerState.CHANGED, fire = true)
                    return true
                }
                if (state == UIGestureRecognizerState.POSSIBLE) {
                    if (hypot(dx, dy) > minimumMovementDp) {
                        setState(UIGestureRecognizerState.BEGAN, fire = true)
                        return true
                    }
                    return false
                }
                setState(UIGestureRecognizerState.CHANGED, fire = true)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasActive = state == UIGestureRecognizerState.BEGAN ||
                    state == UIGestureRecognizerState.CHANGED
                if (wasActive) {
                    setState(UIGestureRecognizerState.ENDED, fire = true)
                }
                val claimedNow = wasActive
                resetState()
                translation = CGPoint.zero
                velocity = CGPoint.zero
                return claimedNow
            }
        }
        return false
    }

    override fun locationInView(view: UIView?): CGPoint {
        return if (view == null || view === attachedView) currentPoint else currentPoint
    }

    fun velocityInView(view: UIView?): CGPoint = velocity
    fun setTranslation(zero: CGPoint) {
        initialPoint = currentPoint
        translation = CGPoint.zero
    }
}
