package jez.lastfleetprotocol.prototype.components.game.ai

import jez.lastfleetprotocol.prototype.components.game.combat.ThreatEvaluation
import kotlin.math.exp
import kotlin.math.sin

/**
 * Autonomous Combat Foundation — Unit 4. The **bounded active-evasion policy** (R10): a ship under
 * pre-impact threat makes small, mobility/role-constrained course corrections *within* its movement
 * intent — it never abandons its destination or its division objective. Lights are the primary
 * acceptance case (AE1): they combine this active jink with the inherent target difficulty U3 gave
 * them.
 *
 * **Pure, closed-form, and Kubriko-free** so it is unit-testable in isolation. Given a threat
 * readout, an authored [EvasionBounds] envelope, a per-ship seeded [phase], the current travel
 * direction, and the previous [State], it returns a **lateral offset** to add to the ship's steer
 * target. Two design commitments, straight from the plan's *Key Technical Decisions* /
 * *Institutional Learnings*:
 *
 * - **Lateral offset, never a target replacement.** The offset is strictly perpendicular to the
 *   travel direction (`perp(dir) = (-dir.y, dir.x)`), so its projection onto the travel axis is
 *   exactly zero — net progress toward the movement target is preserved by construction. The caller
 *   adds this to its destination; the destination itself is untouched.
 * - **Closed-form sinusoid, no per-tick tuning loop** (physics-tuning learning). The weave is a
 *   phase-based sine; the only per-frame state is an eased [State.level] (so a threat that clears
 *   *decays* the jink to zero instead of snapping it off) and the accumulated [State.elapsedMs] that
 *   advances the sinusoid continuously.
 *
 * Determinism: the [phase] is the sole stochastic input and it is seeded once per ship via
 * `BattleSeeds.Consumer.EVASION`; everything here is arithmetic, so identical inputs yield an
 * identical offset sequence (replay is byte-identical).
 */
object EvasionBehaviour {

    /**
     * Time constant (ms) of the exponential ease applied to [State.level]. A threat clearing bleeds
     * the jink to zero over ~this timescale rather than snapping (the R10 "decay to straight
     * steering" requirement); a threat appearing ramps it up over the same timescale.
     */
    const val LEVEL_TIME_CONSTANT_MS = 400f

    /**
     * Threat [ThreatEvaluation.magnitude] at which the jink reaches full authored amplitude. The
     * threat signal is a time-weighted count (nearer-in-time fire weighs more), so a couple of
     * converging rounds already drives meaningful evasion; more fire saturates at full envelope.
     */
    const val THREAT_MAGNITUDE_FULL = 1.5f

    /** The authored per-class evasion envelope (mirrors `CombatStats.evasionJink*`). */
    data class EvasionBounds(
        /** Maximum lateral offset in scene units. `<= 0` ⇒ the ship never jinks. */
        val magnitude: Float,
        /** Weave period in ms. `<= 0` (with a non-zero magnitude) falls back to a safe default. */
        val periodMs: Float,
    ) {
        val isActive: Boolean get() = magnitude > 0f
    }

    /**
     * Per-ship evasion state carried across frames. [level] is the eased [0,1] jink intensity;
     * [elapsedMs] advances the sinusoid. Starts at rest (no jink) — the [ZERO] sentinel.
     */
    data class State(val level: Float = 0f, val elapsedMs: Float = 0f) {
        companion object {
            val ZERO = State()
        }
    }

    /** The lateral offset (scene units) to add to the steer target this frame, plus the next [State]. */
    data class Offset(val x: Float, val y: Float, val state: State)

    /** The zero offset that also advances nothing — returned on the no-jink / degenerate paths. */
    private val ZERO_OFFSET = Offset(0f, 0f, State.ZERO)

    /**
     * Advance the evasion policy one frame.
     *
     * @param threat the ship's pre-impact incoming-threat readout (U2, observable geometry only).
     * @param bounds the ship's authored evasion envelope.
     * @param phase the ship's seeded jink phase in radians (decorrelates squadron-mates).
     * @param travelDirX unit travel direction (ship → destination) X.
     * @param travelDirY unit travel direction (ship → destination) Y.
     * @param prev the previous [State].
     * @param deltaMs frame delta in ms.
     */
    fun step(
        threat: ThreatEvaluation,
        bounds: EvasionBounds,
        phase: Float,
        travelDirX: Float,
        travelDirY: Float,
        prev: State,
        deltaMs: Int,
    ): Offset {
        if (!bounds.isActive) return ZERO_OFFSET
        val dt = deltaMs.toFloat()

        // Ease the jink level toward the threat-scaled target. threat.magnitude == 0 when no enemy
        // fire is converging, so this ramp doubles as the smooth decay-to-zero when a threat clears.
        val targetLevel = (threat.magnitude / THREAT_MAGNITUDE_FULL).coerceIn(0f, 1f)
        val alpha = if (LEVEL_TIME_CONSTANT_MS > 0f) 1f - exp(-dt / LEVEL_TIME_CONSTANT_MS) else 1f
        val level = prev.level + (targetLevel - prev.level) * alpha

        val elapsedMs = prev.elapsedMs + dt
        val nextState = State(level = level, elapsedMs = elapsedMs)

        // Below a whisker of level the ship is effectively steering straight — emit a clean zero so
        // the "no threat ⇒ zero offset" contract is exact rather than an epsilon.
        if (level <= 1e-4f) return Offset(0f, 0f, nextState)

        val period = if (bounds.periodMs > 0f) bounds.periodMs else DEFAULT_PERIOD_MS
        val omega = TWO_PI / period
        val amplitude = bounds.magnitude * level * sin(phase + omega * elapsedMs)

        // Perpendicular to travel (left-hand normal) ⇒ zero projection on the travel axis ⇒ net
        // progress toward the movement target is preserved; only cross-track position shifts.
        val perpX = -travelDirY
        val perpY = travelDirX
        return Offset(perpX * amplitude, perpY * amplitude, nextState)
    }

    private const val TWO_PI = 6.2831855f
    private const val DEFAULT_PERIOD_MS = 1000f
}
