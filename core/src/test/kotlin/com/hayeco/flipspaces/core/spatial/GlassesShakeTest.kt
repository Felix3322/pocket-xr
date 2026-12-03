package com.hayeco.flipspaces.core.spatial

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Bridge test 5: a fast left-right head shake recenters ([GlassesShake]); ordinary head movement does not. */
class GlassesShakeTest {
    private val gravity = Vec3(0f, 9.81f, 0f)

    /** How many shakes [shake] finds in [seconds] at [hz] reports a second, with [gyroAt] in rad/s and [accelAt]. */
    private fun shakes(seconds: Double, hz: Double = 250.0, accelAt: (Double) -> Vec3 = { gravity }, sensitivity: Int = 100, gyroAt: (Double) -> Vec3): Int {
        val shake = GlassesShake().also { it.sensitivity = sensitivity }
        var found = 0
        var i = 0
        while (i < seconds * hz) {
            val t = i / hz
            if (shake.feed(t, gyroAt(t), accelAt(t))) found++
            i++
        }
        return found
    }

    /** A turn about up (y here) at [peak] rad/s, [freq] times a second, from [from] for [dur] seconds. */
    private fun turning(peak: Double, freq: Double, from: Double, dur: Double): (Double) -> Vec3 = { t ->
        if (t < from || t > from + dur) Vec3.ZERO else Vec3(0f, (peak * sin(2 * PI * freq * (t - from))).toFloat(), 0f)
    }

    @Test fun aFastShakeRecentersOnce() {
        // About 290 deg/s, three times a second, for a second: four or more swings, one recenter.
        assertEquals(1, shakes(3.0, gyroAt = turning(5.0, 3.0, 1.0, 1.0)))
    }

    @Test fun crr66sShakeWithTheAccelerometerSwingingCounts() {
        // Bridge test 6: his shakes peaked at 3 to 4 rad/s, about 3.5 a second, while the accelerometer swung 200 to 330 %
        // (here 2 g sideways and back with each swing). Bridge test 5 missed these.
        val sway: (Double) -> Vec3 = { t ->
            val side = if (t in 1.0..2.0) 2.0 * 9.81 * cos(2 * PI * 3.5 * (t - 1.0)) else 0.0
            Vec3(side.toFloat(), 9.81f, 0f)
        }
        assertEquals(1, shakes(3.0, accelAt = sway, gyroAt = turning(3.3, 3.5, 1.0, 1.0)))
    }

    @Test fun tapsAreHeldOffDuringAndJustAfterAShake() {
        val shake = GlassesShake()
        val gyro = turning(3.3, 3.5, 1.0, 1.0)
        var busyMid = false
        var busyLater = true
        var i = 0
        while (i < 3.0 * 250) {
            val t = i / 250.0
            shake.feed(t, gyro(t), gravity)
            if (kotlin.math.abs(t - 1.5) < 0.002) busyMid = shake.busy(t)
            if (kotlin.math.abs(t - 2.9) < 0.002) busyLater = shake.busy(t)
            i++
        }
        assertEquals(true, busyMid)
        assertEquals(false, busyLater)
    }

    @Test fun theSliderSetsHowFastAShakeMustBe() {
        // Bridge test 7 (Crr66: "even at 300% I need to shake so hard that I get a headache"): a gentle shake at about
        // 100 deg/s, 2.5 times a second, recenters at 300 % but not at 100 %, and a hard one not at 25 %.
        assertEquals(1, shakes(3.0, sensitivity = 300, gyroAt = turning(1.75, 2.5, 1.0, 1.0)))
        assertEquals(0, shakes(3.0, sensitivity = 100, gyroAt = turning(1.75, 2.5, 1.0, 1.0)))
        assertEquals(0, shakes(3.0, sensitivity = 25, gyroAt = turning(3.3, 3.5, 1.0, 1.0)))
        assertEquals(1, shakes(3.0, sensitivity = 25, gyroAt = turning(5.5, 3.0, 1.0, 1.0)))
    }

    @Test fun aSlowerShakeWithinOnePointSixSecondsCounts() {
        // Bridge test 7: a third of Crr66's recenters took 1.0 to 1.2 s. Shaking 1.1 times a second, the fourth swing
        // starts about 1.4 s after the first, which the 1.2 s window missed.
        assertEquals(1, shakes(4.0, gyroAt = turning(3.3, 1.1, 1.0, 2.0)))
    }

    @Test fun aSlowNoDoesNot() {
        // A plain "no": about 115 deg/s, twice a second.
        assertEquals(0, shakes(3.0, gyroAt = turning(2.0, 2.0, 1.0, 1.5)))
    }

    @Test fun aFastNodDoesNot() {
        // The same speed, but nodding about x (left-right axis), not turning about up.
        val nod: (Double) -> Vec3 = { t -> if (t in 1.0..2.0) Vec3((5.0 * sin(2 * PI * 3.0 * (t - 1.0))).toFloat(), 0f, 0f) else Vec3.ZERO }
        assertEquals(0, shakes(3.0, gyroAt = nod))
    }

    @Test fun oneQuickLookAsideDoesNot() {
        // Looking left fast and back once: two swings, not four.
        assertEquals(0, shakes(3.0, gyroAt = turning(5.0, 1.5, 1.0, 0.66)))
    }

    @Test fun anyAxisLayoutWorks() {
        // Glasses whose sensor has up along z, tilted: the turn is read about the accelerometer's up.
        val tilt = 0.3
        val upDir = Vec3(0f, sin(tilt).toFloat(), cos(tilt).toFloat())
        val accel: (Double) -> Vec3 = { Vec3(0f, upDir.y * 9.81f, upDir.z * 9.81f) }
        val gyro: (Double) -> Vec3 = { t ->
            val w = if (t in 1.0..2.0) 5.0 * sin(2 * PI * 3.0 * (t - 1.0)) else 0.0
            Vec3(0f, (w * upDir.y).toFloat(), (w * upDir.z).toFloat())
        }
        assertEquals(1, shakes(3.0, accelAt = accel, gyroAt = gyro))
    }

    @Test fun atTheTopOfTheSliderAGentleShakeIsEnough() {
        // Bridge test 8 (Crr66: "300 % still feels too weak"): at 300 % a gentle shake of about 60 deg/s, twice a second,
        // recenters; bridge test 7 asked 80 deg/s there. At 200 % it still needs more.
        assertEquals(1, shakes(3.0, sensitivity = 300, gyroAt = turning(1.05, 2.0, 1.0, 1.0)))
        assertEquals(0, shakes(3.0, sensitivity = 200, gyroAt = turning(1.05, 2.0, 1.0, 1.0)))
        val shake = GlassesShake().also { it.sensitivity = 300 }
        assertEquals(46.0, Math.toDegrees(shake.swingRad), 1.0)
        assertEquals(2.0, shake.windowS, 1e-9)
    }

    @Test fun atTheTopOfTheSliderASlowerShakeWithinTwoSecondsCounts() {
        // Four swings at 0.85 a second: the fourth starts about 1.8 s after the first, past the 1.6 s of 100 %.
        assertEquals(1, shakes(5.0, sensitivity = 300, gyroAt = turning(1.5, 0.85, 1.0, 2.5)))
        assertEquals(0, shakes(5.0, sensitivity = 100, gyroAt = turning(3.0, 0.85, 1.0, 2.5)))
    }

    @Test fun aGentleTurnAtTheTopOfTheSliderDoesNotHoldTapsOff() {
        // Bridge test 8: at 300 % a swing needs 46 deg/s, but taps are still held off only from about 60 deg/s.
        val shake = GlassesShake().also { it.sensitivity = 300 }
        var i = 0
        var busy = false
        while (i < 2.0 * 250) {
            val t = i / 250.0
            shake.feed(t, Vec3(0f, if (t > 0.5) 0.9f else 0f, 0f), gravity)
            busy = busy || shake.busy(t)
            i++
        }
        assertEquals(false, busy)
    }
}
