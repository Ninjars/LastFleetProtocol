package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DemoScenarioPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Autonomous Combat Foundation / Unit 2 — the whole-battle shot-lifecycle invariant and the
 * pre-impact-threat reachability check, driven through the real headless harness (the same wiring the
 * game runs). Complements `ShotLifecycleTests` (which unit-tests the registry/threat API in isolation)
 * by proving the end-to-end contract: every `ShotFired` pairs with exactly one `ShotResolved`,
 * including the termination flush on a deliberately truncated run, and shots are airborne before the
 * first impact (so the threat signal has something to read pre-impact).
 */
class ShotLifecycleInvariantTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val FULL_TICKS = 8_000
        // Mid-combat cutoff: firing begins several hundred ticks in and rounds stay airborne
        // thereafter, so truncating here reliably leaves shots in flight for the termination flush.
        const val TRUNCATED_TICKS = 3_000
        const val SEED = 0x5EEDL
    }

    @Test
    fun everyShotResolvesExactlyOnce_overAFullBattle() {
        val recorder = BattleRecorder("demo", SEED)
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, FULL_TICKS, masterSeed = SEED, recorder = recorder)
        val s = requireNotNull(recorder.summary)

        println("[u2/invariant] fired=${s.shotsFired} resolved=${s.shotsResolved} " +
            "hitIntended=${s.shotsHitIntended} hitOther=${s.shotsHitOther} miss=${s.shotsMissed} expired=${s.shotsExpired}")

        assertTrue(s.shotsFired > 0, "the battle must actually fire shots")
        assertEquals(s.shotsFired, s.shotsResolved, "every ShotFired must pair with exactly one ShotResolved")
        assertEquals(
            s.shotsResolved,
            s.shotsHitIntended + s.shotsHitOther + s.shotsMissed + s.shotsExpired,
            "every resolution carries exactly one outcome",
        )
    }

    @Test
    fun truncatedRunFlushesInFlightShotsAsExpired_soTheInvariantStillHolds() {
        val recorder = BattleRecorder("demo", SEED)
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, TRUNCATED_TICKS, masterSeed = SEED, recorder = recorder)
        val s = requireNotNull(recorder.summary)

        println("[u2/truncated] ticks=$TRUNCATED_TICKS fired=${s.shotsFired} resolved=${s.shotsResolved} expired=${s.shotsExpired}")

        assertTrue(s.shotsFired > 0, "the truncated run must still fire shots")
        assertEquals(s.shotsFired, s.shotsResolved, "the termination flush must resolve every in-flight shot")
        assertTrue(s.shotsExpired > 0, "a truncated run must leave shots in flight that flush as Expired")
    }

    @Test
    fun shotsAreAirborneBeforeTheFirstImpact_soThreatIsEvaluablePreImpact() {
        val recorder = BattleRecorder("demo", SEED)
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, FULL_TICKS, masterSeed = SEED, recorder = recorder)
        val lines = recorder.eventsJsonl().lineSequence().toList()

        val firstFiredTick = assertNotNull(
            lines.firstOrNull { "\"type\":\"shotFired\"" in it }?.let { tickOf(it) },
            "the battle must record a ShotFired",
        )
        val firstHitTick = assertNotNull(
            lines.firstOrNull {
                "\"type\":\"shotResolved\"" in it && ("\"outcome\":\"HitIntended\"" in it || "\"outcome\":\"HitOther\"" in it)
            }?.let { tickOf(it) },
            "the battle must record a landed shot",
        )
        assertTrue(
            firstFiredTick < firstHitTick,
            "a shot must be airborne (registered, threat-evaluable) before the first impact lands",
        )
    }

    @Test
    fun sameSeedTwice_producesByteIdenticalRecorderJsonlAndDigest() {
        val r1 = BattleRecorder("demo", SEED)
        val o1 = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, FULL_TICKS, masterSeed = SEED, recorder = r1)
        val r2 = BattleRecorder("demo", SEED)
        val o2 = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, FULL_TICKS, masterSeed = SEED, recorder = r2)

        assertEquals(o1.eventDigest, o2.eventDigest, "impact digest must be byte-identical for a fixed seed")
        assertEquals(r1.eventsJsonl(), r2.eventsJsonl(), "recorder JSONL (incl. shot events) must be byte-identical")
    }

    /** Extract the integer `"t":<n>` tick stamp from a recorder JSONL line. */
    private fun tickOf(line: String): Int {
        val key = "\"t\":"
        val start = line.indexOf(key) + key.length
        var end = start
        while (end < line.length && (line[end].isDigit() || line[end] == '-')) end++
        return line.substring(start, end).toInt()
    }
}
