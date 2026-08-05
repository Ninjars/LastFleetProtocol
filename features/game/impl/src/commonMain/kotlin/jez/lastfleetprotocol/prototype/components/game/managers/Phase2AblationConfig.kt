package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.squadron.RandomAdmiral

/**
 * **PLAYTEST-ONLY ablation levers (Unit 10).** Flip these between runs to vary ONE confound while
 * holding the others, then record the run in the checkpoint doc
 * (`docs/playtest-notes/2026-06-17-command-phase2-checkpoint.md`).
 *
 * The v1 lesson is that a single hand-authored playtest cannot separate the five R19 confounds by
 * introspection. These two cheap toggles let the player attribute cause instead of narrating it.
 * They are intentionally tiny consts — NOT a configuration framework. The discipline that keeps this
 * a feel-gate (not a factorial study) lives in the doc's run-log rule: **baseline + one varied
 * dimension at a time, expanded reactively only when baseline is ambiguous.**
 *
 * **All defaults are baseline** — flipping nothing reproduces the intended Phase 2 experience.
 * Remember to reset to the defaults after an ablation run (and before committing — these are
 * dev-time toggles, not shipped configuration).
 *
 * **U6 (R20c) note — runtime-switchable.** The four Autonomous-Combat mechanic toggles below
 * ([EVASION_ENABLED], [THREAT_FACING_ENABLED], [ATTACK_GEOMETRY_ENABLED], [DEVIATION_ENABLED]) are
 * plain `var`s (defaults = shipped baseline) so a headless sweep can flip exactly one *without a code
 * edit*: the `:tools:sim-runner` CLI reads `--ablate <mechanic>` (and the `LFP_ABLATE_*` env vars)
 * and assigns them before the run, then restores them after. The shipped game never writes them, so a
 * normal run is byte-identical to the `const`-era behaviour. This is the ablation seam Unit 6 needs.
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
     * **(c) Active-evasion toggle — the Autonomous Combat Foundation / U4 (R10) ablation hook.** When
     * `false`, `GameStateManager.createShip` zeroes each ship's authored jink envelope on a spec copy
     * (authored JSON untouched), so the SAME reference scenario runs with bounded active evasion OFF.
     * That is the enabled-vs-baseline comparison the plan's ablation discipline (R20c) and Unit 6
     * require: flip this to `false`, re-run the identical `(scenario, seeds)`, and diff light
     * survivability / approach against the baseline. Inherent target difficulty (U3 evasionModifier /
     * deviation) is *not* touched — only the active physical jink.
     *
     * Baseline = `true` (evasion on, as shipped). Reset to `true` before committing.
     */
    var EVASION_ENABLED: Boolean = true

    /**
     * **(d) Heavy threat-facing toggle — the U5 (R11) ablation hook.** When `false`, [BasicAI]
     * never consumes a [jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing] intent, so a
     * ship that cannot outrun its attackers steers by the normal heading derivation instead of
     * keeping its strongest facet toward the dominant threat. Independent of [ATTACK_GEOMETRY_ENABLED]
     * so U6 can ablate the heavy's response and the lights' distribution *separately* on identical
     * inputs (R20c). Baseline = `true`; reset to `true` before committing.
     */
    var THREAT_FACING_ENABLED: Boolean = true

    /**
     * **(e) Light attack-geometry toggle — the U5 (R17 substrate) ablation hook.** When `false`, an
     * engaged squadron whose members are faster than their target falls back to the single-shared-
     * `OrbitDirection` orbit (byte-identical to pre-U5) instead of distributing member bearings
     * across the target's exposed rear quarters. Independent of [THREAT_FACING_ENABLED] (see there).
     * Baseline = `true`; reset to `true` before committing.
     */
    var ATTACK_GEOMETRY_ENABLED: Boolean = true

    /**
     * **(f) Weapon-authored deviation toggle — the Autonomous Combat Foundation / U3 (R12) ablation
     * hook.** When `false`, [jez.lastfleetprotocol.prototype.components.game.combat.KineticImpactResolver]
     * skips the range-dependent geometric-deviation hit factor (treats every authored deviation curve
     * as absent), so the SAME reference scenario runs with the projectile-accuracy uncertainty OFF —
     * shots resolve on the legacy point-blank hit path regardless of range / target size / motion.
     * This is how U6 shows the evasive-approach survivability is *caused* by deviation interacting with
     * light target difficulty (R20c), rather than merely correlating with it: flip to `false`, re-run
     * the identical `(scenario, seeds)`, and diff light survivability during the approach.
     *
     * Baseline = `true` (deviation on, as shipped). Reset to `true` before committing.
     */
    var DEVIATION_ENABLED: Boolean = true

    /**
     * **(g) Expected-damage fire-reservation toggle — the Autonomous Combat Foundation / U12 (R13)
     * ablation hook.** When `true` (baseline), fire control consults the
     * [jez.lastfleetprotocol.prototype.components.game.combat.FireReservationLedger]: each in-flight
     * salvo reserves a discounted expected contribution against its intended target, and
     * [jez.lastfleetprotocol.prototype.components.game.ai.BasicAI] redirects the next salvo off a
     * target whose destruction the committed fire already assures (finishing margin) rather than
     * over-killing it — while never withholding fire from a sole / still-uncertain target.
     *
     * When `false`, `BasicAI` falls back to the pre-U12 pure-suitability
     * [jez.lastfleetprotocol.prototype.components.game.ai.mostSuitableTarget] pick and the ledger is
     * left empty (the reservation amount computed at [jez.lastfleetprotocol.prototype.components.game.actors.Turret]
     * fire time collapses to 0f), so a flag-off run is **byte-identical to pre-U12 fire control** —
     * the clean baseline U15 ablates against (proven by `AdmiralSeamTest` reproducing the OLD golden).
     *
     * Baseline = `true`. Reset to `true` before committing.
     */
    var RESERVATIONS_ENABLED: Boolean = true

    /**
     * **(h) Harness-only damage-scale diagnostic (Autonomous Combat Foundation / U14, R20).** A single
     * multiplier applied to the *deposited* damage at the one chokepoint
     * ([jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems.applyDamageTo]) so a Gate 2
     * sub-gate can run at *reduced* lethality to keep the primary engagement unresolved while a fault
     * is isolated (e.g. does the defender screen *before* the line resolves?). It is a **harness lever,
     * not a gameplay subsystem**: the `:tools:sim-runner` CLI (`--damage-scale`) writes it for a sweep
     * and restores `1.0f` after; the shipped game never writes it and there is no UI. It **never**
     * substitutes for a real-damage pass — every U14 behaviour must re-pass at `1.0f`.
     *
     * Baseline = `1.0f` (exact identity — `x * 1.0f == x` for every finite float, so a default/off run
     * is **byte-identical** and every existing golden is unaffected, R7). Values `<= 0f` are ignored
     * (treated as `1.0f`) so a fat-finger can't make combat non-lethal by accident.
     */
    var DAMAGE_SCALE: Float = 1.0f

}
