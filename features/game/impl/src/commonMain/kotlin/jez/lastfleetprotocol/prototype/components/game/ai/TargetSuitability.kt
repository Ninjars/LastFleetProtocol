package jez.lastfleetprotocol.prototype.components.game.ai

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
