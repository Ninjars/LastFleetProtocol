---
date: 2026-07-04
topic: t2-salvo-aggregation-decision
status: decided
---

# T2 — Salvo Aggregation: Decision Record

**Question (design doc §8 T2):** are projectiles simulated individually and only *displayed*
as salvo tracks, or simulated as salvo objects that resolve statistically on arrival?

**Decision: RESOLVED — individual per-projectile simulation is the model.** Statistical
salvo-object resolution is **rejected** as a simulation approach for skirmish scope.
Display-side grouping is a pure presentation option, currently not even needed.

## Why (and why now)

T2's own text said it "must be decided before the impact phase builds on it." The impact
phase (Phase 3, merged) built on individual projectiles — this record ratifies that
explicitly rather than leaving the question open under a fait accompli.

### 1. The impact model's currency is per-projectile geometry

Every load-bearing Phase 3 mechanic consumes facts that only exist per shell
(`KineticImpactResolver.kt`, `Bullet.kt`):

- **Ricochet** — incidence angle vs the struck segment's world-space surface normal
  (`cos(incidence) < hardness × 0.05`).
- **Penetration** — drag-decayed `currentPenetration` from that shell's actual flight.
- **Burst placement** — the contact point advanced by pierce depth in ship-local frame;
  which modules die depends on where *that* round hit.
- **Evasion / to-hit** — rolled once per ship per projectile via a deterministic latch
  (prevents re-rolls on lingering overlap), threaded on seeded RNG for replay fidelity.
- **AP/HE outcome split** — five-way per-round outcome (Miss / Ricochet / NoFuse /
  Overpenetrate / Burst) drives both the damage story and the event narration.

A statistical salvo object would have to *fake* every one of these — synthesizing hit
distributions, incidence angles, and module placement — to feed the same impact model. That
is more code, not less, and it converts the "damage tells stories" pillar into "damage rolls
tables." Rejecting it is a design statement, not just an engineering one.

### 2. Determinism is built per-projectile

The replay/digest guarantee (harness plan R2, design doc I3) rides on per-projectile seeded
draws in a fixed order. Aggregation would change the RNG stream structure and invalidate
the replay-identity approach that Phase 3's tests already rely on.

### 3. The display half resolved itself by lighter means

Phase 1 shipped **individual bullet blips with velocity-gradient tails** — cosmetic salvo
reading, no clustering — and passed its legibility checkpoint with salvo flight in the
2–6 s band. "Grouped display" as an actual clustering system was never needed. It remains
available as pure presentation work (no sim implications) if future projectile volume
demands it — most plausibly the Tier 3 horizon (massed missiles, strike craft), which is
also the only context in which aggregation would be worth rediscussing at all, as a *new
weapon-type* decision rather than a reopening of this one.

## The perf guardrail (the surviving live concern)

Current envelope, from `turret_guns.json` fire rates × 2–6 s flight times across the
validation fleet: **~70–210 concurrent bullets** in a hot 9v9, colliding per-frame via
circle-mask vs `HullCollider` with **no pooling, no broad-phase partitioning** — worst case
roughly 4k collision tests/frame. Fine on desktop today; latent risk for mobile 60 fps (M1)
and for the harness's ≥50× real-time target.

**Guardrail:** if measurement (harness U1/U5 reports projectile cost share; any future
mobile pass) shows projectile collision dominating the budget, the mitigation ladder is
**semantics-preserving optimizations only** — bullet pooling, broad-phase spatial
partitioning, cheaper collision masks. Statistical resolution is explicitly **not on the
ladder**. If the ladder is ever exhausted, that is a design-doc-level event, not a quiet
engineering swap.

## Checked and immaterial

- **Spinal weapons plan (2026-07-03-001):** micro-arcs are mount-arc enforcement; spinal
  mounts fire the same `Bullet` class. No projectile-model change; its ≥80 % fire-rate
  utilisation target *assumes* shot-per-projectile.
- **Battleplans (2026-07-04 brainstorm):** doctrine layers sit above squadrons; no contact
  with projectile representation.

## Fold-backs (applied in this change)

- `game_design.md` §8 T2 → marked resolved, pointing here.
- Harness plan: U1/U5 projectile-cost reporting now feeds this guardrail (was "informs the
  T2 decision").
