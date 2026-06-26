package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Outcome of a kinetic projectile impact against a ship.
 */
sealed interface ImpactOutcome {
    /** Projectile missed entirely — bullet continues. */
    data object Miss : ImpactOutcome

    /** Projectile ricocheted off armour at a shallow angle — bullet destroyed. */
    data object Ricochet : ImpactOutcome

    /** Projectile struck armour but failed to penetrate — bullet destroyed. */
    data object Deflect : ImpactOutcome

    /** Projectile penetrated armour — bullet destroyed, damage applied. */
    data class Penetrate(
        val damage: Float,
        val armourPiercing: Float,
    ) : ImpactOutcome
}

/**
 * Stateless resolver for the kinetic impact chain:
 * hit check → ricochet → penetration → penetrating hit.
 *
 * Accepts a [Random] parameter for testability.
 */
object KineticImpactResolver {

    /** Multiplier for the ricochet threshold: cos(angle) < hardness * RICOCHET_FACTOR → ricochet. */
    const val RICOCHET_FACTOR = 0.05f

    /** Random variance applied to armour-piercing during the penetration check. */
    const val AP_VARIANCE = 0.2f

    /**
     * Resolve the full kinetic impact chain.
     *
     * @param projectile Stats of the incoming projectile (damage, toHitModifier, etc.).
     * @param currentPenetration The projectile's penetration value at impact time.
     *        Item C unit 2 introduces drag-aware decay: at the muzzle this equals
     *        [ProjectileStats.armourPiercing] (the brainstorm's `basePenetration`); at long
     *        range it can drop to a fraction of that. The penetration check (step 3)
     *        and the [ImpactOutcome.Penetrate.armourPiercing] passed to
     *        downstream damage routing both use this decayed value.
     * @param velocity Bullet velocity vector in world space (post-drag).
     * @param contactNormal Surface normal at the point of impact (unit vector pointing outward from the target hull).
     * @param armour Target ship's armour stats.
     * @param combatStats Target ship's combat stats (evasion).
     * @param random Random source — override for deterministic tests.
     */
    fun resolve(
        projectile: ProjectileStats,
        currentPenetration: Float,
        velocity: SceneOffset,
        contactNormal: SceneOffset,
        armour: ArmourStats,
        combatStats: CombatStats,
        random: Random = Random.Default,
    ): ImpactOutcome {
        // 1. Hit check: random + toHitModifier vs evasionModifier
        val hitRoll = random.nextFloat() + projectile.toHitModifier
        if (hitRoll < combatStats.evasionModifier) {
            return ImpactOutcome.Miss
        }

        // Directional armour (Phase 3 Unit 5, R4): resolve the struck facing's effective armour
        // from the outward contact normal, so a head-on hit reads the front profile, a beam hit the
        // side, a stern hit the rear (blended smoothly between — no hardness cliff). Uniform armour
        // (multipliers = 1) resolves to itself, so legacy behaviour is unchanged.
        val struck = armour.forNormal(contactNormal.x.raw, contactNormal.y.raw)

        // 2. Ricochet check: cos(angle of incidence) = abs(dot(normalize(velocity), contactNormal))
        val cosAngle = absDot(normalize(velocity), contactNormal)
        if (cosAngle < struck.hardness * RICOCHET_FACTOR) {
            return ImpactOutcome.Ricochet
        }

        // 3. Penetration check: drag-decayed AP + random variance vs hardness
        val effectiveAP = currentPenetration + random.nextFloat() * AP_VARIANCE
        if (effectiveAP < struck.hardness) {
            return ImpactOutcome.Deflect
        }

        // 4. Penetrating hit — pass the decayed penetration on to downstream damage routing
        return ImpactOutcome.Penetrate(
            damage = projectile.damage,
            armourPiercing = currentPenetration,
        )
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
