package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.AmmoType
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Deterministic random that returns a fixed sequence of floats (cycled).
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

/**
 * Pins the AP/HE-branched kinetic resolution (Phase 3 / U7c, R1/R2/R2b). The resolver is fed the
 * struck facing's already-direction-resolved, currently-weakened [ArmourStats] (the caller reads it
 * from the struck `ArmourSegment`), so these tests pass armour directly rather than relying on the
 * resolver to apply `forNormal`. Draw order: hit roll, then (AP) the AP-variance roll / (HE, only
 * once compromised) the random pierce-depth roll.
 */
class KineticImpactResolverTest {

    private fun apProjectile(
        damage: Float = 20f,
        armourPiercing: Float = 10f,
        toHitModifier: Float = 0.3f,
        burstRadius: Float = 5f,
        burstDamage: Float = 0f,
        apDepthCoefficient: Float = 0f,
        apOverpenCutoff: Float = 0f,
    ) = ProjectileStats(
        damage = damage,
        armourPiercing = armourPiercing,
        toHitModifier = toHitModifier,
        speed = 100f,
        lifetimeMs = 5000,
        ammoType = AmmoType.AP,
        burstRadius = burstRadius,
        burstDamage = burstDamage,
        apDepthCoefficient = apDepthCoefficient,
        apOverpenCutoff = apOverpenCutoff,
    )

    private fun heProjectile(
        damage: Float = 20f,
        toHitModifier: Float = 0.3f,
        burstRadius: Float = 5f,
        burstDamage: Float = 0f,
        hePierceCompromiseThreshold: Float = 0f,
        heMaxPierceDepth: Float = 0f,
    ) = ProjectileStats(
        damage = damage,
        armourPiercing = 10f,
        toHitModifier = toHitModifier,
        speed = 100f,
        lifetimeMs = 5000,
        ammoType = AmmoType.HE,
        burstRadius = burstRadius,
        burstDamage = burstDamage,
        hePierceCompromiseThreshold = hePierceCompromiseThreshold,
        heMaxPierceDepth = heMaxPierceDepth,
    )

    private fun armour(hardness: Float = 3f, density: Float = 5f) = ArmourStats(hardness, density)

    // Velocity straight into the target (−Y); outward surface normal points back at the bullet (+Y).
    private val headOnVelocity = SceneOffset(0f.sceneUnit, (-100f).sceneUnit)
    private val headOnNormal = SceneOffset(0f.sceneUnit, 1f.sceneUnit)

    // --- Front-end: hit / miss / ricochet (shared across ammo types) ---

    @Test
    fun toHitBelowEvasion_misses() {
        val result = KineticImpactResolver.resolve(
            projectile = apProjectile(toHitModifier = 0.1f),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(),
            combatStats = CombatStats(evasionModifier = 0.5f),
            random = FixedRandom(listOf(0.1f)), // missChance = 0.5 − 0.1 = 0.4; roll 0.1 < 0.4 → miss
        )
        assertIs<ImpactOutcome.Miss>(result)
    }

    @Test
    fun hitRollExactlyEqualsEvasion_hits() {
        val result = KineticImpactResolver.resolve(
            projectile = apProjectile(toHitModifier = 0.3f, apDepthCoefficient = 0f),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.5f),
            random = FixedRandom(listOf(0.2f, 0.5f)), // missChance = 0.5 − 0.3 = 0.2; roll 0.2 ≮ 0.2 → not a miss
        )
        assertTrue(result !is ImpactOutcome.Miss)
    }

    @Test
    fun shallowAngle_highHardness_ricochets() {
        // Velocity nearly parallel to the hull surface → cos(angle) ≈ 0 < hardness(10)*0.05 = 0.5.
        val grazing = SceneOffset(100f.sceneUnit, 0.1f.sceneUnit)
        val result = KineticImpactResolver.resolve(
            projectile = apProjectile(toHitModifier = 0.5f),
            currentPenetration = 10f,
            velocity = grazing,
            surfaceNormal = SceneOffset(0f.sceneUnit, 1f.sceneUnit),
            armour = armour(hardness = 10f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f)),
        )
        assertIs<ImpactOutcome.Ricochet>(result)
    }

    // --- Evasion → to-hit (R15, U10): the focus-fire disperser, clamped to sane bounds ---

    /**
     * Resolve a head-on AP hit with no to-hit bonus against soft armour, so the *only* thing that
     * decides Miss vs not is the hit roll vs evasion. The trailing `0f` feeds any post-hit AP draw.
     */
    private fun resolveWithEvasion(evasion: Float, toHit: Float, roll: Float): ImpactOutcome =
        KineticImpactResolver.resolve(
            projectile = apProjectile(toHitModifier = toHit),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 1f),
            combatStats = CombatStats(evasionModifier = evasion),
            random = FixedRandom(listOf(roll, 0f)),
        )

    @Test
    fun higherEvasion_yieldsMoreMisses_overFixedRollSequence() {
        val rolls = listOf(0.0f, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f)
        fun missCount(evasion: Float) =
            rolls.count { resolveWithEvasion(evasion = evasion, toHit = 0f, roll = it) is ImpactOutcome.Miss }

        val low = missCount(0.2f)
        val high = missCount(0.6f)
        assertTrue(high > low, "more evasion must disperse more fire (misses: low=$low high=$high)")
    }

    @Test
    fun zeroEvasion_alwaysHits_reproducingPreClampBehaviour() {
        // missChance = (0 − toHit).coerceIn(0, …) = 0 ⇒ no roll can miss, matching the old formula.
        listOf(0.0f, 0.5f, 0.99f).forEach { roll ->
            val result = resolveWithEvasion(evasion = 0f, toHit = 0f, roll = roll)
            assertTrue(result !is ImpactOutcome.Miss, "zero evasion should never miss (roll=$roll)")
        }
    }

    @Test
    fun extremeEvasion_clampedToMinHitChance_stillHittable() {
        // Absurd evasion caps miss chance at 1 − MIN_HIT_CHANCE, so a near-1 roll still connects:
        // the floor guarantees concentrated fire is never strictly shut out.
        val cap = 1f - KineticImpactResolver.MIN_HIT_CHANCE
        assertTrue(
            resolveWithEvasion(evasion = 5f, toHit = 0f, roll = cap + 0.01f) !is ImpactOutcome.Miss,
            "a roll at/above the miss-chance cap must hit even against maximal evasion",
        )
        assertIs<ImpactOutcome.Miss>(
            resolveWithEvasion(evasion = 5f, toHit = 0f, roll = cap - 0.01f),
        )
    }

    @Test
    fun toHitOutstrippingEvasion_neverMisses_noOver100PercentHit() {
        // missChance floored at 0: a generous to-hit can't push the effective hit chance over 100%.
        assertTrue(
            resolveWithEvasion(evasion = 0.1f, toHit = 0.9f, roll = 0.0f) !is ImpactOutcome.Miss,
            "to-hit beyond evasion clamps miss chance to 0 (always hits)",
        )
    }

    // --- AP branch (R2) ---

    @Test
    fun ap_tooThick_noFuses_andWeakens() {
        // currentPenetration 1 + variance 0 = 1 < hardness 3 → no fuse, chip + weaken (R5).
        val result = KineticImpactResolver.resolve(
            projectile = apProjectile(damage = 20f, toHitModifier = 0.5f),
            currentPenetration = 1f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f, 0.0f)),
        )
        assertIs<ImpactOutcome.NoFuse>(result)
        assertTrue(result.weakenAmount > 0f, "no-fuse AP must weaken the struck facing (R5)")
        assertTrue(result.surfaceDamage > 0f)
    }

    @Test
    fun ap_cleanPierce_burstsAtDepthProportionalToDamageTimesMargin() {
        // effectiveAP = 10 + 0.5*0.2 = 10.1; margin = 10.1 − 3 = 7.1; depth = 20 * 7.1 * 0.01 = 1.42.
        val result = KineticImpactResolver.resolve(
            projectile = apProjectile(damage = 20f, burstRadius = 5f, apDepthCoefficient = 0.01f),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.2f),
            random = FixedRandom(listOf(0.5f, 0.5f)),
        )
        assertIs<ImpactOutcome.Burst>(result)
        assertEquals(1.42f, result.depth, 1e-4f)
        assertEquals(5f, result.radius)
        assertEquals(20f, result.payload, "payload falls back to damage when burstDamage unset")
    }

    @Test
    fun ap_overpenMarginBeyondCutoff_overpenetratesWithLittleDamage() {
        // margin 7.1 > cutoff 2 → clean through light armour, little damage (AP poor vs light craft).
        val result = KineticImpactResolver.resolve(
            projectile = apProjectile(damage = 20f, apDepthCoefficient = 0.01f, apOverpenCutoff = 2f),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.2f),
            random = FixedRandom(listOf(0.5f, 0.5f)),
        )
        assertIs<ImpactOutcome.Overpenetrate>(result)
        assertTrue(result.damage < 20f, "overpenetration deposits only a fraction of damage")
    }

    @Test
    fun ap_resolvesAgainstSuppliedStruckArmour_toughDeflectsWeakPenetrates() {
        // Same shell + penetration: the only difference is the struck facing's armour (front vs rear),
        // which the caller pre-resolves and hands in — the resolver keys off it directly.
        val projectile = apProjectile(toHitModifier = 0.3f)
        val combat = CombatStats(evasionModifier = 0f)
        val tough = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = 4f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 10f), // tough front facing
            combatStats = combat,
            random = FixedRandom(listOf(0.5f, 0.0f)),
        )
        assertIs<ImpactOutcome.NoFuse>(tough)

        val weak = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = 4f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 2f), // weak rear facing
            combatStats = combat,
            random = FixedRandom(listOf(0.5f, 0.0f)),
        )
        assertIs<ImpactOutcome.Burst>(weak)
    }

    @Test
    fun ap_decayedPenetration_dropsBelowHardness_noFuses() {
        // Muzzle AP 10 ≫ hardness 5, but drag-decayed to 4 (+variance 0) → 4 < 5 → no fuse.
        val result = KineticImpactResolver.resolve(
            projectile = apProjectile(toHitModifier = 0.5f, armourPiercing = 10f),
            currentPenetration = 4f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 5f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f, 0.0f)),
        )
        assertIs<ImpactOutcome.NoFuse>(result)
    }

    // --- HE branch (R2b) ---

    @Test
    fun he_intactFacing_stripsSurface_noPierce() {
        // density 5 > compromise threshold 2 → surface strip: depth 0, heavy weakening, partial payload.
        val result = KineticImpactResolver.resolve(
            projectile = heProjectile(damage = 20f, burstRadius = 6f, hePierceCompromiseThreshold = 2f, heMaxPierceDepth = 4f),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 3f, density = 5f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f)),
        )
        assertIs<ImpactOutcome.Burst>(result)
        assertEquals(0f, result.depth, "intact-facing HE detonates on the surface")
        assertEquals(6f, result.radius)
        assertTrue(result.weakenAmount > result.payload, "HE surface strip weakens harder than it damages")
    }

    @Test
    fun he_compromisedFacing_piercesToRandomDepth_withFullPayload() {
        // density 1 <= threshold 2 → pierce; depth = random(0.5) * heMaxPierceDepth(4) = 2.
        val result = KineticImpactResolver.resolve(
            projectile = heProjectile(damage = 20f, hePierceCompromiseThreshold = 2f, heMaxPierceDepth = 4f),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 3f, density = 1f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = FixedRandom(listOf(0.5f, 0.5f)),
        )
        assertIs<ImpactOutcome.Burst>(result)
        assertEquals(2f, result.depth, 1e-4f)
        assertEquals(20f, result.payload, "compromised-facing HE delivers the full payload")
    }

    // --- Determinism (KTD8): identical seed → identical outcome ---

    @Test
    fun fixedSeed_reproducesIdenticalOutcome() {
        fun once() = KineticImpactResolver.resolve(
            projectile = apProjectile(damage = 20f, apDepthCoefficient = 0.01f),
            currentPenetration = 10f,
            velocity = headOnVelocity,
            surfaceNormal = headOnNormal,
            armour = armour(hardness = 3f),
            combatStats = CombatStats(evasionModifier = 0.1f),
            random = Random(0xC0FFEE),
        )
        assertEquals(once(), once())
    }
}
