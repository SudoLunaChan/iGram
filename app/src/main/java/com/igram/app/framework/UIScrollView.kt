package com.igram.app.framework

import android.content.Context
import android.view.Choreographer
import android.view.MotionEvent
import com.igram.app.chat.Deceleration
import com.igram.app.chat.ReleaseDecision
import com.igram.app.chat.RubberBand
import kotlin.math.abs

/**
 * UIScrollView equivalent for vertical scrolling, using the same mathematics as
 * UIScrollView itself (the physics here is the port in Physics.kt — the very code
 * Telegram-iOS reverse-engineers through swizzled private methods).
 *
 * Coordinates are UIScrollView-native: contentOffset.y == 0 at the TOP of the content,
 * growing downward. Bounce/rubber-band at both edges; deceleration rate 0.998/ms.
 *
 * Gesture arbitration (lite): dispatchTouchEvent first offers the event to the hit
 * subview's gesture recognizers. If one claims it (e.g. a horizontal pan for
 * swipe-to-reply, or a long-press), the scroll drag is cancelled and the event is
 * consumed; otherwise the event proceeds through normal Android dispatch, and this
 * scroll view receives it in handleTouchEvent when children don't consume it.
 */
open class UIScrollView(context: Context) : UIView(context) {

    var contentSize: CGSize = CGSize.zero
        set(value) {
            field = value
            clampOffsetToBounds()
            syncContentFrame()
        }

    private var _contentOffset: CGPoint = CGPoint.zero

    var contentOffset: CGPoint
        get() = _contentOffset
        set(value) {
            setOffsetInternal(
                CGPoint(
                    value.x.coerceIn(0f, maxOffsetX()),
                    value.y.coerceIn(0f, maxOffsetY())
                )
            )
        }

    var bounces: Boolean = true
    var decelerationRate: Float = 0.998f

    /** ObjC-style delegate: receives "scrollViewDidScroll:" via performSelector. */
    var delegate: ObjCObject? = null

    val contentView: UIView = UIView(context)

    /** Mirrors UIKit: the scroll view's own pan recognizer (targets fire on drag). */
    val panGestureRecognizer: UIPanGestureRecognizer = UIPanGestureRecognizer()

    private val decision = ReleaseDecision()
    private var deceleration: Deceleration? = null

    private var dragging = false
    private var dragStartOffsetY = 0f
    private var downPoint = CGPoint.zero

    // programmatic offset animation (setContentOffset:animated:)
    private var offsetAnimActive = false
    private var animFromY = 0f
    private var animToY = 0f
    private var animStartMs = 0L
    private var animDurMs = 0L

    init {
        addSubview(contentView)
        panGestureRecognizer.attachToView(this)
    }

    fun maxOffsetX(): Float = maxOf(0f, contentSize.width - boundsSize.width)
    fun maxOffsetY(): Float = maxOf(0f, contentSize.height - boundsSize.height)

    fun setContentOffsetAnimated(offset: CGPoint) {
        val target = offset.y.coerceIn(0f, maxOffsetY())
        val dist = abs(target - _contentOffset.y)
        if (dist < 0.5f) {
            contentOffset = offset
            return
        }
        settleInternal()
        animFromY = _contentOffset.y
        animToY = target
        animStartMs = android.os.SystemClock.uptimeMillis()
        animDurMs = ((0.3f + dist * 0.00055f).coerceAtMost(0.62f) * 1000f).toLong().coerceAtLeast(1L)
        offsetAnimActive = true
        ensureLoop()
    }

    fun scrollToBottomAnimated() {
        setContentOffsetAnimated(CGPoint(0f, maxOffsetY()))
    }

    private fun clampOffsetToBounds() {
        _contentOffset = CGPoint(
            _contentOffset.x.coerceIn(0f, maxOffsetX()),
            _contentOffset.y.coerceIn(0f, maxOffsetY())
        )
    }

    private fun syncContentFrame() {
        contentView.frame = CGRect(-_contentOffset.x, -_contentOffset.y, contentSize.width, contentSize.height)
        contentView.applyOwnFrame()
    }

    private fun setOffsetInternal(p: CGPoint) {
        if (p.x == _contentOffset.x && p.y == _contentOffset.y) return
        _contentOffset = p
        syncContentFrame()
        val d = delegate
        if (d != null && d.respondsToSelector("scrollViewDidScroll:")) {
            d.performSelector("scrollViewDidScroll:", this)
        }
    }

    private fun settleInternal() {
        deceleration = null
        offsetAnimActive = false
    }

    // ------------------------------------------------------------------ touch arbitration
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            settleInternal()
            dragging = false
        }
        val hit = hitViewForEvent(ev)
        if (hit != null && hit !== this && hit !== contentView) {
            // UIKit semantics: recognizers on the hit view AND its ancestors receive the touch.
            var claimed = false
            var ancestor: UIView? = hit
            while (ancestor != null && ancestor !== this && ancestor !== contentView) {
                if (ancestor.internalRecognizers.isNotEmpty()) {
                    val local = MotionEvent.obtain(ev)
                    val originPx = accumulatedOriginPx(ancestor)
                    local.offsetLocation(-originPx.first, -originPx.second)
                    for (r in ancestor.internalRecognizers.toList()) {
                        if (r.handleTouch(local)) claimed = true
                    }
                    local.recycle()
                }
                ancestor = ancestor.superview
            }
            if (claimed) {
                if (dragging) {
                    // swipe/long-press won: cancel the scroll drag (Telegram does the same)
                    setOffsetInternal(CGPoint(_contentOffset.x, dragStartOffsetY))
                    settleInternal()
                    dragging = false
                }
                return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun hitViewForEvent(ev: MotionEvent): UIView? {
        val px = ev.x / densityFx
        val py = ev.y / densityFx
        val inContent = CGPoint(px + _contentOffset.x, py + _contentOffset.y)
        if (!contentView.pointInside(inContent)) return null
        return contentView.deepestViewAt(inContent)
    }

    private fun accumulatedOriginPx(view: UIView): Pair<Float, Float> {
        var ox = 0f
        var oy = 0f
        var v: UIView? = view
        while (v != null && v !== this) {
            ox += v.frame.x
            oy += v.frame.y
            v = v.superview
        }
        return Pair(ox * densityFx, oy * densityFx)
    }

    override fun handleTouchEvent(ev: MotionEvent): Boolean {
        val p = CGPoint(ev.x / densityFx, ev.y / densityFx)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                settleInternal()
                downPoint = p
                dragStartOffsetY = _contentOffset.y
                decision.beginGesture()
                decision.beginTouchTracking(ev.eventTime / 1000f)
                dragging = true
                panGestureRecognizer.handleTouch(ev)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                panGestureRecognizer.handleTouch(ev)
                val vy = panGestureRecognizer.velocityInView(null).y
                val translationY = p.y - downPoint.y
                decision.note(vy, translationY)
                val proposed = dragStartOffsetY - translationY
                val newY = if (bounces) {
                    RubberBand.offset(proposed, 0f, maxOffsetY(), boundsSize.height)
                } else {
                    proposed.coerceIn(0f, maxOffsetY())
                }
                setOffsetInternal(CGPoint(_contentOffset.x, newY))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val vy = panGestureRecognizer.velocityInView(null).y
                panGestureRecognizer.handleTouch(ev)
                dragging = false
                if (ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    settleInternal()
                    return true
                }
                val released = decision.release(vy, ev.eventTime / 1000f)
                val outside = _contentOffset.y < 0f || _contentOffset.y > maxOffsetY()
                if (!released.decelerate && !outside) {
                    settleInternal()
                } else {
                    // UIScrollView coordinates: released.velocity already has the right sign.
                    deceleration = Deceleration(
                        _contentOffset.y,
                        if (released.decelerate) released.velocity else 0f,
                        0f,
                        maxOffsetY(),
                        decelerationRate,
                        released.vScale
                    )
                    ensureLoop()
                }
                return true
            }
        }
        return false
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        syncContentFrame()
    }

    // ------------------------------------------------------------------ animation loop
    private var loopRunning = false
    private var lastFrameMs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val nowMs = frameTimeNanos / 1_000_000L
            val dt = if (lastFrameMs == 0L) 16f else (nowMs - lastFrameMs).toFloat().coerceIn(0f, 64f)
            lastFrameMs = nowMs
            var active = false

            val dec = deceleration
            if (dec != null) {
                val r = dec.step(dt)
                setOffsetInternal(CGPoint(_contentOffset.x, dec.offset))
                active = !r.settled
                if (r.settled) {
                    deceleration = null
                    decision.resetStreakAfterDeceleration()
                }
            }
            if (offsetAnimActive) {
                val p = ((nowMs - animStartMs).toFloat() / maxOf(animDurMs, 1L).toFloat()).coerceIn(0f, 1f)
                val y = animFromY + (animToY - animFromY) * com.igram.app.chat.Curves.system(p)
                setOffsetInternal(CGPoint(_contentOffset.x, y))
                active = p < 1f
                if (p >= 1f) offsetAnimActive = false
            }

            if (active) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                loopRunning = false
                lastFrameMs = 0L
            }
        }
    }

    private fun ensureLoop() {
        if (!loopRunning) {
            loopRunning = true
            lastFrameMs = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }
}
