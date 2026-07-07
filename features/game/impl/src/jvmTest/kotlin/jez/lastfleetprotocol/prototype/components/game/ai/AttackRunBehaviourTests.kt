package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.attackRunShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.makeSystems
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U4 (R4): the REPOSITION→RUN→BREAK state machine and its C2 transition rules.
 * [AttackRunBehaviour.update] and every [Ship] I/O it uses touch no Kubriko managers, so the machine
 * is driven directly; ship movement is simulated by teleporting `body.position` to the positions
 * that trigger each transition (the geometry itself is unit-tested in [AttackRunGeometryTests]).
 */
class AttackRunBehaviourTests {

    private fun teleport(ship: Ship, x: Float, y: Float) {
        ship.body.position = point(x, y)
    }

    /** One REPOSITION update on a ready-magazine ship turns in → RUN. */
    private fun driveToRun(behaviour: AttackRunBehaviour, ship: Ship) {
        behaviour.update(ship, SquadronCommand.Committed())
        assertEquals(AttackRunPhase.RUN, behaviour.phase, "ready-magazine ship should turn in")
    }

    @Test
    fun notCommitted_idlesInRepositionWithoutForcingHeading() {
        lateinit var enemy: Ship
        val ship = attackRunShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        val behaviour = AttackRunBehaviour()

        behaviour.update(ship, SquadronCommand.HoldAndFire)

        assertEquals(AttackRunPhase.REPOSITION, behaviour.phase)
        assertNull(ship.desiredHeading, "an idle attack-run ship steers normally")
        assertSame(enemy, ship.combatTarget, "turrets still fight in idle (fire-control target set)")
    }

    @Test
    fun noSpinalMount_committed_staysInRepositionIdle() {
        // A ship with no spinal (or an offline one) can't run → holds in REPOSITION idle even when
        // committed. armedShip has a plain turret, so primarySpinalEffectiveRangeM() == 0.
        lateinit var enemy: Ship
        val ship = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        val behaviour = AttackRunBehaviour()

        behaviour.update(ship, SquadronCommand.Committed())

        assertEquals(AttackRunPhase.REPOSITION, behaviour.phase)
        assertNull(ship.desiredHeading)
    }

    @Test
    fun committedReady_entersRunAndHoldsHullOnFiringSolution() {
        lateinit var enemy: Ship
        val ship = attackRunShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        val behaviour = AttackRunBehaviour()

        driveToRun(behaviour, ship)
        behaviour.update(ship, SquadronCommand.Committed()) // RUN executes

        assertEquals(AttackRunPhase.RUN, behaviour.phase)
        assertNotNull(ship.desiredHeading, "RUN holds the hull on the spinal firing solution")
        assertSame(enemy, ship.combatTarget)
    }

    @Test
    fun runTargetIsLatched_ignoringACloserTargetMidRun() {
        val targets = mutableListOf<Ship>()
        val ship = attackRunShip(position = point(0f, 0f)) { targets }
        val far = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        targets.add(far)
        val behaviour = AttackRunBehaviour()

        driveToRun(behaviour, ship) // latches `far`
        val near = armedShip(position = point(0f, 100f), teamId = Ship.TEAM_ENEMY)
        targets.add(near) // a closer target appears mid-run
        behaviour.update(ship, SquadronCommand.Committed())

        assertSame(far, ship.combatTarget, "run target is latched — no mid-pass retarget to the closer ship")
    }

    @Test
    fun reachingMinRangeFloor_breaksAway() {
        lateinit var enemy: Ship
        val ship = attackRunShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        val behaviour = AttackRunBehaviour()

        driveToRun(behaviour, ship)
        teleport(ship, 0f, 450f) // 50m from the target — inside 0.3×800 = 240m floor
        behaviour.update(ship, SquadronCommand.Committed())

        assertEquals(AttackRunPhase.BREAK, behaviour.phase)
    }

    @Test
    fun breakCompletesToRepositionOnceClear() {
        lateinit var enemy: Ship
        val ship = attackRunShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        val behaviour = AttackRunBehaviour()

        driveToRun(behaviour, ship)
        teleport(ship, 0f, 450f)
        behaviour.update(ship, SquadronCommand.Committed()) // → BREAK
        assertEquals(AttackRunPhase.BREAK, behaviour.phase)

        teleport(ship, 0f, -1000f) // 1500m away, past 0.6×800 = 480m clear distance
        behaviour.update(ship, SquadronCommand.Committed())
        assertEquals(AttackRunPhase.REPOSITION, behaviour.phase)
    }

    @Test
    fun targetDyingMidRun_breaksThenReengages() {
        val targetSystems = makeSystems()
        lateinit var enemy: Ship
        val ship = attackRunShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY, systems = targetSystems)
        val behaviour = AttackRunBehaviour()

        driveToRun(behaviour, ship)
        // Destroy the latched run target (reactor kill → invalid next lifecycle tick).
        targetSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 20f)
        enemy.updateLifecycle(16)
        behaviour.update(ship, SquadronCommand.Committed())

        assertEquals(AttackRunPhase.BREAK, behaviour.phase, "a dead run target aborts to BREAK")
    }

    @Test
    fun commandDroppingMidRun_abortsToIdle() {
        lateinit var enemy: Ship
        val ship = attackRunShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        val behaviour = AttackRunBehaviour()

        driveToRun(behaviour, ship)
        behaviour.update(ship, SquadronCommand.HoldAndFire) // squadron un-commits mid-run

        assertEquals(AttackRunPhase.REPOSITION, behaviour.phase, "losing Committed aborts the run to idle")
        assertNull(ship.desiredHeading)
    }
}
