package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DemoScenarioPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * U4 — the battle recorder. Proves the recorder (a) turns a headless battle into a tick-stamped
 * JSONL event log that reconstructs the battle's story (R4 sanity read), (b) reconciles with the
 * harness's own impact tally, (c) replays byte-identically for a fixed seed (its determinism
 * guarantee, one level above U2's impact-only digest), and (d) yields one summary row per battle
 * that a batch runner (U5) concatenates into `summary.jsonl`.
 */
class BattleRecorderTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val MAX_TICKS = 12_000
        const val SEED_A = 0x5EEDL
        const val SEED_B = 0xBEEFL

        fun lines(jsonl: String) = jsonl.trim().lines().filter { it.isNotBlank() }
        fun linesOfType(jsonl: String, type: String) = lines(jsonl).filter { it.contains("\"type\":\"$type\"") }
        /** Cheap field read — the writer is compact (no spaces), so `"key":value` is unambiguous. */
        fun field(line: String, key: String) = Regex("\"$key\":(-?\\d+)").find(line)?.groupValues?.get(1)?.toInt()
    }

    /** The log reconstructs the battle's story: every record kind is present and tick-ordered. */
    @Test
    fun recordsAReadableBattleStory() {
        val recorder = BattleRecorder(scenarioName = "demo-9v9", seed = SEED_A)
        val outcome = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A, recorder = recorder)
        val jsonl = recorder.eventsJsonl()
        val all = lines(jsonl)
        println("[u4/story] lines=${all.size} impacts=${outcome.impacts} shipsLost=${outcome.shipsLost} result=${outcome.result}")

        // First line opens the battle; last line closes it with the summary row.
        assertTrue(all.first().contains("\"type\":\"battleStart\""), "log must open with battleStart")
        assertTrue(all.last().contains("\"type\":\"summary\""), "log must end with the summary row")

        assertTrue(linesOfType(jsonl, "position").isNotEmpty(), "expected periodic position samples")
        assertTrue(linesOfType(jsonl, "impact").isNotEmpty(), "a resolved battle must log impacts")
        assertTrue(linesOfType(jsonl, "shipLost").isNotEmpty(), "a decided battle must log ship losses")
        assertTrue(linesOfType(jsonl, "engagement").isNotEmpty(), "squadrons must change engagement state")

        // Tick stamps never go backwards — the stream is a coherent timeline.
        val ticks = all.dropLast(1).mapNotNull { field(it, "t") }
        assertEquals(ticks.sorted(), ticks, "event ticks must be non-decreasing")
    }

    /** Recorder tallies reconcile with the harness's independent impact/loss counters. */
    @Test
    fun summaryReconcilesWithHarnessTally() {
        val recorder = BattleRecorder(scenarioName = "demo-9v9", seed = SEED_A)
        val outcome = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A, recorder = recorder)
        val summary = requireNotNull(recorder.summary) { "onBattleEnd must have produced a summary" }

        assertEquals(outcome.impacts, summary.impacts, "impact count diverged from the harness tally")
        assertEquals(outcome.penetrations, summary.penetrations, "penetration count diverged")
        assertEquals(outcome.shipsLost, summary.shipsLost, "ship-loss count diverged")
        assertEquals(outcome.result, summary.result)
        assertEquals(outcome.ticks, summary.durationTicks)
        assertEquals(outcome.playerSurvivors, summary.playerSurvivors)
        assertEquals(outcome.enemySurvivors, summary.enemySurvivors)
        // The impact breakdown must partition the total.
        assertEquals(
            summary.impacts,
            summary.ricochets + summary.deflects + summary.penetrations + summary.shipsLost +
                summary.systemChanges + summary.volatileDetonations,
            "impact sub-counts must partition the total",
        )
    }

    /** Same `(scenario, seed)` twice ⇒ byte-identical JSONL (the recorder's replay guarantee). */
    @Test
    fun sameSeedReplaysByteIdenticalJsonl() {
        val first = BattleRecorder(scenarioName = "demo-9v9", seed = SEED_A)
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A, recorder = first)
        val second = BattleRecorder(scenarioName = "demo-9v9", seed = SEED_A)
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A, recorder = second)

        assertEquals(first.eventsJsonl(), second.eventsJsonl(), "same seed produced a divergent log")
    }

    /**
     * The batch shape (R4): one summary row per battle. Two seeds → a two-line `summary.jsonl`, both
     * valid rows, genuinely different battles (different seeds must not collapse to one outcome).
     */
    @Test
    fun summaryRowsFormABatchFile() {
        val a = BattleRecorder(scenarioName = "demo-9v9", seed = SEED_A)
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A, recorder = a)
        val b = BattleRecorder(scenarioName = "demo-9v9", seed = SEED_B)
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_B, recorder = b)

        val summaryJsonl = a.summaryLine() + "\n" + b.summaryLine() + "\n"
        val rows = lines(summaryJsonl)
        assertEquals(2, rows.size, "batch summary.jsonl must have one row per battle")
        assertTrue(rows.all { it.contains("\"type\":\"summary\"") }, "every batch row is a summary record")
        assertNotEquals(
            a.summaryLine(), b.summaryLine(),
            "different seeds collapsed to an identical summary — seed not reaching the battle",
        )
    }
}
