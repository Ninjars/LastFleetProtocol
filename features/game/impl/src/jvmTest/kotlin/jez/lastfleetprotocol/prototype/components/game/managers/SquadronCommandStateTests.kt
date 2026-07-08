package jez.lastfleetprotocol.prototype.components.game.managers

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

/**
 * The player command state machine ([SquadronCommandManager]) for the fleet-relative command model:
 * selection + cycling, immediate [StandingOrder] issuance, posture toggles, the empty-space tap
 * (select / deselect — no more awaiting-point), no-selection no-ops, and graceful selection-clear on
 * elimination.
 */
class SquadronCommandStateTests {

    private fun offset(x: Float, y: Float) = SceneOffset(Offset(x, y))

    private fun squadron(id: String, vararg members: FakeSquadronMember) =
        Squadron(squadronId = id, role = "test", members = members.toList())

    private fun manager(
        player: List<Squadron>,
        enemy: List<Squadron> = emptyList(),
    ) = SquadronCommandManager(playerSquadrons = { player }, enemySquadrons = { enemy })

    // ---- Selection + immediate order issuance --------------------------------

    @Test
    fun select_thenIssueOrder_isImmediate() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0", 0f, 0f))
        val mgr = manager(listOf(sq))

        mgr.onPlotTap(offset(0f, 0f), playerCandidates = listOf("alpha"), enemyCandidates = emptyList())
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)

        mgr.issueOrder(StandingOrder.Assault)
        assertEquals(StandingOrder.Assault, sq.order)
        assertEquals(CommandMode.SelectedIdle, mgr.state.value.mode)
        assertEquals(StandingOrder.Assault, mgr.state.value.selectedRecord?.order)
    }

    @Test
    fun eachOrderIssuesImmediately() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        for (order in StandingOrder.entries) {
            mgr.issueOrder(order)
            assertEquals(order, sq.order)
        }
    }

    @Test
    fun issueOrderBreaksAnyEngagementLock() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        sq.engage("enemy-sq", OrbitDirection.Clockwise)
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")

        mgr.issueOrder(StandingOrder.Hold)
        assertEquals(CombatState.Unengaged, sq.combatState)
    }

    @Test
    fun cycleFlankPreference_cyclesAutoClockwiseCounterClockwise() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        assertNull(sq.flankOverride, "default is Auto (null)")

        mgr.cycleFlankPreference()
        assertEquals(OrbitDirection.Clockwise, sq.flankOverride)
        mgr.cycleFlankPreference()
        assertEquals(OrbitDirection.CounterClockwise, sq.flankOverride)
        mgr.cycleFlankPreference()
        assertNull(sq.flankOverride, "cycles back to Auto")
    }

    @Test
    fun postureToggle_whileSelected_changesPostureNotOrder() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        val orderBefore = sq.order

        mgr.togglePosture(PostureAxis.Movement)
        // A player toggle produces an explicit posture (U5) — non-null from here.
        assertEquals(MovementBehaviour.Chase, sq.posture!!.movement)
        mgr.togglePosture(PostureAxis.Range)
        assertEquals(EngagementRange.Close, sq.posture!!.range)
        assertEquals(orderBefore, sq.order, "posture toggle must not change the standing order")
    }

    // ---- Overlapping-target selection cycling --------------------------------

    @Test
    fun repeatedTapOnOverlappingSquadrons_cyclesThroughCandidatesInOrder() {
        val a = squadron("alpha", FakeSquadronMember("alpha#0"))
        val b = squadron("bravo", FakeSquadronMember("bravo#0"))
        val c = squadron("charlie", FakeSquadronMember("charlie#0"))
        val mgr = manager(listOf(a, b, c))

        val overlap = listOf("alpha", "bravo", "charlie")
        mgr.onPlotTap(offset(0f, 0f), overlap, emptyList())
        assertEquals("alpha", mgr.state.value.selectedSquadronId)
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
        mgr.onPlotTap(offset(900f, 0f), listOf("bravo"), emptyList())
        assertEquals("bravo", mgr.state.value.selectedSquadronId)
    }

    // ---- Empty-space tap (select / deselect) ---------------------------------

    @Test
    fun selectedIdle_emptyTap_deselects() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")

        mgr.onPlotTap(offset(900f, 900f), playerCandidates = emptyList(), enemyCandidates = emptyList())
        assertNull(mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.Idle, mgr.state.value.mode)
        assertEquals(StandingOrder.Ready, sq.order, "empty tap issues no order")
    }

    @Test
    fun idle_emptyTap_isNoOp() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.onPlotTap(offset(900f, 900f), playerCandidates = emptyList(), enemyCandidates = emptyList())
        assertNull(mgr.state.value.selectedSquadronId)
    }

    @Test
    fun enemyTap_isIgnored_selectsNothing() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val enemy = squadron("enemy-1", FakeSquadronMember("enemy-1#0"))
        val mgr = manager(listOf(sq), listOf(enemy))
        mgr.onPlotTap(offset(0f, 0f), playerCandidates = emptyList(), enemyCandidates = listOf("enemy-1"))
        assertNull(mgr.state.value.selectedSquadronId)
    }

    // ---- Elimination clears selection gracefully -----------------------------

    @Test
    fun selectionClears_whenSquadronEliminatedUnderSelection() {
        val m = FakeSquadronMember("alpha#0")
        val sq = squadron("alpha", m)
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        assertEquals("alpha", mgr.state.value.selectedSquadronId)

        m.destroy()
        mgr.syncFromModel()
        assertNull(mgr.state.value.selectedSquadronId)
        assertEquals(CommandMode.Idle, mgr.state.value.mode)
        assertNull(mgr.state.value.selectedRecord)
    }

    // ---- No-selection no-ops -------------------------------------------------

    @Test
    fun issuingOrder_withNoSelection_isNoOp() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))

        mgr.issueOrder(StandingOrder.Assault)
        mgr.togglePosture(PostureAxis.Movement)

        assertEquals(StandingOrder.Ready, sq.order)
        // No selection ⇒ togglePosture is a no-op ⇒ posture stays unspecified (U5 spawn default).
        assertNull(sq.posture, "no selection ⇒ posture unchanged (still unspecified)")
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
    fun reset_clearsSelection() {
        val sq = squadron("alpha", FakeSquadronMember("alpha#0"))
        val mgr = manager(listOf(sq))
        mgr.selectSquadron("alpha")
        mgr.reset()
        assertNull(mgr.state.value.selectedSquadronId)
        assertFalse(mgr.state.value.mode == CommandMode.SelectedIdle)
    }
}
