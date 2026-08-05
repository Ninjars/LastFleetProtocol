package jez.lastfleetprotocol.prototype.components.game.ai

import jez.lastfleetprotocol.prototype.components.game.combat.ThreatEvaluation
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Autonomous Combat Foundation / Unit 4 (R10) — the pure [EvasionBehaviour] policy. Exercised
 * without Kubriko or a live simulation: the bounded lateral jink under threat, the "no threat ⇒ no
 * jink" and "heavy barely moves" edges, the smooth decay-to-zero when a threat clears, and the
 * byte-identical determinism a fixed phase/state guarantees.
 */
class EvasionBehaviourTests {

    // A light's authored envelope (mirrors reference-light.json) and a heavy's near-zero one.
    private val lightBounds = EvasionBehaviour.EvasionBounds(magnitude = 70f, periodMs = 800f)
    private val heavyBounds = EvasionBehaviour.EvasionBounds(magnitude = 5f, periodMs = 2500f)

    // Converging enemy fire (a couple of rounds in-flight) — enough to saturate the jink level.
    private val threat = ThreatEvaluation(incomingCount = 3, magnitude = 3f, bearingX = 0f, bearingY = -1f)

    private fun dot(x: Float, y: Float, dirX: Float, dirY: Float) = x * dirX + y * dirY
    private fun mag(x: Float, y: Float) = sqrt(x * x + y * y)

    @Test
    fun happyPath_lightUnderThreat_jinksWithinBoundsPreservingNetProgress() {
        // Travel due +X, so the perpendicular jink axis is +Y: net progress toward the target is
        // preserved iff every offset has a ~zero X component (zero projection on the travel axis).
        val dirX = 1f
        val dirY = 0f
        var state = EvasionBehaviour.State.ZERO
        var maxLateral = 0f
        // Ramp under sustained threat, then sample a full weave period.
        repeat(200) { // ~200 * 50ms = 10s: level saturates, then oscillates.
            val o = EvasionBehaviour.step(threat, lightBounds, phase = 0f, dirX, dirY, state, deltaMs = 50)
            state = o.state
            // Perpendicular ⇒ preserves net progress toward the movement target.
            assertTrue(abs(dot(o.x, o.y, dirX, dirY)) < 1e-3f, "offset must be perpendicular to travel")
            // Never exceeds the authored bound.
            assertTrue(mag(o.x, o.y) <= lightBounds.magnitude + 1e-3f, "offset within authored bound")
            maxLateral = maxOf(maxLateral, mag(o.x, o.y))
        }
        // It actually jinks materially (not a token wiggle): peak lateral > half the bound.
        assertTrue(maxLateral > lightBounds.magnitude * 0.5f, "light jinks materially under threat: $maxLateral")
    }

    @Test
    fun noThreat_producesZeroOffset() {
        var state = EvasionBehaviour.State.ZERO
        repeat(50) {
            val o = EvasionBehaviour.step(
                ThreatEvaluation.NONE, lightBounds, phase = 1.3f,
                travelDirX = 1f, travelDirY = 0f, prev = state, deltaMs = 50,
            )
            state = o.state
            assertEquals(0f, o.x, "no threat ⇒ zero lateral offset (x)")
            assertEquals(0f, o.y, "no threat ⇒ zero lateral offset (y)")
        }
    }

    @Test
    fun zeroEnvelope_neverJinks() {
        // A design that authored no evasion (the whole default roster) is a hard no-op.
        val off = EvasionBehaviour.EvasionBounds(magnitude = 0f, periodMs = 0f)
        val o = EvasionBehaviour.step(threat, off, phase = 0.5f, 1f, 0f, EvasionBehaviour.State.ZERO, 50)
        assertEquals(0f, o.x)
        assertEquals(0f, o.y)
    }

    @Test
    fun heavyUnderSameThreat_barelyMoves() {
        val dirX = 1f
        val dirY = 0f
        var heavyState = EvasionBehaviour.State.ZERO
        var lightState = EvasionBehaviour.State.ZERO
        var heavyMax = 0f
        var lightMax = 0f
        repeat(200) {
            val h = EvasionBehaviour.step(threat, heavyBounds, phase = 0f, dirX, dirY, heavyState, 50)
            val l = EvasionBehaviour.step(threat, lightBounds, phase = 0f, dirX, dirY, lightState, 50)
            heavyState = h.state
            lightState = l.state
            heavyMax = maxOf(heavyMax, mag(h.x, h.y))
            lightMax = maxOf(lightMax, mag(l.x, l.y))
        }
        assertTrue(heavyMax <= heavyBounds.magnitude + 1e-3f, "heavy stays within its near-zero bound")
        assertTrue(heavyMax < lightMax * 0.2f, "heavy jink is dwarfed by the light: heavy=$heavyMax light=$lightMax")
    }

    @Test
    fun threatEnds_offsetDecaysSmoothlyNotInstantly() {
        val dirX = 1f
        val dirY = 0f
        var state = EvasionBehaviour.State.ZERO
        // Warm up under sustained threat until the jink level saturates.
        repeat(200) { state = EvasionBehaviour.step(threat, lightBounds, 0f, dirX, dirY, state, 50).state }
        val warmLevel = state.level
        assertTrue(warmLevel > 0.9f, "level saturates under sustained threat: $warmLevel")

        // Threat clears — the level must decay, not snap to zero on the first frame.
        val afterOne = EvasionBehaviour.step(ThreatEvaluation.NONE, lightBounds, 0f, dirX, dirY, state, 50)
        assertTrue(
            afterOne.state.level in 1e-3f..(warmLevel - 1e-3f),
            "one frame after threat clears: 0 < level < warm (decay, not snap): ${afterOne.state.level}",
        )
        state = afterOne.state

        // Continue: level decreases monotonically and approaches zero.
        var prevLevel = state.level
        repeat(400) {
            state = EvasionBehaviour.step(ThreatEvaluation.NONE, lightBounds, 0f, dirX, dirY, state, 50).state
            assertTrue(state.level <= prevLevel + 1e-6f, "level decays monotonically")
            prevLevel = state.level
        }
        assertTrue(state.level < 0.01f, "jink decays to ~zero (straight steering): ${state.level}")
    }

    @Test
    fun determinism_sameSeedAndInputsProduceIdenticalSequence() {
        // A diagonal travel direction exercises the general perpendicular projection too.
        val invSqrt2 = 1f / sqrt(2f)
        fun run(): List<Pair<Float, Float>> {
            var state = EvasionBehaviour.State.ZERO
            val out = ArrayList<Pair<Float, Float>>()
            repeat(120) {
                val o = EvasionBehaviour.step(
                    threat, lightBounds, phase = 2.4f,
                    travelDirX = invSqrt2, travelDirY = invSqrt2, prev = state, deltaMs = 33,
                )
                state = o.state
                out += o.x to o.y
            }
            return out
        }
        assertEquals(run(), run(), "identical seed/phase/state inputs ⇒ identical offset sequence")
    }
}
