package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Deterministic random that returns a fixed sequence of floats.
 */
private class FixedRandom(private val values: List<Float>) : Random() {
    private var index = 0

    override fun nextFloat(): Float {
        val value = values[index % values.size]
        index++
        return value
    }

    override fun nextBits(bitCount: Int): Int = 0
}

class KineticImpactResolverTest {

    private fun defaultProjectile(
        damage: Float = 20f,
        armourPiercing: Float = 5f,
        toHitModifier: Float = 0.3f,
        speed: Float = 100f,
    ) = ProjectileStats(
        damage = damage,
        armourPiercing = armourPiercing,
        toHitModifier = toHitModifier,
        speed = speed,
        lifetimeMs = 5000,
    )

    private fun defaultArmour(
        hardness: Float = 3f,
        density: Float = 5f,
    ) = ArmourStats(hardness = hardness, density = density)

    // Velocity heading roughly straight at the target (into -Y direction)
    private val headOnVelocity = SceneOffset(0f.sceneUnit, (-100f).sceneUnit)
    // Normal pointing outward from target (toward bullet, i.e. +Y)
    private val headOnNormal = SceneOffset(0f.sceneUnit, 1f.sceneUnit)

    // --- Hit check tests ---

    @Test
    fun highToHit_lowEvasion_hits() {
        // random=0.5 + toHit=0.3 = 0.8 >= evasion=0.2 → hit
        val projectile = defaultProjectile(toHitModifier = 0.3f, armourPiercing = 10f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = projectile.armourPiercing,
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.2f),
            random = FixedRandom(listOf(0.5f, 0.5f)),
        )
        assertIs<ImpactOutcome.Penetrate>(result)
    }

    // --- Directional armour (Unit 5, R4): the resolver reads the struck facing's armour ---

    @Test
    fun directionalArmour_frontDeflects_whereRearWouldPenetrate() {
        // Same shell, same penetration: a tough front facing deflects it, the weak rear lets it
        // through — the only difference is the struck facing, derived from the contact normal.
        val armour = ArmourStats(hardness = 5f, density = 5f, frontMultiplier = 2f, rearMultiplier = 0.4f)
        val projectile = defaultProjectile(toHitModifier = 0.3f, armourPiercing = 4f)
        val combat = CombatStats(evasionModifier = 0f)

        // Front hit: normal +X, velocity into −X. struck hardness = 5×2 = 10 > pen 4 → Deflect.
        val front = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = 4f,
            velocity = SceneOffset((-100f).sceneUnit, 0f.sceneUnit),
            contactNormal = SceneOffset(1f.sceneUnit, 0f.sceneUnit),
            armour = armour,
            combatStats = combat,
            random = FixedRandom(listOf(0.5f, 0f)),
        )
        assertIs<ImpactOutcome.Deflect>(front)

        // Stern hit: normal −X, velocity into +X. struck hardness = 5×0.4 = 2 < pen 4 → Penetrate.
        val rear = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = 4f,
            velocity = SceneOffset(100f.sceneUnit, 0f.sceneUnit),
            contactNormal = SceneOffset((-1f).sceneUnit, 0f.sceneUnit),
            armour = armour,
            combatStats = combat,
            random = FixedRandom(listOf(0.5f, 0f)),
        )
        assertIs<ImpactOutcome.Penetrate>(rear)
    }

    @Test
    fun toHitJustBelowEvasion_misses() {
        // random=0.1 + toHit=0.1 = 0.2 < evasion=0.5 → miss
        val projectile = defaultProjectile(toHitModifier = 0.1f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = projectile.armourPiercing,
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(),
            combatStats = CombatStats(evasionModifier = 0.5f),
            random = FixedRandom(listOf(0.1f)),
        )
        assertIs<ImpactOutcome.Miss>(result)
    }

    // --- Ricochet test ---

    @Test
    fun shallowAngle_highHardness_ricochets() {
        // Velocity nearly parallel to hull surface → very low cos(angle) with normal
        val grazingVelocity = SceneOffset(100f.sceneUnit, 0.1f.sceneUnit)
        val surfaceNormal = SceneOffset(0f.sceneUnit, 1f.sceneUnit)

        // cos(angle) ≈ 0.001, threshold = hardness(10) * 0.05 = 0.5 → ricochet
        val projectile = defaultProjectile(toHitModifier = 0.5f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = projectile.armourPiercing,
            velocity = grazingVelocity,
            contactNormal = surfaceNormal,
            armour = ArmourStats(hardness = 10f, density = 5f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f)),
        )
        assertIs<ImpactOutcome.Ricochet>(result)
    }

    // --- Deflection test ---

    @Test
    fun lowAP_highHardness_deflects() {
        // AP=1 + random(0.0)*0.2 = 1.0 < hardness=3.0 → deflect
        val projectile = defaultProjectile(toHitModifier = 0.5f, armourPiercing = 1f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = projectile.armourPiercing,
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f, 0.0f)), // hit roll, then AP variance roll
        )
        assertIs<ImpactOutcome.Deflect>(result)
    }

    // --- Penetrate test ---

    @Test
    fun penetrate_returnsCorrectDamage() {
        // random=0.5 + toHit=0.3 = 0.8 >= evasion=0.2 → hit
        // Head-on: cos(angle) ≈ 1.0 >= hardness(3)*0.05=0.15 → no ricochet
        // AP=10 + random(0.5)*0.2 = 10.1 >= hardness=3 → penetrate
        val projectile = defaultProjectile(damage = 25f, armourPiercing = 10f, toHitModifier = 0.3f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = projectile.armourPiercing,
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.2f),
            random = FixedRandom(listOf(0.5f, 0.5f)),
        )
        assertIs<ImpactOutcome.Penetrate>(result)
        assertEquals(25f, result.damage)
        assertEquals(10f, result.armourPiercing)
    }

    // --- Edge case: exactly at evasion threshold ---

    @Test
    fun hitRoll_exactlyEqualsEvasion_hits() {
        // random=0.2 + toHit=0.3 = 0.5 >= evasion=0.5 → hit (not miss)
        val projectile = defaultProjectile(toHitModifier = 0.3f, armourPiercing = 10f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = projectile.armourPiercing,
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.5f),
            random = FixedRandom(listOf(0.2f, 0.5f)),
        )
        // Should not be a miss
        assertIs<ImpactOutcome.Penetrate>(result)
    }

    // --- Drag-aware penetration tests (Item C, unit 2) ---

    @Test
    fun decayedPenetration_dropsBelowHardness_deflects() {
        // Item C unit 2: drag-aware penetration. Bullet's muzzle armourPiercing = 10
        // is well above hardness=5, but after drag decay currentPenetration = 4
        // (60% of muzzle). With AP variance random=0.0, effectiveAP = 4 < hardness
        // → deflect, not penetrate. Pins the C/E semantic that drag-aware penetration
        // reaches the resolver during C, not just E.
        val projectile = defaultProjectile(toHitModifier = 0.5f, armourPiercing = 10f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = 4f, // decayed from 10
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(hardness = 5f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f, 0.0f)), // hit, AP variance 0
        )
        assertIs<ImpactOutcome.Deflect>(result)
    }

    @Test
    fun decayedPenetration_aboveHardness_stillPenetrates_butWithDecayedAp() {
        // Same scenario, but currentPenetration=6 (60% of muzzle 10) is still
        // above hardness=3. Pins that the Penetrate outcome's armourPiercing
        // reflects the decayed value, not the muzzle value.
        val projectile = defaultProjectile(damage = 25f, armourPiercing = 10f, toHitModifier = 0.3f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = 6f, // 60% of muzzle
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.2f),
            random = FixedRandom(listOf(0.5f, 0.5f)),
        )
        assertIs<ImpactOutcome.Penetrate>(result)
        assertEquals(25f, result.damage, "damage is unaffected by drag decay")
        assertEquals(6f, result.armourPiercing, "Penetrate outcome carries the decayed currentPenetration, not muzzle armourPiercing")
    }

    @Test
    fun fullPenetration_atMuzzle_matchesPreItemCBehavior() {
        // Regression check: when currentPenetration == projectile.armourPiercing
        // (i.e. bullet just left the muzzle, no drag decay), the outcome matches
        // pre-item-C behaviour exactly.
        val projectile = defaultProjectile(damage = 25f, armourPiercing = 10f, toHitModifier = 0.3f)
        val result = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = 10f, // == projectile.armourPiercing
            velocity = headOnVelocity,
            contactNormal = headOnNormal,
            armour = defaultArmour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.2f),
            random = FixedRandom(listOf(0.5f, 0.5f)),
        )
        assertIs<ImpactOutcome.Penetrate>(result)
        assertEquals(25f, result.damage)
        assertEquals(10f, result.armourPiercing)
    }
}
