package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ReferenceGatePresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Autonomous Combat Foundation U6 (schema v6): the per-ship `facing` telemetry is deterministic.
 *
 * The Gate 1 behaviour metrics (heavy threat-facing adherence, raider rear-arc access, formation
 * offset) are scored entirely from these sampled lines, so the sweep is only reproducible if the
 * telemetry replays byte-for-byte per `(scenario, seed)`. The samples are read-only projections of
 * already-computed rotation/position on the position cadence and consume no RNG, so two same-seed
 * runs must produce an identical `facing` sub-stream. This is the U6 companion to
 * [MasterSeedDeterminismTest] (which pins the impact-only digest) and [BattleRecorderTest] (whole-log
 * replay) — it specifically guards the *new* telemetry.
 */
class FacingTelemetryDeterminismTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val MAX_TICKS = 12_000
        const val SEED = 0x5EEDL

        fun facingLines(jsonl: String): List<String> =
            jsonl.lineSequence().filter { it.contains("\"type\":\"facing\"") }.toList()
    }

    @Test
    fun sameSeedReplaysByteIdenticalFacingTelemetry() {
        val first = BattleRecorder("ref-gate1-light-raid", SEED)
        HeadlessBattleHarness.run(ReferenceGatePresets.GATE1_LIGHT_RAID, MAX_TICKS, masterSeed = SEED, recorder = first)
        val second = BattleRecorder("ref-gate1-light-raid", SEED)
        HeadlessBattleHarness.run(ReferenceGatePresets.GATE1_LIGHT_RAID, MAX_TICKS, masterSeed = SEED, recorder = second)

        val a = facingLines(first.eventsJsonl())
        val b = facingLines(second.eventsJsonl())
        println("[u6/facing] samples=${a.size} (summary.facingSamples=${first.summary?.facingSamples})")

        assertTrue(a.isNotEmpty(), "expected periodic per-ship facing samples")
        assertEquals(a.size, first.summary?.facingSamples, "summary count must match emitted facing lines")
        assertEquals(a, b, "same seed produced divergent facing telemetry — residual nondeterminism")
        // Every sample must carry the geometry primitives the metrics read.
        assertTrue(a.all { it.contains("\"h\":") && it.contains("\"tf\":") && it.contains("\"class\":") })
    }
}
