package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.HeavyMirrorPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The DRAW instrumentation fix (harness plan U6 follow-up): the sim scores a mutual wipe as a
 * player [GameResult.DEFEAT], which is misleading for symmetric AI-vs-AI sweeps. [classifyBattleOutcome]
 * reclassifies a both-sides-empty DEFEAT as [BattleOutcome.DRAW]. The pure DEFEAT+0/0 → DRAW mapping is
 * pinned below; the end-to-end test pins the harness → recorder → summary → outcome path on a real
 * battle.
 *
 * **Spinal-Weapons U5 note:** heavy-mirror used to mutually annihilate in ~5 s (a DRAW), but that TTK
 * baseline is explicitly *invalidated by U5* (see the plan) — the range retune + authored per-ship
 * posture (the passive player's cruisers now close on their authored `"close"` doctrine while the
 * RandomAdmiral enemy varies) turned it into a deterministic decisive result. The end-to-end test now
 * pins that decisive terminal outcome; U7 re-establishes the TTK/annihilation baselines.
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

    /**
     * End-to-end: the harness → recorder → summary → outcome path on a real battle. Post-U5 the
     * heavy-mirror resolves *decisively* (see the class note) rather than mutually annihilating, and
     * does so deterministically for a fixed seed. We pin that terminal outcome is classified and
     * serialized; the DRAW mapping itself is proven by the pure classifier test above.
     */
    @Test
    fun `heavy-mirror battle records its decisive terminal outcome end-to-end`() {
        val recorder = BattleRecorder(scenarioName = "heavy-mirror", seed = 0L)
        HeadlessBattleHarness.run(HeavyMirrorPreset.SLOTS, maxTicks = 6_000, masterSeed = 0L, recorder = recorder)
        val summary = requireNotNull(recorder.summary) { "onBattleEnd must have produced a summary" }

        // Post-U5 the passive side's authored-close cruisers win the mirror decisively (deterministic).
        assertEquals(GameResult.VICTORY, summary.result, "post-U5 heavy-mirror resolves to a decisive result")
        assertEquals(BattleOutcome.VICTORY, summary.outcome, "a decisive result maps straight through")
        assertEquals(0, summary.enemySurvivors, "the losing side is wiped")
        assertTrue(summary.playerSurvivors > 0, "the winning side keeps survivors")
        // And it must be serialized into the JSONL summary row.
        assertEquals(true, recorder.summaryLine().contains("\"outcome\":\"VICTORY\""), "outcome must be in the summary JSON")
    }
}
