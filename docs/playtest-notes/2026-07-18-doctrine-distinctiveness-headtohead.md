# Doctrine Distinctiveness — Assault vs Skirmish Head-to-Head

**Date:** 2026-07-18 · **Status:** DONE · **Verdict:** the doctrines are now **clearly distinct** (the
goal), but **badly imbalanced** — dispersed ranged **Skirmish hard-counters concentrated Assault
~80–94% at every scale**, won by elimination (not the clock). Engine confirmed fair (self-mirrors
~50/50). Balancing to soft edges (R10) is the next tuning problem.

## Why this ran

After Tier-1 plan-driven formations (Assault concentrates, Skirmish disperses) landed, the question was
whether Assault and Skirmish are now *meaningfully different* in a real fight (they previously spawned
from the identical layout and felt the same). Measured via the new `--enemy-plan` harness param: both
sides execute a plan (`plan-static`, faithful), formation-shaped, R20 clock on, 100 seeds, ticks 40000,
across the mirror ladder.

## Results (VICTORY% = the first-named doctrine's win rate, player side)

| scale | Assault vs Skirmish | Skirmish vs Assault | cap-hit% |
|---|---:|---:|---:|
| 9v9 | **4%** | **94%** | ≤6 |
| 18v18 | **20%** | **82%** | ≤8 |
| 36v36 | **10%** | **93%** | ≤2 |

**Fairness controls (self-mirror, expect ~50/50):** Assault-v-Assault 51/48, Skirmish-v-Skirmish
49/40/11(draw) — the mirror engine has **no side bias**; the asymmetry above is real doctrine effect,
not a bug.

## Reading

- **Distinct: yes.** Formations + role behaviour make the two doctrines play completely differently —
  the "they feel the same" problem is solved.
- **Balanced: no.** Skirmish **hard-counters** Assault ~80–94% at all scales — nowhere near the soft
  ~60–65% edges R10's pentagram wants. A dispersed screen kiting at Far range shreds a concentrated
  wedge that must cross the doubled ~10 km gap under fire; concentration makes the Assault fleet a
  *fatter target* for ranged fire, and Close posture means it eats damage all the way in.
- **Not a clock artifact.** cap-hit ≤8% — Skirmish wins by *elimination* (kiting the assault to death),
  not by running out the timer. Genuine tactical dominance.
- Slight scale wrinkle: Assault does best at 18v18 (20%) vs 9v9/36v36 (4/10%) — mass helps it close a
  little, but not enough.

## Implications / next

The formation lever **works** — doctrine choice now matters a lot. But the roster is a hard counter,
not a soft-edged triangle. To reach R10 soft edges, balance work is needed, e.g.:
- give Assault a way to **punish kiting** (faster closure, a shorter start gap for the aggressor, or
  Close-range burst that rewards reaching contact), and/or
- give Skirmish a **downside** (kiting cedes ground → a clock/objective penalty; weaker sustained DPS),
- reconsider the doubled start distance (it heavily favours the ranged/kite side).

Data: `.context/h2h/` (regenerable via `.context/h2h-sweep.sh`). Complements the agency-gate FAIL
(`2026-07-15-battleplans-phaseA-agency-gate.md`): agency (active−static) is dead vs a passive enemy, but
doctrine *choice* is a strong lever once formations differentiate the plans.
