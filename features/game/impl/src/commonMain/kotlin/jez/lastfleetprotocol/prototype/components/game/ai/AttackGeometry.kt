package jez.lastfleetprotocol.prototype.components.game.ai

import kotlin.math.PI
import kotlin.math.abs

/**
 * Autonomous Combat Foundation — Unit 5. The **light rear-access geometry policy** (R17 substrate):
 * a squadron of attackers deterministically distributes its members' approach bearings *around* a
 * target, biased toward the rear quarters the target's current facing exposes, rather than all
 * bunching on one quarter. This is **authored squadron behaviour, not an emergent hope** — today's
 * per-ship orbit shares a single `OrbitDirection` and cannot guarantee any spread, so the plan makes
 * the distribution explicit. Paired with [ThreatFacing] (the heavy's best-response), this is the two
 * sides of Gate 1's geometry duel: coordinated multi-bearing lights force a vulnerable angle over
 * time (AE3).
 *
 * **Pure, closed-form, and Kubriko-free** (mirrors [EvasionBehaviour]/[ThreatFacing]): given a
 * member ordinal, the active member count, and the target's **observed** facing, [assignedBearing]
 * returns a world-space bearing from the target's centre out to that member's assigned standoff
 * quarter. The assignment is a deterministic function of `(ordinal, count, targetFacing)`, so the
 * squadron spread is byte-identical per seed (R7).
 *
 * ## Distribution
 *
 * The centre of the fan is **dead astern** of the target (`targetFacing + π`). Members are spread
 * evenly across [SPREAD_ARC] centred on that rear point, so `count` attackers fan across both rear
 * quarters (and, at the extremes, the beams) — always in the target's rear hemisphere, never piled
 * on one quarter. A membership change (a light destroyed) re-derives from the new `(ordinal, count)`
 * and re-packs the survivors across the rear with no permanent hole — the same self-healing pattern
 * as `SquadronController.stationOffset`.
 *
 * ## Hysteresis
 *
 * [stabilizeFacing] ignores target-facing jitter below [FACING_HYSTERESIS_RAD], so the assigned
 * bearings do not thrash as the target's hull wobbles frame to frame — the same discipline
 * [ThreatFacing] applies to the heavy's own facing. Only a real re-orientation of the target moves
 * the fan.
 */
object AttackGeometry {

    /**
     * Total angular spread of the attacker fan, centred on the target's dead-astern point. 150°
     * keeps every assigned bearing strictly in the rear hemisphere (each member is `≤ 75°` off dead
     * astern, so its dot with the target's forward axis is negative) while still fanning the members
     * across distinct rear quarters rather than stacking them on the centreline.
     */
    const val SPREAD_ARC = 2.6179939f // 150° in radians

    /**
     * Minimum change in the observed target facing (radians, ~15°) before the fan re-orients — the
     * hysteresis that stops assigned bearings thrashing on target-hull jitter.
     */
    const val FACING_HYSTERESIS_RAD = 0.2617994f // 15°

    /** Sentinel for "no stabilised facing yet" — the first [stabilizeFacing] call adopts the observation. */
    const val NO_FACING = Float.NaN

    private const val TWO_PI = (2.0 * PI).toFloat()

    /**
     * The world-space bearing from the target's centre out to the standoff quarter assigned to member
     * [ordinal] of [activeCount] active attackers, given the target's [targetFacingRad].
     *
     * A single attacker (or a degenerate count) is assigned dead astern. Otherwise members are placed
     * at evenly-spaced fractions of [SPREAD_ARC] about the rear point: member `k` gets offset
     * `(k/(count−1) − 0.5) · SPREAD_ARC` from dead astern, so the fan is symmetric about the rear and
     * spans both rear quarters.
     */
    fun assignedBearing(ordinal: Int, activeCount: Int, targetFacingRad: Float): Float {
        val rear = targetFacingRad + PI.toFloat()
        if (activeCount <= 1) return wrapToPi(rear)
        val denom = (activeCount - 1).coerceAtLeast(1)
        val fraction = ordinal.toFloat() / denom.toFloat() - 0.5f
        return wrapToPi(rear + fraction * SPREAD_ARC)
    }

    /**
     * Hysteresis on the observed target facing: return [observed] only if it differs from [previous]
     * by at least [FACING_HYSTERESIS_RAD] (wrap-aware); otherwise keep [previous]. A [previous] of
     * [NO_FACING] (NaN) adopts the observation immediately (first frame of an engagement).
     */
    fun stabilizeFacing(previous: Float, observed: Float): Float {
        if (previous.isNaN()) return observed
        val delta = abs(wrapToPi(observed - previous))
        return if (delta >= FACING_HYSTERESIS_RAD) observed else previous
    }

    /** Wrap [angle] to `(−π, π]`. */
    private fun wrapToPi(angle: Float): Float {
        var a = angle
        while (a > PI.toFloat()) a -= TWO_PI
        while (a <= -PI.toFloat()) a += TWO_PI
        return a
    }
}
