package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleClockConfig
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanExecutionMode
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DoctrineKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Unit A5 — the 3-control-rung agency sweep plumbing. Drives the mirror ladder through the harness
 * with a battleplan + [PlanExecutionMode] + R20 battle clock, and asserts the schema-v4 attrition
 * fields are recorded, the clock adjudicates within the fixed cap, and every `(scenario, seed, policy)`
 * run is byte-identical (the cross-layer determinism guard the unit tests can't fully prove).
 *
 * A short clock cap keeps the sim fast: it adjudicates on attrition at the cap rather than running a
 * full mirror to elimination.
 */
class AgencySweepHarnessTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val CAP_TICKS = 1_500
        const val SEED = 0x5EEDL
        val CLOCK = BattleClockConfig(capMs = CAP_TICKS.toLong() * HeadlessBattleHarness.TICK_MS, drawBandFraction = 0.1f)
    }

    private fun runPlan(
        policy: PlayerPolicy,
        recorder: BattleRecorder? = null,
        enemyPlan: DoctrineKind? = null,
    ) =
        HeadlessBattleHarness.run(
            ScenarioPresets.MIRROR_9V9,
            maxTicks = CAP_TICKS,
            masterSeed = SEED,
            recorder = recorder,
            playerAdmiral = policy.admiralKind,
            enemyAdmiral = AdmiralKind.PASSIVE,
            playerBattleplan = if (policy.isPlan) buildPlayerBattleplan(DoctrineKind.ASSAULT, ScenarioPresets.MIRROR_9V9) else null,
            playerPlanMode = policy.planMode,
            enemyBattleplan = enemyPlan?.let { buildEnemyBattleplan(it, ScenarioPresets.MIRROR_9V9) },
            battleClock = CLOCK,
        )

    @Test
    fun planActiveSweepRecordsSchemaV4AttritionFields() {
        val recorder = BattleRecorder("mirror-9v9", SEED, playerPolicy = PlayerPolicy.PLAN_ACTIVE.cliToken)
        val outcome = runPlan(PlayerPolicy.PLAN_ACTIVE, recorder)

        // The battle clock adjudicated a result within the fixed cap (VICTORY/DEFEAT/DRAW).
        assertNotNull(outcome.result, "the R20 clock must adjudicate at the cap")
        assertTrue(
            outcome.result in setOf(GameResult.VICTORY, GameResult.DEFEAT, GameResult.DRAW),
            "a clock adjudication is one of VICTORY/DEFEAT/DRAW, got ${outcome.result}",
        )
        val summary = assertNotNull(recorder.summary)
        assertEquals("plan-active", summary.playerPolicy)
        assertTrue(summary.playerStartMass > 0.0 && summary.enemyStartMass > 0.0, "start masses snapshotted")
        assertTrue(summary.playerMassDestroyedFraction in 0.0..1.0)
        assertTrue(summary.enemyMassDestroyedFraction in 0.0..1.0)

        // schema-v4 summary line carries the new fields alongside the existing survivorsByClass.
        val summaryLine = recorder.summaryLine()
        assertTrue("\"schema\":4" in summaryLine.replace(" ", ""), "summary must declare schema v4")
        for (key in listOf("playerPolicy", "playerStartMass", "playerMassDestroyedFraction", "survivorsByClass")) {
            assertTrue(key in summaryLine, "summary missing '$key'")
        }
    }

    @Test
    fun eachPolicyRunIsByteIdenticalPerSeed() {
        // Determinism guard: identical JSONL for a repeated (scenario, seed, policy).
        for (policy in listOf(PlayerPolicy.PASSIVE, PlayerPolicy.PLAN_STATIC, PlayerPolicy.PLAN_ACTIVE)) {
            val a = BattleRecorder("mirror-9v9", SEED, playerPolicy = policy.cliToken)
            runPlan(policy, a)
            val b = BattleRecorder("mirror-9v9", SEED, playerPolicy = policy.cliToken)
            runPlan(policy, b)
            assertEquals(a.eventsJsonl(), b.eventsJsonl(), "$policy diverged across identical runs")
        }
    }

    @Test
    fun enemyPlanAxisIsHonouredAndDeterministic() {
        // Unit B3 re-gate: the enemy now executes a battleplan (not passive). Lock two invariants the
        // re-gate sweep depends on — (1) the composed player-plan × enemy-plan run is byte-identical per
        // (scenario, seed, policy, enemy-plan), and (2) a plan-executing enemy actually changes the
        // battle vs a passive enemy (the enemy admiral emits its own orders), so the sweep is genuinely
        // measuring intervention against an evolving foe, not a passive one.
        for (policy in listOf(PlayerPolicy.PASSIVE, PlayerPolicy.PLAN_STATIC, PlayerPolicy.PLAN_ACTIVE)) {
            val a = BattleRecorder("mirror-9v9", SEED, playerPolicy = policy.cliToken)
            runPlan(policy, a, enemyPlan = DoctrineKind.ASSAULT)
            val b = BattleRecorder("mirror-9v9", SEED, playerPolicy = policy.cliToken)
            runPlan(policy, b, enemyPlan = DoctrineKind.ASSAULT)
            assertEquals(a.eventsJsonl(), b.eventsJsonl(), "$policy vs plan-enemy diverged across identical runs")

            val passiveEnemy = BattleRecorder("mirror-9v9", SEED, playerPolicy = policy.cliToken)
            runPlan(policy, passiveEnemy, enemyPlan = null)
            assertTrue(
                a.eventsJsonl() != passiveEnemy.eventsJsonl(),
                "$policy: a plan-executing enemy must produce a different battle than a passive enemy",
            )
        }
    }

    @Test
    fun theThreeRungsAllAdjudicateUnderTheFixedClock() {
        // All three control rungs run under the SAME fixed clock (R19c) and reach an adjudicated result.
        for (policy in listOf(PlayerPolicy.PASSIVE, PlayerPolicy.PLAN_STATIC, PlayerPolicy.PLAN_ACTIVE)) {
            val outcome = runPlan(policy)
            assertNotNull(outcome.result, "$policy must reach a decision within the fixed cap")
            assertTrue(outcome.ticks <= CAP_TICKS, "$policy must not exceed the fixed clock cap")
        }
    }
}
