# Battleplans Phase-A Agency Gate — Pre-Registration + Pilot

**Date:** 2026-07-15 · **Status:** PRE-REGISTERED (pilot done; **full sweep + verdict PENDING** — the
go/no-go for Phase B is a checkpoint brought to the maintainer, not self-certified). · **Plan:**
`docs/plans/2026-07-12-001-feat-battleplans-doctrine-plan.md` Unit A6.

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

**PENDING** — awaiting maintainer go-ahead to launch the 3×3×100 sweep (the 36v36 rung is ~16× the
per-tick cost of 9v9 and runs as a background job; it should not run unattended without sign-off on the
thresholds above). To run:

```shell
# per rung × scale (100 seeds), gate mode; fixed --ticks across scales:
./gradlew :tools:sim-runner:run --args="--scenario mirror-9v9  --seeds 0..99 --ticks 40000 --player-admiral <rung> --plan assault --out sweep/<rung>-9v9"
./gradlew :tools:sim-runner:run --args="--scenario mirror-18v18 --seeds 0..99 --ticks 40000 --player-admiral <rung> --plan assault --out sweep/<rung>-18v18"
./gradlew :tools:sim-runner:run --args="--scenario mirror-36v36 --seeds 0..99 --ticks 40000 --player-admiral <rung> --plan assault --out sweep/<rung>-36v36"
```

| scale | passive win% | plan-static win% | plan-active win% | **agency = active − static** | cap-hit% (active) | win-by-timer% |
|---|---:|---:|---:|---:|---:|---:|
| 9v9 | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ |
| 18v18 | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ |
| 36v36 | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ |

36v36 decision-tick cost: _pending_. Passive-reflex re-concentration at 36v36: _pending_.

## Verdict

**PENDING** the full sweep + maintainer review of the pre-registered thresholds.
