# Projectile-Deviation Balance Spike (R0) — VERDICT: deviation is NOT a viable balance lever

**Date:** 2026-07-26 · **Status:** DONE · **Type:** throwaway de-risking spike (R0 of
`docs/brainstorms/2026-07-26-projectile-deviation-doctrine-balance-requirements.md`).

**Verdict:** Projectile deviation **does not** soften the Assault↔Skirmish edge across the scale ladder.
It helps the closer (Assault) at 9v9 but **reverses sign at 18v18** (makes Assault *worse*), by
elimination not clock. The density-absorption counter-force (adversarial review's load-bearing risk) is
real and dominates at scale. Deviation therefore cannot be the R10 balance lever. **The de-risking
spike succeeded: it stopped a full mechanic build on a false premise.** (Deviation-the-feature may still
be built on its own track per the standalone-feature decision — but NOT as the balance solution.)

## Method

Throwaway global per-shot gun deviation (`SpikeDeviation.radians`, uniform ±dev applied to the launch
vector in `Gun.spawnBullet`, fed from `SPIKE_DEVIATION_DEG` env). Both sides symmetric. Player runs
`plan-static` (faithful), enemy runs its plan, R20 clock on, 50 seeds/cell, ticks 40000. Baseline
(dev=0) = the 2026-07-18 head-to-head. Scripts: `.context/spike-sweep{,2,3}.sh`; data `.context/spike/`.

## Results

**9v9 — deviation HELPS the closer (WIN% = first-named doctrine, player side):**

| dev° | A-vs-S WIN% | S-vs-A WIN% | ~Skirmish dominance | cap% | draw% |
|---:|---:|---:|---:|---:|---:|
| 0 (base) | 4 | 94 | ~95% | ≤6 | 0/11 |
| 2.5 | 18 | 56 | ~67% | 6/26 | 4/18 |
| 5 | 22 | 62 | ~67% | 8/18 | 6/8 |
| 8 | 16 | 44 | ~60% | 24/32 | 20/14 |
| 12 | 28 | 38 | ~54% | 40/32 | 26/14 |

At 9v9, dev ~2.5–5° drops Skirmish dominance ~95%→~65% *by elimination*; above ~8° it decays into the
forbidden clock/draw artifact (cap 24–40%).

**18v18 — deviation REVERSES, makes Assault worse:**

| dev° | A-vs-S WIN% | S-vs-A WIN% | ~Skirmish dominance | cap% |
|---:|---:|---:|---:|---:|
| 0 (base) | 20 | 82 | ~81% | ≤8 |
| 2.5 | 2 | 98 | ~98% | ≤6 |
| 5 | 2 | 92 | ~95% | ≤6 |

Both values push Skirmish from ~81% to 92–98% dominance — the opposite sign to 9v9 — by elimination
(cap ≤6%). The concentrated Assault wedge is a fatter target at scale: scattered Skirmish fire still
connects, while Assault's own scatter into the wider dispersed screen wastes into gaps.

**Fairness / self-mirror (dev5, 9v9):**
- Assault-v-Assault: **50 / 0 draw / 2 cap** — fair, elimination-decided (no side bias). ✓
- Skirmish-v-Skirmish: 22 win / 26 loss / **52 draw / 64 cap** — a mutual kite-to-clock stalemate;
  win/loss balanced (no side bias) but a draw-festival.

## Spike criteria (a)–(d)

- **(a) edge → ~60/40:** at 9v9 only; **fails at 18v18** (reverses). ✗ across scale.
- **(b) right reason (elimination):** yes at 9v9 dev≤5; decays to clock above ~8°.
- **(c) density-absorption cancels/reverses:** **CONFIRMED at scale** — the load-bearing risk is real.
- **(d) fairness:** no side bias (Assault mirror 50/50); Skirmish mirror becomes clock-draws.

## Implications

1. **Deviation ≠ the balance lever.** Scale-dependent sign reversal means it cannot deliver soft edges
   across 9v9/18v18/36v36. Do not build the deviation mechanic *as the R10 solution*.
2. **The density insight is a real combat-model property** — concentration is punished at scale by
   scattered fire filling the volume. Relevant when deviation is later built as a standalone feature.
3. **B3 may not need this detour.** The Assault self-mirror is already fair + elimination-decided
   (50/50, headroom) — an Assault-v-Assault agency re-gate has room for an intervention delta **now**,
   without any balance work (supports the product-lens review). Open decision: structural-lever balance
   first, vs. proceed to B3 and re-gate on the fair self-mirror.

## Follow-up lever: TURRET ARCS (spike) — PROMISING, passes the scale test

Same-day spike of the alternative anti-kite lever: a global rear-blind firing arc (`SpikeArc` +
`Ship` turret ctor + `Main.kt` env `SPIKE_ARC_DEG`, forward half-cone), reusing the existing
`TurretArc` infra (per-turret `defaultFacing`/`minArc`/`maxArc`, authored null = free 360° today).
Thesis: a *fleeing* ship faces its travel direction (`ShipNavigator`: moving→face-travel,
station→face-target), so limited rear coverage means it can't fire on a pursuer — the kite is punished
geometrically. 50 seeds/cell, both dirs, 9v9 + 18v18. Data `.context/arcspike/`. Skirmish-dominance =
how often the ranged doctrine wins (baseline ~95% @9v9, ~81% @18v18):

| arc (rear-blind) | 9v9 Skirmish-dom | 18v18 Skirmish-dom | cap/draw |
|---|---|---|---|
| none (base) | ~95% | ~81% | low |
| ±160° (40° blind) | ~84–90% | ~64–72% | low |
| ±135° (90° blind) | ~68–76% | ~56–76% | cap 4–14 / draw 0–12 |
| ±110° (140° blind) | inconsistent (62 vs 8) | chaotic | cap 16–26 / draw 12–20 |

**Verdict: arcs soften the edge at BOTH scales** (arc135: ~95%→~70% @9v9, ~81%→~66% @18v18) — they
**pass the scale test deviation failed** (deviation reversed at 18v18). Sweet spot ≈ ±135–150°; ±110°
is too tight (lethality collapses → clock chaos). Caveats: (i) rear-blind arcs dip lethality → some
cap/draw inflation, but measured under **plan-static AI that never turns to bring guns to bear**, so
it's a *floor* — arcs reward facing/positioning (a player or turn-to-fire AI recovers lethality, adding
tactical depth); (ii) direction asymmetry at n=50 needs a self-mirror fairness check with arcs.
**Recommendation: pursue turret arcs as the balance lever** (author per-turret arcs into ship design,
likely doctrine/ship-class-differentiated), refine ~±145°, add the fairness + turn-to-fire checks.

## Cleanup

Throwaway code is uncommitted and must be reverted before real work: `SpikeDeviation.kt` (new),
`Gun.spawnBullet` edit, `Main.kt` env read. Data/scripts under `.context/spike/` are persisted +
gitignored. 36v36 not run (9v9→18v18 reversal is already decisive; 36v36 would extend the 18v18 trend).
