# The Admiral's Hand — Phase 2 (Squadrons + Command) Checkpoint

> **COMPLETED from live play (2026-06-21).** Verdict: **INCONCLUSIVE on agency** (see §8) — the
> command layer is sound; agency is gated on carried-forward systems (survivability + ship-AI).

- **Date opened:** 2026-06-17 _(adjust if play happens later)_
- **Branch:** `feat/squadrons-command-phase2` _(▢ confirm at play time)_
- **Plan:** `docs/plans/2026-06-17-001-feat-squadrons-command-phase2-plan.md` (Unit 10)
- **Question (game_design.md §9 / plan Overview):** *Does issuing broad orders at the §5 cadence
  feel like **being the reason your fleet wins** — agency without micro?*
- **Agency line under test (locked, C1):** **force composition + commitment timing** — where
  squadrons are pointed, and **when to commit vs hold vs withdraw**. Everything the ship-AI does
  autonomously exists to make that read legible, never to make the decision for the player.
- **Status:** **COMPLETE** — verdict INCONCLUSIVE on agency (§8); folded into `docs/game_design.md` §9.

---

## 1. Scenario (the feel harness)

`CommandPhase2Preset` — a player-vs-RandomAdmiral squadron skirmish, **not** the symmetric
AI-vs-AI Radar Phase 1 demo. Launched by `GameStateManager.startDemoScene()` (the default battle
entry when no custom scenario is selected); `restartScene` replays it.

Per side — **4 class-coherent squadrons (R2), 9 ships:**

| Squadron   | Class          | Count | Role label   |
|------------|----------------|-------|--------------|
| `strike`   | light gunship  | 3     | strike wing  |
| `escort`   | light gunship  | 3     | escort wing  |
| `line`     | medium frigate | 2     | frigate line |
| `flagship` | heavy cruiser  | 1     | flagship     |

- **Player side:** commandable (player input; squadrons selectable via the command bar / plot taps).
- **Enemy side:** RandomAdmiral (aggression-weighted by default).
- **Scripted overextension (authored, not emergent):** the **enemy `strike` wing is placed forward
  and flanking** (pushed ahead of the enemy line, offset onto the player's top flank) as a dangling,
  killable bait; the **enemy `line` + `flagship` sit back and centre with the longest guns**. A
  player who lunges their top wing to crush the dangling strike wing pushes into the flagship's
  effective range and exposes that wing's flank to the enemy escort. **Refusing the flank — holding
  the top wing back, or withdrawing it once committed — is the winning read.** The bait is geometric,
  so it survives the PURE_RANDOM admiral ablation (the scenario keeps its reason to exist when that
  lever is flipped).

**Cadence design target:** four commandable squadrons over ~5 minutes should plausibly produce
**8–15 decisions** (select → verb → posture → commit, across the developing situation).

## 2. Ablation levers (PLAYTEST-ONLY)

All in `Phase2AblationConfig` (`features/game/impl/.../managers/Phase2AblationConfig.kt`). Flip ONE
between runs; default all to baseline. (Reset before committing — dev-time toggles, not shipped config.)

| Lever                        | Const                  | Baseline              | Varied value         | Isolates                              |
|------------------------------|------------------------|-----------------------|----------------------|---------------------------------------|
| (a) Coarse durability scalar | `DURABILITY_HP_SCALAR` | `1.0f`                | e.g. `2.0f` / `3.0f` | survivability/balance + timing-window |
| (b) RandomAdmiral mode       | `ADMIRAL_MODE`         | `AGGRESSION_WEIGHTED` | `PURE_RANDOM`        | opponent legibility                   |

**Run-set rule (keeps this a feel-gate, not a factorial study):** **baseline + one varied dimension
at a time, expanded reactively only when baseline is ambiguous.** A genuinely-infeasible lever →
**INCONCLUSIVE for that confound — NOT a command-design PASS** (the observational-only fallback
blocks a pass, not just a weak result).

## 3. Primary gate — the agency read (commit *timing*)

> The bar is **observed and explicable**, not reproducible (live player timing is not bit-reproducible).

▢ Record at least **ONE observed moment where *when* the player committed changed the outcome** —
e.g. an early commit that overextended, or a late commit that caught a squadron in disarray:

- ▢ _Moment 1:_ commonly the entire fleet ended up aggroing on the first enemy gunship squadron, putting them at a disadvantage to the enemy
  who would be able to engage the capital ships directly. I think at this point control over the outcome is limited by ship interactions and
  automatic targeting improvements that are required for more intelligent engagements. These changes are beyond the scope of this unit.

**Escape-hatch prompt:** if no such timing-driven moment can be produced **even with the durability
lever (a) widening the timing window**, treat the **survivability confound as CONFIRMED** → verdict
**INCONCLUSIVE on agency** (do not conclude the command design passed). ▢ _Outcome:_ sending gunships to the flank feels natural, but the
inconsistency with which the central ships pick their flank can be frustrating. Perhaps, down the line, when constructing the fleet ships
can be assigned a preferred flank that they will go to when they are close to the fleet axis, rather than it being a hard boolean based on
current positioning.

## 4. Secondary signal — decision cadence

Target **8–15 decisions / 5 min**.

| Run | Levers | Duration @1× | Decisions counted | Battle-driven vs prompt-driven | Outcome |
|-----|--------|--------------|-------------------|--------------------------------|---------|
| ▢   |        |              |                   |                                |         |

▢ **Distinguish battle-driven orders from prompt-driven orders** (orders you issued because the
situation demanded it vs orders triggered by the idle completion-pulse cue): Most of the time the initial flank/attack order is all that's
required as there's not enough sophistication in the game to reward more than that. This is fine for now, but we do need to ensure that you
don't get a better outcome by issuing an order than just sitting stationary at the start and waiting for enemy squadrons to approach one by
one.

## 5. Cause attribution — the five R19 confounds

Attribute any non-clean-pass to the right layer (built separable precisely so the failure mode is
attributable). Mark which are **carried forward from Phase 1** vs **introduced by Phase 2**.

| Confound                                                         | Carried-fwd?         | Observation | Attribution |
|------------------------------------------------------------------|----------------------|-------------|-------------|
| Command-vocabulary / agency *(the thing under test)*             | introduced (P2)      | Orders yield the intended behaviours; flank/assault/withdraw read naturally; intent lines legible. | **SOUND — not the blocker.** Sufficiency can't be proven here (passive play viable). |
| Ship-AI competence (orders "look dumb"?)                         | P1 + P2              | Whole fleet tends to aggro the first gunship squadron; centrally-located squadrons needed manual flank control (now added). | **Partial blocker** — auto-targeting/engagement sophistication limits intelligent fights. Future scope. |
| Opponent illegibility (RandomAdmiral noise?)                     | introduced (P2)      | Aggression-weighted admiral produced readable forward pressure; not noted as noise. | Not a blocker observed. |
| Survivability / balance (coarse-TTK escape hatch, reactive-only) | **carried fwd (P1)** | Sitting stationary and focus-firing squadrons as they approach is a viable strategy; TTK long. | **PRIMARY blocker on agency** — nothing punishes passivity. Carried-forward; needs richer damage/weapons (Phase 3+). |
| Presentation (radar/command surface legibility)                  | P1 + P2              | Bottom command bar costs eyes-off-plot focus; intent lines read well. | Command-bar redesign deferred; not the agency blocker. |

_Note: survivability/tempo are **pre-existing Phase-1 confounds**, not introduced by Phase 2._

## 6. The three design-introduced attribution traps

**(i) Cadence inflated by UI prompting (the idle completion-pulse).** Even with the idle pulse
reduced to a one-shot completion cue, distinguish **battle-driven** orders from **prompt-driven**
ones. If the cadence count is propped up by reacting to the pulse rather than the battle, the count
is inflated. ▢ _Read:_ _TODO_

**(ii) Tempo vs autonomy** — pre-defined in-session signal (decide BEFORE play how you'll tell these
apart so a low cadence isn't mis-attributed to the command design):

- _"Real-time too fast → needs tactical-pause (T4)"_ signal: ▢ _(pre-define, e.g. "I knew the read
  but couldn't issue it in time / squadrons died before I could act")_ — this is not a concern. Currently the time to kill is too long/too
  many weapons are ineffective so there is plenty of time to command squadrons even under fire.
- _"Too autonomous → screensaver"_ signal: x _(pre-define, e.g. "battle resolves fine whether or not
  I issue orders; nothing I do changes the outcome")_ —
- x _Which (if either) was observed:_ unfortunately given the current ship balance and interactions, leaving fleet
  stationary to focus-fire down enemy squadrons as they approach is a viable strategy. This is something to improve on as we make the ship
  models more sophisticated, introduce more weapons, and expand the "tools" available to the fleets to punish such static behaviour.

**(iii) Command-surface attention cost** — the bottom command bar's eyes-off-plot / look-down-then-
back loop per order. Watch (and ideally instrument) **time-to-issue**: a weak agency read traceable
to the *surface* must not be blamed on the command *design*. (Staged fallback if the bar is the
problem: a lighter, gaze-preserving plot-anchored surface — deferred, not built now.)
▢ _Read / time-to-issue notes:_ there is a lot of space for improvement on the command ui. Order buttons that radiate out of the squadron
when selected rather than living in a big pane at the bottom immediately occurs to me, keeping focus in the right place. Hiding the order ui
once an order is given, rather than leaving it obscuring the screen. The intention lines (engaged squadron, movement order) are good for
understanding what the squadrons are doing.

## 7. Ablation run log

Baseline first, then one varied dimension at a time (reactive expansion only).

| # | Lever varied     | Setting     | What changed vs baseline | Confound conclusion |
|---|------------------|-------------|--------------------------|---------------------|
| 0 | _baseline_       | all default | —                        | —                   |
| ▢ | durability (a)   | _TODO_      | ▢                        | ▢                   |
| ▢ | admiral mode (b) | _TODO_      | ▢                        | ▢                   |

**Rule reminder:** an infeasible lever → INCONCLUSIVE for that confound (not a PASS).

Ended up not experimenting with either of these; durability is already too high really, so will return to this sort of analysis as we work
on the damage model in the future.

## 8. VERDICT

**☐ PROCEED  ☑ INCONCLUSIVE (on agency)  ☐ ITERATE  ☐ FAIL-AND-REFRAME**

- _Summary:_ The command vocabulary produces the intended behaviours — flank/assault/withdraw read
  naturally and the intent lines are legible — so the **command layer is sound and shippable**. But
  agency can't be *proven* in the current build: stationary focus-fire of approaching squadrons is a
  viable strategy, so issuing orders is not yet demonstrably *"being the reason you win."* This is a
  **not-yet, not a fail** — the gate is blocked by carried-forward/future-scope systems, not by the
  command design.
- _Blocking confounds (both out of this unit's scope):_ **survivability/balance** (nothing punishes
  passivity — needs richer damage/weapons, Phase 3+) and **ship-AI competence** (whole-fleet aggro on
  first contact; auto-targeting/engagement sophistication). The durability lever (a) was **not run**
  (TTK is already long), so the timing-window probe is INCONCLUSIVE — consistent with not recording a
  command-design PASS.
- _Resolved in-unit:_ centrally-located squadrons splitting their flank — fixed by the per-squadron
  flank-side preference. _Deferred:_ command-bar redesign (gaze-preserving, squadron-anchored).

## 9. Design-doc fold-back (per game_design.md §10 maintenance rule)

- [x] Fold verdict + cause-attribution into `docs/game_design.md` (§9 Phase 2 outcome)
- [x] Mark Unit 10 `[x]` in the plan and close Phase 2
- [x] Reset `Phase2AblationConfig` to baseline defaults — already baseline (no lever was flipped)
- [x] `docs/solutions/` compounding note — **not written** (decided not warranted; the learnings live
  here and in the design doc)
- [x] Deferred follow-up (command-bar redesign) captured in the fleet-relative command-model plan
