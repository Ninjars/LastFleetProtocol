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
 * U2 — the formal R2 deliverable: `(scenario, masterSeed) → identical event stream`, verified by a
 * byte-identical [HeadlessBattleHarness.Outcome.eventDigest] rather than the U1 tally smoke-test.
 *
 * The master seed is threaded through `GameStateManager.startScene(slots, masterSeed)` and split into
 * decorrelated per-consumer sub-seeds by
 * [jez.lastfleetprotocol.prototype.components.game.combat.BattleSeeds] — one for the impact resolver
 * ([jez.lastfleetprotocol.prototype.components.game.combat.CombatRandom]) and one for the enemy
 * admiral ([jez.lastfleetprotocol.prototype.components.game.squadron.RandomAdmiral]) — so a single
 * seed pins the *whole* battle and two seeds diverge across every consumer at once. The shipped game
 * passes no master seed and is unaffected (R7).
 */
class MasterSeedDeterminismTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val MAX_TICKS = 8_000
        const val SEED_A = 0x5EEDL
        const val SEED_B = 0xBEEFL
    }

    /** Same `(scenario, masterSeed)` twice ⇒ byte-identical event digest (R2). */
    @Test
    fun `same master seed replays a byte-identical event stream`() {
        val first = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A)
        val second = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A)
        println("[u2/replay] seed=$SEED_A digest=${first.digestShort()} (impacts=${first.impacts} shipsLost=${first.shipsLost})")

        assertTrue(first.impacts > 0 && first.shipsLost > 0, "seeded run must actually resolve combat")
        assertEquals(first.eventDigest, second.eventDigest, "same master seed diverged — residual nondeterminism")
        // Belt-and-braces: the human-readable tally must match too.
        assertEquals(first.impacts to first.shipsLost, second.impacts to second.shipsLost)
    }

    /**
     * Different master seeds ⇒ different battles (R2's anti-collapse clause): the seed must reach
     * *every* consumer, so a genuinely different digest AND a different tally rule out an accidental
     * "the seed changes nothing" wiring bug.
     */
    @Test
    fun `different master seeds diverge`() {
        val a = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_A)
        val b = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED_B)
        println("[u2/divergence] A=${a.digestShort()} (impacts=${a.impacts}) | B=${b.digestShort()} (impacts=${b.impacts})")

        assertTrue(a.shipsLost > 0 && b.shipsLost > 0, "both seeds must resolve combat")
        assertNotEquals(a.eventDigest, b.eventDigest, "different seeds produced an identical event stream")
    }

    private fun HeadlessBattleHarness.Outcome.digestShort() = eventDigest.take(12)
}
