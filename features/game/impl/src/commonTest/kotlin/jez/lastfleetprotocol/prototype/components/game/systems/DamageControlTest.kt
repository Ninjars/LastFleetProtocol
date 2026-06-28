package jez.lastfleetprotocol.prototype.components.game.systems

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Phase 3 / Unit 8 (R10) — damage control as a saturable repair dial driven from [Ship.update],
 * and its interaction with loss evaluation. The pure servicing/ordering mechanics live in
 * [ShipSystemsTest]; these exercise the per-tick `Ship.update` wiring (DC runs **before** the loss
 * check, KTD7) and the concentrated-vs-dispersed dynamics that make DC a balance lever, not
 * immortality.
 */
class DamageControlTest {

    private fun makeSystems() = ShipSystems(
        listOf(
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 10f, mass = 20f, repairPriority = 100),
            InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 80f, density = 4f, mass = 15f, repairPriority = 60),
            InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 60f, density = 3f, mass = 10f, repairPriority = 80),
            InternalSystemSpec(InternalSystemType.KEEL, maxHp = 120f, density = 8f, mass = 40f),
        )
    )

    private fun makeShip(
        systems: ShipSystems,
        damageControlTeams: Int = 1,
        repairRatePerSecond: Float = 10f,
    ) = Ship(
        spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(
                forwardThrust = 0f,
                lateralThrust = 0f,
                reverseThrust = 0f,
                angularThrust = 0f,
            ),
            combatStats = CombatStats(
                evasionModifier = 1f,
                damageControlTeams = damageControlTeams,
                repairRatePerSecond = repairRatePerSecond,
            ),
            hulls = emptyList(),
        ),
        initialPosition = SceneOffset.Zero,
        teamId = Ship.TEAM_ENEMY,
        shipSystems = systems,
    )

    @Test
    fun shipUpdate_repairsDamagedSystemsOverTime() {
        val systems = makeSystems()
        systems.applyDamage(InternalSystemType.REACTOR, 40f, 10f) // 60 HP
        val ship = makeShip(systems, repairRatePerSecond = 10f)

        // 1 second of updates @ 10 HP/s ≈ 10 HP restored.
        repeat(10) { ship.update(100) }

        assertEquals(70f, systems.getSystem(InternalSystemType.REACTOR).currentHp, 0.01f)
        assertIs<ShipLifecycle.Active>(ship.lifecycle)
    }

    @Test
    fun shipUpdate_zeroRepairRate_leavesDamageUntouched() {
        val systems = makeSystems()
        systems.applyDamage(InternalSystemType.REACTOR, 40f, 10f)
        val ship = makeShip(systems, repairRatePerSecond = 0f)

        repeat(10) { ship.update(100) }

        assertEquals(60f, systems.getSystem(InternalSystemType.REACTOR).currentHp, "no DC rate → no claw-back")
    }

    @Test
    fun shipUpdate_dcRunsBeforeLoss_destroyedReactorStillKills() {
        // DC services before loss evaluation, but destruction is DC-proof (KTD7) — a destroyed
        // reactor is not repairable, so the ship is still killed in the same tick DC runs.
        val systems = makeSystems()
        val ship = makeShip(systems, damageControlTeams = 4, repairRatePerSecond = 100f)
        systems.applyDamage(InternalSystemType.REACTOR, 10_000f, 20f)
        assertTrue(systems.isReactorDestroyed())

        ship.update(16)

        assertIs<ShipLifecycle.Destroyed>(ship.lifecycle)
        assertEquals(0f, systems.getSystem(InternalSystemType.REACTOR).currentHp, "DC cannot revive a kill")
    }

    @Test
    fun dispersedDamage_belowRepairRate_isHeldOrRecovered() {
        // 5 HP/tick across a tick where DC restores 10 HP → net recovery; the system never falls.
        val systems = makeSystems()
        val engine = systems.getSystem(InternalSystemType.MAIN_ENGINE)
        repeat(20) {
            systems.applyDamage(InternalSystemType.MAIN_ENGINE, 5f, 10f)
            systems.serviceDamageControl(teams = 1, repairPerTeam = 10f)
        }
        assertFalse(engine.isDestroyed, "dispersed damage under the repair rate never destroys")
        assertTrue(engine.isFunctional, "the engine holds online")
    }

    @Test
    fun concentratedDamage_outpacesRepair_systemDestroyed() {
        // 20 HP/tick (full pierce: AP == density) against 5 HP/tick of repair → net loss; the
        // system dies despite DC.
        val systems = makeSystems()
        val engine = systems.getSystem(InternalSystemType.MAIN_ENGINE)
        repeat(20) {
            systems.applyDamage(InternalSystemType.MAIN_ENGINE, 20f, 4f)
            systems.serviceDamageControl(teams = 1, repairPerTeam = 5f)
        }
        assertTrue(engine.isDestroyed, "concentration beats DC")
    }
}
