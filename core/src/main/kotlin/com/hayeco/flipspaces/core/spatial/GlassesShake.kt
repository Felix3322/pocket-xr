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
    /**
     * Bridge test 7 (Crr66: "even at 300% I need to shake so hard that I get a headache"): the Tap sensitivity slider
     * (25 to 300 %) sets the shake's speed too. The speed a swing needs is [SWING_RAD_S] divided by the square root of
     * sensitivity / 100, so 300 % takes about 80 deg/s and 25 % about 275.
     *
     * Bridge test 8 (Crr66: "300 % still feels too weak"): above 100 % the speed falls with sensitivity itself, not its
     * square root, and the four swings may take longer, so 300 % takes about 46 deg/s within 2.0 s: slow enough that
     * looking left and right quickly may recenter, which is what the top of the slider is for. Below 100 % is as before.
     */
    var sensitivity: Int = 100
        set(value) {
            field = value.coerceIn(GlassesTaps.SENSITIVITY_MIN, GlassesTaps.SENSITIVITY_MAX)
            swingRad = if (field >= 100) SWING_RAD_S * 100.0 / field else SWING_RAD_S * sqrt(100.0 / field)
            windowS = if (field >= 100) WINDOW_S + WINDOW_PER_100_S * (field - 100) / 100.0 else WINDOW_S
        }

    /** The turn rate a swing needs now, rad/s. */
    var swingRad = SWING_RAD_S
        private set

    /** The time the swings of one shake may take now, s. */
    var windowS = WINDOW_S
        private set

    private val up = DoubleArray(3)
    private var haveUp = false
    private var lastT = Double.NaN
    private var swingSign = 0
    private var swingPeak = 0.0
    private var swingOff = 0.0
    private val swings = ArrayDeque<Pair<Double, Int>>()
    private var restUntil = -1.0
    private var lastFastT = -1e9

    /**
     * Bridge test 6 (Crr66: "when it works, then some seconds after shaking when I didn't expect it"): the shake's own
     * jolts passed as taps, and the tap run recentered once it ended. While the head turns this fast, or did within
     * [BUSY_S], taps are not taken ([GlassesTaps.reset]).
     */
    fun busy(t: Double): Boolean = t - lastFastT < BUSY_S

    fun reset() {
        haveUp = false
        lastT = Double.NaN
        swingSign = 0
        swings.clear()
        restUntil = -1.0
        lastFastT = -1e9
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
        // Bridge test 6 (Crr66's log: a shake swings the accelerometer by 200 to 330 %): up is learned only while the
        // head is nearly still, so a shake does not drag it round.
        val rate = sqrt((gyro.x * gyro.x + gyro.y * gyro.y + gyro.z * gyro.z).toDouble())
        if (rate < UP_STILL_RAD_S) {
            val k = 1.0 - exp(-dt / UP_AVG_S)
            up[0] += (accel.x - up[0]) * k
            up[1] += (accel.y - up[1]) * k
            up[2] += (accel.z - up[2]) * k
        }
        val n = sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2])
        if (!haveUp || n < 1e-6) return false
        val ux = up[0] / n; val uy = up[1] / n; val uz = up[2] / n
        val w = gyro.x * ux + gyro.y * uy + gyro.z * uz
        val ox = gyro.x - w * ux; val oy = gyro.y - w * uy; val oz = gyro.z - w * uz
        val off = sqrt(ox * ox + oy * oy + oz * oz)
        // Bridge test 8: taps are held off only from a turn of at least [BUSY_MIN_RAD_S], so a gentle shake at 300 % does
        // not also hold taps off whenever the head turns a little.
        if (abs(w) > maxOf(swingRad * BUSY_SHARE, BUSY_MIN_RAD_S)) lastFastT = t
        if (t < restUntil) return false

        val sign = if (w > swingRad) 1 else if (w < -swingRad) -1 else 0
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
        } else if (abs(w) < swingRad * 0.5) {
            endSwing()
        }
        if (swings.isNotEmpty() && t - swings.first().first > windowS) {
            // A near miss is logged once, so a tester's logs show shakes that were too slow or too few.
            if (swings.size >= 2) onLog?.invoke("shake: only %d of %d swings within %.1f s past %.0f deg/s: no recenter".format(
                java.util.Locale.ROOT, swings.size, SWINGS, windowS, Math.toDegrees(swingRad),
            ))
            swings.clear()
        }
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
        /**
         * About 137 deg/s at 100 % ([sensitivity] scales it). Bridge test 6: Crr66's shakes peaked at 3 to 4 rad/s and 3.0 (bridge test 5) missed most;
         * a plain "no" (about 115 deg/s) or looking around stays under it.
         */
        const val SWING_RAD_S = 2.4
        const val SWINGS = 4
        /** Bridge test 7: 1.2 s before; a third of Crr66's recenters took 1.0 to 1.2 s, so slower shakes missed. */
        const val WINDOW_S = 1.6
        /** Bridge test 8: the window grows by this for each 100 % over 100, so 2.0 s at 300 %. */
        const val WINDOW_PER_100_S = 0.2
        const val REST_S = 1.5
        const val OFF_AXIS_SHARE = 0.7
        const val UP_AVG_S = 0.5
        /** Up is learned only while the head turns slower than this. */
        const val UP_STILL_RAD_S = 0.6
        /** Taps are held off while the head turns past this share of [SWING_RAD_S], and for [BUSY_S] after. */
        const val BUSY_SHARE = 0.75
        const val BUSY_S = 0.8
        /** Bridge test 8: about 60 deg/s, what bridge test 7 held taps off from at 300 %. */
        const val BUSY_MIN_RAD_S = 1.05
    }
}
