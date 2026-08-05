package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.AmmoType
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.effectiveBurstDamage
import jez.lastfleetprotocol.prototype.components.gamecore.data.hasDeviationCurve
import jez.lastfleetprotocol.prototype.components.gamecore.data.hasOverpenDepositCurve
import jez.lastfleetprotocol.prototype.components.game.managers.Phase2AblationConfig
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Outcome of a kinetic projectile impact against a ship (Phase 3 / U7, R1/R2/R2b).
 *
 * The AP/HE split (R2/R2b) replaces the old flat `Deflect`/`Penetrate` pair with capability-shaped
 * outcomes the caller turns into a story:
 *  - [Ricochet] — a glancing blow bounces off (either ammo), no damage.
 *  - [NoFuse] — AP struck a facing too thick to fuse: it chips + **weakens** the struck segment (R5)
 *    but deposits no internal burst. This is what lets sustained AP eventually open thick armour
 *    (no permanent stalemate) rather than simply bouncing forever.
 *  - [Overpenetrate] — AP punched clean through light armour and out the far side; little damage
 *    (AP is poor against light craft, R2).
 *  - [Burst] — the shared area-burst payload: AP fuses to depth, or HE strips the surface
 *    (`depth == 0`) / pierces a compromised facing. The caller places an [AreaBurst] at the
 *    burst centre it computes from [Burst.depth] in the canonical ship-local frame.
 */
sealed interface ImpactOutcome {
    /** Projectile missed entirely — bullet continues, may still hit others. */
    data object Miss : ImpactOutcome

    /** Projectile glanced off armour at a shallow angle — bullet destroyed, no damage. */
    data object Ricochet : ImpactOutcome

    /**
     * AP failed to fuse through the struck facing (R2): a surface chip plus persistent armour
     * **weakening** of the struck segment (R5). [surfaceDamage] is the small payload deposited at the
     * contact point; [weakenAmount] is the punishment fed to the struck [ArmourSegment]. Combined-arms
     * currency — repeated no-fuse AP hits soften a facing for a later pierce.
     */
    data class NoFuse(
        val surfaceDamage: Float,
        val weakenAmount: Float,
        val armourPiercing: Float,
    ) : ImpactOutcome

    /**
     * AP over-penetrated light armour and exited the far side (R2): deposits only [damage] (small).
     * The marker reads as a through-and-through, not a kill.
     */
    data class Overpenetrate(val damage: Float) : ImpactOutcome

    /**
     * A terminal area-burst (R3): the caller positions an [AreaBurst] at the contact point advanced
     * [depth] metres inward along the projectile's travel in the canonical ship-local frame
     * (`depth == 0` ⇒ a surface burst — HE's non-pierce strip / AP point fuse). [radius] and [payload]
     * size the burst; [armourPiercing] drives module absorption; [weakenAmount] is applied to every
     * external segment the burst reaches (R5 — HE's surface strip carries a large value).
     */
    data class Burst(
        val depth: Float,
        val radius: Float,
        val payload: Float,
        val armourPiercing: Float,
        val weakenAmount: Float,
    ) : ImpactOutcome
}

/**
 * Stateless resolver for the kinetic impact chain (R1): hit check → ricochet → **ammo-typed**
 * resolution (R2 AP / R2b HE). Closed-form and allocation-free; every stochastic draw comes from the
 * injected [Random] so a fixed seed replays identically (KTD8).
 *
 * The resolver is told the struck facing's **already-direction-resolved, currently-weakened** armour
 * (the caller reads it from the struck [ArmourSegment] via `Ship.struckSegmentFor`) — so directional
 * resolution and weakening live in one place (`ArmourSegments`), and the resolver no longer applies
 * `ArmourStats.forNormal` itself. That also removes the latent rotated-ship bug where `forNormal` was
 * fed a *world*-space normal against ship-relative facings.
 */
object KineticImpactResolver {

    /** Multiplier for the ricochet threshold: cos(angle) < hardness * RICOCHET_FACTOR → ricochet. */
    const val RICOCHET_FACTOR = 0.05f

    /** Random variance applied to armour-piercing during the AP penetration check. */
    const val AP_VARIANCE = 0.2f

    // --- To-hit (R15) ---

    /**
     * Floor on a projectile's hit chance, no matter how much evasion the target stacks (R15).
     *
     * Evasion is *the* focus-fire disperser — it makes a light, fast ship costly to hold under
     * concentrated fire — but it must never make one strictly un-hittable, or sustained pressure
     * could never finish it (the inverse of an unkillable cripple). Capping miss chance at
     * `1 - MIN_HIT_CHANCE` guarantees concentrated fire always connects eventually. Placeholder
     * value; R16 / U11 tunes against the validation fleet.
     */
    const val MIN_HIT_CHANCE = 0.05f

    // --- AP shaping (placeholders, R16 / U11 tunes) ---

    /** Fraction of [ProjectileStats.damage] an AP no-fuse hit chips into surface modules. */
    const val AP_NO_FUSE_SURFACE_FRACTION = 0.1f

    /** Fraction of [ProjectileStats.damage] an AP no-fuse hit feeds the struck segment as weakening. */
    const val AP_NO_FUSE_WEAKEN_FRACTION = 0.5f

    /**
     * Legacy flat fraction of [ProjectileStats.damage] an AP over-penetration deposits on its way
     * through, used when the weapon does **not** author the U3 penetration-margin deposit curve
     * ([ProjectileStats.hasOverpenDepositCurve] false). Guns that author the curve replace this with a
     * margin-dependent fraction (see [overpenDepositFraction]); guns that don't stay byte-identical.
     */
    const val AP_OVERPEN_DAMAGE_FRACTION = 0.1f

    /** Fraction of the burst payload fed back into the struck segment as the entry-hole weakening. */
    const val AP_BURST_ENTRY_WEAKEN_FRACTION = 0.25f

    // --- HE shaping (placeholders, R16 / U11 tunes) ---

    /** Fraction of the burst payload an HE *surface strip* (non-pierce) actually deposits as damage. */
    const val HE_SURFACE_PAYLOAD_FRACTION = 0.5f

    /** Fraction of the burst payload an HE surface strip feeds external segments as weakening (R5). */
    const val HE_STRIP_WEAKEN_FRACTION = 1.0f

    /** Fraction of the burst payload an HE *pierce* (compromised facing) feeds the struck segment. */
    const val HE_PIERCE_WEAKEN_FRACTION = 0.25f

    /**
     * Resolve the full kinetic impact chain.
     *
     * Random draw order (so deterministic-seed tests can predict the stream):
     *  1. hit roll;
     *  2. AP only: the AP-variance roll; HE only, and only once the facing is compromised: the
     *     random pierce-depth roll. (Miss/Ricochet return before any second draw.)
     *
     * @param projectile incoming projectile stats (damage, ammo type, burst + AP/HE shaping fields).
     * @param currentPenetration the projectile's penetration at impact time (drag-decayed by `Bullet`).
     * @param velocity bullet velocity vector — must share a frame with [surfaceNormal] (incidence is
     *        a frame-invariant `abs(dot)`); `Bullet` passes both in world space.
     * @param surfaceNormal outward unit normal of the struck facing, same frame as [velocity].
     * @param armour the struck facing's **current** (weakened, direction-resolved) armour.
     * @param combatStats target ship's combat stats (evasion).
     * @param rangeM distance (scene units ≈ metres) the projectile has flown from muzzle to impact —
     *        drives the U3 weapon-authored deviation curve (R12). 0 ⇒ point-blank / unknown.
     * @param targetSizeM the struck ship's characteristic size (largest hull dimension). Larger
     *        targets are geometrically easier to hit under deviation (R12). 0 ⇒ deviation disabled.
     * @param targetCrossSpeed the target's speed perpendicular to the shot's line of travel — the
     *        motion term of the deviation curve (R12). 0 ⇒ a stationary/head-on target.
     * @param random deterministic per-projectile source (KTD8); defaults to [Random.Default].
     */
    fun resolve(
        projectile: ProjectileStats,
        currentPenetration: Float,
        velocity: SceneOffset,
        surfaceNormal: SceneOffset,
        armour: ArmourStats,
        combatStats: CombatStats,
        rangeM: Float = 0f,
        targetSizeM: Float = 0f,
        targetCrossSpeed: Float = 0f,
        random: Random = Random.Default,
    ): ImpactOutcome {
        // 1. Hit check (R15 evasion + R12 deviation): the target's evasion raises the miss rate
        // against the projectile's to-hit — the focus-fire disperser — and the weapon's
        // range-dependent geometric deviation ([geometricHitFactor]) shrinks the hit chance further
        // against small, fast, distant targets while leaving large slow ones near-unaffected.
        // Clamped to sane bounds: a target can be hard to hit but never strictly un-hittable (hit
        // chance floored at MIN_HIT_CHANCE), and to-hit outstripping evasion never drives the hit
        // chance over 100% (miss chance floored at 0). When the weapon authors no deviation curve the
        // factor is exactly 1f, so this consumes the same single draw against the same threshold as
        // before — a weapon that doesn't opt in is byte-identical to today.
        val baseMissChance = (combatStats.evasionModifier - projectile.toHitModifier)
            .coerceIn(0f, 1f - MIN_HIT_CHANCE)
        val hitGeom = geometricHitFactor(projectile, rangeM, targetSizeM, targetCrossSpeed)
        val missChance = if (hitGeom >= 1f) {
            baseMissChance
        } else {
            (1f - (1f - baseMissChance) * hitGeom).coerceIn(0f, 1f - MIN_HIT_CHANCE)
        }
        if (random.nextFloat() < missChance) {
            return ImpactOutcome.Miss
        }

        // 2. Ricochet check (both ammo types): a shallow incidence glances off a hard facing.
        val cosAngle = absDot(normalize(velocity), normalize(surfaceNormal))
        if (cosAngle < armour.hardness * RICOCHET_FACTOR) {
            return ImpactOutcome.Ricochet
        }

        // 3. Ammo-typed resolution.
        return when (projectile.ammoType) {
            AmmoType.AP -> resolveAp(projectile, currentPenetration, armour, random)
            AmmoType.HE -> resolveHe(projectile, currentPenetration, armour, random)
        }
    }

    /**
     * AP (R2): deflect-grade no-fuse / clean pierce-to-depth / true-overpen tail. The penetration
     * check is drag-decayed AP + variance vs the struck facing's current hardness; the overpen margin
     * drives both the depth trace and the light-armour pass-through.
     */
    private fun resolveAp(
        projectile: ProjectileStats,
        currentPenetration: Float,
        armour: ArmourStats,
        random: Random,
    ): ImpactOutcome {
        val effectiveAP = currentPenetration + random.nextFloat() * AP_VARIANCE
        if (effectiveAP < armour.hardness) {
            // Too thick to fuse — chip and weaken the facing (R5), no internal burst.
            return ImpactOutcome.NoFuse(
                surfaceDamage = projectile.damage * AP_NO_FUSE_SURFACE_FRACTION,
                weakenAmount = projectile.damage * AP_NO_FUSE_WEAKEN_FRACTION,
                armourPiercing = currentPenetration,
            )
        }

        val overpenMargin = effectiveAP - armour.hardness
        // True-overpen vs light armour: punches clean through, deposits little (AP poor vs light
        // craft). U3 (R15): the deposited fraction is now penetration-margin-dependent for weapons
        // that author the curve — a shell that hugely out-penetrates thin armour passes cleaner and
        // deposits *less* — while unauthored weapons keep the legacy flat fraction (byte-identical).
        if (projectile.apOverpenCutoff > 0f && overpenMargin > projectile.apOverpenCutoff) {
            return ImpactOutcome.Overpenetrate(
                damage = projectile.damage * overpenDepositFraction(projectile, overpenMargin),
            )
        }

        // Clean pierce: fuse depth ∝ damage × overpen-margin (depth 0 ⇒ surface fuse if uncoeffed).
        val depth = (projectile.damage * overpenMargin * projectile.apDepthCoefficient).coerceAtLeast(0f)
        val payload = projectile.effectiveBurstDamage
        return ImpactOutcome.Burst(
            depth = depth,
            radius = projectile.burstRadius,
            payload = payload,
            armourPiercing = currentPenetration,
            weakenAmount = payload * AP_BURST_ENTRY_WEAKEN_FRACTION,
        )
    }

    /**
     * HE (R2b): HE never fails by hardness — it either detonates on the surface (stripping armour and
     * killing exposed modules) while the facing is intact, or, once that facing's density has been
     * weakened to/below [ProjectileStats.hePierceCompromiseThreshold], pierces to a random short depth
     * for a large internal burst.
     */
    private fun resolveHe(
        projectile: ProjectileStats,
        currentPenetration: Float,
        armour: ArmourStats,
        random: Random,
    ): ImpactOutcome {
        val payload = projectile.effectiveBurstDamage
        val compromised = projectile.hePierceCompromiseThreshold > 0f &&
            armour.density <= projectile.hePierceCompromiseThreshold
        if (!compromised) {
            // Surface strip: partial-payload surface burst, heavy segment weakening (opens the facing).
            return ImpactOutcome.Burst(
                depth = 0f,
                radius = projectile.burstRadius,
                payload = payload * HE_SURFACE_PAYLOAD_FRACTION,
                armourPiercing = currentPenetration,
                weakenAmount = payload * HE_STRIP_WEAKEN_FRACTION,
            )
        }
        // Compromised facing — pierce to a random short depth, full payload.
        val depth = random.nextFloat() * projectile.heMaxPierceDepth
        return ImpactOutcome.Burst(
            depth = depth,
            radius = projectile.burstRadius,
            payload = payload,
            armourPiercing = currentPenetration,
            weakenAmount = payload * HE_PIERCE_WEAKEN_FRACTION,
        )
    }

    /**
     * The U3 range-dependent geometric hit factor (R12): a multiplier in `(0, 1]` applied to the base
     * hit chance. Effective lateral shot spread grows with range (`deviationPerMeter`), a motion
     * lead-error term (`deviationMotionCoefficient × crossSpeed × range`), and an authored point-blank
     * floor (`deviationBaseM`); the hit factor is `size / (size + spread)`, so a large target stays
     * near 1 while a small/fast/distant one falls toward 0. Returns exactly 1f (no effect) when the
     * weapon authors no deviation curve or the target size is unknown — the legacy path.
     *
     * **`internal` (U12):** the fire-reservation estimator ([TargetSuitability.expectedDeposit])
     * reuses this exact factor so a salvo's reserved hit-likelihood matches the resolver's actual
     * one — estimator and resolver share the single U3 deviation model (no drift).
     */
    internal fun geometricHitFactor(
        projectile: ProjectileStats,
        rangeM: Float,
        targetSizeM: Float,
        targetCrossSpeed: Float,
    ): Float {
        // U6 (R20c) ablation lever: when deviation is disabled, every authored curve reads as absent so
        // shots resolve on the legacy point-blank path. Baseline `true` is a no-op (byte-identical).
        if (!Phase2AblationConfig.DEVIATION_ENABLED) return 1f
        if (!projectile.hasDeviationCurve || targetSizeM <= 0f) return 1f
        val range = rangeM.coerceAtLeast(0f)
        val spread = projectile.deviationBaseM +
            projectile.deviationPerMeter * range +
            projectile.deviationMotionCoefficient * targetCrossSpeed.coerceAtLeast(0f) * range
        if (spread <= 0f) return 1f
        return (targetSizeM / (targetSizeM + spread)).coerceIn(0f, 1f)
    }

    /**
     * The U3 over-penetration deposited-damage fraction (R15). For a weapon that authors the curve
     * ([ProjectileStats.hasOverpenDepositCurve]) the fraction falls linearly from
     * `apOverpenMaxDepositFraction` (at the over-pen boundary) to `apOverpenMinDepositFraction` once
     * the penetration margin has run `apOverpenFalloffMargin` past the cutoff — heavy fire that hugely
     * out-penetrates thin light armour deposits almost nothing. Unauthored weapons return the legacy
     * flat [AP_OVERPEN_DAMAGE_FRACTION] (byte-identical to pre-U3 behaviour).
     *
     * **`internal` (U12):** the fire-reservation estimator ([TargetSuitability.expectedDeposit])
     * reuses this so a reserved over-pen contribution matches the resolver's actual deposit fraction.
     */
    internal fun overpenDepositFraction(projectile: ProjectileStats, overpenMargin: Float): Float {
        if (!projectile.hasOverpenDepositCurve) return AP_OVERPEN_DAMAGE_FRACTION
        val excess = (overpenMargin - projectile.apOverpenCutoff).coerceAtLeast(0f)
        val t = if (projectile.apOverpenFalloffMargin > 0f) {
            (excess / projectile.apOverpenFalloffMargin).coerceIn(0f, 1f)
        } else {
            1f
        }
        return projectile.apOverpenMaxDepositFraction +
            (projectile.apOverpenMinDepositFraction - projectile.apOverpenMaxDepositFraction) * t
    }

    private fun normalize(v: SceneOffset): SceneOffset {
        val vx = v.x.raw
        val vy = v.y.raw
        val len = sqrt(vx * vx + vy * vy)
        if (len < 1e-8f) return SceneOffset(0f.sceneUnit, 0f.sceneUnit)
        return SceneOffset((vx / len).sceneUnit, (vy / len).sceneUnit)
    }

    private fun absDot(a: SceneOffset, b: SceneOffset): Float {
        return abs(a.x.raw * b.x.raw + a.y.raw * b.y.raw)
    }
}
