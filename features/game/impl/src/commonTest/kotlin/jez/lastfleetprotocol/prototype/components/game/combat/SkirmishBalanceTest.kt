package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.AmmoType
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.VolatileDestruction
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Phase 3 / Unit 11 (R16) — the resolve-within-band skirmish smoke test, the unit's automated
 * done-criterion. It drives the **real** combat resolution end-to-end on a representative target
 * (the resolver's AP/HE branch, `AreaBurst`, persistent armour weakening, the saturable damage
 * control dial, the two-texture loss model + volatile cook-off) — headlessly, mirroring exactly what
 * `Bullet.onCollisionDetected` does per hit, then ticking `Ship`'s DC → volatile → loss order.
 *
 * It does **not** re-assert the shipped-JSON authoring invariants (that is `ValidationFleetTest` in
 * `:components:game-core:api`); the archetype/target numbers below mirror the authored validation
 * fleet so the two guards move together. What it guards is the *dynamic*: a committed engagement
 * resolves — the target leaves `Active` for a readable loss texture — **not instantly and not never**
 * (R16's TTK floor + the "DC must not stall battles" ceiling), and identically for a fixed seed
 * (KTD8). The band is intentionally coarse; it catches an instant-kill or an unkillable stalemate,
 * the two failure modes tuning must never ship, and leaves the fine TTK to playtest.
 */
class SkirmishBalanceTest {

    @BeforeTest fun setup() = BattleEvents.reset()
    @AfterTest fun teardown() = BattleEvents.reset()

    // --- Authored archetype projectiles (mirror turret_guns.json; U11 tunes both together) ---

    private fun apStandard() = ProjectileStats(
        damage = 200f, armourPiercing = 8f, toHitModifier = 0.12f, speed = 600f, lifetimeMs = 30000,
        ammoType = AmmoType.AP, burstRadius = 8f, burstDamage = 55f, apDepthCoefficient = 0.04f, apOverpenCutoff = 20f,
    )

    private fun heMedium() = ProjectileStats(
        damage = 40f, armourPiercing = 4f, toHitModifier = 0.15f, speed = 520f, lifetimeMs = 30000,
        ammoType = AmmoType.HE, burstRadius = 10f, burstDamage = 50f,
        hePierceCompromiseThreshold = 2f, heMaxPierceDepth = 10f,
    )

    private fun apHeavy() = ProjectileStats(
        damage = 120f, armourPiercing = 22f, toHitModifier = 0.06f, speed = 800f, lifetimeMs = 30000,
        ammoType = AmmoType.AP, burstRadius = 10f, burstDamage = 90f, apDepthCoefficient = 0.05f, apOverpenCutoff = 18f,
    )

    /** A square module-bounds polygon centred at ([cx],[cy]) with half-extent [h] (canonical frame). */
    private fun box(cx: Float, cy: Float, h: Float) = listOf(
        SceneOffset((cx - h).sceneUnit, (cy - h).sceneUnit),
        SceneOffset((cx + h).sceneUnit, (cy - h).sceneUnit),
        SceneOffset((cx + h).sceneUnit, (cy + h).sceneUnit),
        SceneOffset((cx - h).sceneUnit, (cy + h).sceneUnit),
    )

    /**
     * A frigate-class target mirroring `enemy_medium`: a rectangular hull with directional armour, a
     * volatile reactor amidships, engine aft, bridge forward, keel, and two flank weapons. Fresh per
     * test so weakening/damage never leaks between runs.
     */
    private fun makeTarget(): Ship {
        val hull = HullDefinition(
            vertices = emptyList(),
            armour = ArmourStats(hardness = 5f, density = 2f, frontMultiplier = 1.3f, sideMultiplier = 1f, rearMultiplier = 0.8f),
            mass = 130f,
            canonicalVertices = listOf(
                SceneOffset(60f.sceneUnit, (-18f).sceneUnit),
                SceneOffset(60f.sceneUnit, 18f.sceneUnit),
                SceneOffset((-60f).sceneUnit, 18f.sceneUnit),
                SceneOffset((-60f).sceneUnit, (-18f).sceneUnit),
            ),
        )
        val systems = ShipSystems(
            listOf(
                InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 50f, density = 3f, mass = 10f, id = "bridge", bounds = box(35f, 0f, 8f), repairPriority = 80),
                InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 80f, density = 6f, mass = 15f, id = "reactor", bounds = box(-8f, 0f, 10f), repairPriority = 100, volatile = VolatileDestruction(radius = 45f, strength = 180f)),
                InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 70f, density = 4f, mass = 12f, id = "engine", bounds = box(-42f, 0f, 10f), repairPriority = 60),
                InternalSystemSpec(InternalSystemType.KEEL, maxHp = 130f, density = 5f, mass = 40f, id = "keel", bounds = box(0f, 0f, 14f), repairPriority = 40),
                InternalSystemSpec(InternalSystemType.WEAPON, maxHp = 40f, density = 4f, mass = 5f, id = "wpn_p", bounds = box(0f, 14f, 4f), repairPriority = 10),
                InternalSystemSpec(InternalSystemType.WEAPON, maxHp = 40f, density = 4f, mass = 5f, id = "wpn_s", bounds = box(0f, -14f, 4f), repairPriority = 10),
            ),
        )
        return Ship(
            spec = ShipSpec(
                totalMass = 300f,
                movementConfig = MovementConfig(0f, 0f, 0f, 0f),
                combatStats = CombatStats(evasionModifier = 0.15f, damageControlTeams = 2, repairRatePerSecond = 4f),
                hulls = listOf(hull),
            ),
            initialPosition = SceneOffset.Zero,
            teamId = Ship.TEAM_ENEMY,
            shipSystems = systems,
        )
    }

    /**
     * Resolve one shot against [target] at the front facing, mirroring `Bullet.onCollisionDetected` +
     * `applyBurst` (precise-hull gate → struck-segment armour + normal → resolve → weaken + AreaBurst).
     * The target is unrotated, so its canonical frame == world; the shell travels −X (bow-on).
     */
    private fun fireAtFront(target: Ship, projectile: ProjectileStats, random: Random) {
        val contact = SceneOffset(59f.sceneUnit, 0f.sceneUnit)
        if (!target.isWorldPointInFaithfulHull(contact)) return
        val seg = target.struckSegmentFor(contact) ?: return
        val velocity = SceneOffset((-projectile.speed).sceneUnit, 0f.sceneUnit)
        val outcome = KineticImpactResolver.resolve(
            projectile = projectile,
            currentPenetration = projectile.armourPiercing,
            velocity = velocity,
            surfaceNormal = SceneOffset(seg.normalX.sceneUnit, seg.normalY.sceneUnit),
            armour = seg.armour,
            combatStats = target.spec.combatStats,
            random = random,
        )
        fun burst(depth: Float, radius: Float, payload: Float, ap: Float, weaken: Float) {
            // Canonical == world here; travel dir is −X, so the burst advances inward from the contact.
            AreaBurst.apply(
                AreaBurst.Spec(centerX = 59f - depth, centerY = 0f, radius = radius, payload = payload, armourPiercing = ap, weakenAmount = weaken),
                target.shipSystems,
                target.armourSegments,
            )
        }
        when (outcome) {
            is ImpactOutcome.Miss, is ImpactOutcome.Ricochet -> Unit
            is ImpactOutcome.NoFuse -> {
                seg.weaken(outcome.weakenAmount)
                burst(0f, 0f, outcome.surfaceDamage, outcome.armourPiercing, 0f)
            }
            is ImpactOutcome.Overpenetrate -> burst(0f, 0f, outcome.damage, projectile.armourPiercing, 0f)
            is ImpactOutcome.Burst -> {
                seg.weaken(outcome.weakenAmount)
                burst(outcome.depth, outcome.radius, outcome.payload, outcome.armourPiercing, outcome.weakenAmount)
            }
        }
    }

    /** One inter-shot tick, mirroring `Ship.update`'s DC → volatile → loss ordering. */
    private fun tick(target: Ship, dtMs: Int) {
        target.shipSystems.serviceDamageControl(
            teams = target.spec.combatStats.damageControlTeams,
            repairPerTeam = target.spec.combatStats.repairRatePerSecond * dtMs * 0.001f,
        )
        target.serviceVolatileFuses(dtMs)
        target.updateLifecycle(dtMs)
    }

    /**
     * Fire the [salvo] at the target, one shot per [dtMs] interval, until it is **destroyed** (a side
     * eliminated — either a hard-critical/cascade kill or withdrawal drifting out) or the cap is hit.
     * A `Withdrawing` cripple is still a valid target, so fire continues (finishing it off) while the
     * drift timer also runs — mirroring a real engagement. Returns the shot count at the kill, or
     * `cap + 1` if it never resolved (a stalemate — DC out-repairing all incoming fire).
     */
    private fun shotsToResolve(salvo: List<ProjectileStats>, seed: Long, dtMs: Int = 300, cap: Int = 400): Int {
        val target = makeTarget()
        val random = Random(seed)
        var shot = 0
        while (shot < cap) {
            fireAtFront(target, salvo[shot % salvo.size], random)
            tick(target, dtMs)
            shot++
            if (target.lifecycle is ShipLifecycle.Destroyed) return shot
        }
        return cap + 1
    }

    @Test
    fun combinedArmsEngagement_resolvesWithinBand() {
        // A player-style AP + HE loadout committing sustained fire on one facing.
        val shots = shotsToResolve(listOf(apStandard(), heMedium()), seed = 20260702L)
        assertTrue(shots >= MIN_SHOTS, "resolved in $shots shots — too fast (instant-kill regression, R16 TTK floor)")
        assertTrue(shots <= MAX_SHOTS, "not resolved in $shots shots — battle stalls (DC too strong / no penetration, R16)")
    }

    @Test
    fun heavyApEngagement_resolvesWithinBand() {
        // Pure heavy AP punching for deep criticals — must still resolve (via a hard-critical kill or
        // withdrawal), not stalemate against a repairing frigate.
        val shots = shotsToResolve(listOf(apHeavy()), seed = 20260702L)
        assertTrue(shots in MIN_SHOTS..MAX_SHOTS, "heavy-AP engagement resolved in $shots shots (band $MIN_SHOTS..$MAX_SHOTS)")
    }

    @Test
    fun engagement_isDeterministicForAFixedSeed() {
        // KTD8: identical seed → identical resolution, the guarantee replay/balance tooling rests on.
        val salvo = listOf(apStandard(), heMedium())
        assertTrue(
            shotsToResolve(salvo, seed = 99L) == shotsToResolve(salvo, seed = 99L),
            "a fixed seed must reproduce the same shot-to-resolution count",
        )
    }

    private companion object {
        // Coarse TTK band in shots (≈300ms cadence → ~1–90s of sustained fire). Deliberately wide:
        // the guard is "not instant, not never"; playtest sets the real feel (R16, revisit flag).
        const val MIN_SHOTS = 4
        const val MAX_SHOTS = 300
    }
}
