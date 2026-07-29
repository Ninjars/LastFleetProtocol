package jez.lastfleetprotocol.prototype.components.game.actors

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U1 (R1): the pure firing-arc math behind [Turret]'s arc clamp and hull-tolerant
 * fire gate. The runtime turret is engine-coupled (its `update` needs a Kubriko `ActorManager`), so
 * the geometry is factored into [TurretArc] and exercised here directly.
 *
 * The end-to-end guarantee that a *null*-arc turret is byte-identical to today is covered by the
 * BasicAI characterization suite + the U7 digest sweeps (the shipped fleet authors no arcs); here we
 * assert only that [TurretArc] behaves at each boundary the turret relies on.
 */
class TurretArcTests {

    private val tol = 1e-4f
    // A spinal micro-arc: ∓2.5° about the mount's default facing.
    private val minArc = (-2.5f * PI.toFloat() / 180f)
    private val maxArc = (2.5f * PI.toFloat() / 180f)

    // -- desiredOffset: signed offset from the mount facing, normalized to (−π, π] --

    @Test
    fun desiredOffset_withinRange_isVerbatim() {
        assertEquals(0.1f, TurretArc.desiredOffset(0.1f, defaultFacing = 0f), tol)
        assertEquals(-0.1f, TurretArc.desiredOffset(-0.1f, defaultFacing = 0f), tol)
    }

    @Test
    fun desiredOffset_isRelativeToDefaultFacing() {
        // A rear mount (facing π) looking straight back at the target → zero offset.
        assertEquals(0f, TurretArc.desiredOffset(PI.toFloat(), defaultFacing = PI.toFloat()), tol)
    }

    @Test
    fun desiredOffset_normalizesWrapAround() {
        // Target bearing just past +π wraps to a small negative offset, not ~+2π.
        val raw = PI.toFloat() + 0.2f
        assertEquals(-(PI.toFloat() - 0.2f), TurretArc.desiredOffset(raw, defaultFacing = 0f), tol)
    }

    // -- clampOffset: traverse holds at the arc edge under a crossing target --

    @Test
    fun clampOffset_withinArc_unchanged() {
        assertEquals(0.02f, TurretArc.clampOffset(0.02f, minArc, maxArc), tol)
    }

    @Test
    fun clampOffset_crossingTarget_pinsAtEdge() {
        // A target crossing well past the arc pins the traverse at the near edge (both sides).
        assertEquals(maxArc, TurretArc.clampOffset(0.5f, minArc, maxArc), tol)
        assertEquals(minArc, TurretArc.clampOffset(-0.5f, minArc, maxArc), tol)
    }

    // -- withinHullArc: fire only when the hull actually subtends the (widened) arc --

    @Test
    fun withinHullArc_pointTargetInsideArc_fires() {
        assertTrue(TurretArc.withinHullArc(0.02f, minArc, maxArc, halfExtent = 0f))
    }

    @Test
    fun withinHullArc_pointTargetOutsideArc_holdsFire() {
        // Bearing clearly beyond the arc and a negligible hull → no shot.
        assertFalse(TurretArc.withinHullArc(0.07f, minArc, maxArc, halfExtent = 0f))
    }

    // -- Unit 3: the fleet's ±135° forward arc rewards facing — broadside bears, stern is taxed --

    private val fleetMin = -2.3562f // −135° (rear-blind 90°)
    private val fleetMax = 2.3562f // +135°

    @Test
    fun fleetArc_forwardAndBroadsideTargets_bearGuns() {
        // A ship holding station / orbiting presents the enemy ahead (0) or abeam (±90°): guns bear —
        // arcs do NOT break normal combat, they reward positioning.
        assertTrue(TurretArc.withinHullArc(0f, fleetMin, fleetMax, halfExtent = 0f))
        assertTrue(TurretArc.withinHullArc(PI.toFloat() / 2f, fleetMin, fleetMax, halfExtent = 0f))
        assertTrue(TurretArc.withinHullArc(-PI.toFloat() / 2f, fleetMin, fleetMax, halfExtent = 0f))
    }

    @Test
    fun fleetArc_sternTarget_isTaxed() {
        // A fleeing ship points its stern (~±180°) at the pursuer: outside the forward arc → no shot.
        // This is the intended anti-kite tax, localised to the retreat posture.
        assertFalse(TurretArc.withinHullArc(PI.toFloat(), fleetMin, fleetMax, halfExtent = 0f))
        assertFalse(TurretArc.withinHullArc(-2.9f, fleetMin, fleetMax, halfExtent = 0f))
    }

    @Test
    fun withinHullArc_hullClipShot_firesAtEdge() {
        // Same bearing just outside the strict arc, but a big enough hull half-extent overlaps the
        // arc edge → the clamped edge shot still clips the hull, so we take it (C1).
        val bigHull = 0.05f
        assertTrue(TurretArc.withinHullArc(0.07f, minArc, maxArc, halfExtent = bigHull))
    }

    // -- angularHalfExtent: bigger hulls / closer range subtend more of the arc --

    @Test
    fun angularHalfExtent_growsAsRangeCloses() {
        val near = TurretArc.angularHalfExtent(width = 100f, height = 40f, distanceRaw = 200f)
        val far = TurretArc.angularHalfExtent(width = 100f, height = 40f, distanceRaw = 2000f)
        assertTrue(near > far, "half-extent should shrink with distance ($near !> $far)")
    }

    @Test
    fun angularHalfExtent_matchesGeometry() {
        // Half-diagonal of a 100×0 box is 50; subtended half-angle at 100 units is atan2(50, 100).
        assertEquals(atan2(50f, 100f), TurretArc.angularHalfExtent(100f, 0f, 100f), tol)
    }

    @Test
    fun angularHalfExtent_degenerateDistance_coversWholeArc() {
        assertEquals(PI.toFloat(), TurretArc.angularHalfExtent(100f, 40f, distanceRaw = 0f), tol)
    }

    // -- normalizeToPi boundaries --

    @Test
    fun normalizeToPi_boundaries() {
        assertEquals(PI.toFloat(), TurretArc.normalizeToPi(PI.toFloat()), tol)
        // −π maps up to +π (the (−π, π] convention).
        assertEquals(PI.toFloat(), TurretArc.normalizeToPi(-PI.toFloat()), tol)
        assertEquals(0f, TurretArc.normalizeToPi(2f * PI.toFloat()), tol)
        assertEquals(PI.toFloat(), TurretArc.normalizeToPi(3f * PI.toFloat()), tol)
    }
}
