package jez.lastfleetprotocol.prototype.components.game.actors

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 6 (R6): a turret is backed by a damageable [InternalSystemType.WEAPON] module; destroying
 * that module silences *its* turret. These drive the silencing (early-return) path of
 * [Turret.update], which needs no Kubriko harness — the positive firing path (which calls
 * `gun.update(actorManager)`) is exercised by the on-platform integration playtest, not here.
 *
 * Ships are built directly (no Kubriko), the same approach as `ShipLifecycleTest` /
 * `BasicAITestShips`: `Turret.update`'s silenced branch only reads its parent's body + the wired
 * module-operational closure.
 */
class TurretAsModuleTest {

    private val gun = GunData(
        projectileStats = ProjectileStats(
            damage = 15f, armourPiercing = 6f, toHitModifier = 0.15f,
            speed = 200f, lifetimeMs = 4000,
        ),
        aimTolerance = AngleRadians.TwoPi / 1440f,
        magazineCapacity = 100,
        reloadMilliseconds = 2000,
        shotsPerBurst = 3,
        burstCycleMilliseconds = 100,
        cycleMilliseconds = 700,
    )

    private fun spec() = ShipSpec(
        totalMass = 100f,
        movementConfig = MovementConfig(0f, 0f, 0f, 0f),
        combatStats = CombatStats(evasionModifier = 1f),
        hulls = emptyList(),
    )

    private fun coreSpecs() = listOf(
        InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 10f, mass = 20f),
        InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 80f, density = 4f, mass = 15f),
        InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 60f, density = 3f, mass = 10f),
        InternalSystemSpec(InternalSystemType.KEEL, maxHp = 120f, density = 8f, mass = 40f),
    )

    private fun weaponSpec(id: String) =
        InternalSystemSpec(InternalSystemType.WEAPON, maxHp = 40f, density = 4f, mass = 5f, id = id)

    /** A ship with [weaponIds] turrets, each linked to its own WEAPON module by id. */
    private fun armedShip(systems: ShipSystems, weaponIds: List<String>) = Ship(
        spec = spec(),
        initialPosition = SceneOffset.Zero,
        teamId = Ship.TEAM_PLAYER,
        shipSystems = systems,
        turretsConfig = weaponIds.map { id ->
            TurretConfig(offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = gun, systemId = id)
        },
    )

    private fun enemyTarget() = Ship(
        spec = spec(),
        initialPosition = SceneOffset(500f.sceneUnit, 0f.sceneUnit),
        teamId = Ship.TEAM_ENEMY,
        shipSystems = ShipSystems(coreSpecs()),
    )

    @Test
    fun destroyingWeaponModule_silencesItsTurret_retainingTargetForRecovery() {
        val systems = ShipSystems(coreSpecs() + weaponSpec("w0"))
        val ship = armedShip(systems, listOf("w0"))
        val turret = ship.turrets.single()
        ship.setTarget(enemyTarget())

        // Destroy the backing weapon module, then tick the turret.
        systems.systemById("w0")!!.takeDamage(40f)
        assertTrue(systems.systemById("w0")!!.isDestroyed)

        turret.update(16)

        assertNull(turret.currentAimPoint, "a turret whose weapon module is destroyed acquires no aim")
        assertNotNull(turret.target, "the target is retained so DC repair (U8) can resume fire")
    }

    @Test
    fun destroyingOneWeaponModule_leavesTheOtherModuleOperational() {
        val systems = ShipSystems(coreSpecs() + weaponSpec("w0") + weaponSpec("w1"))
        val ship = armedShip(systems, listOf("w0", "w1"))
        ship.setTarget(enemyTarget())

        systems.systemById("w0")!!.takeDamage(40f)

        // The destroyed module's turret silences on tick…
        ship.turrets.first().update(16)
        assertNull(ship.turrets.first().currentAimPoint, "the destroyed weapon's turret is silenced")
        // …while the other module remains functional (its turret would still fire on platform).
        assertTrue(systems.systemById("w1")!!.isFunctional, "the intact weapon module stays operational")
    }
}
