package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionDecision
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionDecisionPayload
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionObservableBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionReasonCode
import jez.lastfleetprotocol.prototype.components.gamecore.command.DivisionTacticalConditions
import jez.lastfleetprotocol.prototype.components.gamecore.command.StructuredResponse
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 13: the read-side [DivisionStatusManager] — [DivisionDecision] event → team-relative UI state.
 * Asserts R7 (surfaces DERIVE from the event through the observer contract), R7b (enemy divisions expose
 * observable behaviour only), R7a (a rapid burst preserves order + attribution), and the AE14 mask
 * toggle (hide/reveal reason text without re-reading simulation state). Pure event I/O over the
 * process-wide [BattleEvents] bus (no Kubriko); the bus is reset around each test.
 */
class DivisionStatusManagerTests {

    private val manager = DivisionStatusManager()

    @BeforeTest
    fun setUp() {
        BattleEvents.reset()
        manager.reset()
        manager.attach()
    }

    @AfterTest
    fun tearDown() {
        BattleEvents.reset()
    }

    private fun conditions() = DivisionTacticalConditions(
        ownStrength = 3,
        enemyStrength = 2,
        survivingFraction = 0.75,
        strengthRatio = 1.5,
        underFireSquadrons = 1,
        opportunityStrength = null,
    )

    private fun emit(
        divisionId: String,
        teamId: String,
        response: StructuredResponse? = StructuredResponse.FULL_COMMIT,
        reasonCodes: List<DivisionReasonCode> = listOf(DivisionReasonCode.STRENGTH_ADVANTAGE),
        behaviour: DivisionObservableBehaviour = DivisionObservableBehaviour.ADVANCING,
        readableReason: String = "Committing — local strength advantage",
    ) = BattleEvents.emit(
        DivisionDecision(
            DivisionDecisionPayload(
                divisionId = divisionId,
                teamId = teamId,
                goal = "SEIZE_OBJECTIVE",
                priorGoalState = "ACTIVE",
                goalState = "ACTIVE",
                priorResponse = null,
                response = response,
                reasonCodes = reasonCodes,
                conditions = conditions(),
                observableBehaviour = behaviour,
                readableReason = readableReason,
                reassignmentPending = false,
            ),
        ),
    )

    @Test
    fun alliedDecision_producesLogEntryAndCueWithReason() {
        emit(divisionId = "van", teamId = Ship.TEAM_PLAYER)

        val state = manager.state.value
        assertEquals(1, state.log.size)
        val entry = state.log.single()
        assertTrue(entry.allied, "own-team division is fully visible")
        assertEquals("van", entry.divisionId)
        assertEquals(StructuredResponse.FULL_COMMIT, entry.response)
        assertEquals(listOf(DivisionReasonCode.STRENGTH_ADVANTAGE), entry.reasonCodes)
        assertEquals("SEIZE_OBJECTIVE", entry.goal)
        assertTrue(entry.readableReason.isNotEmpty(), "allied reason text is present")
        // The division-anchored cue is the latest decision per division.
        assertEquals(entry, state.latestByDivision["van"])
    }

    @Test
    fun enemyDecision_exposesObservableBehaviourOnly() {
        emit(
            divisionId = "hostile-1",
            teamId = Ship.TEAM_ENEMY,
            response = StructuredResponse.TAKE_THE_INITIATIVE,
            reasonCodes = listOf(DivisionReasonCode.LOCAL_OPPORTUNITY),
            behaviour = DivisionObservableBehaviour.FLANKING,
            readableReason = "Exploiting an isolated flank",
        )

        val entry = manager.state.value.log.single()
        assertFalse(entry.allied, "enemy division is redacted")
        // R7b: only externally observable behaviour survives — no goal/response/reason leaks.
        assertEquals(DivisionObservableBehaviour.FLANKING, entry.observableBehaviour)
        assertNull(entry.response)
        assertTrue(entry.reasonCodes.isEmpty())
        assertEquals("", entry.goal)
        assertEquals("", entry.readableReason)
    }

    @Test
    fun rapidBurst_preservesOrderAndAttribution() {
        val ids = listOf("van", "hammer", "screen", "van", "reserve")
        ids.forEach { emit(divisionId = it, teamId = Ship.TEAM_PLAYER) }

        val log = manager.state.value.log
        assertEquals(ids, log.map { it.divisionId }, "log preserves emission order + attribution (R7a)")
        // Sequence numbers are monotonic and unique across the burst.
        assertEquals(log.map { it.sequence }.sorted(), log.map { it.sequence })
        assertEquals(log.size, log.map { it.sequence }.toSet().size)
        // The cue collapses to the latest decision per division (the second "van", at index 3, wins).
        assertEquals(3L, manager.state.value.latestByDivision.getValue("van").sequence)
    }

    @Test
    fun maskToggle_hidesAndRevealsWithoutReReadingSimulation() {
        emit(divisionId = "van", teamId = Ship.TEAM_PLAYER)
        val beforeLog = manager.state.value.log
        assertFalse(manager.state.value.reasonMasked, "reasons are shown by default")

        // Masking is pure presentation: the log is untouched, no new events are read.
        manager.toggleReasonMask()
        assertTrue(manager.state.value.reasonMasked)
        assertEquals(beforeLog, manager.state.value.log, "masking reads no simulation state — log unchanged")

        // Revealing restores the same reason text byte-for-byte.
        manager.toggleReasonMask()
        assertFalse(manager.state.value.reasonMasked)
        assertEquals(beforeLog, manager.state.value.log)
        assertEquals(
            "Committing — local strength advantage",
            manager.state.value.log.single().readableReason,
        )
    }

    @Test
    fun selectDivision_togglesSelectionForDetailSurface() {
        emit(divisionId = "van", teamId = Ship.TEAM_PLAYER)
        emit(divisionId = "hammer", teamId = Ship.TEAM_PLAYER)

        manager.selectDivision("hammer")
        assertEquals("hammer", manager.state.value.selectedDivisionId)
        assertEquals("hammer", manager.state.value.selectedEntry?.divisionId)

        // Re-selecting the same division clears it.
        manager.selectDivision("hammer")
        assertNull(manager.state.value.selectedDivisionId)
        assertNull(manager.state.value.selectedEntry)
    }

    @Test
    fun reset_clearsLogAndDetachesSubscriber() {
        emit(divisionId = "van", teamId = Ship.TEAM_PLAYER)
        assertEquals(1, manager.state.value.log.size)

        manager.reset()
        assertTrue(manager.state.value.log.isEmpty())
        // After reset the subscriber is detached — a further event is ignored.
        emit(divisionId = "hammer", teamId = Ship.TEAM_PLAYER)
        assertTrue(manager.state.value.log.isEmpty(), "reset detaches; later events are not recorded")
    }
}
