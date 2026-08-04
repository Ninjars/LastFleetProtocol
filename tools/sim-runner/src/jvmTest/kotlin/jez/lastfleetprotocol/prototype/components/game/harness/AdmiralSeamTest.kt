package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.managers.Phase2AblationConfig
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DemoScenarioPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The agency-delta seam (harness plan U6): the player side can be driven by a chosen [AdmiralKind]
 * while the enemy keeps the shipped [RandomAdmiral]. This test pins the two properties the U6 sweep
 * relies on:
 *
 *  1. **R7 — the default is inert.** With the default player admiral ([AdmiralKind.PASSIVE], a
 *     no-op), the impact-event digest for a fixed seed is *byte-identical to the value the same
 *     harness produces on the pre-seam tree* ([PASSIVE_GOLDEN_5EED], verified by stashing the seam
 *     and re-running). Adding a per-frame `playerAdmiral.command()` call changed nothing.
 *  2. **The seam actually drives the player side.** Passive / Random / Scripted produce three
 *     *different* battles from the same seed, and each is individually deterministic (replayable).
 */
class AdmiralSeamTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private companion object {
        const val MAX_TICKS = 8_000
        const val SEED = 0x5EEDL

        /**
         * The seed-`0x5EED` impact digest at [MAX_TICKS] with a PASSIVE player admiral — the R7
         * regression tripwire for the combat + enemy-admiral path.
         *
         * **Re-pinned for Spinal-Weapons U5 (R5): `55fbca6294f0` → `f92f68eb0053`** (was 137 impacts /
         * 10 lost, now 143 / 11). This is a *deliberate, behaviour-changing* re-pin, not a regression:
         * U5 retuned `ORBIT_RANGE_FRACTION` 0.8 → 0.65 and made `Committed.posture` optional, so a
         * passive-driven (order-less) squadron now fights on each ship's *authored default* posture
         * instead of the old hardcoded Orbit/Effective@0.8. Both changes shift the passive battle. The
         * value is measured by running this test and reading the printed `[u6/r7]` digest.
         *
         * **Re-pinned for Spinal-Weapons U6 (R6): `f92f68eb0053` → `3ffeb1d0e480`** (143 impacts / 11
         * lost → 120 / 10). Also deliberate: U6 replaced blind nearest-target fire control with a
         * suitability score (`hitChance × expectedDamage`), so ships now redirect fire onto enemies
         * their shells can actually damage. Fewer wasted (no-fuse) impacts is the intended effect. The
         * scorer is pure/RNG-free, so same-seed determinism (the assertions below) still holds.
         *
         * **Re-pinned for the under-fire reflex: `3ffeb1d0e480` → `4e3bb3b97a98`** (120 impacts / 10
         * lost → 164 / 14). Deliberate and the whole point of the change: a `Ready` squadron taking
         * fire from beyond its own weapon range used to halt and be whittled down; it now closes to
         * contact and fights, so a passive-driven battle resolves *more* combat. The signal + reflex
         * are pure/RNG-free (integer/float maths over a stable member order), so same-seed determinism
         * — asserted by the sibling test — is unchanged; only the trajectory shifted.
         *
         * **Re-pinned for turret-arc balance (Unit 2): `4e3bb3b97a98` → `a8f9376dd9b2`** (164 impacts /
         * 14 lost → 142 / 13). Deliberate and the point of the change: the bundled fleet's primary-gun
         * mounts now author a ±135° forward firing arc (bundled `default_ships` JSON, reusing the Spinal U1
         * arc fields), so a turret cannot bear on a target outside its forward arc (e.g. astern while
         * manoeuvring) — fewer impacts, a shifted trajectory. Arc gating is pure geometry over a stable
         * order, so same-seed determinism (the sibling test + `[u2/replay]`/`[u3/json-drive]`, which
         * print the identical `a8f9376dd9b2`) is unchanged; only the trajectory moved.
         *
         * **Re-pinned for relative-velocity target scoring: `a8f9376dd9b2` → `17da149f5e4b`** (142
         * impacts / 13 lost → 114 / 11). Deliberate: `TargetSuitability` now multiplies hitChance by a
         * `leadFactor` from the target's crossing velocity **relative to the shooter**, so ships stop
         * prioritising fast crossers their shells can't lead onto — fewer wasted long-lead impacts, a
         * shifted target-selection trajectory. Pure float over a stable order (no RNG), so same-seed
         * determinism is unchanged; only which targets get engaged moved.
         *
         * **Foundation A / U3 — deliberately NOT re-pinned (opt-in change).** U3 adds range-dependent
         * geometric deviation (R12) and a class-differential over-penetration deposit curve (R15) to
         * `KineticImpactResolver`. Both are gated on new *weapon-authored* `ProjectileStats` fields
         * (`deviation*`, `apOverpen*DepositFraction`/`apOverpenFalloffMargin`) that default to 0 and
         * reproduce the legacy behaviour exactly (hit factor 1f; flat over-pen fraction 0.1). Only the
         * three reference guns (`ref_ap_heavy`/`ref_ap_medium`/`ref_pd_light`) author them, so the
         * default `demo-9v9` roster this golden runs on is byte-identical — this digest holds. The U3
         * event-stream change lands only in the unpinned reference scenarios (`ref-gate1-light-raid`,
         * `ref-heavy-mirror`, `ref-gate2-condition-change`).
         *
         * **Re-pinned for Foundation A / U5 — threat-facing + attack-geometry (2026-08-04):
         * `17da149f5e4b` → `1041e30b5c8c`** (114 impacts / 11 lost → 174 / 16). Deliberate and
         * plan-sanctioned (System-Wide Impact lists U5 among the event-stream-changing units): U5 adds
         * heavy threat-facing (a ship that cannot outrun faster attackers keeps its strong facet toward
         * the dominant threat, `ThreatFacing`) and light attack-geometry (a faster squadron distributes
         * its members across the target's exposed rear quarters, `AttackGeometry`). Both are gated on an
         * observable **speed differential** — and `demo-9v9`'s default roster has class-differential
         * top speeds (drag-authored fighters/frigates faster than the cruiser), so the passive battle's
         * movement, and therefore its impact stream, shifts (more combat resolved as lights work the
         * rear and heavies present armour). Both policies are pure/closed-form over a stable order (no
         * RNG), so same-seed determinism is unchanged — the sibling replayability test and
         * `MasterSeedDeterminismTest` (same `(scenario, seed)` twice ⇒ byte-identical) both still hold
         * for the NEW digest; only the trajectory moved. Behavioural tripwire (demo-9v9 seeds 0..9,
         * 40k ticks): winner split held (victory 2 / defeat 8) before and after — a sensible
         * behavioural shift, not a broken regression. Value read from the printed `[u6/r7]` digest.
         *
         * **Re-pinned for Foundation A / U9 — movement intent persists through contact (2026-08-04):
         * `1041e30b5c8c` → `bd2f0de6ecc8`** (174 impacts / 16 lost → 154 / 15). Deliberate and the
         * highest-regression-risk unit in the plan (System-Wide Impact flags it explicitly): the
         * `applySquadronTick` Engaged branch no longer drops the cluster movement target. The division
         * movement intent now persists through contact and the per-ship orbit/chase/attack-geometry
         * becomes a **bounded deviation** from each member's formation slot (clamped to the squadron's
         * deviation envelope), with re-formation to the slot once a ship's local target clears. Legacy
         * `demo-9v9` has no authored envelope, so it runs the SAME path against the neutral default
         * (`SquadronController.NEUTRAL_DEVIATION_ENVELOPE_M`) — one code path, no fork. The engaged
         * movement of every battle shifts; unengaged movement is byte-identical (the target is computed
         * the same way it always was). Pure/closed-form over a stable order (no RNG): same-seed
         * determinism is unchanged — the sibling replayability test and `MasterSeedDeterminismTest`
         * (same `(scenario, seed)` twice ⇒ byte-identical) both still hold for the NEW digest; only the
         * trajectory moved. Behavioural tripwire (demo-9v9 seeds 0..9, 40k ticks): winner split shifted
         * victory 2 / defeat 8 → 4 / 6, battles still resolve at comparable tick counts (~6.3k–11.1k,
         * within the 40k cap) with a comparable impact band (152–237 → 154–219) — a sensible movement
         * shift, not a broken regression (no non-engaging ships, no unresolved battles). Value read from
         * the printed `[u6/r7]` digest.
         *
         * **Re-pinned for Foundation A / U12 — expected-damage fire reservations (2026-08-05):
         * `bd2f0de6ecc8` → `459f572b3988`** (154 impacts / 15 lost → 189 / 16). Deliberate and
         * plan-sanctioned (System-Wide Impact lists U12 among the event-stream-changing units): with
         * `RESERVATIONS_ENABLED` (default on), `BasicAI`/`TargetSuitability` now consult the team-local
         * `FireReservationLedger` at the 500ms retarget cadence — each in-flight salvo reserves a
         * discounted expected contribution against its intended target (resolver-faithful estimator,
         * `TargetSuitability.expectedDeposit`), and fire control redirects the next salvo off a target
         * whose destruction its team's committed fire already assures (finishing margin) toward one
         * whose destruction is still uncertain, with per-ship target stickiness to prevent thrash. That
         * changes which enemy each ship shoots and when, so the passive battle's impact stream shifts
         * (less overkill piled on dying ships ⇒ fire is spread to resolve more of the engagement — more
         * impacts, more losses). The estimator + selection are pure/closed-form over a stable order (no
         * RNG), so same-seed determinism holds for the NEW digest (sibling replayability test +
         * `MasterSeedDeterminismTest`). **`RESERVATIONS_ENABLED=false` reproduces the pre-U12 golden
         * [PRE_U12_GOLDEN_5EED] byte-identically** (asserted below) — the clean baseline U15 ablates
         * against. Value read from the printed `[u6/r7]` digest.
         */
        const val PASSIVE_GOLDEN_5EED = "459f572b3988"

        /**
         * The pre-U12 passive digest (fire reservations OFF). U12's ledger is a pure read-side input to
         * target selection gated on [Phase2AblationConfig.RESERVATIONS_ENABLED]; with it off, fire
         * control falls back to the exact pre-U12 suitability pick and the ledger stays empty, so the
         * battle must be **byte-identical** to the pre-U12 tree. This is what lets U15 ablate the
         * mechanic cleanly (enabled-vs-baseline on identical inputs, R20c).
         */
        const val PRE_U12_GOLDEN_5EED = "bd2f0de6ecc8"
    }

    private fun run(kind: AdmiralKind) =
        HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, MAX_TICKS, masterSeed = SEED, playerAdmiral = kind)

    @Test
    fun `passive player admiral leaves the simulation byte-identical (R7)`() {
        val passive = run(AdmiralKind.PASSIVE)
        println("[u6/r7] passive seed=$SEED digest=${passive.eventDigest} (impacts=${passive.impacts} lost=${passive.shipsLost})")
        assertTrue(passive.impacts > 0 && passive.shipsLost > 0, "passive run must still resolve combat")
        assertEquals(
            PASSIVE_GOLDEN_5EED, passive.eventDigest.take(PASSIVE_GOLDEN_5EED.length),
            "the passive-default digest drifted from the pre-seam value — R7 violated (something in the " +
                "combat/enemy-admiral path changed)",
        )
    }

    @Test
    fun `reservations OFF reproduce the pre-U12 battle byte-identically (U15 ablation baseline)`() {
        Phase2AblationConfig.RESERVATIONS_ENABLED = false
        try {
            val off = run(AdmiralKind.PASSIVE)
            println("[u12/off] passive seed=$SEED digest=${off.eventDigest} (impacts=${off.impacts} lost=${off.shipsLost})")
            assertEquals(
                PRE_U12_GOLDEN_5EED, off.eventDigest.take(PRE_U12_GOLDEN_5EED.length),
                "RESERVATIONS_ENABLED=false must reproduce the pre-U12 fire-control battle byte-identically — " +
                    "the ledger must be a pure read-side input, else U15 cannot ablate it cleanly",
            )
        } finally {
            Phase2AblationConfig.RESERVATIONS_ENABLED = true
        }
    }

    @Test
    fun `each player admiral kind produces a distinct, replayable battle`() {
        val passive = run(AdmiralKind.PASSIVE)
        val random = run(AdmiralKind.RANDOM)
        val scripted = run(AdmiralKind.SCRIPTED)
        println(
            "[u6/agency] seed=$SEED  passive=${passive.digest12()}(${passive.result})  " +
                "random=${random.digest12()}(${random.result})  scripted=${scripted.digest12()}(${scripted.result})",
        )

        // The seam drives the player side: three policies ⇒ three different event streams.
        assertNotEquals(passive.eventDigest, random.eventDigest, "RANDOM player admiral changed nothing vs PASSIVE")
        assertNotEquals(passive.eventDigest, scripted.eventDigest, "SCRIPTED player admiral changed nothing vs PASSIVE")
        assertNotEquals(random.eventDigest, scripted.eventDigest, "RANDOM and SCRIPTED collapsed to the same battle")

        // Each kind is individually deterministic (the agency sweep must be reproducible).
        assertEquals(random.eventDigest, run(AdmiralKind.RANDOM).eventDigest, "RANDOM player admiral not deterministic")
        assertEquals(scripted.eventDigest, run(AdmiralKind.SCRIPTED).eventDigest, "SCRIPTED player admiral not deterministic")
    }

    private fun HeadlessBattleHarness.Outcome.digest12() = eventDigest.take(12)
}
