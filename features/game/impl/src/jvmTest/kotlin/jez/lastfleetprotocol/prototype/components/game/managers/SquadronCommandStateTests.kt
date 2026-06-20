package jez.lastfleetprotocol.prototype.components.game.managers

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertIs

/**
 * Unit 7: the player command state machine ([SquadronCommandManager]) — the unit-testable core of
 * the command grammar (the command bar is the visual half, tested manually). Drives the manager
 * directly against runtime [Squadron]s built from [FakeSquadronMember]s; covers selection, verb
 * issuance, posture toggles, the mode-disambiguated empty-space tap, focus-fire designation, mid-
 * manoeuvre re-issue, no-selection no-ops, and graceful selection-clear on elimination.
 */
class SquadronCommandStateTests {

    private fun offset(x: Float, y: Float) = SceneOffset(Offset(x, y))

    private fun squadron(id: String, vararg members: FakeSquadronMember) =
        Squadron(squadronId = id, role = "test", members = members.toList())

    private fun manager(
        player: List<Squadron>,
        enemy: List<Squadron> = emptyList(),
    ) = SquadronCommandManager(playerSquadrons = { player }, enemySquadrons = { enemy })

    // ---- Selection + positional issuance ------------------------------------

    @Test
    fun select_thenReposition_thenTapPoint_issuesRepositionToThatPoint() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0", 0f, 0f))
        val mgr = manager(listOf(sq))

        mgr.onPlotTap(offset(0f, 0f), playerCandidates = listOf("alpha"), enemyCandidates = emptyList())
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)

        mgr.armPositionalVerb(PositionalVerb.Reposition)
        assertEquals(CommandMode.AwaitingPoint, mgr.state.value.mode)
        assertEquals(PositionalVerb.Reposition, mgr.state.value.armedVerb)

        mgr.onPlotTap(offset(500f, 200f), playerCandidates = emptyList(), enemyCandidates = emptyList())
        val order = assertIs<SquadronOrder.Reposition>(sq.order)
        assertEquals(500f, order.point.x.raw)
        assertEquals(200f, order.point.y.raw)
        assertEquals(SquadronState.Repositioning, sq.state)
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
    }

    @Test
    fun postureToggle_whileSelected_changesPostureNotMovementOrder() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        val orderBefore = sq.order

        mgr.togglePosture(PostureAxis.Movement)
        assertEquals(MovementBehaviour.Chase, sq.posture.movement)
        mgr.togglePosture(PostureAxis.Range)
        assertEquals(EngagementRange.Close, sq.posture.range)
        assertEquals(orderBefore, sq.order, "posture toggle must not change the movement order")
    }

    @Test
    fun engage_onHeldSquadron_setsCommitted() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.issueImmediateVerb(ImmediateVerb.Hold)
        assertEquals(SquadronState.Held, sq.state)

        mgr.issueImmediateVerb(ImmediateVerb.Engage)
        assertTrue(sq.isCommitted)
        assertEquals(SquadronState.Committed, sq.state)
    }

    // ---- Overlapping-target selection cycling (issue 1) ---------------------

    @Test
    fun repeatedTapOnOverlappingSquadrons_cyclesThroughCandidatesInOrder() {
        val a = squadron("alpha", FakeSquadronMember("alpha#0"))
        val b = squadron("bravo", FakeSquadronMember("bravo#0"))
        val c = squadron("charlie", FakeSquadronMember("charlie#0"))
        val mgr = manager(listOf(a, b, c))

        // Tap resolves to three overlapping candidates (nearest-first order from InputController).
        val overlap = listOf("alpha", "bravo", "charlie")
        mgr.onPlotTap(offset(0f, 0f), overlap, emptyList())
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
        // Repeated taps on the SAME overlapping set cycle to the next candidate, then wrap.
        mgr.onPlotTap(offset(0f, 0f), overlap, emptyList())
        assertEquals("bravo", mgr.state.value.selectedSquadronId)
        mgr.onPlotTap(offset(0f, 0f), overlap, emptyList())
        assertEquals("charlie", mgr.state.value.selectedSquadronId)
        mgr.onPlotTap(offset(0f, 0f), overlap, emptyList())
        assertEquals("alpha", mgr.state.value.selectedSquadronId, "cycle wraps back to the first")
    }

    @Test
    fun tappingADifferentRegion_restartsSelectionAtNearest_noCycle() {
        val a = squadron("alpha", FakeSquadronMember("alpha#0"))
        val b = squadron("bravo", FakeSquadronMember("bravo#0"))
        val mgr = manager(listOf(a, b))

        mgr.onPlotTap(offset(0f, 0f), listOf("alpha", "bravo"), emptyList())
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
        // A tap resolving to a DIFFERENT candidate set is not a cycle — it selects that set's nearest.
        mgr.onPlotTap(offset(900f, 0f), listOf("bravo"), emptyList())
        assertEquals("bravo", mgr.state.value.selectedSquadronId)
    }

    // ---- The mode-disambiguated empty-space tap -----------------------------

    @Test
    fun selectedIdle_emptyTap_deselects() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")

        mgr.onPlotTap(offset(900f, 900f), playerCandidates = emptyList(), enemyCandidates = emptyList())
        assertNull(mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.Idle, mgr.state.value.mode)
        // No order was issued (empty tap in selected-idle is deselect, not a move).
        assertEquals(SquadronOrder.Idle, sq.order)
    }

    @Test
    fun awaitingPoint_emptyTap_issuesPositionalOrder() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.armPositionalVerb(PositionalVerb.Advance)

        mgr.onPlotTap(offset(300f, -100f), playerCandidates = emptyList(), enemyCandidates = emptyList())
        val order = assertIs<SquadronOrder.Advance.ToPoint>(sq.order)
        assertEquals(300f, order.point.x.raw)
        // Still selected (issuing keeps selection; only mode returns to selected-idle).
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
    }

    @Test
    fun awaitingPoint_tapLandingOnOwnSquadron_issuesTheOrder_doesNotReselect() {
        // Regression: the generous selection radius means a destination tap can resolve to the
        // squadron's own candidate. While awaiting a point, the MODE wins — the tap is the
        // destination, not a (re)selection.
        val sq = squadron("alpha", FakeSquadronMember("alpha#0", 0f, 0f))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.armPositionalVerb(PositionalVerb.Reposition)

        mgr.onPlotTap(offset(120f, 0f), playerCandidates = listOf("alpha"), enemyCandidates = emptyList())

        val order = assertIs<SquadronOrder.Reposition>(sq.order)
        assertEquals(120f, order.point.x.raw)
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
    }

    @Test
    fun cancel_fromAwaitingPoint_returnsToSelectedIdleWithoutIssuing() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.armPositionalVerb(PositionalVerb.Reposition)

        mgr.cancel()
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
        assertNull(mgr.state.value.armedVerb)
        assertEquals(SquadronOrder.Idle, sq.order, "cancel must not issue an order")
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
    }

    // ---- Re-issue mid-manoeuvre = retarget (R13) ----------------------------

    @Test
    fun reIssueReposition_midManoeuvre_isPureRetarget_preservesPostureAndFocus() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0", 0f, 0f))
        val enemy = squadron("e", FakeSquadronMember("e#0", 100f, 0f))
        val mgr = manager(listOf(sq), listOf(enemy))
        mgr.selectSquadron("alpha")
        mgr.togglePosture(PostureAxis.Movement) // Chase
        sq.designateFocusFire(FocusFire.Squadron("e"))

        // First reposition.
        mgr.armPositionalVerb(PositionalVerb.Reposition)
        mgr.onPlotTap(offset(500f, 0f), emptyList(), emptyList())
        // Retarget to a new point mid-manoeuvre.
        mgr.armPositionalVerb(PositionalVerb.Reposition)
        mgr.onPlotTap(offset(800f, 0f), emptyList(), emptyList())

        val order = assertIs<SquadronOrder.Reposition>(sq.order)
        assertEquals(800f, order.point.x.raw)
        assertEquals(MovementBehaviour.Chase, sq.posture.movement, "posture persists across retarget")
        assertEquals(FocusFire.Squadron("e"), sq.focusFire, "focus-fire persists across retarget")
    }

    @Test
    fun postureCanBePreSet_onNotYetCommittedSquadron() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.togglePosture(PostureAxis.Range) // pre-set to Close while Idle (not committed).
        assertEquals(EngagementRange.Close, sq.posture.range)

        mgr.issueImmediateVerb(ImmediateVerb.Engage)
        assertEquals(EngagementRange.Close, sq.posture.range, "pre-set posture survives Engage")
    }

    // ---- Elimination clears selection gracefully ----------------------------

    @Test
    fun selectionClears_whenSquadronEliminatedUnderSelection() {
        val m = FakeSquadronMember("alpha#0")
        val sq = squadron("alpha", m)
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        assertEquals("alpha", mgr.state.value.selectedSquadronId)

        m.destroy() // squadron now eliminated.
        mgr.syncFromModel()
        assertNull(mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.Idle, mgr.state.value.mode)
        assertNull(mgr.state.value.selectedRecord)
    }

    // ---- Focus-fire mode ----------------------------------------------------

    @Test
    fun focusFireArm_tapEnemy_designatesSquadronFocus() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val enemy = squadron("enemy-1", FakeSquadronMember("enemy-1#0"))
        val mgr = manager(listOf(sq), listOf(enemy))
        mgr.selectSquadron("alpha")
        mgr.toggleFocusFire()
        assertEquals(CommandMode.AwaitingFocusTarget, mgr.state.value.mode)

        mgr.onPlotTap(offset(0f, 0f), playerCandidates = emptyList(), enemyCandidates = listOf("enemy-1"))
        assertEquals(FocusFire.Squadron("enemy-1"), sq.focusFire)
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
    }

    @Test
    fun focusFireArm_tapEmpty_cancelsWithoutDesignating() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.toggleFocusFire()

        mgr.onPlotTap(offset(700f, 700f), playerCandidates = emptyList(), enemyCandidates = emptyList())
        assertEquals(FocusFire.None, sq.focusFire, "empty tap in focus-arm designates nothing")
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
        assertEquals("alpha", mgr.state.value.selectedSquadronId, "cancel keeps selection")
    }

    @Test
    fun focusFireArm_tapOwnSquadron_cancelsArmAndReselects() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.toggleFocusFire()

        // Tapping own squadron in focus-arm (re)selects → back to selected-idle, no designation.
        mgr.onPlotTap(offset(0f, 0f), playerCandidates = listOf("alpha"), enemyCandidates = emptyList())
        assertEquals(FocusFire.None, sq.focusFire)
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
    }

    @Test
    fun toggleFocusFire_whenAlreadySet_clearsIt() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        sq.designateFocusFire(FocusFire.Squadron("e"))

        mgr.toggleFocusFire()
        assertEquals(FocusFire.None, sq.focusFire, "toggling focus while set clears it")
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
    }

    // ---- No-selection no-ops ------------------------------------------------

    @Test
    fun issuingOrder_withNoSelection_isNoOp() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))

        mgr.issueImmediateVerb(ImmediateVerb.Engage)
        mgr.armPositionalVerb(PositionalVerb.Advance)
        mgr.togglePosture(PostureAxis.Movement)
        mgr.toggleFocusFire()

        assertEquals(SquadronOrder.Idle, sq.order)
        assertFalse_(sq.isCommitted)
        assertNull(mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.Idle, mgr.state.value.mode)
    }

    @Test
    fun selectingUnknownSquadron_isNoOp() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("does-not-exist")
        assertNull(mgr.state.value.selectedSquadronId)
    }

    @Test
    fun withdraw_issuesWithdrawAndUncommits() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0", 0f, 0f))
        val enemy = squadron("e", FakeSquadronMember("e#0", 1000f, 0f))
        val mgr = manager(listOf(sq), listOf(enemy))
        mgr.selectSquadron("alpha")
        mgr.issueImmediateVerb(ImmediateVerb.Engage)
        assertTrue(sq.isCommitted)

        mgr.issueImmediateVerb(ImmediateVerb.Withdraw)
        assertIs<SquadronOrder.Withdraw>(sq.order)
        assertTrue(!sq.isCommitted, "Withdraw clears the commit flag")
        assertEquals(SquadronState.Repositioning, sq.state)
    }

    private fun assertFalse_(value: Boolean) = assertTrue(!value)
}
