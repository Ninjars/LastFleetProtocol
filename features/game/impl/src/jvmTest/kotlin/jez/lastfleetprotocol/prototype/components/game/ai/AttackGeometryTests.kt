package jez.lastfleetprotocol.prototype.components.game.ai

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Autonomous Combat Foundation / Unit 5 (R17 substrate) — the pure [AttackGeometry] distribution
 * policy. Four lights vs one heavy: assigned bearings spread across distinct quarters, biased toward
 * the rear the target's current facing exposes, deterministic per input; plus the facing hysteresis
 * that keeps the fan from thrashing on target-hull jitter, and the self-healing re-pack when a light
 * is destroyed.
 */
class AttackGeometryTests {

    /** Dot of a bearing's direction with the target's forward axis (negative ⇒ rear hemisphere). */
    private fun rearness(bearingRad: Float, targetFacingRad: Float): Float =
        cos(bearingRad) * cos(targetFacingRad) + sin(bearingRad) * sin(targetFacingRad)

    @Test
    fun fourLightsVsHeavy_spreadAcrossRearQuarters_biasedToRear() {
        val facing = 0f // heavy nose points +X, so its rear is −X.
        val bearings = (0 until 4).map { AttackGeometry.assignedBearing(it, 4, facing) }

        // Distinct quarters: four different bearings, no bunching.
        assertEquals(4, bearings.toSet().size, "assigned bearings must be distinct, got $bearings")

        // Every member sits in the target's rear hemisphere (dot with forward < 0).
        bearings.forEach { b ->
            assertTrue(rearness(b, facing) < 0f, "bearing $b is not in the target's rear hemisphere")
        }

        // Spread across BOTH sides: at least one to port (+Y, sin>0) and one to starboard (−Y, sin<0).
        assertTrue(bearings.any { sin(it) > 0.1f } && bearings.any { sin(it) < -0.1f }, "fan is not spread across quarters")

        // Rear-biased: the inner members sit more dead-astern than the outer flankers.
        assertTrue(
            rearness(bearings[1], facing) < rearness(bearings[0], facing),
            "inner member should be more rear (astern) than the outer flanker",
        )
    }

    @Test
    fun singleAttacker_assignedDeadAstern() {
        val facing = 0.9f
        val b = AttackGeometry.assignedBearing(0, 1, facing)
        // Dead astern ⇒ rearness ≈ −1.
        assertTrue(rearness(b, facing) < -0.999f, "a lone attacker should be dead astern, rearness=${rearness(b, facing)}")
    }

    @Test
    fun fanRotatesWithTargetFacing() {
        val b0 = AttackGeometry.assignedBearing(1, 4, 0f)
        val bTurned = AttackGeometry.assignedBearing(1, 4, (PI / 2).toFloat())
        // The same ordinal stays in the rear hemisphere as the target turns.
        assertTrue(rearness(b0, 0f) < 0f)
        assertTrue(rearness(bTurned, (PI / 2).toFloat()) < 0f)
        // And its bearing actually moved with the target (~90°).
        assertTrue(kotlin.math.abs(b0 - bTurned) > 0.5f, "the fan must rotate with the target facing")
    }

    @Test
    fun determinism_sameInputsYieldSameBearing() {
        assertEquals(
            AttackGeometry.assignedBearing(2, 4, 1.234f),
            AttackGeometry.assignedBearing(2, 4, 1.234f),
        )
    }

    @Test
    fun destroyedLight_survivorsRepackAcrossRear_noHole() {
        val facing = 0f
        // Now three survivors re-derive from (ordinal, count=3): still all rear, still distinct.
        val threeUp = (0 until 3).map { AttackGeometry.assignedBearing(it, 3, facing) }
        assertEquals(3, threeUp.toSet().size)
        threeUp.forEach { assertTrue(rearness(it, facing) < 0f) }
    }

    @Test
    fun hysteresis_ignoresSmallFacingJitter_adoptsRealReorientation() {
        // First observation adopted from the NO_FACING sentinel.
        val start = AttackGeometry.stabilizeFacing(AttackGeometry.NO_FACING, 1.0f)
        assertEquals(1.0f, start)

        // Jitter below the threshold is ignored (held).
        val jittered = AttackGeometry.stabilizeFacing(1.0f, 1.05f)
        assertEquals(1.0f, jittered, "sub-threshold jitter must not move the fan")

        // A real re-orientation beyond the threshold is adopted.
        val turned = AttackGeometry.stabilizeFacing(1.0f, 1.6f)
        assertEquals(1.6f, turned, "a real re-orientation must be adopted")
    }
}
