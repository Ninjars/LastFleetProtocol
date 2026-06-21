package jez.lastfleetprotocol.prototype.components.game.render.radar

import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronStateRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tests the PURE command-symbology derivation — the mapping from a canonical [SquadronStateRecord]
 * (order × combat-state) to a [SquadronMarkerSpec]. Pixel output is verified manually.
 */
class CommandSymbologyTests {

    private fun record(
        order: StandingOrder = StandingOrder.Ready,
        combatState: CombatState = CombatState.Unengaged,
        posture: EngagementPosture = EngagementPosture.Default,
        surviving: Int = 3,
        eliminated: Boolean = false,
        id: String = "alpha",
    ) = SquadronStateRecord(
        squadronId = id,
        order = order,
        combatState = combatState,
        posture = posture,
        survivingMemberCount = surviving,
        eliminated = eliminated,
    )

    private val engaged = CombatState.Engaged("enemy-sq", OrbitDirection.CounterClockwise)

    @Test
    fun unengagedOrders_mapToDistinctRingStyles_readyVsHold() {
        val ready = markerSpecFor(record(StandingOrder.Ready), selected = false)!!
        val hold = markerSpecFor(record(StandingOrder.Hold), selected = false)!!
        assertEquals(RingStyle.ReadyHollow, ready.ringStyle)
        assertEquals(RingStyle.HeldSolidDim, hold.ringStyle)
        assertNotEquals(ready.ringStyle, hold.ringStyle)
        assertFalse(ready.holdTick)
        assertTrue(hold.holdTick)
        assertNotEquals(ready, hold)
    }

    @Test
    fun movingOrders_drawIntentVector_noPostureNoLock() {
        for (order in listOf(StandingOrder.Assault, StandingOrder.AttackFlank, StandingOrder.Withdraw)) {
            val spec = markerSpecFor(record(order), selected = false)!!
            assertTrue(spec.drawIntentVector, "$order should draw an intent vector")
            assertNull(spec.postureGlyph)
            assertFalse(spec.drawLockLine)
        }
    }

    @Test
    fun readyAndHold_drawNoIntentVector() {
        assertFalse(markerSpecFor(record(StandingOrder.Ready), selected = false)!!.drawIntentVector)
        assertFalse(markerSpecFor(record(StandingOrder.Hold), selected = false)!!.drawIntentVector)
    }

    // ---- Engaged: bold ring + posture glyph + range + lock-line --------------

    @Test
    fun engaged_orbitEffective_drawsGlyphRangeAndLockLine() {
        val spec = markerSpecFor(
            record(
                order = StandingOrder.Assault,
                combatState = engaged,
                posture = EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Effective),
            ),
            selected = false,
        )!!
        assertEquals(RingStyle.EngagedBold, spec.ringStyle)
        assertEquals(PostureGlyph.OrbitArrow, spec.postureGlyph)
        assertEquals(false, spec.closeRange)
        assertTrue(spec.drawLockLine, "engaged always draws a lock-line to the locked squadron")
    }

    @Test
    fun engaged_chaseClose_mapsGlyphAndCloseRange() {
        val spec = markerSpecFor(
            record(
                order = StandingOrder.Assault,
                combatState = engaged,
                posture = EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close),
            ),
            selected = false,
        )!!
        assertEquals(PostureGlyph.ChaseChevron, spec.postureGlyph)
        assertEquals(true, spec.closeRange)
    }

    @Test
    fun engagedDominatesOrderSymbology() {
        // Even a Ready squadron that has locked on reads as Engaged (bold ring), not ReadyHollow.
        val spec = markerSpecFor(record(StandingOrder.Ready, combatState = engaged), selected = false)!!
        assertEquals(RingStyle.EngagedBold, spec.ringStyle)
    }

    @Test
    fun unengagedDrawsNoLockLineOrPostureGlyph() {
        for (order in StandingOrder.entries) {
            val spec = markerSpecFor(record(order), selected = false)!!
            assertFalse(spec.drawLockLine, "$order unengaged ⇒ no lock-line")
            assertNull(spec.postureGlyph, "$order unengaged ⇒ no posture glyph")
        }
    }

    // ---- Selection ----------------------------------------------------------

    @Test
    fun selectedSpec_differsFromUnselected_butSameStateSymbology() {
        val unselected = markerSpecFor(record(StandingOrder.Ready), selected = false)!!
        val selected = markerSpecFor(record(StandingOrder.Ready), selected = true)!!
        assertFalse(unselected.selected)
        assertTrue(selected.selected)
        assertEquals(unselected.ringStyle, selected.ringStyle)
        assertEquals(unselected.copy(selected = true), selected)
    }

    // ---- Eliminated ---------------------------------------------------------

    @Test
    fun eliminated_drawsNoCommandSymbology() {
        assertNull(markerSpecFor(record(eliminated = true, surviving = 0), selected = false))
        assertNull(markerSpecFor(record(eliminated = true, surviving = 0), selected = true))
    }

    // ---- Integration: live state change flows into the derived spec ----------

    @Test
    fun liveStateChange_isReflectedInDerivedSpec_provingReadWithoutSelection() {
        val a = FakeSquadronMember("m0", x = 0f, y = 0f)
        val b = FakeSquadronMember("m1", x = 10f, y = 0f)
        val squadron = Squadron(squadronId = "alpha", role = "Frigate", members = listOf(a, b))

        // Starts Ready.
        assertEquals(RingStyle.ReadyHollow, markerSpecFor(squadron.stateRecord(), false)!!.ringStyle)

        // Assault → travelling intent vector.
        squadron.issue(StandingOrder.Assault)
        val moving = markerSpecFor(squadron.stateRecord(), false)!!
        assertEquals(RingStyle.Travelling, moving.ringStyle)
        assertTrue(moving.drawIntentVector)

        // Engage → bold ring + posture glyph + lock-line.
        squadron.engage("enemy-sq", OrbitDirection.Clockwise)
        val engagedSpec = markerSpecFor(squadron.stateRecord(), false)!!
        assertEquals(RingStyle.EngagedBold, engagedSpec.ringStyle)
        assertNotNull(engagedSpec.postureGlyph)
        assertTrue(engagedSpec.drawLockLine)

        // Wipe out → eliminated → no spec.
        a.destroy()
        b.destroy()
        assertNull(markerSpecFor(squadron.stateRecord(), false))
    }
}

/**
 * Tests the into-Ready pulse logic ([IdlePulseTracker]) — pure transition detection + suppression
 * of the battle-open batch; no pixel rendering. (Maps the old into-Idle pulse to into-Ready.)
 */
class IdlePulseTrackerTests {

    private fun record(id: String, order: StandingOrder) = SquadronStateRecord(
        squadronId = id,
        order = order,
        combatState = CombatState.Unengaged,
        posture = EngagementPosture.Default,
        survivingMemberCount = 3,
        eliminated = false,
    )

    @Test
    fun squadronStartingReadyAtBattleOpen_doesNotPulse() {
        val tracker = IdlePulseTracker(pulseTtlMs = 1000)
        tracker.advance(16, listOf(record("a", StandingOrder.Ready), record("b", StandingOrder.Ready)))
        assertEquals(0f, tracker.pulseFade("a"))
        assertEquals(0f, tracker.pulseFade("b"))
        tracker.advance(16, listOf(record("a", StandingOrder.Ready)))
        assertEquals(0f, tracker.pulseFade("a"))
    }

    @Test
    fun transitionIntoReady_firesPulse() {
        val tracker = IdlePulseTracker(pulseTtlMs = 1000)
        tracker.advance(16, listOf(record("a", StandingOrder.Assault)))
        assertEquals(0f, tracker.pulseFade("a"))
        tracker.advance(16, listOf(record("a", StandingOrder.Ready)))
        assertTrue(tracker.pulseFade("a") > 0f)
    }

    @Test
    fun pulse_decaysToZeroOverTtl() {
        val tracker = IdlePulseTracker(pulseTtlMs = 100)
        tracker.advance(16, listOf(record("a", StandingOrder.Assault)))
        tracker.advance(16, listOf(record("a", StandingOrder.Ready)))
        assertTrue(tracker.pulseFade("a") > 0f)
        tracker.advance(200, listOf(record("a", StandingOrder.Ready)))
        assertEquals(0f, tracker.pulseFade("a"))
    }

    @Test
    fun pausedTracker_detectsNoTransitionAndAgesNothing() {
        var running = true
        val tracker = IdlePulseTracker(pulseTtlMs = 1000, isRunning = { running })
        tracker.advance(16, listOf(record("a", StandingOrder.Assault)))
        running = false
        tracker.advance(16, listOf(record("a", StandingOrder.Ready)))
        assertEquals(0f, tracker.pulseFade("a"))
    }

    @Test
    fun reEnteringReadyAfterAnotherOrder_firesAgain() {
        val tracker = IdlePulseTracker(pulseTtlMs = 1000)
        tracker.advance(16, listOf(record("a", StandingOrder.Assault)))
        tracker.advance(16, listOf(record("a", StandingOrder.Ready)))
        assertTrue(tracker.pulseFade("a") > 0f)
        tracker.advance(16, listOf(record("a", StandingOrder.Assault)))
        tracker.advance(16, listOf(record("a", StandingOrder.Ready)))
        assertTrue(tracker.pulseFade("a") > 0f)
    }
}
