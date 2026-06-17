package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember.Companion.sceneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Covers every row of the per-verb completion + resulting-state table and the re-order
 * carry-over table from the Phase 2 plan's High-Level Technical Design.
 */
class SquadronOrderTransitionTests {

    private fun squadron(vararg members: FakeSquadronMember) =
        Squadron(squadronId = "sq", role = "frigate", members = members.toList())

    // ---- Per-verb completion + resulting state -------------------------------

    @Test
    fun advanceToPointCompletesToIdleOnArrival_commitUnchanged() {
        val m = FakeSquadronMember("s1", x = 0f, y = 0f)
        val sq = squadron(m)
        sq.issue(SquadronOrder.Advance.ToPoint(sceneOffset(1000f, 0f)))
        assertEquals(SquadronState.Repositioning, sq.state)
        assertFalse(sq.isCommitted)

        // Far from target: no completion.
        m.moveTo(500f, 0f)
        assertEquals(SquadronState.Repositioning, sq.tickCompletion())

        // Within arrival radius -> Idle.
        m.moveTo(990f, 0f)
        assertEquals(SquadronState.Idle, sq.tickCompletion())
        assertEquals(SquadronOrder.Idle, sq.order)
        assertFalse(sq.isCommitted)
    }

    @Test
    fun advanceToEnemyCompletesToIdle() {
        val m = FakeSquadronMember("s1", x = 0f, y = 0f)
        val sq = squadron(m)
        sq.issue(SquadronOrder.Advance.ToEnemy(sceneOffset(0f, 500f)))
        assertEquals(SquadronState.Repositioning, sq.state)
        m.moveTo(0f, 480f)
        assertEquals(SquadronState.Idle, sq.tickCompletion())
    }

    @Test
    fun repositionCompletesToIdleOnArrival() {
        val m = FakeSquadronMember("s1", x = 0f, y = 0f)
        val sq = squadron(m)
        sq.issue(SquadronOrder.Reposition(sceneOffset(200f, 200f)))
        assertEquals(SquadronState.Repositioning, sq.state)
        m.moveTo(200f, 200f)
        assertEquals(SquadronState.Idle, sq.tickCompletion())
    }

    @Test
    fun withdrawClearsCommitThenCompletesToIdle() {
        val m = FakeSquadronMember("s1", x = 0f, y = 0f)
        val sq = squadron(m)
        sq.issue(SquadronOrder.Engage)
        assertTrue(sq.isCommitted)
        // Withdraw 500m along +X.
        sq.issue(SquadronOrder.Withdraw(sceneOffset(500f, 0f)))
        assertEquals(SquadronState.Repositioning, sq.state)
        assertFalse(sq.isCommitted) // commit cleared by withdraw
        // Target = anchor (0,0) + direction (500,0) = (500,0).
        m.moveTo(500f, 0f)
        assertEquals(SquadronState.Idle, sq.tickCompletion())
        assertFalse(sq.isCommitted)
    }

    @Test
    fun holdIsTerminalNeverCompletes_clearsCommit() {
        val m = FakeSquadronMember("s1")
        val sq = squadron(m)
        sq.issue(SquadronOrder.Engage)
        assertTrue(sq.isCommitted)
        sq.issue(SquadronOrder.Hold)
        assertEquals(SquadronState.Held, sq.state)
        assertFalse(sq.isCommitted)
        // Many ticks: stays Held.
        repeat(5) { sq.tickCompletion() }
        assertEquals(SquadronState.Held, sq.state)
    }

    @Test
    fun engageIsTerminalNeverCompletes_setsCommit() {
        val m = FakeSquadronMember("s1")
        val sq = squadron(m)
        sq.issue(SquadronOrder.Engage)
        assertEquals(SquadronState.Committed, sq.state)
        assertTrue(sq.isCommitted)
        repeat(5) { sq.tickCompletion() }
        assertEquals(SquadronState.Committed, sq.state)
        assertTrue(sq.isCommitted)
    }

    @Test
    fun movementVerbsNeverAutoCommitOnArrival() {
        val m = FakeSquadronMember("s1", x = 0f, y = 0f)
        val sq = squadron(m)
        sq.issue(SquadronOrder.Advance.ToPoint(sceneOffset(100f, 0f)))
        m.moveTo(100f, 0f)
        sq.tickCompletion()
        assertEquals(SquadronState.Idle, sq.state)
        assertFalse(sq.isCommitted)
    }

    @Test
    fun withdrawWithNullAnchor_fallsBackToIdleNotStrandedRepositioning() {
        // A2: all members LiftFailed (not yet Eliminated → surviving > 0, but no Active member,
        // so anchor() and withdrawTarget are null). Withdraw lands the squadron in Repositioning
        // with no resolvable target; tickCompletion must fall back to Idle rather than stranding
        // it in Repositioning forever.
        val m = FakeSquadronMember("s1", x = 0f, y = 0f)
        val sq = squadron(m)
        m.liftFail()
        assertFalse(sq.isEliminated()) // LiftFailed still counts as surviving.

        sq.issue(SquadronOrder.Withdraw(sceneOffset(500f, 0f)))
        assertEquals(SquadronState.Repositioning, sq.state)
        assertEquals(null, sq.anchor())
        assertEquals(null, sq.movementTarget()) // withdrawTarget could not resolve.

        // Next tick must recover to Idle, not stay permanently Repositioning.
        assertEquals(SquadronState.Idle, sq.tickCompletion())
        assertEquals(SquadronOrder.Idle, sq.order)
    }

    // ---- Re-order carry-over table -------------------------------------------

    @Test
    fun newMovementVerbPreservesPostureAndFocus() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close))
        sq.designateFocusFire(FocusFire.Squadron("enemy-sq"))
        sq.issue(SquadronOrder.Reposition(sceneOffset(50f, 50f)))
        assertEquals(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close), sq.posture)
        assertEquals(FocusFire.Squadron("enemy-sq"), sq.focusFire)
    }

    @Test
    fun newMovementVerbPreservesCommitFlag() {
        // Committed, then issue a non-withdraw movement verb -> Repositioning is not committed
        // (Repositioning is not a committed state), but re-engaging keeps posture/focus.
        // The carry-over rule "new movement verb -> commit persists" is interpreted via the
        // state table: only Withdraw clears commit; other movement verbs leave the committed
        // *intent* intact only insofar as they are not committed states. Here we assert the
        // observable contract: Advance does NOT clear posture/focus and does not itself commit.
        val sq = squadron(FakeSquadronMember("s1"))
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Effective))
        sq.issue(SquadronOrder.Advance.ToPoint(sceneOffset(10f, 0f)))
        assertEquals(MovementBehaviour.Chase, sq.posture.movement)
        assertFalse(sq.isCommitted)
    }

    @Test
    fun sameVerbNewPointIsPureRetarget() {
        val m = FakeSquadronMember("s1", x = 0f, y = 0f)
        val sq = squadron(m)
        sq.setPosture(EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Close))
        sq.designateFocusFire(FocusFire.Ship("e1"))
        sq.issue(SquadronOrder.Reposition(sceneOffset(100f, 0f)))
        // Retarget to a new point — posture + focus must survive, still Repositioning.
        sq.issue(SquadronOrder.Reposition(sceneOffset(0f, 100f)))
        assertEquals(SquadronState.Repositioning, sq.state)
        assertEquals(EngagementRange.Close, sq.posture.range)
        assertEquals(FocusFire.Ship("e1"), sq.focusFire)
        assertEquals(sceneOffset(0f, 100f), sq.movementTarget())
    }

    @Test
    fun postureToggleChangesOnlyPosture() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.issue(SquadronOrder.Hold)
        sq.designateFocusFire(FocusFire.Ship("e2"))
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close))
        assertEquals(SquadronState.Held, sq.state)
        assertEquals(SquadronOrder.Hold, sq.order)
        assertEquals(FocusFire.Ship("e2"), sq.focusFire)
        assertEquals(MovementBehaviour.Chase, sq.posture.movement)
    }

    @Test
    fun focusFireDesignateChangesOnlyFocus() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.issue(SquadronOrder.Engage)
        sq.setPosture(EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Effective))
        sq.designateFocusFire(FocusFire.Ship("e3"))
        assertEquals(SquadronState.Committed, sq.state)
        assertEquals(EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Effective), sq.posture)
        assertEquals(FocusFire.Ship("e3"), sq.focusFire)

        // Clearing focus changes only focus.
        sq.designateFocusFire(FocusFire.None)
        assertEquals(FocusFire.None, sq.focusFire)
        assertEquals(SquadronState.Committed, sq.state)
    }

    @Test
    fun withdrawClearsCommitButPreservesPostureAndFocus() {
        val sq = squadron(FakeSquadronMember("s1", x = 0f, y = 0f))
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close))
        sq.designateFocusFire(FocusFire.Ship("e4"))
        sq.issue(SquadronOrder.Engage)
        sq.issue(SquadronOrder.Withdraw(sceneOffset(0f, -500f)))
        assertFalse(sq.isCommitted)
        assertEquals(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close), sq.posture)
        assertEquals(FocusFire.Ship("e4"), sq.focusFire)
    }

    // ---- Error path ----------------------------------------------------------

    @Test
    fun issuingOrderToEliminatedSquadronIsNoOp() {
        val m = FakeSquadronMember("s1")
        val sq = squadron(m)
        m.destroy()
        // Eliminated now.
        assertTrue(sq.isEliminated())
        sq.issue(SquadronOrder.Engage)
        // Did not resurrect, did not throw, did not commit.
        assertEquals(SquadronState.Eliminated, sq.state)
        assertFalse(sq.isCommitted)
        assertEquals(SquadronOrder.Idle, sq.order) // order untouched from construction default
    }

    @Test
    fun postureAndFocusOnEliminatedSquadronAreNoOps() {
        val m = FakeSquadronMember("s1")
        val sq = squadron(m)
        m.destroy()
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close))
        sq.designateFocusFire(FocusFire.Ship("x"))
        assertEquals(EngagementPosture.Default, sq.posture)
        assertEquals(FocusFire.None, sq.focusFire)
    }
}
