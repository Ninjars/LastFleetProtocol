package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.HeavyMirrorPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The DRAW instrumentation fix (harness plan U6 follow-up): the sim scores a mutual wipe as a
 * player [GameResult.DEFEAT], which is misleading for symmetric AI-vs-AI sweeps. [classifyBattleOutcome]
 * reclassifies a both-sides-empty DEFEAT as [BattleOutcome.DRAW]. This pins the pure mapping and the
 * end-to-end path (a `heavy-mirror` battle, which is a deterministic mutual annihilation, must record
 * `outcome=DRAW` even though the sim's `result=DEFEAT`).
 */
class BattleOutcomeTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    @Test
    fun `classifier maps results and reclassifies the mutual wipe as a draw`() {
        // Victory always has surviving player ships (the resolver checks both-empty first).
        assertEquals(BattleOutcome.VICTORY, classifyBattleOutcome(GameResult.VICTORY, playerSurvivors = 3, enemySurvivors = 0))
        // A real defeat: player wiped, enemy survives.
        assertEquals(BattleOutcome.DEFEAT, classifyBattleOutcome(GameResult.DEFEAT, playerSurvivors = 0, enemySurvivors = 4))
        // Mutual annihilation: the sim says DEFEAT, but both sides are gone → DRAW.
        assertEquals(BattleOutcome.DRAW, classifyBattleOutcome(GameResult.DEFEAT, playerSurvivors = 0, enemySurvivors = 0))
        // Stalemate and budget-exhaustion map straight through.
        assertEquals(BattleOutcome.NO_DECISION, classifyBattleOutcome(GameResult.NO_DECISION, 5, 5))
        assertEquals(BattleOutcome.UNDECIDED, classifyBattleOutcome(null, 5, 5))
    }

    /** End-to-end: the all-heavy mirror mutually annihilates, so its summary must read DRAW, not DEFEAT. */
    @Test
    fun `heavy-mirror battle is recorded as a draw`() {
        val recorder = BattleRecorder(scenarioName = "heavy-mirror", seed = 0L)
        HeadlessBattleHarness.run(HeavyMirrorPreset.SLOTS, maxTicks = 6_000, masterSeed = 0L, recorder = recorder)
        val summary = requireNotNull(recorder.summary) { "onBattleEnd must have produced a summary" }

        assertEquals(0, summary.playerSurvivors, "heavy-mirror should end in mutual annihilation")
        assertEquals(0, summary.enemySurvivors, "heavy-mirror should end in mutual annihilation")
        assertEquals(GameResult.DEFEAT, summary.result, "the sim scores a double-KO as DEFEAT")
        assertEquals(BattleOutcome.DRAW, summary.outcome, "the harness must reclassify the double-KO as a DRAW")
        // And it must be serialized into the JSONL summary row.
        assertEquals(true, recorder.summaryLine().contains("\"outcome\":\"DRAW\""), "outcome must be in the summary JSON")
    }
}
