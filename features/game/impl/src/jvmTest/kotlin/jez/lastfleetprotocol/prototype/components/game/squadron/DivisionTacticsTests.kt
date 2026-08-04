package jez.lastfleetprotocol.prototype.components.game.squadron

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionGoalKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 10 — the [DivisionCommander] tactical toolkit (Autonomous Combat Foundation).
 *
 * Kubriko-pure: drives the commander with plain [Squadron]s built from positioned
 * [FakeSquadronMember]s and hand-authored, team-relative [EnemyObservation]s (a *scripted-threat
 * harness* — the AE10 chain reproduced before Gate 2 wires the real observation). Covers:
 *  - threat recognition from observable enemy geometry only (authority boundary intact),
 *  - hysteresis (a single-frame blip never arms; a sustained closing threat does),
 *  - screening = re-tasking suitable mediums WITHIN the goal (R6), with the original engagement's
 *    front pressure measurably dropping (AE10 substrate),
 *  - recall + re-formation when the threat evaporates,
 *  - best-effort with no suitable mediums (no cross-division help — R6/AE9),
 *  - deterministic dominant-threat priority + no order thrash under simultaneous threats,
 *  - the commit / recall / regroup / target-intent verbs and the recall-and-regroup round trip.
 *
 * Frame layout: +X points toward the enemy front, so the division's rear-most (smallest-X) squadron
 * is the protected asset (a heavy anchoring the line); the forward squadrons are the mediums.
 */
class DivisionTacticsTests {

    // --- Fixtures -------------------------------------------------------------------------------

    private fun pt(x: Float, y: Float): SceneOffset = SceneOffset(Offset(x, y))

    /** A squadron of [members] all co-located at ([x],[y]) → its anchor is exactly that point. */
    private fun squadron(id: String, x: Float, y: Float, members: Int = 3): Squadron =
        Squadron(
            squadronId = id,
            role = "ref",
            members = (0 until members).map { FakeSquadronMember("$id#$it", x, y) },
        )

    /** The enemy line the division engages frontally (far +X, the primary mass). */
    private val front = EnemyContact(anchor = pt(3000f, 0f), shipCount = 6)

    /** A light detachment swinging to the protected heavy's rear/flank (off the front axis, in range). */
    private fun flanker(x: Float = -300f, y: Float = 1200f, ships: Int = 4) =
        EnemyContact(anchor = pt(x, y), shipCount = ships)

    private fun obs(vararg contacts: EnemyContact) = EnemyObservation(contacts.toList())

    /** A line division: rear heavy (protected asset) + two forward mediums (screeners). */
    private fun lineDivision(): Triple<Squadron, Squadron, Squadron> {
        val heavy = squadron("heavy", x = 0f, y = 0f)
        val medA = squadron("medA", x = 600f, y = -100f)
        val medB = squadron("medB", x = 600f, y = 100f)
        return Triple(heavy, medA, medB)
    }

    private fun commander(vararg squadrons: Squadron) =
        DivisionCommander("line", DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, squadrons.toList(), teamId = "player")

    // --- Happy path: detect flank → screen mediums → front pressure drops (AE10) -----------------

    @Test
    fun `a recognised flanking threat re-tasks mediums to screen and drops front pressure`() {
        val (heavy, medA, medB) = lineDivision()
        val dc = commander(heavy, medA, medB)

        // Opening tick: all three press the line; the threat is seen but the screen has not yet armed.
        dc.tick(obs(front, flanker()), deltaMs = 500)
        assertEquals(3, dc.frontPressingCount(), "all squadrons press the front before the screen arms")
        assertTrue(dc.screeningSquadronIds().isEmpty(), "a single frame of threat must not arm the screen")

        // Sustained closing threat crosses the arm threshold → the two mediums screen the heavy.
        dc.tick(obs(front, flanker()), deltaMs = 1500)
        assertTrue(dc.screenActive)
        assertEquals(setOf("medA", "medB"), dc.screeningSquadronIds(), "only the forward mediums are re-tasked")
        assertNotNull(medA.screenStation)
        assertNotNull(medB.screenStation)
        assertNull(heavy.screenStation, "the protected heavy is never re-tasked to screen")
        assertEquals(StandingOrder.Assault, heavy.order, "screening stays within the goal — orders untouched")
        assertEquals(1, dc.frontPressingCount(), "front pressure drops by the number of screeners (3 → 1)")
        assertNotNull(dc.screenedThreat)
    }

    // --- Only observable enemy state is used (authority boundary intact) -------------------------

    @Test
    fun `target intent tracks the primary observable mass each active tick`() {
        val (heavy, medA, medB) = lineDivision()
        val dc = commander(heavy, medA, medB)
        dc.tick(obs(front, flanker()), deltaMs = 16)
        // The division's focus is the observed primary mass — an anchor + strength, no privileged state.
        assertEquals(front, dc.targetIntent)
    }

    // --- Edge: threat evaporates → screen recalled, squadrons re-form -----------------------------

    @Test
    fun `when the threat evaporates the screen is recalled and the mediums re-form`() {
        val (heavy, medA, medB) = lineDivision()
        val dc = commander(heavy, medA, medB)
        dc.tick(obs(front, flanker()), deltaMs = 500)
        dc.tick(obs(front, flanker()), deltaMs = 1500)
        assertEquals(setOf("medA", "medB"), dc.screeningSquadronIds())

        // Threat gone; hold past the clear window → recall + re-formation.
        dc.tick(obs(front), deltaMs = 2000)
        assertTrue(dc.screeningSquadronIds().isEmpty())
        assertTrue(!dc.screenActive)
        assertNull(medA.screenStation)
        assertNull(medB.screenStation)
        assertEquals(StandingOrder.Assault, medA.order, "the recalled medium re-forms on the goal order")
        assertEquals(3, dc.frontPressingCount(), "front pressure is restored after re-formation")
    }

    // --- Edge: no suitable mediums → best effort, no cross-division help (R6 / AE9) ---------------

    @Test
    fun `with no medium available the threat is recognised but no foreign help is invented`() {
        val heavy = squadron("heavy", x = 0f, y = 0f) // the only squadron — nothing to peel off to screen
        val dc = commander(heavy)
        dc.tick(obs(front, flanker()), deltaMs = 500)
        dc.tick(obs(front, flanker()), deltaMs = 1500)

        assertTrue(dc.screenActive, "the threat is recognised")
        assertTrue(dc.screeningSquadronIds().isEmpty(), "no own medium to re-task → best-effort, no screener")
        assertNull(heavy.screenStation, "the lone heavy holds the line rather than being pulled off it")
        // The commander only ever holds its OWN squadron — reaching another division is structurally impossible.
    }

    // --- Error path: simultaneous threats → deterministic dominant, no thrash --------------------

    @Test
    fun `simultaneous threats resolve to the dominant one deterministically with no thrash`() {
        val (heavy, medA, medB) = lineDivision()
        val dc = commander(heavy, medA, medB)
        val near = flanker(x = -200f, y = 900f, ships = 3) // closer to the heavy → dominant
        val far = flanker(x = -300f, y = 2200f, ships = 5) // stronger but farther

        dc.tick(obs(front, near, far), deltaMs = 500)
        dc.tick(obs(front, near, far), deltaMs = 1500)
        val chosen = assertNotNull(dc.screenedThreat)
        assertEquals(near.anchor, chosen.anchor, "the closest flanking threat is the deterministic dominant")

        // Both threats persist across more ticks; the latched screen must not flip targets (anti-thrash).
        val screeners = dc.screeningSquadronIds()
        repeat(3) { dc.tick(obs(front, far, near), deltaMs = 500) }
        assertEquals(near.anchor, assertNotNull(dc.screenedThreat).anchor, "the screen stays latched — no thrash")
        assertEquals(screeners, dc.screeningSquadronIds(), "screener set is stable across ticks")
    }

    // --- Integration: recall-and-regroup round trip restores formation geometry ------------------

    @Test
    fun `recall then regroup round trip restores the division formation orders`() {
        val (heavy, medA, medB) = lineDivision()
        val dc = commander(heavy, medA, medB)
        // Establish the engagement and arm a screen.
        dc.tick(obs(front, flanker()), deltaMs = 500)
        dc.tick(obs(front, flanker()), deltaMs = 1500)
        assertTrue(dc.screeningSquadronIds().isNotEmpty())

        // Recall: pull the whole division back, dropping the screen.
        dc.recall()
        assertTrue(dc.screeningSquadronIds().isEmpty())
        assertEquals(StandingOrder.Withdraw, heavy.order)
        assertEquals(StandingOrder.Withdraw, medA.order)
        assertNull(medA.screenStation)

        // Regroup: re-form onto the division's goal order — geometry/orders restored.
        dc.regroup()
        assertEquals(StandingOrder.Assault, heavy.order)
        assertEquals(StandingOrder.Assault, medA.order)
        assertEquals(StandingOrder.Assault, medB.order)
        assertNull(medA.screenStation)
    }

    // --- Verbs: commit / target intent -----------------------------------------------------------

    @Test
    fun `commit presses free squadrons onto the front and adopts the target intent`() {
        val (heavy, medA, medB) = lineDivision()
        val dc = commander(heavy, medA, medB)
        dc.setTargetIntent(null)
        dc.commit(front)
        assertEquals(front, dc.targetIntent)
        assertEquals(StandingOrder.Assault, heavy.order)
        assertEquals(StandingOrder.Assault, medA.order)
        assertEquals(StandingOrder.Assault, medB.order)
    }
}
