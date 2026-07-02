package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember.Companion.sceneOffset
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/**
 * Anchor / heading / survivor / elimination derivation and the canonical state record (R17), plus
 * the order × combat-state defaults (fleet-relative command model).
 */
class SquadronStateTests {

    private fun squadron(vararg members: FakeSquadronMember) =
        Squadron(squadronId = "sq-a", role = "frigate", members = members.toList())

    @Test
    fun newSquadronStartsReadyUnengaged() {
        val sq = squadron(FakeSquadronMember("s1"), FakeSquadronMember("s2"))
        assertEquals(StandingOrder.Ready, sq.order)
        assertEquals(CombatState.Unengaged, sq.combatState)
        assertFalse(sq.isEngaged)
    }

    @Test
    fun anchorIsCentroidOfActiveMembers() {
        val sq = squadron(
            FakeSquadronMember("s1", x = 0f, y = 0f),
            FakeSquadronMember("s2", x = 100f, y = 0f),
            FakeSquadronMember("s3", x = 50f, y = 300f),
        )
        val anchor = sq.anchor()!!
        assertEquals(50f, anchor.x.raw, 0.001f)
        assertEquals(100f, anchor.y.raw, 0.001f)
    }

    @Test
    fun emptySquadronIsEliminatedWithNullAnchor() {
        val sq = squadron()
        assertTrue(sq.isEliminated())
        assertNull(sq.anchor())
        assertEquals(0, sq.survivingMemberCount())
        assertTrue(sq.stateRecord().eliminated)
    }

    @Test
    fun withdrawingMemberExcludedFromAnchorButCountsForSurvival() {
        val dying = FakeSquadronMember("s2", x = 1000f, y = 1000f).apply { withdraw() }
        val sq = squadron(FakeSquadronMember("s1", x = 0f, y = 0f), dying)
        val anchor = sq.anchor()!!
        assertEquals(0f, anchor.x.raw, 0.001f)
        assertEquals(0f, anchor.y.raw, 0.001f)
        assertEquals(2, sq.survivingMemberCount())
        assertFalse(sq.isEliminated())
    }

    @Test
    fun destroyedMemberExcludedFromAnchorAndCount() {
        val dead = FakeSquadronMember("s2", x = 1000f, y = 1000f).apply { destroy() }
        val sq = squadron(FakeSquadronMember("s1", x = 10f, y = 20f), dead)
        val anchor = sq.anchor()!!
        assertEquals(10f, anchor.x.raw, 0.001f)
        assertEquals(20f, anchor.y.raw, 0.001f)
        assertEquals(1, sq.survivingMemberCount())
        assertFalse(sq.isEliminated())
    }

    @Test
    fun eliminatedWhenNoActiveOrWithdrawingRemain() {
        val a = FakeSquadronMember("s1")
        val b = FakeSquadronMember("s2")
        val sq = squadron(a, b)
        a.destroy()
        b.withdraw()
        assertFalse(sq.isEliminated())
        b.destroy()
        assertTrue(sq.isEliminated())
        assertEquals(0, sq.stateRecord().survivingMemberCount)
        assertTrue(sq.stateRecord().eliminated)
    }

    @Test
    fun headingPointsTowardMovementTarget() {
        val sq = squadron(FakeSquadronMember("s1", x = 0f, y = 0f))
        assertEquals(0f, sq.headingToward(sceneOffset(100f, 0f))!!.raw, 0.001f)
        assertEquals((PI / 2).toFloat(), sq.headingToward(sceneOffset(0f, 100f))!!.raw, 0.001f)
    }

    @Test
    fun headingNullWhenNoTargetOrCoincident() {
        val sq = squadron(FakeSquadronMember("s1", x = 0f, y = 0f))
        assertNull(sq.headingToward(null))
        assertNull(sq.headingToward(sceneOffset(0f, 0f)))
    }

    @Test
    fun stateRecordIsDerivableWithoutSelection() {
        val sq = squadron(FakeSquadronMember("s1"), FakeSquadronMember("s2"))
        sq.issue(StandingOrder.Assault)
        sq.engage("enemy-sq", OrbitDirection.Clockwise)
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close))
        val rec = sq.stateRecord()
        assertEquals("sq-a", rec.squadronId)
        assertEquals(StandingOrder.Assault, rec.order)
        assertEquals(CombatState.Engaged("enemy-sq", OrbitDirection.Clockwise), rec.combatState)
        assertEquals(MovementBehaviour.Chase, rec.posture.movement)
        assertEquals(EngagementRange.Close, rec.posture.range)
        assertEquals(2, rec.survivingMemberCount)
        assertFalse(rec.eliminated)
    }
}
