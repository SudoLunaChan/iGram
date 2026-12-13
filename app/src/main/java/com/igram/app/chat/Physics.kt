package com.igram.app.chat

import kotlin.math.abs
import kotlin.math.pow

/**
 * 1:1 port of the UIScrollView physics reverse-engineered in Telegram-iOS:
 *   submodules/TelegramUI/Components/CoreList/CoreListDemo/ScrollPhysics/
 *   (RubberBand.swift, Deceleration.swift, Projection.swift, ReleaseDecision.swift,
 *    ScrollPhysics.swift)
 *
 * Units: offset in dp, velocity in dp/ms, time in ms. Integration is per-ms, so the
 * behaviour is identical at 60/90/120 Hz refresh rates.
 *
 * COORDINATE NOTE: ScrollAxis.offset is 0 at the BOTTOM (newest message) and grows
 * toward older messages — the inverse of UIScrollView's offset. ReleaseDecision speaks
 * UIScrollView coordinates internally; callers negate its velocity (see ChatListView).
 */
object RubberBand {
    const val touchCoefficient: Float = 0.55f
    const val trackpadCoefficient: Float = 0.715f

    fun offset(x: Float, lo: Float, hi0: Float, range: Float, c: Float = touchCoefficient): Float {
        val hi = maxOf(hi0, lo)
        if (abs(range) < 1e-9f) return x
        return when {
            x > hi -> {
                val d = x - hi
                hi + range * (1f - 1f / (1f + (c * d) / range))
            }
            x < lo -> {
                val d = lo - x
                lo - range * (1f - 1f / (1f + (c * d) / range))
            }
            else -> x
        }
    }

    fun inverse(banded: Float, lo: Float, hi0: Float, range: Float, c: Float = touchCoefficient): Float {
        val hi = maxOf(hi0, lo)
        if (abs(range) < 1e-9f || abs(c) < 1e-9f) return banded
        val limit = abs(range) * (1f - 1e-6f)
        return when {
            banded > hi -> {
                val y = minOf(banded - hi, limit)
                hi + (range * y) / (c * (range - y))
            }
            banded < lo -> {
                val y = minOf(lo - banded, limit)
                lo - (range * y) / (c * (range - y))
            }
            else -> banded
        }
    }
}

/** Analytic exponential-decay projection (Projection.swift). */
object Projection {
    fun target(offset: Float, velocity: Float, lnRate: Float, vScale: Float = 1f, floor: Float = 0.01f): Float {
        if (abs(velocity) <= floor) return offset
        if (abs(lnRate) < 1e-9f) return offset
        val signed = (abs(velocity) - floor) * (if (velocity >= 0) 1f else -1f)
        return offset - (signed / lnRate) * vScale
    }
}

class Deceleration(
    var offset: Float,
    var velocity: Float,
    private val min: Float,
    private val max: Float,
    private val rate: Float,
    private val vScale: Float
) {
    companion object {
        const val velocityFloor: Float = 0.01f
        const val settleTolerance: Float = 0.5f
        const val bounceLnRate: Float = -0.01005033585350145f // ln(0.99), fixed 0.99/ms spring

        fun decay(dtMs: Float, rate: Float): Float = rate.toDouble().pow(dtMs.toDouble()).toFloat()
    }

    data class StepResult(val settled: Boolean, val endedDeceleration: Boolean)

    fun step(dtMs: Float): StepResult {
        if (!(dtMs > 0f)) {
            val s = settleIfNeeded()
            return StepResult(s, s)
        }
        val hi = maxOf(max, min)
        val lo = min
        if (offset in lo..hi) {
            if (velocity == 0f) {
                val s = settleIfNeeded()
                return StepResult(s, s)
            }
            val decay = decay(dtMs, rate)
            val dx = (velocity * rate * (1f - decay)) / (1f - rate) * vScale
            val proposed = offset + dx
            if (proposed in lo..hi) {
                offset = proposed
                velocity *= decay
                val s = settleIfNeeded()
                return StepResult(s, s)
            }
            val edge = if (proposed > hi) hi else lo
            val frac = (edge - offset) / (proposed - offset)
            val timeToBound = dtMs * frac
            val decayE = decay(timeToBound, rate)
            offset += (velocity * rate * (1f - decayE)) / (1f - rate) * vScale
            velocity *= decayE
            spring(dtMs - timeToBound, edge)
            return StepResult(settleIfNeeded(), true)
        }
        spring(dtMs, if (offset < min) lo else hi)
        return StepResult(settleIfNeeded(), true)
    }

    private fun spring(dtMs: Float, edge: Float) {
        if (!(dtMs > 0f)) return
        val springK = kotlin.math.exp(bounceLnRate * dtMs)
        val decayRem = decay(dtMs, rate)
        offset = edge + springK * (offset - edge)
        offset += (velocity * rate * springK * (1f - decayRem)) / (1f - rate)
        velocity *= decayRem * springK
    }

    private fun settleIfNeeded(): Boolean {
        if (!settled()) return false
        offset = clampFloat(offset, min, maxOf(max, min))
        return true
    }

    fun settled(): Boolean {
        val hi = maxOf(max, min)
        val slow = abs(velocity) < velocityFloor
        if (offset in min..hi) return slow
        val nearEdge =
            abs(offset - min) <= settleTolerance || abs(offset - hi) <= settleTolerance
        return slow && nearEdge
    }
}

/**
 * Decides, at finger-up, whether scrolling stops or decelerates, and with what
 * velocity scale (the "streak" multiplier for repeated fast flicks).
 * Recognizer velocities arrive in dp/second, finger-direction (UIPanGestureRecognizer
 * convention), and are converted by the 0.001 scale inside.
 */
class ReleaseDecision {
    companion object {
        const val decelerateThresholdSquared: Float = 0.0625f // |v| >= 0.25 dp/ms
        const val previousWeight: Float = 0.75f
        const val latestWeight: Float = 0.25f
        const val recognizerVelocityScale: Float = 0.001f
        const val fastFlickThresholdSquared: Float = 0.36f // |v| >= 0.6 dp/ms
        const val streakBreakThresholdSquared: Float = 0.0169f // |v| < 0.13 dp/ms
        const val streakTimeout: Float = 1.0f // seconds
        const val streakDistanceScale: Float = 240f
        const val streakDistanceCap: Float = 0.9f
        const val multiplierCap: Float = 16f
        const val streakGrowthFloor: Int = 3
    }

    data class Release(val decelerate: Boolean, val velocity: Float, val vScale: Float)

    private var latestY: Float = 0f
    private var previousY: Float = 0f
    var streakCount: Int = 0
        private set
    var multiplier: Float = 1f
        private set
    private var startMultiplier: Float = 1f
    private var streakEndTimeSec: Float? = null
    private var lastSignY: Float? = null

    fun beginGesture() {
        latestY = 0f
        previousY = 0f
        lastSignY = null
    }

    fun beginTouchTracking(tSec: Float) {
        previousY = 0f
        val end = streakEndTimeSec
        if (end != null && tSec > end + streakTimeout) {
            streakCount = 0
            multiplier = 1f
        }
        startMultiplier = multiplier
    }

    fun resetStreakAfterDeceleration() {
        streakCount = 0
        multiplier = 1f
    }

    fun note(recognizerVelocityYDpPerSec: Float, translationYDp: Float) {
        previousY = latestY
        latestY = -recognizerVelocityYDpPerSec * recognizerVelocityScale
        if (latestY != 0f) {
            val sign = if (latestY >= 0) 1f else -1f
            val reversed = lastSignY != null && lastSignY != sign
            val mag2 = latestY * latestY
            if (reversed || mag2 < streakBreakThresholdSquared) {
                streakCount = 0
                multiplier = 1f
            }
            lastSignY = sign
        }
        if (streakCount >= streakGrowthFloor) {
            val distance = abs(translationYDp)
            val steps = 1f + (streakCount - streakGrowthFloor) / 2f
            val term = steps * minOf(distance / streakDistanceScale, streakDistanceCap)
            multiplier = minOf(startMultiplier + term, multiplierCap)
        }
    }

    fun release(recognizerVelocityYDpPerSec: Float, tSec: Float): Release {
        if (recognizerVelocityYDpPerSec == 0f) latestY = 0f
        val mag2 = latestY * latestY
        if (mag2 < decelerateThresholdSquared) {
            latestY = 0f
            previousY = 0f
            streakCount = 0
            multiplier = 1f
            return Release(false, 0f, 1f)
        }
        if (mag2 < fastFlickThresholdSquared) {
            streakCount = 0
            multiplier = 1f
        } else {
            streakCount += 1
            streakEndTimeSec = tSec
        }
        if (previousY != 0f) {
            latestY = previousWeight * previousY + latestWeight * latestY
        }
        return Release(true, latestY, multiplier)
    }
}

enum class ScrollPhase { IDLE, DRAGGING, DECELERATING }

class ScrollAxis(
    offset: Float = 0f,
    min: Float = 0f,
    max: Float = 0f,
    var range: Float = 800f,
    val rate: Float = 0.998f,
    val c: Float = RubberBand.touchCoefficient
) {
    var offset: Float = offset
    var min: Float = min
    var max: Float = max
    var velocity: Float = 0f
    var phase: ScrollPhase = ScrollPhase.IDLE
    var dragStartOffset: Float = 0f
    var deceleration: Deceleration? = null

    fun setBounds(min: Float, max: Float) {
        this.min = min
        this.max = max
    }

    fun beginDrag() {
        dragStartOffset = offset
        velocity = 0f
        phase = ScrollPhase.DRAGGING
        deceleration = null
    }

    /**
     * Direct manipulation: content follows the finger. Our offset axis is inverted vs
     * UIScrollView (0 = bottom/newest), and [translation] is the finger's dy in dp, so a
     * downward pull (dy > 0) increases the offset and reveals older messages — like iOS.
     */
    fun drag(translation: Float) {
        val proposed = dragStartOffset + translation
        offset = RubberBand.offset(proposed, min, max, range, c)
    }

    fun release(velocityDpPerMs: Float, vScale: Float) {
        // Zero velocity inside bounds = stop. Zero velocity OUTSIDE bounds still needs the
        // Deceleration spring to pull back to the edge (its out-of-bounds branch springs).
        if (velocityDpPerMs == 0f && offset in min..max) {
            phase = ScrollPhase.IDLE
            deceleration = null
            return
        }
        phase = ScrollPhase.DECELERATING
        deceleration = Deceleration(offset, velocityDpPerMs, min, max, rate, vScale)
    }

    /** One frame step. Returns true while motion should continue. */
    fun step(dtMs: Float): Boolean {
        val dec = deceleration ?: return false
        if (phase != ScrollPhase.DECELERATING) return false
        val r = dec.step(minOf(dtMs, 64f))
        offset = dec.offset
        velocity = dec.velocity
        if (r.settled) {
            phase = ScrollPhase.IDLE
            deceleration = null
            return false
        }
        return true
    }

    fun settleNow() {
        phase = ScrollPhase.IDLE
        deceleration = null
        velocity = 0f
    }
}
