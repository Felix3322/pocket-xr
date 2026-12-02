package com.hayeco.flipspaces.core.spatial

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Bridge test 5 (Crr66, VITURE Luma XR, 2 Dec 2026: "If you have no hands free or have dirty hands, fast shaking the head
 * left/right could also center"): a quick left-right shake of the head recenters, as two taps on the frame do.
 *
 * The turn about "up" is read from the glasses' own motion sensor in any axis layout: up is the accelerometer averaged
 * over [UP_AVG_S], and the turn rate is the gyro along it. A swing is that rate past [SWING_RAD_S] one way; a shake is
 * [SWINGS] swings, each the other way from the last, within [WINDOW_S]. A swing with as much nodding or tilting
 * ([OFF_AXIS_SHARE]) does not count, and after a shake nothing counts for [REST_S]. An ordinary "no" turns the head at
 * well under [SWING_RAD_S], so it does not recenter; and like taps it only runs with Taps on the glasses switched on.
 */
class GlassesShake(private val onLog: ((String) -> Unit)? = null) {
    private val up = DoubleArray(3)
    private var haveUp = false
    private var lastT = Double.NaN
    private var swingSign = 0
    private var swingPeak = 0.0
    private var swingOff = 0.0
    private val swings = ArrayDeque<Pair<Double, Int>>()
    private var restUntil = -1.0

    fun reset() {
        haveUp = false
        lastT = Double.NaN
        swingSign = 0
        swings.clear()
        restUntil = -1.0
    }

    /** One report: [t] seconds, [gyro] rad/s, [accel] in any unit. True when a shake just ended. */
    fun feed(t: Double, gyro: Vec3, accel: Vec3): Boolean {
        val dt = t - lastT
        if (lastT.isNaN() || !(dt > 0.0 && dt < 0.1)) {
            reset()
            lastT = t
            up[0] = accel.x.toDouble(); up[1] = accel.y.toDouble(); up[2] = accel.z.toDouble()
            haveUp = true
            return false
        }
        lastT = t
        val k = 1.0 - exp(-dt / UP_AVG_S)
        up[0] += (accel.x - up[0]) * k
        up[1] += (accel.y - up[1]) * k
        up[2] += (accel.z - up[2]) * k
        val n = sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2])
        if (!haveUp || n < 1e-6) return false
        val ux = up[0] / n; val uy = up[1] / n; val uz = up[2] / n
        val w = gyro.x * ux + gyro.y * uy + gyro.z * uz
        val ox = gyro.x - w * ux; val oy = gyro.y - w * uy; val oz = gyro.z - w * uz
        val off = sqrt(ox * ox + oy * oy + oz * oz)
        if (t < restUntil) return false

        val sign = if (w > SWING_RAD_S) 1 else if (w < -SWING_RAD_S) -1 else 0
        if (sign != 0) {
            if (sign != swingSign) {
                endSwing()
                swingSign = sign
                swingPeak = abs(w)
                swingOff = off
            } else {
                swingPeak = maxOf(swingPeak, abs(w))
                swingOff = maxOf(swingOff, off)
            }
            // A swing is counted once it is under way, so the last one of a shake ends it without waiting.
            if (swings.lastOrNull()?.second != sign && swingOff < swingPeak * OFF_AXIS_SHARE) {
                if (swings.isNotEmpty() && swings.last().second == sign) swings.removeLast()
                swings.addLast(t to sign)
            }
        } else if (abs(w) < SWING_RAD_S * 0.5) {
            endSwing()
        }
        while (swings.isNotEmpty() && t - swings.first().first > WINDOW_S) swings.removeFirst()
        if (swings.size >= SWINGS) {
            onLog?.invoke("shake: %d swings in %.0f ms, the head turning up to %.0f deg/s: recenter".format(
                java.util.Locale.ROOT, swings.size, (t - swings.first().first) * 1000, Math.toDegrees(swingPeak),
            ))
            swings.clear()
            swingSign = 0
            restUntil = t + REST_S
            return true
        }
        return false
    }

    private fun endSwing() {
        // A swing that had as much nod or tilt as turn was not a shake: it is taken back.
        if (swingSign != 0 && swingOff >= swingPeak * OFF_AXIS_SHARE && swings.lastOrNull()?.second == swingSign) swings.removeLast()
        swingSign = 0
    }

    companion object {
        /** About 172 deg/s: a deliberate shake; a "no" or looking around stays well under it. */
        const val SWING_RAD_S = 3.0
        const val SWINGS = 4
        const val WINDOW_S = 1.2
        const val REST_S = 1.5
        const val OFF_AXIS_SHARE = 0.7
        const val UP_AVG_S = 0.5
    }
}
