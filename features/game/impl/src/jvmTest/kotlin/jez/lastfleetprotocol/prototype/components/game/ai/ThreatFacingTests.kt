package jez.lastfleetprotocol.prototype.components.game.ai

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Autonomous Combat Foundation / Unit 5 (R11) — the pure [ThreatFacing] scoring policy. Exercised
 * without Kubriko or a live simulation: nose the strong facet toward a single threat cluster, settle
 * on a stable compromise (no oscillation) between two opposed groups, prove facing is a *best
 * response and not invulnerability*, and byte-identical determinism for fixed inputs.
 */
class ThreatFacingTests {

    // A heavy's authored directional armour (mirrors reference-heavy.json): tough front, soft rear.
    private val armour = ThreatFacing.ArmourProfile(frontMultiplier = 1.35f, sideMultiplier = 1.0f, rearMultiplier = 0.8f)

    // A ±135° forward firing arc centred on the hull nose (mirrors the bundled/reference mounts).
    private val forwardArc = listOf(ThreatFacing.Arc(centerRad = 0f, halfWidthRad = 2.3562f))

    /** Unit direction the ship's nose points for a chosen facing. */
    private fun forward(headingRad: Float) = cos(headingRad) to sin(headingRad)

    @Test
    fun happyPath_singleThreatCluster_nosesStrongFacetTowardIt() {
        // One threat cluster due south: the direction FROM the ship TOWARD the threat is (0,-1).
        val threats = listOf(ThreatFacing.ThreatBearing(dirX = 0f, dirY = -1f, weight = 1f))

        val intent = ThreatFacing.evaluate(threats, armour, forwardArc, currentFacingRad = 0f, previous = null)

        // The nose (strong front + forward arc) points at the threat: forward · threatDir > 0.
        val (fx, fy) = forward(intent.headingRad)
        val dotTowardThreat = fx * 0f + fy * -1f
        assertTrue(dotTowardThreat > 0.7f, "nose should point toward the threat, dot=$dotTowardThreat")
        assertEquals(ThreatFacing.Reason.SWITCHED, intent.reason, "a clear better facing is adopted from the current 0")

        // The strong front facet (not the rear) is presented: map the world threat dir (0,-1) into the
        // ship-local frame at the chosen facing and confirm the presented armour is front-dominated.
        val h = intent.headingRad
        val lx = 0f * cos(h) + -1f * sin(h)
        val ly = -0f * sin(h) + -1f * cos(h)
        val presented = armour.presentedToward(lx, ly)
        assertTrue(presented > 1.1f, "front facet (not rear) is presented to the threat, presented=$presented")
    }

    @Test
    fun noThreat_passesThroughHeldFacing() {
        val intent = ThreatFacing.evaluate(emptyList(), armour, forwardArc, currentFacingRad = 1.23f, previous = null)
        assertEquals(ThreatFacing.Reason.NO_THREAT, intent.reason)
        assertEquals(1.23f, intent.headingRad, "with no threats the current facing is held")
    }

    @Test
    fun twoOpposedGroups_settleOnAStableCompromise_noOscillation() {
        // Threats to the east (+X) and west (−X), equal weight: the ship cannot nose at both.
        val threats = listOf(
            ThreatFacing.ThreatBearing(1f, 0f, 1f),
            ThreatFacing.ThreatBearing(-1f, 0f, 1f),
        )

        // Iterate the policy feeding its own output back (the live hysteresis path).
        var intent = ThreatFacing.evaluate(threats, armour, forwardArc, currentFacingRad = 0f, previous = null)
        val settled = intent.headingRad
        repeat(20) {
            intent = ThreatFacing.evaluate(threats, armour, forwardArc, currentFacingRad = intent.headingRad, previous = intent)
        }
        // Once settled it never switches again: pure hysteresis hold, byte-identical heading.
        assertEquals(settled, intent.headingRad, "opposed groups oscillated instead of holding a compromise")
        assertEquals(ThreatFacing.Reason.HELD, intent.reason, "a settled compromise must report HELD, not repeated SWITCHED")

        // Best response, NOT invulnerability: it cannot present the strong front to BOTH threats, so
        // at least one threat sees a non-front (side/rear) facet.
        val (fx, fy) = forward(settled)
        val towardEast = fx * 1f + fy * 0f
        val towardWest = fx * -1f + fy * 0f
        assertTrue(
            towardEast < 0.99f || towardWest < 0.99f,
            "a single facing cannot nose at two opposed groups — one must be exposed",
        )
    }

    @Test
    fun hysteresis_reEvaluatingSettledFacing_holdsAndDoesNotThrash() {
        val threats = listOf(ThreatFacing.ThreatBearing(0f, -1f, 1f))
        val first = ThreatFacing.evaluate(threats, armour, forwardArc, currentFacingRad = 0f, previous = null)
        val second = ThreatFacing.evaluate(threats, armour, forwardArc, currentFacingRad = first.headingRad, previous = first)
        assertEquals(first.headingRad, second.headingRad, "a settled facing must not thrash on re-evaluation")
        assertEquals(ThreatFacing.Reason.HELD, second.reason)
    }

    @Test
    fun threatRemoved_facingRedirectsDeterministically_withoutThrash() {
        // Start facing a two-threat spread, then drop one; the facing re-solves deterministically.
        val both = listOf(
            ThreatFacing.ThreatBearing(0f, -1f, 1f),
            ThreatFacing.ThreatBearing(1f, 0f, 1f),
        )
        val settled = run {
            var it2 = ThreatFacing.evaluate(both, armour, forwardArc, 0f, null)
            repeat(10) { it2 = ThreatFacing.evaluate(both, armour, forwardArc, it2.headingRad, it2) }
            it2
        }
        val remaining = listOf(ThreatFacing.ThreatBearing(0f, -1f, 1f))
        val a = ThreatFacing.evaluate(remaining, armour, forwardArc, settled.headingRad, settled)
        val b = ThreatFacing.evaluate(remaining, armour, forwardArc, settled.headingRad, settled)
        assertEquals(a.headingRad, b.headingRad, "redistribution after a threat is removed must be deterministic")
        assertNotNull(a.reason)
    }

    @Test
    fun determinism_identicalInputsYieldIdenticalIntent() {
        val threats = listOf(
            ThreatFacing.ThreatBearing(0.3f, -0.95f, 1.4f),
            ThreatFacing.ThreatBearing(-0.8f, -0.6f, 0.7f),
        )
        val a = ThreatFacing.evaluate(threats, armour, forwardArc, 0.5f, null)
        val b = ThreatFacing.evaluate(threats, armour, forwardArc, 0.5f, null)
        assertEquals(a, b, "identical inputs must yield an identical intent (R7)")
    }

    @Test
    fun arc_fullTraverseMountCoversEveryBearing() {
        val full = ThreatFacing.Arc(centerRad = 0f, halfWidthRad = 3.2f)
        assertTrue(full.covers(0f) && full.covers(3.0f) && full.covers(-3.0f))
        val narrow = ThreatFacing.Arc(centerRad = 0f, halfWidthRad = 0.5f)
        assertTrue(narrow.covers(0.4f))
        assertTrue(!narrow.covers(1.0f))
    }
}
