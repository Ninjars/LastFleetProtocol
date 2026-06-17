package jez.lastfleetprotocol.prototype.components.game.render.radar

import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronState
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronStateRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tests the PURE command-symbology derivation (Unit 8) — the mapping from a canonical
 * [SquadronStateRecord] to a [SquadronMarkerSpec]. Pixel output is verified manually on
 * Android + Desktop; only the derivation is unit-tested.
 */
class CommandSymbologyTests {

    private fun record(
        state: SquadronState,
        verb: SquadronOrder = SquadronOrder.Idle,
        posture: EngagementPosture = EngagementPosture.Default,
        focus: FocusFire = FocusFire.None,
        surviving: Int = 3,
        id: String = "alpha",
    ) = SquadronStateRecord(
        squadronId = id,
        state = state,
        verb = verb,
        posture = posture,
        focusTarget = focus,
        survivingMemberCount = surviving,
    )

    // ---- Each canonical state → a distinct spec; Idle ≠ Held ----------------

    @Test
    fun eachState_mapsToDistinctRingStyle() {
        val idle = markerSpecFor(record(SquadronState.Idle), selected = false)!!
        val held = markerSpecFor(record(SquadronState.Held), selected = false)!!
        val repositioning = markerSpecFor(record(SquadronState.Repositioning), selected = false)!!
        val committed = markerSpecFor(record(SquadronState.Committed), selected = false)!!

        val styles = setOf(idle.ringStyle, held.ringStyle, repositioning.ringStyle, committed.ringStyle)
        assertEquals(4, styles.size, "all four states must map to distinct ring styles")
    }

    @Test
    fun idleAndHeld_areDistinguishable() {
        val idle = markerSpecFor(record(SquadronState.Idle), selected = false)!!
        val held = markerSpecFor(record(SquadronState.Held), selected = false)!!

        // The load-bearing R17 cue: distinct ring styles.
        assertEquals(RingStyle.IdleHollow, idle.ringStyle)
        assertEquals(RingStyle.HeldSolidDim, held.ringStyle)
        assertNotEquals(idle.ringStyle, held.ringStyle)
        // And the secondary cue: only Held draws the hold tick.
        assertFalse(idle.holdTick)
        assertTrue(held.holdTick)
        // Whole specs differ.
        assertNotEquals(idle, held)
    }

    @Test
    fun repositioning_drawsIntentVector_andNoPostureOrLock() {
        val spec = markerSpecFor(record(SquadronState.Repositioning), selected = false)!!
        assertEquals(RingStyle.Travelling, spec.ringStyle)
        assertTrue(spec.drawIntentVector)
        assertNull(spec.postureGlyph)
        assertFalse(spec.drawLockLine)
    }

    @Test
    fun idleAndHeld_drawNoIntentVector() {
        assertFalse(markerSpecFor(record(SquadronState.Idle), selected = false)!!.drawIntentVector)
        assertFalse(markerSpecFor(record(SquadronState.Held), selected = false)!!.drawIntentVector)
    }

    // ---- Committed: posture glyph + range + lock-line gating -----------------

    @Test
    fun committed_orbitEffective_noFocus_drawsGlyphRangeNoLock() {
        val spec = markerSpecFor(
            record(
                SquadronState.Committed,
                posture = EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Effective),
            ),
            selected = false,
        )!!
        assertEquals(RingStyle.CommittedBold, spec.ringStyle)
        assertEquals(PostureGlyph.OrbitArrow, spec.postureGlyph)
        assertEquals(false, spec.closeRange) // Effective
        // No focus-fire set → no lock-line even though committed.
        assertFalse(spec.drawLockLine)
    }

    @Test
    fun committed_chaseClose_mapsGlyphAndCloseRange() {
        val spec = markerSpecFor(
            record(
                SquadronState.Committed,
                posture = EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close),
            ),
            selected = false,
        )!!
        assertEquals(PostureGlyph.ChaseChevron, spec.postureGlyph)
        assertEquals(true, spec.closeRange)
    }

    @Test
    fun committed_withFocusFire_drawsLockLine() {
        val shipFocus = markerSpecFor(
            record(SquadronState.Committed, focus = FocusFire.Ship("enemy-1")),
            selected = false,
        )!!
        val squadronFocus = markerSpecFor(
            record(SquadronState.Committed, focus = FocusFire.Squadron("enemy-sq")),
            selected = false,
        )!!
        assertTrue(shipFocus.drawLockLine)
        assertTrue(squadronFocus.drawLockLine)
    }

    @Test
    fun nonCommittedWithFocusFire_drawsNoLockLine() {
        // Focus-fire can persist on a held/idle squadron (carry-over), but a lock-line is a
        // committed-only treatment.
        val held = markerSpecFor(
            record(SquadronState.Held, focus = FocusFire.Ship("enemy-1")),
            selected = false,
        )!!
        val idle = markerSpecFor(
            record(SquadronState.Idle, focus = FocusFire.Squadron("enemy-sq")),
            selected = false,
        )!!
        assertFalse(held.drawLockLine)
        assertFalse(idle.drawLockLine)
        // And non-committed states carry no posture glyph.
        assertNull(held.postureGlyph)
        assertNull(idle.postureGlyph)
    }

    // ---- Selection ----------------------------------------------------------

    @Test
    fun selectedSpec_differsFromUnselected() {
        val unselected = markerSpecFor(record(SquadronState.Idle), selected = false)!!
        val selected = markerSpecFor(record(SquadronState.Idle), selected = true)!!
        assertFalse(unselected.selected)
        assertTrue(selected.selected)
        assertNotEquals(unselected, selected)
        // Selection does not change the underlying state symbology (plot ↔ bar agree).
        assertEquals(unselected.ringStyle, selected.ringStyle)
        assertEquals(unselected.copy(selected = true), selected)
    }

    // ---- Eliminated ---------------------------------------------------------

    @Test
    fun eliminated_drawsNoCommandSymbology() {
        assertNull(markerSpecFor(record(SquadronState.Eliminated, surviving = 0), selected = false))
        // Even if (defensively) marked selected.
        assertNull(markerSpecFor(record(SquadronState.Eliminated, surviving = 0), selected = true))
    }

    // ---- Mixed Active / LiftFailed: state derived from Active members only ---

    @Test
    fun mixedActiveAndLiftFailed_specReflectsActiveDerivedState() {
        // A squadron whose members are a mix of Active + LiftFailed is NOT eliminated and its
        // state record (derived from the runtime squadron) still yields a drawable spec. The
        // stateRecord already excludes LiftFailed from anchor/heading; here we assert a spec
        // is produced and reflects the live (non-eliminated) state.
        val a = FakeSquadronMember("m0", x = 0f, y = 0f)
        val b = FakeSquadronMember("m1", x = 10f, y = 0f)
        val c = FakeSquadronMember("m2", x = 20f, y = 0f)
        val squadron = Squadron(squadronId = "alpha", role = "Frigate", members = listOf(a, b, c))
        squadron.issue(SquadronOrder.Hold)
        b.liftFail() // one member disabled, two still Active → not eliminated.

        val spec = markerSpecFor(squadron.stateRecord(), selected = false)
        assertNotNull(spec)
        assertEquals(RingStyle.HeldSolidDim, spec.ringStyle)
        // Surviving count (Active + LiftFailed) is 3; not eliminated.
        assertEquals(3, squadron.stateRecord().survivingMemberCount)
    }

    // ---- Integration: live state change flows into the derived spec ----------

    @Test
    fun liveStateChange_isReflectedInDerivedSpec_provingReadWithoutSelection() {
        val a = FakeSquadronMember("m0", x = 0f, y = 0f)
        val b = FakeSquadronMember("m1", x = 10f, y = 0f)
        val squadron = Squadron(squadronId = "alpha", role = "Frigate", members = listOf(a, b))

        // Starts Idle.
        assertEquals(RingStyle.IdleHollow, markerSpecFor(squadron.stateRecord(), false)!!.ringStyle)

        // Reposition → Repositioning (intent vector). No selection involved.
        squadron.issue(SquadronOrder.Reposition(FakeSquadronMember.sceneOffset(1000f, 0f)))
        val repositioning = markerSpecFor(squadron.stateRecord(), false)!!
        assertEquals(RingStyle.Travelling, repositioning.ringStyle)
        assertTrue(repositioning.drawIntentVector)

        // Engage → Committed (bold ring + posture glyph).
        squadron.issue(SquadronOrder.Engage)
        val committed = markerSpecFor(squadron.stateRecord(), false)!!
        assertEquals(RingStyle.CommittedBold, committed.ringStyle)
        assertNotNull(committed.postureGlyph)

        // Wipe out → Eliminated → no spec.
        a.destroy()
        b.destroy()
        assertNull(markerSpecFor(squadron.stateRecord(), false))
    }
}

/**
 * Tests the into-Idle completion-pulse logic ([IdlePulseTracker], Unit 8) — pure transition
 * detection + suppression of the battle-open batch; no pixel rendering.
 */
class IdlePulseTrackerTests {

    private fun record(id: String, state: SquadronState) = SquadronStateRecord(
        squadronId = id,
        state = state,
        verb = SquadronOrder.Idle,
        posture = EngagementPosture.Default,
        focusTarget = FocusFire.None,
        survivingMemberCount = 3,
    )

    @Test
    fun squadronStartingIdleAtBattleOpen_doesNotPulse() {
        val tracker = IdlePulseTracker(pulseTtlMs = 1000)
        // First observation is Idle → only seeds previous-state; no pulse (opening-batch suppressed).
        tracker.advance(16, listOf(record("a", SquadronState.Idle), record("b", SquadronState.Idle)))
        assertEquals(0f, tracker.pulseFade("a"))
        assertEquals(0f, tracker.pulseFade("b"))
        // Staying Idle frame-over-frame is not a transition either.
        tracker.advance(16, listOf(record("a", SquadronState.Idle)))
        assertEquals(0f, tracker.pulseFade("a"))
    }

    @Test
    fun completionTransitionIntoIdle_firesPulse() {
        val tracker = IdlePulseTracker(pulseTtlMs = 1000)
        // Seen first as Repositioning (no pulse).
        tracker.advance(16, listOf(record("a", SquadronState.Repositioning)))
        assertEquals(0f, tracker.pulseFade("a"))
        // Completes → Idle: a transition into Idle → pulse fires at full.
        tracker.advance(16, listOf(record("a", SquadronState.Idle)))
        assertTrue(tracker.pulseFade("a") > 0f)
    }

    @Test
    fun pulse_decaysToZeroOverTtl() {
        val tracker = IdlePulseTracker(pulseTtlMs = 100)
        tracker.advance(16, listOf(record("a", SquadronState.Committed)))
        tracker.advance(16, listOf(record("a", SquadronState.Idle))) // fire
        val initial = tracker.pulseFade("a")
        assertTrue(initial > 0f)
        // Age past the TTL → pulse gone.
        tracker.advance(200, listOf(record("a", SquadronState.Idle)))
        assertEquals(0f, tracker.pulseFade("a"))
    }

    @Test
    fun pausedTracker_detectsNoTransitionAndAgesNothing() {
        var running = true
        val tracker = IdlePulseTracker(pulseTtlMs = 1000, isRunning = { running })
        tracker.advance(16, listOf(record("a", SquadronState.Committed)))
        running = false
        // While paused, the completion is not detected (frozen).
        tracker.advance(16, listOf(record("a", SquadronState.Idle)))
        assertEquals(0f, tracker.pulseFade("a"))
    }

    @Test
    fun reEnteringIdleAfterAnotherOrder_firesAgain() {
        val tracker = IdlePulseTracker(pulseTtlMs = 1000)
        tracker.advance(16, listOf(record("a", SquadronState.Repositioning)))
        tracker.advance(16, listOf(record("a", SquadronState.Idle))) // pulse 1
        assertTrue(tracker.pulseFade("a") > 0f)
        // New order → leaves Idle, then completes back into Idle → pulse again.
        tracker.advance(16, listOf(record("a", SquadronState.Repositioning)))
        tracker.advance(16, listOf(record("a", SquadronState.Idle))) // pulse 2
        assertTrue(tracker.pulseFade("a") > 0f)
    }
}
