package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.ai.AttackRunGeometry
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAI
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.game.ai.SquadronCommand
import jez.lastfleetprotocol.prototype.components.game.managers.PostureAxis
import jez.lastfleetprotocol.prototype.components.game.managers.SquadronCommandManager
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit A3 (battleplans): the new [EngagementRange.Far] kite band — the one sanctioned new L0/L1
 * behaviour (R7), required by the Skirmish plan's dispersed screen. `Far` stands off at the *outer*
 * edge of firing range (farther than Effective/Close → neutral/negative closure), the player toggle
 * now cycles through all three bands, and the attack-run stand-off widens for `Far`.
 *
 * Geometry is asserted *relatively* (Far farther than Effective farther than Close), so the test is
 * independent of the exact tuned fraction — characterization-first: adding `Far` only appends a branch
 * to each `when`, so the Effective/Close paths (and the shipped impact digest) are unchanged.
 */
class FarRangeBandTest {

    private fun orbitAt(range: EngagementRange): BasicAI =
        BasicAI(retargetIntervalMs = 500).apply {
            setCommand(SquadronCommand.Committed(posture = EngagementPosture(MovementBehaviour.Orbit, range)))
        }

    private fun standoff(shooter: Ship, enemy: Ship): Float {
        val dest = shooter.destination!!
        return hypot(dest.x.raw - enemy.body.position.x.raw, dest.y.raw - enemy.body.position.y.raw)
    }

    @Test
    fun farHoldsFartherFromTheEnemyThanEffectiveOrClose() {
        // Three identical ships against the same enemy, differing only in engagement band. Far must
        // stand off the farthest (kite / neutral closure); Close the nearest (brawl).
        lateinit var enemy: Ship
        val far = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        val effective = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        val close = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)

        orbitAt(EngagementRange.Far).update(far, deltaMs = 16)
        orbitAt(EngagementRange.Effective).update(effective, deltaMs = 16)
        orbitAt(EngagementRange.Close).update(close, deltaMs = 16)

        assertNotNull(far.destination, "Far ship should move to a stand-off station")
        assertTrue(
            standoff(far, enemy) > standoff(effective, enemy),
            "Far must hold farther out than Effective (kite): " +
                "far=${standoff(far, enemy)} effective=${standoff(effective, enemy)}",
        )
        assertTrue(
            standoff(effective, enemy) > standoff(close, enemy),
            "Effective must hold farther out than Close: " +
                "effective=${standoff(effective, enemy)} close=${standoff(close, enemy)}",
        )
    }

    @Test
    fun attackRunStandOffIsWidestForFar() {
        assertTrue(
            AttackRunGeometry.runStartFraction(EngagementRange.Far) >
                AttackRunGeometry.runStartFraction(EngagementRange.Effective),
            "a Far attack run must start its turn-in from the widest stand-off",
        )
        assertTrue(
            AttackRunGeometry.runStartFraction(EngagementRange.Effective) >
                AttackRunGeometry.runStartFraction(EngagementRange.Close),
        )
    }

    @Test
    fun postureRangeToggleCyclesThroughAllThreeBands() {
        val sq = Squadron(squadronId = "alpha", role = "test", members = listOf(FakeSquadronMember("alpha#0")))
        val mgr = SquadronCommandManager(playerSquadrons = { listOf(sq) }, enemySquadrons = { emptyList() })
        mgr.selectSquadron("alpha")

        // First toggle produces an explicit posture starting from the Effective default.
        mgr.togglePosture(PostureAxis.Range)
        assertEquals(EngagementRange.Close, sq.posture!!.range)
        mgr.togglePosture(PostureAxis.Range)
        assertEquals(EngagementRange.Far, sq.posture!!.range)
        mgr.togglePosture(PostureAxis.Range)
        assertEquals(EngagementRange.Effective, sq.posture!!.range, "the third toggle wraps back to Effective")
    }
}
