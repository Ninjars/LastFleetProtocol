package jez.lastfleetprotocol.prototype.components.game.ai

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Autonomous Combat Foundation — Unit 5. The **heavy threat-facing policy** (R11): a ship that
 * cannot outrun its attackers chooses an *explainable* hull facing that keeps its strongest armour
 * and usable firing arcs toward the dominant threat while denying sustained rear access. It is a
 * **best response, not invulnerability** — coordinated multi-bearing attackers (U5's own attack
 * geometry) can still work a vulnerable angle over time; the heavy simply makes them earn it (AE3).
 *
 * **Pure, closed-form, and Kubriko-free** so it is unit-testable in isolation, exactly like
 * [EvasionBehaviour] (U4). Given a set of observable threat bearings, an authored directional
 * [ArmourProfile], the ship's firing [Arc]s, the current hull facing, and the previously-chosen
 * [FacingIntent], it scores a discrete set of candidate facings and returns the best — subject to a
 * **hysteresis margin** so two near-equal facings never oscillate frame to frame (the plan's
 * "deterministic hysteresis must prevent repeated switching near a decision boundary").
 *
 * ## Scoring
 *
 * For candidate facing `θ`, each threat bearing is rotated into the ship-local frame (+X = forward)
 * and the candidate is scored as a weight-normalised sum over threats of
 *
 * ```
 *   score(θ) = armourPresented(θ)            // strong facet toward the threat  (want high)
 *            + ARC_COVERAGE_WEIGHT · arc(θ)   // own weapons bear on the threat  (want high)
 *            − REAR_EXPOSURE_WEIGHT · rear(θ) // soft rear turned toward threat  (want low)
 * ```
 *
 * `armourPresented` blends the front/side/rear multipliers by the same `max(0,nx)² / max(0,-nx)² /
 * ny²` law the resolver uses ([ArmourProfile.presentedToward] mirrors `ArmourStats.forNormal`), so
 * the facing the policy prefers is the facing that actually resists the fire. Everything is
 * arithmetic over a fixed candidate grid, so identical inputs yield an identical intent (R7).
 *
 * ## Hysteresis
 *
 * The best candidate is adopted only if it beats the **currently-held** facing's score by
 * [SWITCH_MARGIN]; otherwise the held facing is kept and the [FacingIntent.reason] is [Reason.HELD].
 * Two opposed threat groups therefore settle on one stable compromise facing rather than flip-flopping
 * between the two; a small perturbation (a threat destroyed, a bearing drifting) does not thrash it.
 */
object ThreatFacing {

    /** Discrete candidate facings scored each evaluation — 24 ⇒ 15° resolution. */
    const val CANDIDATE_COUNT = 24

    /**
     * Hysteresis margin: the best candidate must beat the currently-held facing's score by this much
     * to be adopted. Sized so two near-equal facings (e.g. the two horns of an opposed-threat
     * compromise) never oscillate — the held facing wins ties and near-ties.
     */
    const val SWITCH_MARGIN = 0.12f

    /** Weight of firing-arc coverage of the threat in the facing score (armour term is weight 1). */
    const val ARC_COVERAGE_WEIGHT = 0.6f

    /** Penalty weight for turning the (soft) rear toward a threat — the "deny rear access" term. */
    const val REAR_EXPOSURE_WEIGHT = 0.8f

    private const val TWO_PI = (2.0 * PI).toFloat()

    /**
     * Directional armour as authored per facet, decoupled from `ArmourStats`/Kubriko so the scorer is
     * pure-testable. [presentedToward] mirrors `ArmourStats.forNormal`'s blend law exactly.
     */
    data class ArmourProfile(
        val frontMultiplier: Float,
        val sideMultiplier: Float,
        val rearMultiplier: Float,
    ) {
        /**
         * The armour multiplier presented when the threat lies in ship-local direction ([nx],[ny])
         * (the outward normal of the struck facet). `front = max(0,nx)²`, `rear = max(0,-nx)²`,
         * `side = ny²` — the same weights the resolver blends with. A degenerate normal averages.
         */
        fun presentedToward(nx: Float, ny: Float): Float {
            val len = sqrt(nx * nx + ny * ny)
            if (len < 1e-6f) return (frontMultiplier + sideMultiplier + rearMultiplier) / 3f
            val ux = nx / len
            val uy = ny / len
            val frontW = if (ux > 0f) ux * ux else 0f
            val rearW = if (ux < 0f) ux * ux else 0f
            val sideW = uy * uy
            return frontW * frontMultiplier + rearW * rearMultiplier + sideW * sideMultiplier
        }

        /** Rear-exposure fraction toward ship-local direction ([nx],[ny]): `max(0,-nx)²` (unit). */
        fun rearExposureToward(nx: Float, ny: Float): Float {
            val len = sqrt(nx * nx + ny * ny)
            if (len < 1e-6f) return 0f
            val ux = nx / len
            return if (ux < 0f) ux * ux else 0f
        }
    }

    /**
     * A firing arc in the ship-local (hull-relative) frame: covers `[centerRad − halfWidthRad,
     * centerRad + halfWidthRad]`. A [halfWidthRad] `>= π` is a full 360° traverse (the free-mount
     * default fleet), which [covers] short-circuits to always-true.
     */
    data class Arc(val centerRad: Float, val halfWidthRad: Float) {
        /** Whether ship-local bearing [bearingRad] falls inside this arc (wrap-aware). */
        fun covers(bearingRad: Float): Boolean {
            if (halfWidthRad >= PI.toFloat()) return true
            val delta = abs(wrapToPi(bearingRad - centerRad))
            return delta <= halfWidthRad
        }
    }

    /** A weighted incoming threat: a **world-space unit direction from the ship toward the threat**. */
    data class ThreatBearing(val dirX: Float, val dirY: Float, val weight: Float)

    /** Why the returned facing was chosen — sampled by telemetry (U6) to recover facing decisions. */
    enum class Reason {
        /** No threats supplied — the previously-held (or current) facing is passed through unchanged. */
        NO_THREAT,

        /** A new best facing beat the held one by the hysteresis margin and was adopted. */
        SWITCHED,

        /** The best candidate did not beat the held facing by the margin — the held facing is kept. */
        HELD,
    }

    /** The chosen hull facing (radians), the [reason], and its score (for telemetry / debugging). */
    data class FacingIntent(val headingRad: Float, val reason: Reason, val score: Float)

    /**
     * Choose the best hull facing against [threats] for a ship with directional [armour] and firing
     * [arcs], applying hysteresis against [previous] (or [currentFacingRad] on the first evaluation).
     *
     * @param threats observable incoming-threat bearings (world-space unit dirs toward each threat).
     * @param armour the ship's authored directional armour profile.
     * @param arcs the ship's firing arcs (ship-local); empty ⇒ the arc term contributes nothing.
     * @param currentFacingRad the ship's live hull rotation (radians), used as the held facing when
     *   [previous] is null.
     * @param previous the intent returned last evaluation (the hysteresis anchor), or null.
     */
    fun evaluate(
        threats: List<ThreatBearing>,
        armour: ArmourProfile,
        arcs: List<Arc>,
        currentFacingRad: Float,
        previous: FacingIntent?,
    ): FacingIntent {
        var totalWeight = 0f
        for (t in threats) totalWeight += t.weight
        if (threats.isEmpty() || totalWeight <= 0f) {
            return FacingIntent(previous?.headingRad ?: currentFacingRad, Reason.NO_THREAT, 0f)
        }

        var bestHeading = currentFacingRad
        var bestScore = -Float.MAX_VALUE
        for (i in 0 until CANDIDATE_COUNT) {
            val heading = TWO_PI * i / CANDIDATE_COUNT
            val s = scoreFacing(heading, threats, totalWeight, armour, arcs)
            if (s > bestScore) {
                bestScore = s
                bestHeading = heading
            }
        }

        val held = previous?.headingRad ?: currentFacingRad
        val heldScore = scoreFacing(held, threats, totalWeight, armour, arcs)
        return if (bestScore > heldScore + SWITCH_MARGIN) {
            FacingIntent(bestHeading, Reason.SWITCHED, bestScore)
        } else {
            FacingIntent(held, Reason.HELD, heldScore)
        }
    }

    /** The weight-normalised score of holding facing [headingRad] against [threats] (see class doc). */
    fun scoreFacing(
        headingRad: Float,
        threats: List<ThreatBearing>,
        totalWeight: Float,
        armour: ArmourProfile,
        arcs: List<Arc>,
    ): Float {
        // Rotate world bearings into the ship-local frame by −heading: lx = dx·cos+dy·sin,
        // ly = −dx·sin+dy·cos. (+X = forward.)
        val cosH = cos(headingRad)
        val sinH = sin(headingRad)
        var armourScore = 0f
        var arcScore = 0f
        var rearPenalty = 0f
        for (t in threats) {
            val lx = t.dirX * cosH + t.dirY * sinH
            val ly = -t.dirX * sinH + t.dirY * cosH
            armourScore += t.weight * armour.presentedToward(lx, ly)
            rearPenalty += t.weight * armour.rearExposureToward(lx, ly)
            if (arcs.isNotEmpty()) {
                val bearing = atan2(ly, lx)
                if (arcs.any { it.covers(bearing) }) arcScore += t.weight
            }
        }
        return (armourScore + ARC_COVERAGE_WEIGHT * arcScore - REAR_EXPOSURE_WEIGHT * rearPenalty) / totalWeight
    }

    /** Wrap [angle] to `(−π, π]`. */
    private fun wrapToPi(angle: Float): Float {
        var a = angle
        val twoPi = TWO_PI
        while (a > PI.toFloat()) a -= twoPi
        while (a <= -PI.toFloat()) a += twoPi
        return a
    }
}
