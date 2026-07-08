package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.spinalShip
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U3 (R3): `BasicAI` feeds `Ship.desiredHeading` the primary spinal's firing-solution
 * bearing while the ship is committed and inside the C3 envelope. The heading then converges via the
 * navigator (U2) — that convergence is covered by `ShipNavigatorDesiredHeadingTests`; here we assert
 * that `BasicAI` sets the *right* heading, and null in every case where the hull should steer
 * normally. `BasicAI.update` touches no Kubriko managers, so ships drive without a harness.
 */
class BasicAISpinalAimTests {

    private val halfPi = PI.toFloat() / 2f

    private fun committedAi() = BasicAI(retargetIntervalMs = 500).apply {
        setCommand(SquadronCommand.Committed())
    }

    @Test
    fun spinalShip_committedInRange_aimsAtFiringSolution() {
        // Target dead abeam (+y) and stationary → firing solution is the direct bearing, π/2.
        lateinit var enemy: Ship
        val ship = spinalShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)

        committedAi().update(ship, deltaMs = 16)

        val heading = ship.desiredHeading
        assertNotNull(heading, "committed spinal ship in range should hold a spinal-aim heading")
        assertTrue(
            kotlin.math.abs(heading.normalized - halfPi) < 0.02f,
            "should aim at the target abeam (~${halfPi}) but was ${heading.normalized}",
        )
    }

    @Test
    fun spinalShip_leadsAMovingTarget() {
        // Same abeam target, now crossing in +x → the solution leads ahead of the direct bearing,
        // so the aim heading rotates toward +x (strictly below π/2). Proves it's the *firing
        // solution*, not a point-at-target.
        lateinit var enemy: Ship
        val ship = spinalShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)
        enemy.velocity = SceneOffset(100f.sceneUnit, 0f.sceneUnit)

        committedAi().update(ship, deltaMs = 16)

        val heading = ship.desiredHeading
        assertNotNull(heading)
        assertTrue(
            heading.normalized in 0.5f..(halfPi - 0.05f),
            "lead solution should sit toward +x, below π/2, but was ${heading.normalized}",
        )
    }

    @Test
    fun spinalShip_committedOutOfRange_navigatesNormally() {
        // Beyond the 1.2× enter threshold (800m × 1.2 = 960m) → no spinal aim.
        lateinit var enemy: Ship
        val ship = spinalShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 1200f), teamId = Ship.TEAM_ENEMY)

        committedAi().update(ship, deltaMs = 16)

        assertNull(ship.desiredHeading, "out-of-envelope spinal ship should not force a heading")
    }

    @Test
    fun spinalShip_notCommitted_navigatesNormally() {
        // HoldAndFire (the default) → spinal aim is Committed-only, so no forced heading.
        lateinit var enemy: Ship
        val ship = spinalShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)

        BasicAI(retargetIntervalMs = 500).update(ship, deltaMs = 16) // default HoldAndFire

        assertNull(ship.desiredHeading, "a held spinal ship steers normally")
    }

    @Test
    fun lineShip_committedInRange_leavesHeadingUnforced() {
        // A ship with no spinal mount (plain turret) must never get a forced heading — neutrality.
        lateinit var enemy: Ship
        val ship = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(0f, 500f), teamId = Ship.TEAM_ENEMY)

        committedAi().update(ship, deltaMs = 16)

        assertNull(ship.desiredHeading, "line ships keep desiredHeading null (unchanged navigation)")
    }
}
