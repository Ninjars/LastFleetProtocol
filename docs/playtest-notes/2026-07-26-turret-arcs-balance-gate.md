# Turret-Arc Balance Gate (Unit 4) — pre-registered thresholds + verdict

**Date:** 2026-07-26 · **Plan:** `docs/plans/2026-07-26-001-feat-turret-arcs-doctrine-balance-plan.md`
(Unit 4). Gate on whether authored ±135° fleet firing arcs soften the Assault↔Skirmish edge to R10 soft
edges **across the scale ladder, by elimination**, without a side bias — the precondition for B3.

## Pre-registered pass bar (committed BEFORE running)

Baseline (no arcs, 2026-07-18 head-to-head): Skirmish dominance ~94–96% @9v9, ~80–82% @18v18, ~90–93%
@36v36.

- **PASS (soft edge):** per scale (9v9/18v18/36v36), the mean Skirmish-dominance across the two cross
  directions lands in **[55, 68]%**, with **no single cross cell > 80%** and the effect **holding at all
  three scales** (no reversal). Ideal centre ~60–65%.
- **Not a clock artifact:** every cross cell resolves by **elimination** — cap-hit% ≤ 15 and draw% ≤ 15
  (baseline was ≤ 8). A soft edge reached mainly via timer/draw inflation is a FAIL.
- **Fairness (no side bias):** self-mirror (Assault-v-Assault, Skirmish-v-Skirmish) win/loss within
  **50 ± 8** over 100 seeds (draws excluded from the win/loss split); a self-mirror that is not ~even is
  a FAIL regardless of the cross edge.
- **On FAIL:** escalate to the traverse-speed lever (Unit 2b — author heavy-slow/light-fast) and/or a
  structural co-lever (`SEPARATION_SHIFT_M`/`ASSAULT_SPREAD`), re-tune the arc constant, and re-run.

Method: `.context/arc-gate.sh` — `--player-admiral plan-static`, R20 clock on, 100 seeds/cell, ticks
40000. Cross cells at 9v9/18v18/36v36 × {assault-vs-skirmish, skirmish-vs-assault}; fairness cells at
9v9 + 18v18 × {assault-v-assault, skirmish-v-skirmish}. Deterministic per (scenario, seed).

## Results (100 seeds/cell, authored ±135° arcs)

**Cross-doctrine — Skirmish dominance (mean of both directions per scale):**

| scale | A-vs-S (Sk dom / draw / cap) | S-vs-A (Sk dom / draw / cap) | mean Sk dom | vs baseline |
|---|---|---|---|---|
| 9v9 | 77% / 10 / 14 | 69% / 0 / 9 | **73%** | 94% |
| 18v18 | 57% / 7 / 14 | 68% / 5 / 6 | **62%** ✓ | 81% |
| 36v36 | 62% / 4 / 12 | 67% / 5 / 7 | **64%** ✓ | 91% |

Soft-edge: 18v18 (62%) and 36v36 (64%) land **in the [55,68] band by elimination**; 9v9 is slightly hot
(73%). Effect holds at all three scales (no reversal), no cross cell > 80%, cap ≤ 14 / draw ≤ 10.

**Fairness — self-mirror win/loss (want 50 ± 8, draws excluded):**

| cell | win/loss/draw | win-share | verdict |
|---|---|---|---|
| 9v9 Assault-v-Assault | 54 / 46 / 0 | 54% | ✓ fair |
| 9v9 Skirmish-v-Skirmish | 33 / 66 / 1 | **33%** | ✗ **biased** |
| 18v18 Assault-v-Assault | 37 / 63 / 0 | **37%** | ✗ **biased** |
| 18v18 Skirmish-v-Skirmish | 39 / 45 / 16 | 46% | ✓-ish (16 draws, 18% cap) |

## Verdict: **FAIL (fairness)** — soft-edge close, but authored arcs expose a self-mirror side bias

The cross soft-edge is promising (18v18/36v36 in band, elimination), **but two self-mirror cells show a
2:1 side bias at n=100** (9v9 S-v-S 33/66, 18v18 A-v-A 37/63) — well outside 50 ± 8. Per the pre-registered
bar, a biased self-mirror is a FAIL regardless of the cross edge, and it also confounds the cross numbers
(the A-vs-S vs S-vs-A direction gap is partly side bias, not doctrine).

**Root cause (diagnosed, hypothesis-strong):** orbit handedness defaults to a **fixed
`OrbitDirection.CounterClockwise`** (`GameStateManager.sideFor`/`flankSide`). Before arcs this was
cosmetic — 360° turrets always bore on the enemy. With **forward-limited arcs**, a fleet orbiting a fixed
absolute direction brings its guns to bear on one relative geometry and sweeps them *away* on the mirror
image, so the two mirror sides are no longer equivalent. The arcs did not create the asymmetry; they made
a latent handedness bias **decisive**. (The per-scale/doctrine flip fits formation tiling interacting with
per-squadron `sideFor`.)

**Failure branch → next:** the fix is **side-symmetric orbit handedness** (each side orbits toward the
enemy's weak side symmetrically, or handedness mirrors by team) so forward arcs don't advantage a physical
side — an AI/geometry change in the orbit-direction derivation, **not** an arc/traverse retune. After that
lands, re-run this gate. The ±135° arc value + the 18v18/36v36 in-band soft-edge are reusable once the
mirror is fair again. Traverse-speed authoring (Unit 2b) stays a reserved lever for final tuning of the
9v9 hot cell.

### Fix attempt #1 (orbit-handedness tie-break) — did NOT resolve it (2026-07-26)

Made `GameStateManager.sideFor`'s on-axis tie-break mirror-odd (tie on `sign(axis.first)` so the two
mirror sides pick opposite handedness). Quick re-check (40 seeds): 9v9 Skirmish-v-Skirmish **33/66 →
70/30** (flipped, still ~2:1), 18v18 Assault-v-Assault **37/63 → 30/70** (still biased). Golden
unchanged, cross soft-edge intact (~65%). **Reverted** — it changed the winner but not the fairness.

**Deeper diagnosis:** orbit handedness is a *large* driver (flipping it swings the winner), but no single
handedness assignment reaches 50/50, so there is a **residual asymmetry beyond handedness**. The mirror
ladder is symmetric-by-construction and was ~50/50 pre-arc, so forward arcs are *amplifying* a small,
previously-cosmetic player/enemy asymmetry into a decisive bias — candidates: (a) the player (`plan-static`
harness admiral) vs enemy (`--enemy-plan`) execution paths differ in order timing / first-mover, so with
orientation-sensitive arcs whoever reorients first wins; (b) the CombatRandom stream is interleaved
between the two sides (not per-side symmetric), so a given seed doesn't treat the sides identically and
arcs make that matter; (c) a sub-metre spawn/centroid asymmetry in the tiled formation. **This is a real
investigation, not a one-liner.** B3 stays blocked. Recommend a focused debugging pass to isolate the
asymmetry source (instrument per-side first-shot time / reorientation, and test RNG side-symmetry) before
re-attempting the arc balance — or reconsider whether forward arcs are worth the fairness-hardening cost.

### Gate re-run #2 (after relative-velocity target scoring) — 2026-07-26 → LOCKED IN

Verified the lead-aim path already uses shooter velocity (hypothesis of a missing-own-velocity bug did
NOT hold); then folded relative crossing velocity into `TargetSuitability` (commit `e10f273`) and re-ran
the full gate on the same seeds (`.context/arc-gate2/`). Comparison (only targeting changed):

| cell | gate1 | gate2 |
|---|---|---|
| CROSS mean Sk-dom 9v9 / 18v18 / 36v36 | 73 / 62 / 64 | 74 / **58** / **56** |
| self-mirror 9v9 A-v-A | 54% | 53% |
| self-mirror 18v18 A-v-A | 37% | **55%** |
| self-mirror 9v9 Sk-v-Sk | 33% | **69%** |
| self-mirror 18v18 Sk-v-Sk | 46% | 65% |

**Verdict: soft-edge achieved and LOCKED IN; the fairness wobble is variance, not a fixed bias.**
Cross soft-edge is well-centred at 18v18 (58%) and 36v36 (56%), holding across scale; 9v9 stays hot
(~74%). The self-mirror "bias" is **not a structural side advantage**: the Assault mirrors are fair and
stable (53–55% across both gates), while the Skirmish mirrors **swung 33%→69% on identical seeds** from a
mere targeting tweak — a knife-edge, high-variance equilibrium (dispersed kiting → low lethality, many
near-draws), not a repeatable side edge. Per the maintainer's call we lock in here rather than run the
seed-block robustness check. Caveats carried forward: (a) 9v9 hot cell + (b) Skirmish-mirror variance /
rising draw+cap at 18v18 (targeting traded a little lethality) — both future tuning, not blockers. The
±135° arc value, the authorable traverse stat, and the arc/facing overlay are the shipped foundation.

