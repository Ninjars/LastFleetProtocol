package jez.lastfleetprotocol.prototype.components.game.ai

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U5 (R5): the **authored-default posture fallback**. `SquadronCommand.Committed` now
 * carries an *optional* posture. When the admiral issues no explicit posture (`posture = null`), each
 * ship falls back to its own authored [Ship.defaultCombatPosture] — the bottom of the precedence
 * chain *manual order > plan directive > authored default*. An explicit posture overrides every
 * ship's default.
 *
 * These pin the two behaviours the U5 verification calls for: a posture-less `Committed` makes a mixed
 * squadron behave **heterogeneously** (each ship on its own doctrine), and an explicit posture makes
 * it behave **homogeneously** (the order wins regardless of authored defaults). Geometry is asserted
 * relatively (nearer / less-perpendicular) so the tests are independent of the exact range fraction.
 */
class BasicAIPostureFallbackTests {

    private val standoff = EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Effective)
    private val close = EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close)

    private fun committed(command: SquadronCommand.Committed): BasicAI =
        BasicAI(retargetIntervalMs = 500).apply { setCommand(command) }

    private fun distToEnemy(shooter: Ship, enemy: Ship): Float {
        val dx = shooter.destination!!.x.raw - enemy.body.position.x.raw
        val dy = shooter.destination!!.y.raw - enemy.body.position.y.raw
        return hypot(dx, dy)
    }

    @Test
    fun postureLessCommitted_eachShipUsesItsAuthoredDefault() {
        // A "standoff" ship (Orbit + Effective) and a "close" ship (Chase + Close) against the same
        // enemy, both under the SAME posture-less Committed command. They must diverge: the close ship
        // ends up nearer the target (Close < Effective fraction) — proof the fallback is per-ship.
        lateinit var enemy: Ship
        val standoffShip = armedShip(position = point(0f, 0f), defaultCombatPosture = standoff) { listOf(enemy) }
        val closeShip = armedShip(position = point(0f, 0f), defaultCombatPosture = close) { listOf(enemy) }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)

        val postureLess = SquadronCommand.Committed(posture = null)
        committed(postureLess).update(standoffShip, deltaMs = 16)
        committed(postureLess).update(closeShip, deltaMs = 16)

        assertNotNull(standoffShip.destination, "standoff ship should move to engage")
        assertNotNull(closeShip.destination, "close ship should move to engage")
        assertTrue(
            distToEnemy(closeShip, enemy) < distToEnemy(standoffShip, enemy),
            "posture-less Committed must fall back to each ship's authored default — the 'close' ship " +
                "(${distToEnemy(closeShip, enemy)}) should orbit nearer than the 'standoff' ship " +
                "(${distToEnemy(standoffShip, enemy)})",
        )
    }

    @Test
    fun explicitPosture_overridesAuthoredDefault() {
        // A ship authored "close" (Chase + Close), but the admiral issues an explicit standoff posture
        // (Orbit + Effective). The explicit order must win: the ship carries a perpendicular orbit
        // offset (Orbit) and stands off (Effective), NOT its authored close/chase behaviour.
        lateinit var enemy: Ship
        val closeShip = armedShip(position = point(0f, 0f), defaultCombatPosture = close) { listOf(enemy) }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)

        committed(SquadronCommand.Committed(posture = standoff)).update(closeShip, deltaMs = 16)

        val dest = closeShip.destination
        assertNotNull(dest, "ship should move to engage")
        // Orbit posture keeps a perpendicular side-offset (enemy is on the x-axis, so a non-zero y
        // component proves the Orbit geometry — a Chase posture would drop it to ≈0).
        assertTrue(
            abs(dest.y.raw) > 1f,
            "explicit Orbit posture must override the authored Chase default (expected a perpendicular " +
                "offset, got y=${dest.y.raw})",
        )
    }
}
