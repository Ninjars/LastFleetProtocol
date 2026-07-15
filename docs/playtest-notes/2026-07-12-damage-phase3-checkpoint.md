# Damage Tells Stories — Phase 3 (Impact Model) Checkpoint

> **COMPLETED — verdict PROCEED.** The impact model is perceptibly not an HP pool: deaths are
> attributable at the command layer, and battles produce different stories run-to-run. This note
> *formalizes* a verdict reached across the phase (R17 legibility gate + the pre-merge numeric-feel
> playtest), now corroborated by harness evidence. It is the missing §9 record the battleplans phase
> named as its foundation.

- **Date recorded:** 2026-07-12 (verdict evidence gathered across the phase; numeric-feel playtest
  ran pre-merge 2026-07-04)
- **Branch:** `phase-3-impact-model` → **merged to `main`** (`--no-ff` merge `16a2683`, 2026-07-04)
- **Plan:** `docs/plans/2026-06-24-001-feat-damage-impact-model-phase3-plan.md` (all 11 units)
- **Requirements:** `docs/brainstorms/2026-06-21-damage-impact-model-phase3-requirements.md` (R1–R17)
- **Question (game_design.md §9):** *When a ship dies, do you know **why**, and does the why feel
  earned and dramatic? Do battles produce different stories run-to-run?*
- **Checkpoint bar (§9):** *if module-level damage isn't perceptibly different from an HP pool at the
  command layer, either the narration layer or the model's depth is wrong — fix legibility before
  adding more simulation.*
- **Answers:** I1–I5.

---

## 1. What "passing" required (two coupled reads)

Phase 3's design (memory `project-damage-phase3-status`, brainstorm R1–R17) makes death **capability-
driven**, not HP-driven: directional sectional armour (ricochet/deflect/penetrate), AP-vs-HE currency,
persistent armour weakening, instance-keyed modules on a healthy→damaged→disabled→destroyed state
machine, damage-control saturation, two-texture loss (recoverable **Withdrawing** vs the monotonic
**Destroyed(HULL)** kill ratchet on reactor/engine/keel), and volatile cook-offs. **None of that
matters unless it is perceptible** — hence R17 made a legibility gate a *hard* mid-phase stop, and the
§9 question is fundamentally about perception, not simulation depth.

So the checkpoint is two coupled reads: **(a)** can you read *why* a ship is failing/dying at radar
zoom? and **(b)** do the causes vary enough that battles tell different stories?

## 2. The R17 legibility gate — PASSED (mid-phase, Phase A)

Built precisely to fail fast if narration couldn't carry the model. After U1–U3 (DamageState machine +
`ImpactEvent.SystemStateChanged` event seam + `CombatEventLogger` console sink + `ModuleStatusStrip`
impaired-only icon strip under blips), the gate asked: *can a watcher read why a ship is failing from
the strip + event stream at radar zoom?* — **passed**, which is what authorized Phase B (U4–U11, the
full spatial/weapon model) to proceed. The narration layer (I1) is the co-equal heart of the design,
not a readout bolted on after.

## 3. Primary read — do you know *why* a ship dies? YES

The death cause is a **legible chain of discrete events**, not a number reaching zero. Every kill is
the terminal node of a recorded causal sequence surfaced through `BattleEvents`/`ImpactEvent` +
the module strip:

- **Armour interaction is visible per hit** — ricochet / deflect / penetrate are distinct outcomes
  (not "damage minus mitigation"), and persistent weakening means a segment visibly degrades over the
  battle rather than resetting.
- **Modules fail individually and perceptibly** — the strip shows the specific systems going
  yellow→red→dark as they cross the state machine; a ship dies because its reactor/engine/keel was
  *destroyed* or because offline criticals saturated damage control into **Withdrawing**, and which one
  is readable.
- **Volatile cook-offs read as catastrophe** — the ~⅓s presentation fuse + distinct
  `VolatileDetonation` VFX/marker/sound make a reactor secondary explosion a legible dramatic beat, not
  a silent HP swing.

This directly clears the §9 anti-bar ("not perceptibly different from an HP pool"): the model exposes
*why*, per ship, at the command layer.

## 4. Secondary read — different stories run-to-run? YES (harness-corroborated)

The impact model is **deterministic per `(scenario, seed)` and divergent across seeds** (established by
the harness `MasterSeedDeterminismTest`), so "different stories" is measurable, not vibes. Today's
agency sweeps (100 seeds × 3 policies on `demo-9v9`; `sweep-retest/*/summary.jsonl`, schema 3) show the
per-battle record carries the full causal texture and that it *varies*:

- Per-battle fields include `penetrations`, `ricochets`, `deflects`, `systemChanges`,
  `volatileDetonations`, `shipsLost`, and `survivorsByClass` / `lostByClass` — i.e. the recorder
  captures module-level and armour-level causality, not an HP delta.
- Across seeds the outcomes genuinely differ: VICTORY/DEFEAT flips, duration spreads (medians ~77–167 s
  by policy, with wide per-seed spread), and different classes survive/die — different battles, not one
  battle with reskinned noise.
- The U7 spinal validation (`docs/playtest-notes/2026-07-07-spinal-weapons-u7-validation.md`) adds
  concrete death-stories read straight from event trajectories: attack-run RUN→BREAK kills on a second
  pass; a spinal line ship winning while taking **0 penetrating hits** (all deflections) — attributable
  drama, not an HP race.

## 5. "Earned and dramatic" — the subjective read

The one irreducibly subjective element of the §9 question. This rested on the **pre-merge numeric-feel
playtest (2026-07-04), which passed** and gated the merge to `main`. Granular per-moment live-play
observations were not separately logged the way the Phase 2 checkpoint logged them; the verdict is the
maker's pre-merge "this feels earned" call, corroborated by §3–§4 above. Treated as **PASS with a soft
edge** — if later live play (e.g. during the battleplans phase, which puts many more deaths on screen)
reveals deaths reading as arbitrary or samey, that reopens I1 narration tuning, not the model's depth.

## 6. Cause attribution / carried confounds

- **Narration layer (I1)** — *the co-equal thing under test.* Strip + event stream + volatile VFX read
  the model legibly. **SOUND — not a blocker.**
- **Model depth (I2–I5)** — armour/AP-HE/modules/DC/loss all land and are perceptibly richer than an HP
  pool. **SOUND.**
- **Balance / TTK (R16)** — set via two tunable levers in U11 (armour weaken rates; AP `burstDamage`
  decoupled from payload); guards catch only instant-kill and unkillable-stalemate. **Not a legibility
  blocker; a standing tuning surface** the harness now measures (Workflow 6).
- **Agency (Phase 2 carry-forward)** — explicitly **out of this checkpoint's scope.** Phase 3's job was
  legibility/drama; the agency re-test is its own exercise — since run (`docs/playtest-notes/2026-07-12-agency-retest-post-spinal.md`)
  and now feeding the battleplans phase.

## 7. VERDICT

**☑ PROCEED  ☐ INCONCLUSIVE  ☐ ITERATE  ☐ FAIL-AND-REFRAME**

- **Summary:** Phase 3 passes its §9 gate. Death is a legible, attributable chain (armour outcome →
  module state changes → critical destruction or DC saturation → withdrawal/kill, with volatile cook-offs
  as catastrophe), perceptibly *not* an HP pool at the command layer, and battles demonstrably tell
  different stories run-to-run (deterministic-per-seed, divergent-across-seeds; harness records the full
  causal texture). The "earned and dramatic" read rests on the pre-merge feel playtest that gated the
  merge, corroborated by the recorded evidence. **The battleplans phase's mechanical foundation —
  geometry-punishing directional damage — is validated.**
- **Soft edge / watch item:** the subjective drama read wasn't granularly logged; the battleplans phase
  (more deaths on screen, larger fleets) is the natural place it gets re-exercised. A finding there that
  deaths read arbitrary reopens **I1 narration**, not model depth.

## 8. Design-doc fold-back (per game_design.md §10)

- [x] Fold this verdict into `docs/game_design.md` §9 (Phase 3 outcome bullet) + refresh the §9
      "Where we are" status line — done 2026-07-12.
- [x] §10 I1–I5 fold-back: mechanics docs (`weapons.md` AP/HE+area-burst, `ship.md` impact model)
      cover I1–I5; the §9 outcome bullet now points to this note. No further doc surgery needed.
- [x] Plan `2026-06-24-001` all 11 units complete & merged (`16a2683`).
- [x] Corroborating harness evidence available (sweeps + U7 validation) rather than a single live read.
