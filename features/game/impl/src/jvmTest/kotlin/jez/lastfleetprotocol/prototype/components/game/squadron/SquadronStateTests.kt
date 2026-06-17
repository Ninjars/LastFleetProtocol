package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember.Companion.sceneOffset
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/**
 * Anchor / heading / survivor / elimination derivation and the canonical state record (R17).
 */
class SquadronStateTests {

    private fun squadron(vararg members: FakeSquadronMember) =
        Squadron(squadronId = "sq-a", role = "frigate", members = members.toList())

    @Test
    fun newSquadronStartsIdle() {
        val sq = squadron(FakeSquadronMember("s1"), FakeSquadronMember("s2"))
        assertEquals(SquadronState.Idle, sq.state)
        assertEquals(SquadronOrder.Idle, sq.order)
        assertFalse(sq.isCommitted)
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
    fun singleMemberCentroidIsThatMember() {
        val sq = squadron(FakeSquadronMember("s1", x = 42f, y = -7f))
        val anchor = sq.anchor()!!
        assertEquals(42f, anchor.x.raw, 0.001f)
        assertEquals(-7f, anchor.y.raw, 0.001f)
    }

    @Test
    fun emptySquadronIsEliminatedWithNullAnchor() {
        val sq = squadron()
        assertTrue(sq.isEliminated())
        assertEquals(SquadronState.Eliminated, sq.state)
        assertNull(sq.anchor())
        assertEquals(0, sq.survivingMemberCount())
    }

    @Test
    fun liftFailedMemberExcludedFromAnchorAndCount() {
        val dying = FakeSquadronMember("s2", x = 1000f, y = 1000f).apply { liftFail() }
        val sq = squadron(
            FakeSquadronMember("s1", x = 0f, y = 0f),
            dying,
        )
        // Anchor ignores the LiftFailed member entirely (would be (500,500) if included).
        val anchor = sq.anchor()!!
        assertEquals(0f, anchor.x.raw, 0.001f)
        assertEquals(0f, anchor.y.raw, 0.001f)
        // LiftFailed still counts as a surviving member (not yet eliminated).
        assertEquals(2, sq.survivingMemberCount())
        assertFalse(sq.isEliminated())
    }

    @Test
    fun destroyedMemberExcludedFromAnchorAndCount() {
        val dead = FakeSquadronMember("s2", x = 1000f, y = 1000f).apply { destroy() }
        val sq = squadron(
            FakeSquadronMember("s1", x = 10f, y = 20f),
            dead,
        )
        val anchor = sq.anchor()!!
        assertEquals(10f, anchor.x.raw, 0.001f)
        assertEquals(20f, anchor.y.raw, 0.001f)
        // Destroyed does NOT count as surviving.
        assertEquals(1, sq.survivingMemberCount())
        assertFalse(sq.isEliminated())
    }

    @Test
    fun eliminatedWhenNoActiveOrLiftFailedRemain() {
        val a = FakeSquadronMember("s1")
        val b = FakeSquadronMember("s2")
        val sq = squadron(a, b)
        a.destroy()
        b.liftFail()
        // One Destroyed, one LiftFailed -> still surviving via LiftFailed.
        assertFalse(sq.isEliminated())
        b.destroy()
        assertTrue(sq.isEliminated())
        assertEquals(0, sq.stateRecord().survivingMemberCount)
        assertEquals(SquadronState.Eliminated, sq.stateRecord().state)
    }

    @Test
    fun lastActiveDestroyedDuringTickEliminates() {
        val a = FakeSquadronMember("s1")
        val sq = squadron(a)
        a.destroy()
        assertEquals(SquadronState.Eliminated, sq.tickCompletion())
        assertEquals(0, sq.stateRecord().survivingMemberCount)
    }

    @Test
    fun headingPointsTowardRepositionTarget() {
        val sq = squadron(FakeSquadronMember("s1", x = 0f, y = 0f))
        sq.issue(SquadronOrder.Reposition(sceneOffset(100f, 0f)))
        val heading = sq.heading()!!
        // Directly +X => 0 radians.
        assertEquals(0f, heading.raw, 0.001f)

        sq.issue(SquadronOrder.Reposition(sceneOffset(0f, 100f)))
        // +Y => +pi/2.
        assertEquals((PI / 2).toFloat(), sq.heading()!!.raw, 0.001f)
    }

    @Test
    fun headingNullWhenHoldingOrIdleOrEngaged() {
        val sq = squadron(FakeSquadronMember("s1"))
        assertNull(sq.heading()) // Idle
        sq.issue(SquadronOrder.Hold)
        assertNull(sq.heading())
        sq.issue(SquadronOrder.Engage)
        assertNull(sq.heading())
    }

    @Test
    fun stateRecordIsDerivableWithoutSelection() {
        val sq = squadron(FakeSquadronMember("s1"), FakeSquadronMember("s2"))
        sq.issue(SquadronOrder.Engage)
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close))
        sq.designateFocusFire(FocusFire.Ship("enemy-7"))
        val rec = sq.stateRecord()
        assertEquals("sq-a", rec.squadronId)
        assertEquals(SquadronState.Committed, rec.state)
        assertEquals(SquadronOrder.Engage, rec.verb)
        assertEquals(MovementBehaviour.Chase, rec.posture.movement)
        assertEquals(EngagementRange.Close, rec.posture.range)
        assertEquals(FocusFire.Ship("enemy-7"), rec.focusTarget)
        assertEquals(2, rec.survivingMemberCount)
    }
}
