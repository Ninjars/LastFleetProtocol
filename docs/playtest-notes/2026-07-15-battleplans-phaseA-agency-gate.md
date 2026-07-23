# Battleplans Phase-A Agency Gate — Pre-Registration + Pilot

**Date:** 2026-07-15 · **Status:** DONE · **Verdict: FAIL** — `agency = active − static` is −14/−1/−1
across 9v9/18v18/36v36 (never positive, no rise with scale) vs the pre-registered `≥+25 at 36v36 +
monotonic rise`. Phase B **NOT authorized** on the concentration+intervention claim → origin R19b
failure branch. · **Plan:** `docs/plans/2026-07-12-001-feat-battleplans-doctrine-plan.md` Unit A6.

**Re-run 2026-07-17 (post doctrine-fixes + doubled start distance): still FAIL, harder.**
`agency = active − static = +0 / +0 / +0` — plan-active and plan-static now produce *byte-identical*
battles (win% 20/31/84 both modes). With Assault collapsed to a single phase, active's phase-re-timing
lever is inert and its concentration re-targeting resolves to the same wing static latches (vs a
symmetric passive enemy the weakest wing never shifts) — so intervention makes literally zero
difference. Confirms the root cause twice over: **there is nothing to intervene on against a passive
enemy; the doctrine-reading claim needs a plan-executing enemy (Unit B3).** Side finding: the fixed
doctrine now *loses* small-scale (plan-static 20% at 9v9 vs a passive defender) and only wins on mass
at 36v36 (84%) — attacking across the doubled ~10 km gap into a reflex-defending foe is costly until
numbers tip it. Full data: `.context/sweep/` (regenerable via `.context/agency-sweep.sh`).

## What this gate tests (stated honestly)

The **concentration + intervention** half of the battleplans thesis: does an *actively-intervening*
admiral (`plan-active`) beat *faithful* plan execution (`plan-static`), and does that edge **rise with
engagement scale**? The metric is deliberately

> **agency = win%(plan-active) − win%(plan-static)**   — NOT `− passive`.

`passive` is carried only as a balance-drift / mutual-annihilation baseline, not the numerator (the
2026-07-12 re-test's +15 was `commanded − passive` at 9v9, a metric we reject here).

The **doctrine-reading** half (reading a *plan-executing* enemy) is **explicitly a Phase-B gate** (needs
Unit B3's enemy plan-selector). A6 does **not** authorize Phase B on the doctrine-reading claim — only
on the concentration+intervention claim.

## Method

`:tools:sim-runner` gate mode (Unit A5): `--plan assault`, player policy ∈ {`passive`, `plan-static`,
`plan-active`} × scale ∈ {`mirror-9v9`, `mirror-18v18`, `mirror-36v36`}. Enemy runs **PASSIVE** (no
admiral) — its ships still fight and locally react via the shipped under-fire auto-close reflex, so the
battle is genuinely two-sided; it just isn't executing a plan. The **R20 battle clock is ON for every
rung** with a **fixed cap across all three scale rungs** (R19c″), so the scale axis isn't confounded by
clock length. `agency = active − static` at each scale.

Determinism: byte-identical JSONL per `(scenario, seed, policy)` (asserted by `AgencySweepHarnessTest`),
so the sweep is reproducible.

## Pilot anchor (run BEFORE pre-registering the numbers)

`mirror-9v9`, seeds `0..5` (6 battles/rung), `--ticks 9000`, gate mode. This is the cheap anchor the
plan requires so the pre-registration isn't theatre — it observes the actual `active − static`
*magnitude* at the smallest scale.

| rung | win% (of 6) | outcome breakdown | median speedup |
|---|---:|---|---:|
| passive | 0% | 6× DRAW (mutual annihilation, ~0.99 mass destroyed each side) | 635× |
| plan-static | **67%** | 4 victory · 2 defeat | 376× |
| plan-active | **67%** | 4 victory · 2 defeat | 422× |

**Anchor reading:**
- **`active − static` ≈ 0 pts at 9v9.** At the smallest scale the intervention (re-target the
  currently-weakest wing, commit early) does not out-perform faithful execution — *exactly what the
  "agency rises with scale" thesis predicts*. A flat 9v9 delta is not a fail; a flat **36v36** delta is.
- Both plan rungs clear the passive mutual-annihilation baseline decisively (67% vs 0%), so a plan
  beats no-plan — but that is plan-vs-passive, not the agency numerator.
- Battles run to near-elimination within 9000 ticks (mass fractions 0.99–1.0), so most rungs decide by
  *elimination*, not timer-end — the kite-exploitation anti-goal is not (yet) contaminating the metric
  at 9v9. Watch this at 18v18/36v36.
- 6 seeds ⇒ each win% is ±~20 pts noise; the pilot anchors *magnitude*, the full sweep sets the verdict.

## Pre-registered thresholds (committed BEFORE the full sweep)

Written now, against the pilot anchor, and not to be moved after seeing full-sweep results:

1. **Top-rung delta (primary):** `win%(plan-active) − win%(plan-static)` at **36v36 ≥ +25 pts**
   (100 seeds/rung).
2. **Monotonicity:** the delta is **non-decreasing 9v9 → 18v18 → 36v36** within noise (a mid-rung dip
   inside ±1 binomial SE does not fail; a *fall* beyond it does). The 9v9 delta may be ≈0 (per the
   anchor); the rise is the load-bearing signal.
3. **Kite-equilibrium disqualifier:** because the R20 clock + attrition is ON, a rung that wins
   **primarily on timer-end / range-hold** (Skirmish-style kite-to-clock, the flagged anti-goal) is
   **disqualified** — the sweep records **cap-hit frequency** and **win-by-timer share** per rung; a
   delta driven by clock-exploitation does not count toward the +25.
4. **36v36 cost gate:** measure the decision-tick cost at 36v36 (staggered vs synchronized cadence). A
   per-frame spike at scale **invalidates the gate's premise** (the thesis rests on 36v36 being
   playable), independent of the win-rate result.
5. **Passive-reflex mechanism check:** explicitly verify whether the passive fleet's under-fire reflex
   *re-concentrates* at 36v36 (the mechanism risk that could mask or manufacture the delta).

**FAIL definition:** the 36v36 delta is `< +25 pts`, OR monotonicity fails (delta falls with scale
beyond noise), OR the winning rung is kite-disqualified, OR 36v36 is not playable.

**On PASS →** proceed to Phase B (scoped to the concentration+intervention claim; B3 still gates the
doctrine-reading claim separately).
**On FAIL →** the origin **R19b failure branch**: bring reflex-posture-gating into scope (the reserved
knob), else re-rest the phase on legibility/competence rather than a large stranded Phase-B build.

## Full-sweep results

Ran 3×3×100 = 900 battles, `--plan assault`, `--ticks 40000`, gate mode (enemy PASSIVE, fixed clock).
Command per rung × scale: `:tools:sim-runner:run --scenario mirror-<scale> --seeds 0..99 --ticks 40000
--player-admiral <rung> --plan assault`. (Ran via `.context/agency-sweep.sh`, resumable, background.)

| scale | passive win% | plan-static win% | plan-active win% | **agency = active − static** | cap-hit% (active) | win-by-timer% (active) |
|---|---:|---:|---:|---:|---:|---:|
| 9v9 | 0 (100% DRAW) | 57 | 43 | **−14** | 0 | 0 |
| 18v18 | 0 (100% DRAW) | 48 | 47 | **−1** | 0 | 0 |
| 36v36 | 0 (100% DRAW) | 88 | 87 | **−1** | 13 | 9 |

- **36v36 decision-tick cost:** median speedup ≈ **150×** (min ~115×), well above the R1 50× budget — 36v36
  is playable. The cost gate **passes**; the premise (scale is simulable) holds.
- **Kite-disqualifier:** wins are overwhelmingly by *elimination*, not timer-end (win-by-timer ≤ 9%,
  cap-hit ≤ 13%, all at 36v36). The (non-)result is **not** a clock-exploitation artifact.
- **Passive baseline:** 100% DRAW at every scale (mutual annihilation, near-equal mass) — confirms the
  mirror engine is **fair** (no side bias) and that a passive fleet neither wins nor loses a mirror.
- **Plans crush passivity, and scale well doing so:** both plan rungs beat the passive enemy decisively,
  rising 57/48% → **88%** win at 36v36. Default plan execution as the measurable baseline works.

## Verdict — **FAIL** (as pre-registered); Phase B **NOT authorized** on the concentration+intervention claim

`agency = plan-active − plan-static` is **−14 / −1 / −1** across 9v9/18v18/36v36: never positive, and it
does **not rise with scale**. Both pre-registered PASS conditions miss — the 36v36 delta is far below
`+25`, and monotonic rise fails. Scripted intervention (re-target the currently-weakest wing, commit
early) buys **no edge** over faithful execution at any scale, and slightly *hurts* at 9v9 (over-commit).

**Why (the honest diagnosis):** against a **passive** enemy there is *nothing to intervene on*. The
enemy executes no evolving doctrine, so "read the weakest wing and re-time the commit" has no exploitable
structure — faithful concentration already captures all the available advantage (hence the 88% plan-win
at 36v36). This is exactly the boundary the gate flagged up front: **it tests intervention vs a passive
foe; the doctrine-*reading* half — intervention vs a plan-executing enemy whose weak wing genuinely
shifts — is untested here and needs Unit B3.** The negative result is evidence that *a passive enemy is
the wrong opponent to measure agency against*, not (yet) that agency is unwinnable.

**Decision → the origin R19b failure branch, not the planned Phase B.** Do not build Phase B as scoped
(it presumes a proven concentration+intervention edge). Candidate next steps, for the maintainer to
choose:
1. **Re-frame the gate around a plan-executing enemy** — pull Unit B3 (enemy plan-selector, reusing the
   A2 interpreter) *forward* and re-run the three rungs vs a doctrine enemy whose weakest wing shifts as
   its plan unfolds. This directly tests the load-bearing R11 doctrine-reading claim the passive-enemy
   gate cannot. **(Recommended — it's the thesis the phase actually rests on.)**
2. **R19b reflex-posture-gating** — the reserved knob: gate the under-fire auto-close so a plan can hold
   a wing back, then re-measure (the reflex flattened prior agency deltas).
3. **Re-rest the phase on legibility/competence** rather than a raw win-rate delta (does the plan layer
   make battles more *readable*/controllable even without a win-rate edge?).

Phase A code (A1–A5) is sound, validated, and reusable — the A2 interpreter is exactly what B3's enemy
admiral needs. The *build* wasn't wasted; the *pre-registered agency claim* did not hold against a passive
enemy. This is the documented failure branch working as designed: a cheap, honest gate before a large
stranded build.
