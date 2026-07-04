package jez.lastfleetprotocol.prototype.components.game.actors

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import com.pandulapeter.kubriko.types.SceneSize
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Phase 3 / U7: to-hit is rolled **once per ship**. Kubriko re-tests collisions every frame the
 * masks overlap (not only on enter — see `CollisionManagerImpl`), so a shell lingering inside a hull
 * must not be re-rolled each frame. These tests observe the *number of RNG draws*: a to-hit roll is
 * exactly one `nextFloat()` (the resolver returns `Miss` before any second draw), so the draw count
 * is a faithful proxy for "did we roll again?".
 */
class BulletToHitLatchTest {

    /** Counts how many times the resolver drew from the projectile's RNG. */
    private class CountingRandom(private val value: Float) : Random() {
        var draws = 0
            private set

        override fun nextFloat(): Float {
            draws++
            return value
        }

        override fun nextBits(bitCount: Int): Int = 0
    }

    private val diamond = listOf(
        SceneOffset(20f.sceneUnit, 0f.sceneUnit),
        SceneOffset(0f.sceneUnit, 5f.sceneUnit),
        SceneOffset((-20f).sceneUnit, 0f.sceneUnit),
        SceneOffset(0f.sceneUnit, (-5f).sceneUnit),
    )

    // evasionModifier = 1 with a 0-roll, 0 to-hit guarantees a Miss (0 < 1) — the resolver returns
    // at the hit check, so each resolution costs exactly one RNG draw.
    private fun enemyShipAt(position: SceneOffset) = Ship(
        spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(0f, 0f, 0f, 0f),
            combatStats = CombatStats(evasionModifier = 1f),
            hulls = listOf(
                HullDefinition(
                    vertices = diamond,
                    armour = ArmourStats(hardness = 5f, density = 8f),
                    mass = 50f,
                    canonicalVertices = diamond,
                ),
            ),
        ),
        initialPosition = position,
        teamId = Ship.TEAM_ENEMY,
        shipSystems = ShipSystems(
            listOf(InternalSystemSpec(InternalSystemType.KEEL, maxHp = 100f, density = 8f, mass = 40f)),
        ),
    )

    private fun bulletAt(position: SceneOffset, random: Random) = Bullet(
        initialPosition = position,
        initialRotation = AngleRadians.Zero,
        initialVelocity = SceneOffset(0f.sceneUnit, (-100f).sceneUnit),
        bulletData = BulletData(bulletSize = SceneSize(10f.sceneUnit, 10f.sceneUnit)),
        projectileStats = ProjectileStats(
            damage = 20f, armourPiercing = 10f, toHitModifier = 0f, speed = 100f, lifetimeMs = 5000,
        ),
        teamId = Ship.TEAM_PLAYER,
        collidableTypes = listOf(HullCollider::class),
        random = random,
    )

    private fun colliderFor(ship: Ship) = HullCollider(
        parentShip = ship,
        hullDefinition = ship.spec.hulls.first(),
        initialPosition = ship.body.position,
    )

    @Test
    fun missIsRolledOncePerShip_acrossRepeatedOverlappingFrames() {
        val ship = enemyShipAt(SceneOffset.Zero)
        val rng = CountingRandom(0f) // 0 + 0 toHit = 0 < evasion 1 → Miss
        val bullet = bulletAt(SceneOffset.Zero, rng) // inside the faithful hull
        val collider = colliderFor(ship)

        // Three overlapping frames in a row.
        repeat(3) { bullet.onCollisionDetected(listOf(collider)) }

        assertEquals(1, rng.draws, "to-hit must be rolled exactly once per ship, not once per frame")
    }

    @Test
    fun precisHullFlyThrough_doesNotConsumeTheRoll_soShipMovingOntoShellStillResolves() {
        // Ship starts far away: the shell (at origin) clears no faithful hull → fly-through, no roll.
        val ship = enemyShipAt(SceneOffset(1000f.sceneUnit, 0f.sceneUnit))
        val rng = CountingRandom(0f)
        val bullet = bulletAt(SceneOffset.Zero, rng)
        val collider = colliderFor(ship)

        bullet.onCollisionDetected(listOf(collider))
        assertEquals(0, rng.draws, "a precise-hull miss is a fly-through — no to-hit roll, ship not latched")

        // The ship now moves onto the still-flying shell — the next frame must resolve (and roll).
        ship.body.position = SceneOffset.Zero
        collider.update(0)
        bullet.onCollisionDetected(listOf(collider))
        assertEquals(1, rng.draws, "ship moving onto the shell resolves on a later frame")
    }
}
