package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Division
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionGoalKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ReferenceGatePresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit 7 integration — a full headless Foundation A battle driven by **opening orders only**
 * ([AdmiralKind.OPENING_ORDERS]): the player's opening [Battleplan] is compiled once into per-division
 * `DivisionCommander`s at `startScene`, and the battle then runs with **no recurring admiral** on
 * either side (both `Admiral` seams inert). Pins the two Unit-7 integration properties:
 *
 *  1. **R1 — the battle continues coherently with zero recurring admiral coordination.** Combat
 *     resolves (impacts land, ships are lost) purely off the compiled division goals.
 *  2. **Determinism — the opening-orders path is byte-identical per seed.** Two runs of the same
 *     `(scenario, seed)` produce the same impact digest, so the reference gate is reproducible even
 *     though it is not golden-pinned (the division commanders are pure/closed-form, no RNG).
 */
class OpeningOrdersDivisionTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val MAX_TICKS = 20_000
        const val SEED = 0xACE7L // fixed reference seed
    }

    /**
     * Gate 2's player side as an opening battleplan: a line division (heavy + two medium screens) with
     * an engage-line goal, and a separately ordered light flank division with a flank-and-attack-rear
     * goal — the two goal kinds Foundation A exercises. Squadron ids match [ReferenceGatePresets].
     */
    private val playerPlan = Battleplan(
        id = "fa-gate2-opening",
        divisions = listOf(
            Division(
                id = "player-line",
                role = DivisionRole.VAN,
                squadronIds = listOf("player-heavy", "player-screen-a", "player-screen-b"),
                goal = DivisionGoalKind.ENGAGE_LINE,
            ),
            Division(
                id = "player-flank",
                role = DivisionRole.HAMMER,
                squadronIds = listOf("player-flank"),
                goal = DivisionGoalKind.FLANK_AND_ATTACK_REAR,
            ),
        ),
    )

    private fun run() = HeadlessBattleHarness.run(
        scenario = ReferenceGatePresets.GATE2_CONDITION_CHANGE,
        maxTicks = MAX_TICKS,
        masterSeed = SEED,
        // Player runs opening orders (division commanders); enemy has NO admiral at all → the battle
        // proceeds with zero recurring admiral coordination on either side (R1).
        playerAdmiral = AdmiralKind.OPENING_ORDERS,
        enemyAdmiral = AdmiralKind.PASSIVE,
        playerBattleplan = playerPlan,
    )

    @Test
    fun `opening-orders battle continues coherently with no recurring admiral (R1)`() {
        val outcome = run()
        println(
            "[u7/opening-orders] seed=$SEED digest=${outcome.eventDigest.take(12)} " +
                "ticks=${outcome.ticks} impacts=${outcome.impacts} lost=${outcome.shipsLost} result=${outcome.result}",
        )
        assertTrue(outcome.impacts > 0, "the battle must resolve combat from the opening orders alone")
        assertTrue(outcome.shipsLost > 0, "ships must be lost — the engagement actually developed")
    }

    @Test
    fun `the opening-orders path is deterministic per seed`() {
        assertEquals(
            run().eventDigest, run().eventDigest,
            "same (scenario, seed) must replay byte-identically on the opening-orders path",
        )
    }
}
