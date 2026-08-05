package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvent
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionDecision
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionDecisionPayload
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionObservableBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionReasonCode
import jez.lastfleetprotocol.prototype.components.gamecore.command.StandardDivisionObserver
import jez.lastfleetprotocol.prototype.components.gamecore.command.StructuredResponse
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionGoalKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 11 — the four-response vocabulary, decision events, and the team-relative observation contract
 * (R5–R7c; AE11, AE15). Kubriko-pure: drives the commander with plain [Squadron]s of
 * [FakeSquadronMember]s and reads the [DivisionDecision] events off the [BattleEvents] bus, exactly as
 * the recorder / U13 surfaces will.
 *
 * The commander deterministically selects Full Commit / Regroup and Reattempt / Preserve and Request
 * Reassignment / Take the Initiative from tactical state + risk posture, holds a response through a
 * minimum commitment interval, treats goal completion as a transition (not a fifth response), and
 * emits a machine-readable decision at every transition.
 */
class StructuredResponseTests {

    private val decisions = mutableListOf<DivisionDecisionPayload>()
    private val subscriber: (BattleEvent) -> Unit = { if (it is DivisionDecision) decisions += it.payload }

    @BeforeTest
    fun setUp() {
        BattleEvents.reset()
        BattleEvents.subscribeAll(subscriber)
    }

    @AfterTest
    fun tearDown() {
        BattleEvents.reset()
        decisions.clear()
    }

    // --- Fixtures -----------------------------------------------------------------------------------

    /** A squadron of [active] Active members; the members are returned so a test can destroy some. */
    private fun squadron(id: String, active: Int): Pair<Squadron, List<FakeSquadronMember>> {
        val members = (0 until active).map { FakeSquadronMember("$id-m$it") }
        return Squadron(squadronId = id, role = "ref", members = members) to members
    }

    private fun commander(
        goal: DivisionGoalKind,
        role: DivisionRole,
        vararg squadrons: Squadron,
        divisionId: String = "div",
        teamId: String = "player",
    ) = DivisionCommander(divisionId, goal, role, squadrons.toList(), teamId = teamId)

    private fun enemy(vararg strengths: Int) =
        EnemyObservation(strengths.map { EnemyContact(anchor = null, shipCount = it) })

    private val ARM = 600 // one tick over RESPONSE_ARM_MS (500) — arms a fresh response immediately.

    // --- Happy path: each response's documented trigger (AE11) --------------------------------------

    @Test
    fun `full commit fires on a clear force advantage and commits every squadron`() {
        val (a, _) = squadron("a", 3)
        val (b, _) = squadron("b", 3)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a, b) // own 6 vs enemy 3 = 2.0x

        dc.tick(enemy(3), ARM)

        assertEquals(StructuredResponse.FULL_COMMIT, dc.response)
        assertContains(dc.reasonCodes, DivisionReasonCode.STRENGTH_ADVANTAGE)
        assertContains(dc.reasonCodes, DivisionReasonCode.GOAL_WITHIN_REACH)
        assertEquals(StandingOrder.Assault, a.order)
        assertEquals(StandingOrder.Assault, b.order)
        // Exit: the goal completes → Full Commit ends (see the completion test).
    }

    @Test
    fun `regroup fires when hurt but still feasible and re-forms onto the goal order`() {
        val (a, members) = squadron("a", 5)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a) // opening strength 5
        members.take(3).forEach { it.destroy() } // surviving fraction 0.4 ∈ [preserve 0.2, regroup 0.5)

        dc.tick(enemy(3), ARM)

        assertEquals(StructuredResponse.REGROUP_AND_REATTEMPT, dc.response)
        assertContains(dc.reasonCodes, DivisionReasonCode.COHESION_LOST)
        assertEquals(DivisionGoalState.Active, dc.state, "goal still feasible while regrouping")
        assertEquals(StandingOrder.Assault, a.order, "re-formed onto the goal order")
    }

    @Test
    fun `preserve and request reassignment fires past the preservation boundary and withdraws`() {
        val (a, members) = squadron("a", 5)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.SCREEN, a) // SCREEN = cautious; strength 5
        members.take(3).forEach { it.destroy() } // surviving fraction 0.4 < CAUTIOUS preserve 0.45

        dc.tick(enemy(3), ARM)

        assertEquals(StructuredResponse.PRESERVE_AND_REQUEST_REASSIGNMENT, dc.response)
        assertContains(dc.reasonCodes, DivisionReasonCode.STRENGTH_BELOW_PRESERVATION)
        assertTrue(dc.reassignmentPending, "a reassignment request stays pending (R4)")
        assertEquals(DivisionGoalState.Infeasible, dc.state)
        assertEquals(StandingOrder.Withdraw, a.order)
    }

    @Test
    fun `take the initiative fires on an isolated weak target and switches the focus target`() {
        val (a, _) = squadron("a", 3)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a) // 3 vs 4 = 0.75x, not commit

        dc.tick(enemy(3, 1), ARM) // primary mass 3, isolated opportunity 1

        assertEquals(StructuredResponse.TAKE_THE_INITIATIVE, dc.response)
        assertContains(dc.reasonCodes, DivisionReasonCode.LOCAL_OPPORTUNITY)
        assertEquals(1, dc.targetIntent?.shipCount, "focus shifted to the opportunity within the goal")

        // Exit: the opportunity disappears → ordinary pursuit resumes (after the min interval).
        repeat(6) { dc.tick(enemy(3), ARM) }
        assertNull(dc.response, "response cleared once the opportunity resolved")
    }

    // --- Edge: hysteresis / minimum commitment interval (R7c) ---------------------------------------

    @Test
    fun `a response is held through boundary oscillation for its minimum commitment interval`() {
        val (a, _) = squadron("a", 6)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a)
        dc.tick(enemy(3), ARM) // arm FULL_COMMIT (6 vs 3)
        assertEquals(StructuredResponse.FULL_COMMIT, dc.response)

        // Oscillate the raw trigger across the boundary in small steps under the 2000ms commit interval.
        repeat(6) {
            dc.tick(enemy(9), 150) // strong enemy → raw baseline
            dc.tick(enemy(3), 150) // weak enemy → raw FULL_COMMIT
        }
        assertEquals(StructuredResponse.FULL_COMMIT, dc.response, "no flapping near the boundary (R7c)")
    }

    @Test
    fun `a response releases once the minimum interval passes under a sustained new trigger`() {
        val (a, _) = squadron("a", 6)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a)
        dc.tick(enemy(3), ARM)
        assertEquals(StructuredResponse.FULL_COMMIT, dc.response)

        repeat(5) { dc.tick(enemy(9), ARM) } // sustained baseline past MIN_COMMITMENT_MS (2000)
        assertNull(dc.response, "the response releases to ordinary pursuit once sustained")
    }

    // --- Edge: completion is a transition, not a fifth response (R5) --------------------------------

    @Test
    fun `goal completion during an active response is a transition not a fifth response`() {
        val (a, _) = squadron("a", 6)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a)
        dc.tick(enemy(3), ARM)
        assertEquals(StructuredResponse.FULL_COMMIT, dc.response)
        decisions.clear()

        dc.tick(EnemyObservation.NONE, ARM) // enemy gone → goal complete

        assertEquals(DivisionGoalState.Complete, dc.state)
        assertNull(dc.response, "completion clears the response rather than selecting a fifth one")
        val last = decisions.last()
        assertContains(last.reasonCodes, DivisionReasonCode.GOAL_COMPLETE)
        assertEquals(StructuredResponse.FULL_COMMIT, last.priorResponse)
        assertNull(last.response)
    }

    // --- Edge: simultaneous decisions individually recoverable (R7a) --------------------------------

    @Test
    fun `simultaneous division decisions are individually recoverable in the log`() {
        val (aSq, _) = squadron("a", 6)
        val (bSq, _) = squadron("b", 6)
        val a = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, aSq, divisionId = "a")
        val b = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, bSq, divisionId = "b")

        a.tick(enemy(3), ARM)
        b.tick(enemy(3), ARM)

        val ids = decisions.map { it.divisionId }.toSet()
        assertContains(ids, "a")
        assertContains(ids, "b")
        assertEquals(StructuredResponse.FULL_COMMIT, decisions.first { it.divisionId == "a" }.response)
        assertEquals(StructuredResponse.FULL_COMMIT, decisions.first { it.divisionId == "b" }.response)
    }

    // --- Edge: destroyed mid-response emits a terminal event (R7a) ----------------------------------

    @Test
    fun `a division destroyed mid-response emits a terminal decision`() {
        val (a, members) = squadron("a", 6)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a)
        dc.tick(enemy(3), ARM)
        assertEquals(StructuredResponse.FULL_COMMIT, dc.response)
        decisions.clear()

        members.forEach { it.destroy() }
        dc.tick(enemy(3), ARM)

        assertTrue(!dc.isActive, "a destroyed division deactivates")
        val terminal = decisions.last()
        assertContains(terminal.reasonCodes, DivisionReasonCode.DIVISION_DESTROYED)
        assertEquals(DivisionObservableBehaviour.ELIMINATED, terminal.observableBehaviour)
        assertEquals(StructuredResponse.FULL_COMMIT, terminal.priorResponse)
        assertNull(terminal.response)
    }

    // --- Integration: determinism (AE11) ------------------------------------------------------------

    @Test
    fun `same tactical state produces an identical response sequence`() {
        fun run(): List<Pair<String, StructuredResponse?>> {
            decisions.clear()
            val (a, _) = squadron("a", 6)
            val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a)
            dc.tick(enemy(3), ARM)      // full commit
            dc.tick(enemy(3, 1), ARM)   // (held: min interval) still full commit
            repeat(5) { dc.tick(enemy(9), ARM) } // release to baseline
            return decisions.map { it.divisionId to it.response }
        }

        val first = run()
        BattleEvents.reset(); BattleEvents.subscribeAll(subscriber)
        val second = run()
        assertEquals(first, second)
    }

    // --- Integration: team-relative observation contract + observer-neutrality (AE15) ---------------

    @Test
    fun `allied and enemy views differ while privileged validation sees both`() {
        val (a, _) = squadron("a", 6)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a, teamId = "player")
        dc.tick(enemy(3), ARM)
        val snapshot = dc.snapshot()

        val allied = StandardDivisionObserver(viewerTeamId = "player")
        val foe = StandardDivisionObserver(viewerTeamId = "enemy")
        val validation = StandardDivisionObserver(viewerTeamId = "enemy", privileged = true)

        // Allied sees full command state.
        assertEquals(StructuredResponse.FULL_COMMIT, allied.view(snapshot).response)
        assertEquals("ENGAGE_LINE", allied.view(snapshot).goal)

        // Enemy sees only externally observable behaviour; command semantics are redacted.
        val enemyView = foe.view(snapshot)
        assertNull(enemyView.response)
        assertEquals("", enemyView.goal)
        assertEquals(snapshot.observableBehaviour, enemyView.observableBehaviour)

        // Validation tooling (privileged) sees the full state of the other side.
        assertEquals(StructuredResponse.FULL_COMMIT, validation.view(snapshot).response)
    }

    @Test
    fun `attaching a team observer does not change the recorded decision stream (AE15)`() {
        fun run(withObserver: Boolean): List<DivisionDecisionPayload> {
            BattleEvents.reset()
            val captured = mutableListOf<DivisionDecisionPayload>()
            BattleEvents.subscribeAll { if (it is DivisionDecision) captured += it.payload }
            if (withObserver) {
                // A read-only enemy observer that consumes the payload — must not perturb the record.
                val foe = StandardDivisionObserver(viewerTeamId = "enemy")
                BattleEvents.subscribeAll {
                    if (it is DivisionDecision) foe.view(dcSnapshotOf(it.payload))
                }
            }
            val (a, _) = squadron("a", 6)
            val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, a, teamId = "player")
            dc.tick(enemy(3), ARM)
            repeat(5) { dc.tick(enemy(9), ARM) }
            return captured
        }

        val without = run(withObserver = false)
        val with = run(withObserver = true)
        assertEquals(without, with, "a read-side observer is inert to the deterministic record")
        assertNotEquals(0, without.size)
    }

    /** Minimal snapshot reconstruction so the neutrality test can exercise an observer off the event. */
    private fun dcSnapshotOf(p: DivisionDecisionPayload) =
        jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionStateSnapshot(
            divisionId = p.divisionId, teamId = p.teamId, goal = p.goal, goalState = p.goalState,
            response = p.response, reasonCodes = p.reasonCodes, conditions = p.conditions,
            observableBehaviour = p.observableBehaviour, anchorX = null, anchorY = null,
            targetIntentX = null, targetIntentY = null, targetIntentStrength = null,
            readableReason = p.readableReason, reassignmentPending = p.reassignmentPending,
        )
}
