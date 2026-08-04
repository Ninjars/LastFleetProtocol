package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.combat.KineticImpactResolver
import jez.lastfleetprotocol.prototype.components.gamecore.data.AmmoType
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.effectiveBurstDamage
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Turret target-suitability scoring (Spinal-Weapons U6, R6). A ship prefers the enemy its weapons can
 * *actually damage*, not the blindly-nearest one: the PDC shoots the interceptor, the Ram shoots the
 * cruiser.
 *
 * ```
 * score = hitChance(evasion − toHit) × leadFactor(relative crossing speed) × expectedDamage(…)
 * ```
 *
 * The levers of `docs/fleet_design.md`'s combined-arms design:
 * - **hitChance** — a light, fast target's [evasion][jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats.evasionModifier]
 *   disperses low-to-hit weapons; a high-to-hit PDC still connects. Mirrors the resolver's R15 miss check.
 * - **leadFactor** — the target's velocity *relative to the shooter*, across the line of sight, makes it
 *   harder to lead; a faster shell (less lead) is penalised less. So a fast crosser is rated harder to
 *   hit, and a shooter is not fooled into ignoring its own motion (matches the [LeadAim] solver).
 * - **expectedDamage** — a mean-value proxy for [KineticImpactResolver]'s AP/HE branches: an AP shell
 *   that can't out-penetrate the belt collapses to a chip; HE strips a facing until it's compromised.
 *
 * **Deterministic by construction (R7):** pure float math, no RNG (the resolver's per-shot variance is
 * replaced by its mean), no hash-keyed collections. The variance-free proxy is intentional — target
 * selection must be reproducible per `(scenario, seed)`, so it uses expected values, not sampled ones.
 *
 * Not modelled (per the plan's "minimal" scope): predictive no-fuse fire-holding (a chip still weakens,
 * the combined-arms currency), ricochet incidence, and per-shot burst geometry.
 */
internal object TargetSuitability {

    /** Mean of the resolver's `random.nextFloat() * AP_VARIANCE` term — used in place of a live draw. */
    private const val AP_VARIANCE_MEAN = KineticImpactResolver.AP_VARIANCE * 0.5f

    /**
     * Suitability of [target] for [shooter], as the best expected `hitChance × damage` across the
     * shooter's operational, in-range turrets (the ship fires at what any of its weapons is well-suited
     * to). 0 when no turret can reach or fuse the target — the caller falls back to distance ordering,
     * so a ship with nothing it can hurt still closes on the nearest to change that.
     */
    fun score(shooter: Ship, target: Ship): Float {
        val evasion = target.evasionModifier
        val armour = target.expectedArmourToward(shooter.body.position)
        val distance = shooter.distanceToM(target)
        val crossingSpeed = crossingSpeedM(shooter, target, distance)

        var best = 0f
        for (turret in shooter.turrets) {
            if (!turret.isOperational()) continue
            if (distance > turret.effectiveRangeM) continue
            val gun = turret.projectileStats
            // Relative crossing motion disperses the shot: the faster the target crosses this shooter's
            // line of sight, the larger the required lead and the lead error — so a fast crosser is
            // rated harder to hit. A faster shell needs less lead, so it is penalised less. leadFactor ∈
            // (0,1], = 1 when there is no crossing motion. Uses relative velocity, so a shooter matching
            // the target's motion still reads it as easy (consistent with the lead-aim solver).
            val leadFactor = gun.speed / (gun.speed + crossingSpeed)
            val hitChance = hitChance(evasion, gun.toHitModifier) * leadFactor
            val expected = expectedDamage(gun, effectiveApAt(gun, distance), armour)
            val gunScore = hitChance * expected
            if (gunScore > best) best = gunScore
        }
        return best
    }

    /**
     * **Fire-reservation estimator (U12, R13):** the expected deposited damage a *single* shot from
     * [gun], fired from [shooterPosition] at [target], will contribute — the discounted quantity a
     * salvo reserves against its intended target in the [jez.lastfleetprotocol.prototype.components.game.combat.FireReservationLedger].
     *
     * ```
     * deposit = hitLikelihood(evasion, U3 deviation curve) × expectedDeposit(AP/HE incl. U3 over-pen)
     * ```
     *
     * Deliberately **resolver-faithful**, so the reservation matches what the round will actually do
     * (KTD: estimator and resolver share assumptions). It reuses the *same* U3 models the
     * [KineticImpactResolver] applies at impact:
     * - **hit likelihood** — the resolver's step-1 combination of evasion-vs-to-hit with the U3
     *   [KineticImpactResolver.geometricHitFactor] (range × target size × crossing motion), *not* the
     *   [score] `leadFactor` heuristic, which would double-count motion and diverge from the resolver.
     * - **expected deposit** — the AP no-fuse / clean-fuse / true-overpen branches of the resolver,
     *   with the true-overpen branch using the resolver's own [KineticImpactResolver.overpenDepositFraction]
     *   (the U3 class-differential deposit curve) rather than the coarse flat fraction [score] uses.
     *
     * Observable inputs only (R7b): [target] armour class + facet layout via [Ship.expectedArmourToward],
     * its authored [Ship.evasionModifier], size and live velocity. Pure float math, no RNG (the
     * resolver's per-shot variance is replaced by its mean, exactly as [score] does). 0 for a target
     * with no belt (everything penetrates a hull-less fixture ⇒ falls back to full damage anyway).
     */
    fun expectedDeposit(shooterPosition: SceneOffset, target: Ship, gun: ProjectileStats): Float {
        val armour = target.expectedArmourToward(shooterPosition)
        val distance = distanceFrom(shooterPosition, target)
        val crossSpeed = crossSpeedTowardLos(shooterPosition, target, distance)
        val effAp = effectiveApAt(gun, distance)
        // Hit likelihood, faithful to KineticImpactResolver.resolve step 1 (evasion + U3 deviation).
        val baseMiss = (target.evasionModifier - gun.toHitModifier)
            .coerceIn(0f, 1f - KineticImpactResolver.MIN_HIT_CHANCE)
        val hitGeom = KineticImpactResolver.geometricHitFactor(gun, distance, target.targetSizeM, crossSpeed)
        val missChance = if (hitGeom >= 1f) {
            baseMiss
        } else {
            (1f - (1f - baseMiss) * hitGeom).coerceIn(0f, 1f - KineticImpactResolver.MIN_HIT_CHANCE)
        }
        val hitChance = 1f - missChance
        return hitChance * expectedDepositGivenHit(gun, effAp, armour)
    }

    /**
     * Resolver-faithful expected damage *given a hit* — the mean-value analogue of the AP/HE branches
     * in [KineticImpactResolver], differing from [expectedDamage] only in using the U3 over-pen
     * deposit curve ([KineticImpactResolver.overpenDepositFraction]) for the true-overpen branch, so
     * the reservation matches the resolver's class-differential deposit rather than a flat fraction.
     */
    private fun expectedDepositGivenHit(gun: ProjectileStats, effAp: Float, armour: ArmourStats): Float =
        when (gun.ammoType) {
            AmmoType.AP -> when {
                effAp < armour.hardness ->
                    gun.damage * KineticImpactResolver.AP_NO_FUSE_SURFACE_FRACTION
                gun.apOverpenCutoff > 0f && (effAp - armour.hardness) > gun.apOverpenCutoff ->
                    gun.damage * KineticImpactResolver.overpenDepositFraction(gun, effAp - armour.hardness)
                else -> gun.effectiveBurstDamage
            }
            AmmoType.HE -> {
                val compromised = gun.hePierceCompromiseThreshold > 0f &&
                    armour.density <= gun.hePierceCompromiseThreshold
                if (compromised) gun.effectiveBurstDamage
                else gun.effectiveBurstDamage * KineticImpactResolver.HE_SURFACE_PAYLOAD_FRACTION
            }
        }

    /** Straight-line distance (metres) from [shooterPosition] to [target]'s centre. */
    private fun distanceFrom(shooterPosition: SceneOffset, target: Ship): Float {
        val dx = target.body.position.x.raw - shooterPosition.x.raw
        val dy = target.body.position.y.raw - shooterPosition.y.raw
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * The target's speed **perpendicular to the line of sight** from [shooterPosition] — the lead-error
     * axis the resolver's deviation motion term reads. Matches how `Bullet` derives `targetCrossSpeed`
     * for [KineticImpactResolver.resolve] (target velocity's component across the shot direction). 0
     * when coincident (no defined line of sight).
     */
    private fun crossSpeedTowardLos(shooterPosition: SceneOffset, target: Ship, distance: Float): Float {
        if (distance < 1f) return 0f
        val ux = (target.body.position.x.raw - shooterPosition.x.raw) / distance
        val uy = (target.body.position.y.raw - shooterPosition.y.raw) / distance
        val vx = target.velocity.x.raw
        val vy = target.velocity.y.raw
        val along = vx * ux + vy * uy
        val px = vx - along * ux
        val py = vy - along * uy
        return sqrt(px * px + py * py)
    }

    /**
     * Magnitude of the target's velocity **relative to the shooter**, projected perpendicular to the
     * line of sight (the crossing component `|los × relVel|`). This is the motion that drives lead and
     * lead error; radial closing/opening motion barely affects aim, so it is excluded. Reads both
     * ships' velocities. 0 when coincident (no defined line of sight).
     */
    private fun crossingSpeedM(shooter: Ship, target: Ship, distance: Float): Float {
        if (distance < 1f) return 0f
        val lx = (target.body.position.x.raw - shooter.body.position.x.raw) / distance
        val ly = (target.body.position.y.raw - shooter.body.position.y.raw) / distance
        val rvx = target.velocity.x.raw - shooter.velocity.x.raw
        val rvy = target.velocity.y.raw - shooter.velocity.y.raw
        return abs(lx * rvy - ly * rvx)
    }

    /**
     * Hit chance = 1 − miss chance, mirroring [KineticImpactResolver] R15: evasion raises the miss
     * rate against the shell's to-hit, clamped so a target is never over-100%-hittable nor strictly
     * un-hittable (floor [KineticImpactResolver.MIN_HIT_CHANCE]).
     */
    private fun hitChance(evasion: Float, toHitModifier: Float): Float {
        val missChance = (evasion - toHitModifier).coerceIn(0f, 1f - KineticImpactResolver.MIN_HIT_CHANCE)
        return 1f - missChance
    }

    /**
     * Drag-decayed penetration at [distance], plus the resolver's mean AP variance. The drag model
     * `v(t) = v0·e^{−k·t}` integrates to a speed-at-distance of `v0 − k·d`, so the speed ratio is the
     * clean linear `1 − dragK·d/speed` (no drag ⇒ ratio 1). Clamped ≥ 0 for shells that would expire
     * short. HE ignores this (it never fails by hardness) but the term is cheap and unused there.
     */
    private fun effectiveApAt(gun: ProjectileStats, distance: Float): Float {
        val speedRatio = if (gun.dragK > 0f) (1f - gun.dragK * distance / gun.speed) else 1f
        val currentPenetration = gun.armourPiercing * speedRatio.coerceAtLeast(0f)
        return currentPenetration + AP_VARIANCE_MEAN
    }

    /**
     * Expected damage a single shot deposits — the mean-value analogue of [KineticImpactResolver]'s
     * AP/HE resolution against the target's [armour], using its published shaping fractions so the
     * scorer never drifts from the real model.
     */
    private fun expectedDamage(gun: ProjectileStats, effAp: Float, armour: ArmourStats): Float =
        when (gun.ammoType) {
            AmmoType.AP -> when {
                // Too thick to fuse: only the surface chip lands (no internal burst).
                effAp < armour.hardness ->
                    gun.damage * KineticImpactResolver.AP_NO_FUSE_SURFACE_FRACTION
                // True-overpen vs light armour: punches clean through, deposits little.
                gun.apOverpenCutoff > 0f && (effAp - armour.hardness) > gun.apOverpenCutoff ->
                    gun.damage * KineticImpactResolver.AP_OVERPEN_DAMAGE_FRACTION
                // Clean fuse: the full burst payload.
                else -> gun.effectiveBurstDamage
            }
            AmmoType.HE -> {
                val compromised = gun.hePierceCompromiseThreshold > 0f &&
                    armour.density <= gun.hePierceCompromiseThreshold
                // Compromised facing ⇒ full-payload pierce; else a partial-payload surface strip.
                if (compromised) gun.effectiveBurstDamage
                else gun.effectiveBurstDamage * KineticImpactResolver.HE_SURFACE_PAYLOAD_FRACTION
            }
        }

    /** Straight-line distance in metres between [this] shooter and [other]. */
    private fun Ship.distanceToM(other: Ship): Float {
        val dx = other.body.position.x.raw - body.position.x.raw
        val dy = other.body.position.y.raw - body.position.y.raw
        return sqrt(dx * dx + dy * dy)
    }
}
