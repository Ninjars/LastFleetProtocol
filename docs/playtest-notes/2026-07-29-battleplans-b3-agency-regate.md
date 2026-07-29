# Battleplans B3 — Agency Re-Gate vs a Plan-Executing Enemy (Pre-Registration + Pilot)

**Date:** 2026-07-29 · **Status:** DONE · **Verdict: FAIL** on the numerator — `active − static = +0` at
every scale (no rise), even vs a plan-executing enemy — BUT a more useful fail than A6: the intervention
now genuinely acts (streams differ 100/100) yet is **outcome-neutral**, so the bottleneck is the *scripted
policy*, not the opponent; and `static − passive` is a strong, scale-rising **+54 pts at 36v36** (the real
signal lives on the plan-vs-no-plan axis). Recommend retiring the scripted `active−static` gate and moving
agency to the human-in-the-loop (B4/B5) + felt-agency. · **Plan:**
`docs/plans/2026-07-12-001-feat-battleplans-doctrine-plan.md` Unit B3 · **Supersedes the opponent of:**
`docs/playtest-notes/2026-07-15-battleplans-phaseA-agency-gate.md` (A6 FAIL vs a *passive* enemy).

## Why this re-gate exists

A6 measured `agency = win%(plan-active) − win%(plan-static)` vs a **passive** enemy and got −14/−1/−1
(flat, never positive). The honest diagnosis: **against a passive enemy there is nothing to intervene
on** — its weak wing never shifts, so faithful concentration already captures all the advantage. The
2026-07-17 re-run confirmed it harder: plan-active and plan-static produced **byte-identical** battles.
The load-bearing R11 doctrine-*reading* claim was never actually tested. Per the origin R19b failure
branch (option 1), B3 pulls the plan-executing enemy forward and **re-runs the three rungs against an
enemy that executes a battleplan**, so its structure evolves and there is something to read.

## What this gate tests (honestly)

The **doctrine-reading** half of the thesis: vs an enemy executing a plan (its concentration/weak-wing
shifts as it manoeuvres), does an *actively-intervening* admiral (`plan-active`) beat *faithful* plan
execution (`plan-static`), and does that edge **rise with engagement scale**? Metric unchanged:

> **agency = win%(plan-active) − win%(plan-static)**   — NOT `− passive`.

`passive` is carried only as a balance/punishment baseline (vs a plan-executing enemy it should now
*lose*, not draw). The enemy runs `plan-static` (faithful) so the **player's** active/static contrast is
the only moving part. No composition-weighted enemy *selector* here (deferred) — the enemy plan is fixed
per matchup cell so it doesn't add noise to the numerator.

**Balance stance (maintainer, 2026-07-29):** current matchups sit on an *unfinished* combat model —
formations aren't intelligently positioned, and evasive movement, shot-deviation × ship-size, and ship
resilience/TTK are all unlanded and will move interactions substantially (tracked in the plan's
*Design-space backlog*). So this gate reads the signal **directionally** and is willing to call go/no-go
**not 100% pinned by the win-rate outcome**. It is a *directional* re-gate, not a certification against a
hard threshold like A6's committed +25.

## Matchup collection (basic, variety over rigor)

- **Primary numerator — Assault-v-Assault** (symmetric, engine-fair ~50/50 baseline; concentration
  weak-wing genuinely shifts), full **9v9 / 18v18 / 36v36** ladder × 3 player rungs.
- **Second symmetric read — Skirmish-v-Skirmish** (kite equilibrium; here intervention = *when to
  close*), at the **9v9 and 36v36** extremes × 3 rungs.
- **Cross-doctrine colour — Assault-v-Skirmish** at **18v18** × 3 rungs (NOT a pass/fail rung; expected
  imbalanced per the 2026-07-18 h2h — does active intervention narrow a losing matchup at all?).

100 seeds/rung, `--ticks 40000`, R20 clock ON (gate mode), fixed cap across scales (R19c). Determinism
(byte-identical JSONL per `(scenario, seed, policy, enemy-plan)`) is asserted by `AgencySweepHarnessTest`.
Sweep: `.context/b3-regate.sh` (resumable, background).

## Pilot anchor (run BEFORE pre-registering — anti-theatre)

`mirror-9v9`, seeds `0..5` (6 battles/rung), `--ticks 9000`, **enemy = Assault (plan-static)**, player
doctrine = Assault. `.context/b3-pilot/`.

| rung | win% (of 6) | outcome breakdown |
|---|---:|---|
| passive | **0%** | 6× DEFEAT |
| plan-static | **50%** | 3 victory · 3 defeat |
| plan-active | **50%** | 3 victory · 3 defeat |

**Anchor reading:**
- **`active − static` ≈ 0 pts at 9v9** — same as A6's pilot, and *exactly what the "agency rises with
  scale" thesis predicts* at the smallest scale. A flat 9v9 delta is not a fail; a flat **36v36** delta is.
- **The mechanism is now live (the A6-vs-passive defect is gone):** plan-active and plan-static event
  streams **differ on every one of the 6 seeds** (vs A6's *byte-identical* streams against a passive
  enemy). Active intervention is making genuinely different targeting/timing decisions — there is now
  something to read. The decisions just don't yet flip *outcomes* at 9v9 (they should at scale).
- **Passivity is now punished:** the passive rung goes 0% (6 defeat) vs A6's 100%-draw against a passive
  enemy — confirming the plan-executing enemy is a genuinely more demanding opponent.
- 6 seeds ⇒ ±~20 pts noise; the anchor fixes *magnitude*, the full sweep sets the verdict.

## Pre-registered expectations (committed BEFORE the full sweep; directional, not a hard bar)

Written now, against the anchor, not to be moved after seeing results:

1. **Direction + scale (primary, Assault-v-Assault):** `active − static > 0` and **non-decreasing**
   9v9 → 18v18 → 36v36. Working watch-line ≈ **+10 pts at 36v36** — treated as a *signal of a real
   intervention edge*, not a certification threshold (contrast A6's +25 vs a passive enemy). The 9v9
   delta may be ≈0 (per the anchor); the **rise** is the load-bearing signal.
2. **Kite-equilibrium disqualifier:** record cap-hit% and win-by-timer% per rung; a delta driven
   primarily by clock-exploitation (Skirmish kite-to-clock) does **not** count toward the signal.
3. **36v36 cost gate:** decision-tick cost at 36v36 must stay ≥ the R1 50× budget (thesis rests on 36v36
   being playable).
4. **Baseline sanity:** `plan-static`-v-`plan-static` at symmetric matchups ≈ 50/50 (engine fairness);
   `passive` vs a plan-executing enemy clearly < 50 (punished).

**Directional verdict rule (maintainer stance):**
- **PROCEED (doctrine-reading half of Phase B authorized):** a *correctly-signed, scale-rising*
  `active − static` on the primary rung — even if weak (≈+10 at 36v36) — is grounds to proceed, given the
  admittedly unfinished base and the now-live mechanism.
- **DO NOT PROCEED → remaining R19b options:** a *flat or wrong-signed* delta even vs a plan-executing
  enemy → reflex-posture-gating (reserved knob), else re-rest the phase on legibility/competence.

## Full-sweep results

Ran 18 rungs × 100 seeds = 1800 battles, `--ticks 40000`, gate mode (fixed clock), enemy executing its
plan (`plan-static`). `.context/b3-regate/`.

| matchup | scale | passive | plan-static | plan-active | **active − static** | static − passive | cap-hit% (ac) | win-timer% (ac) |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| Assault-v-Assault | 9v9 | 60 | 53 | 53 | **+0** | −7 | 1 | 0 |
| Assault-v-Assault | 18v18 | 18 | 55 | 55 | **+0** | +37 | 0 | 0 |
| Assault-v-Assault | 36v36 | 1 | 55 | 55 | **+0** | +54 | 0 | 0 |
| Skirmish-v-Skirmish | 9v9 | 3 | 65 | 65 | **+0** | +62 | 6 | 0 |
| Skirmish-v-Skirmish | 36v36 | 0 | 57 | 57 | **+0** | +57 | 6 | 5 |
| Assault-v-Skirmish (colour) | 18v18 | 0 | 32 | 32 | **+0** | +32 | 15 | 0 |

**Per-seed forensics (Assault-v-Assault, all scales):** `plan-active` event streams **differ from
`plan-static` on 100/100 seeds** — the intervention *is* running and making different choices — but the
**outcome flips on 0/100 seeds**: intervention never changes who wins. Order *counts* are identical
(4/8/16 at 9v9/18v18/36v36 for both rungs), so ACTIVE re-targets/re-times within the same cadence; those
different choices are **outcome-neutral**.

**Kite-disqualifier: clean.** Cap-hit ≤15%, win-by-timer ≤5% everywhere; wins are by elimination
(AvA 36v36 median duration ≈6.1k ticks ≪ 40k cap). The (non-)result is not a clock artifact.
**36v36 cost gate: passes** (playable, ~150× as in A6).

## Verdict — **FAIL** on the pre-registered numerator (`active − static = +0` at every scale, no rise)

The scripted intervention buys **zero** win-rate edge over faithful execution — at every scale, in both
symmetric matchups, and in the cross-doctrine cell. Both pre-registered PASS conditions miss (no positive
36v36 delta; no rise). **But this is a materially different — and more useful — FAIL than A6:**

1. **The A6 defect is gone; the opponent is no longer the problem.** Vs a *plan-executing* enemy the
   intervention now visibly acts (streams differ 100/100, where A6-vs-passive was byte-identical). There
   *is* something to read. The bottleneck moved from **the opponent** to **the intervention policy**: the
   scripted `ScriptedInterventionPolicy` (re-target the weakest wing, commit early) makes different but
   **outcome-neutral** choices. Two independent gates (A6 vs passive, B3 vs plan-executing) now agree that
   *this scripted stand-in for a human* does not demonstrate agency — which is evidence the **scripted
   proxy is the wrong instrument**, not (yet) that timed human intervention is worthless.

2. **The load-bearing scale signal is real — it just lives on the plan-vs-no-plan axis, not
   active-vs-static.** `static − passive` is **−7 / +37 / +54** across 9v9/18v18/36v36 (AvA): passivity
   actually *wins* at 9v9 (the defender's edge at small scale — the attacker crosses the gap under fire)
   but is **annihilated at scale** (1% at 36v36). That is precisely the "concentrate and defeat-in-detail
   rises with numbers" thesis — executing a plan vs sitting passive is worth **+54 pts at 36v36 and grows
   monotonically**. Having/executing a doctrine matters enormously and scales; scripted micro-intervention
   on top of an already-good plan adds nothing.

**Decision → still the origin R19b failure branch; Phase B not authorized on the *scripted*-intervention
claim.** The maintainer chooses among (given the directional stance + unfinished combat model):

- **(A) Interrogate/strengthen the intervention policy, re-measure (cheap).** The scripted policy may be
  re-targeting to wings that don't matter in a symmetric mirror, or committing early in a way attrition
  washes out. If a stronger closed-form policy still nets ~0, that's strong evidence the *scripted* route
  is exhausted.
- **(B) Retire the scripted `active − static` gate; move agency to the human-in-the-loop (B4/B5) and
  measure *felt* agency, with the strong `static − passive` scaling as the quantitative backbone
  (recommended).** The scripted proxy has failed twice; the honest remaining agency question is whether a
  *human* reading doctrine + intervening wins/feels-in-control — which needs the player verbs + legibility
  UI, not another scripted sweep.
- **(C) Reflex-posture-gating (reserved knob)** — lower priority now: passivity is *already* punished at
  scale, so the reflex isn't masking a plan-vs-passive edge here.

**What is NOT in question after this gate:** default plan execution is a large, scale-rising win over
passivity vs a competent (plan-executing) enemy. The battleplan *layer* earns its place; the *scripted
intervention numerator* does not, and should probably stop being the gate. Reproduce via
`.context/b3-regate.sh` (resumable) + `.context/b3-pilot.sh`.
