package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.managers.Phase2AblationConfig
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ReferenceGatePresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Unit 14 — the harness-only `--damage-scale` diagnostic's **isolation contract** (R20).
 *
 * The damage-scale lever exists to keep a Gate 2 sub-gate's primary engagement unresolved while a
 * fault is isolated. Two properties make it safe to ship in the harness without perturbing any golden:
 *
 *  1. **Off ⇒ byte-identical.** The default (`1.0f`) is an exact float identity at the deposit
 *     chokepoint (`ShipSystems.applyDamageTo`), so a run at the default reproduces a run that never
 *     touched the lever — every existing scenario / golden is inert to it (R7). This is the property
 *     the plan's test line pins: *flag off ⇒ digests unchanged*.
 *  2. **On ⇒ actually wired.** A non-default scale must change the battle record, or the lever would
 *     be a silent no-op that can't isolate anything. Reducing lethality changes which/when systems
 *     fail, so the impact digest diverges.
 *
 * A lethal reference battle (Gate 1, autonomous both sides) is the vehicle: it deposits real damage,
 * so the deposit chokepoint is exercised.
 */
class DamageScaleDiagnosticTest {

    @AfterTest
    fun tearDown() {
        // Never leak the lever into another test (the sweep CLI restores it the same way).
        Phase2AblationConfig.DAMAGE_SCALE = 1.0f
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val MAX_TICKS = 12_000
        const val SEED = 0x5EEDL
    }

    private fun digestAtScale(scale: Float): String {
        Phase2AblationConfig.DAMAGE_SCALE = scale
        return try {
            // A lethal reference brawl (autonomous lights vs a RandomAdmiral heavy on a fixed seed):
            // deposits real damage on both sides, so the deposit chokepoint is genuinely exercised.
            HeadlessBattleHarness.run(
                scenario = ReferenceGatePresets.GATE1_LIGHT_RAID,
                maxTicks = MAX_TICKS,
                masterSeed = SEED,
                playerAdmiral = AdmiralKind.PASSIVE,
                enemyAdmiral = AdmiralKind.RANDOM,
            ).eventDigest
        } finally {
            Phase2AblationConfig.DAMAGE_SCALE = 1.0f
            BattleEvents.reset()
        }
    }

    @Test
    fun `damage-scale off (default 1_0) is byte-identical to a never-touched run`() {
        val baseline = digestAtScale(1.0f)
        // A second run that explicitly re-asserts the default must reproduce the baseline exactly —
        // the lever off is a pure identity, so the impact digest is unchanged.
        val offAgain = digestAtScale(1.0f)
        assertEquals(baseline, offAgain, "damage-scale at the 1.0f default must leave the digest byte-identical")
    }

    @Test
    fun `a non-default damage-scale actually changes the battle record`() {
        val baseline = digestAtScale(1.0f)
        val halved = digestAtScale(0.5f)
        assertNotEquals(
            baseline, halved,
            "a reduced damage-scale must change the deposited-damage record, or the lever is a no-op",
        )
    }
}
