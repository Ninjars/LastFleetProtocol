package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.squadron.RandomAdmiral

/**
 * **PLAYTEST-ONLY ablation levers (Unit 10).** Flip these between runs to vary ONE confound while
 * holding the others, then record the run in the checkpoint doc
 * (`docs/playtest-notes/2026-06-17-command-phase2-checkpoint.md`).
 *
 * The v1 lesson is that a single hand-authored playtest cannot separate the five R19 confounds by
 * introspection. These three cheap toggles let the player attribute cause instead of narrating it.
 * They are intentionally tiny consts — NOT a configuration framework. The discipline that keeps this
 * a feel-gate (not a factorial study) lives in the doc's run-log rule: **baseline + one varied
 * dimension at a time, expanded reactively only when baseline is ambiguous.**
 *
 * **All defaults are baseline** — flipping nothing reproduces the intended Phase 2 experience.
 * Remember to reset to the defaults after an ablation run (and before committing — these are
 * dev-time toggles, not shipped configuration).
 */
object Phase2AblationConfig {

    /**
     * **(a) Coarse durability scalar — the R19-sanctioned coarse-TTK multiplier, reused as an
     * ablation.** A single multiplier applied to every ship's internal-system HP at spawn (in
     * `GameStateManager.createShip`). This is NOT new damage-model code and NOT the deferred Phase-3
     * survivability stat — it scales the *existing* HP numbers only.
     *
     * Two jobs:
     *  1. **Timing-window generator.** Raise it (e.g. `2.0f` / `3.0f`) to lengthen time-to-kill and
     *     confirm the harness *can* exhibit commit-timing sensitivity at all — if even a wide window
     *     produces no observable "committed at the right moment" moment, the survivability confound
     *     is confirmed → INCONCLUSIVE on agency (do not record a command-design PASS).
     *  2. **Confound isolation.** Once timing sensitivity is shown, read whether timing matters at
     *     `1.0f` baseline. If it only matters with the window widened, survivability/balance (a
     *     Phase-1-carried confound) — not the command design — owns the weak read.
     *
     * Baseline = `1.0f` (no change). Values `<= 0f` are ignored (treated as `1.0f`) so a fat-finger
     * can't spawn zero-HP ships.
     */
    const val DURABILITY_HP_SCALAR: Float = 1.0f

    /**
     * **(b) RandomAdmiral mode — opponent-legibility lever.** Rides the Unit 6 seam
     * (`RandomAdmiral(mode = …)`). [RandomAdmiral.Mode.AGGRESSION_WEIGHTED] (baseline) skews the
     * enemy toward forward/closing verbs (readable pressure); [RandomAdmiral.Mode.PURE_RANDOM]
     * removes the weighting so the enemy reads as noise. Vary this to attribute a weak read to
     * *opponent illegibility* vs the command design: if the situation only becomes readable under the
     * weighting, the noise is the opponent, not your orders.
     *
     * Note the authored overextension bait in [CommandPhase2Preset] is *geometric*, so it survives
     * the PURE_RANDOM setting — this lever can be flipped without removing the scenario's reason to
     * exist.
     *
     * Baseline = [RandomAdmiral.Mode.AGGRESSION_WEIGHTED].
     */
    val ADMIRAL_MODE: RandomAdmiral.Mode = RandomAdmiral.Mode.AGGRESSION_WEIGHTED

    /**
     * **(c) Focus-fire hard-disable — the R7 keep/cut baseline lever.** When `true`, the
     * focus-fire designation path is a no-op (`GameStateManager.toggleFocusFire` does nothing), so a
     * baseline run can observe the agency read *without* R7's competing-agency confound.
     *
     * Mostly a convenience: focus-fire is player-driven, so the behavioural baseline is simply "don't
     * use it." The hard flag exists so the player can't accidentally lean on it mid-run and so the
     * baseline is unambiguous. **Judge R7 keep/cut only AFTER the focus-fire-off baseline** (per the
     * Unit 10 / R19 ordering): does focus-fire add a read the autonomous targeting did not?
     *
     * Baseline = `false` (focus-fire available; the player simply chooses whether to use it).
     */
    const val DISABLE_FOCUS_FIRE: Boolean = false
}
