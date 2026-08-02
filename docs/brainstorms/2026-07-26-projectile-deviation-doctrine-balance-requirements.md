---
date: 2026-07-26
updated: 2026-08-02
topic: projectile-deviation-doctrine-balance
status: adopted into Foundation A as a behaviour-enabling mechanic; doctrine-balance use retired
---

# Projectile Deviation — Weapon-Design Feature (balance-lever use RULED OUT)

> **STATUS (updated 2026-08-02):** The R0 spike ruled deviation OUT as the doctrine-balance lever (it reverses
> sign with scale — see `docs/playtest-notes/2026-07-26-deviation-balance-spike.md`). Per the
> later Foundation-A decision, deviation now belongs inside the autonomous-combat scenario ladder as
> the range-uncertainty half of evasive approach behaviour. R1–R5 remain the mechanic reference. R6,
> doctrine soft-edge targets, and B3 sequencing are retired.


## Problem Frame

Foundation A needs a light squadron to approach an isolated heavy with minimal losses through a
combination of target difficulty and active physical evasion. Current long-range fire is geometrically
perfect once aim is solved, so a distant shot does not become less certain with flight distance and a
small course correction can have an all-or-nothing relationship with a slow projectile.

Deviation is therefore not a generic accuracy nerf or a doctrine counter. It supplies predictable
range-dependent uncertainty that active evasion can exploit. Its acceptance question is whether the
light approach and long-range exchanges become readable and survivable while close-range fire remains
dangerous. The July doctrine spike is retained as evidence that global win-rate movement is not a valid
acceptance proxy: formation density reversed the result as scale increased.

## Solution Direction

Introduce **projectile deviation**: a per-gun accuracy stat (measured in fractions of a degree) that
applies a bounded random **angular offset to each fired projectile's vector at the muzzle**. Because
`linear miss ≈ angular deviation × flight distance`, deviation makes fire **unreliable in proportion to
range** — purely through geometry, no range-lookup. Distant fire scatters more while close-range fire
remains comparatively reliable. It also opens a real
weapon design axis: **fire-rate ↔ accuracy** (light brawlers spray with high deviation; precision
long-range guns trade rate of fire for a tight cone).

Deviation is mechanically **orthogonal to the existing evasion resolver**: evasion
(`KineticImpactResolver`) is a
*range-independent probabilistic negation at impact* (a small ship dodges an on-target round);
deviation is a *range-dependent geometric scatter at the muzzle* (the round physically flies off-axis
and may never reach the target box).

```
                        muzzle  ──────── flight ────────►  target
Deviation (NEW):   ±angle offset here → scatter widens with range → geometric miss at long range
Evasion (EXISTS):                                          ↑ probabilistic negation AT impact (flat vs range)
```

## Requirements

**Historical de-risking spike (complete)**
- R0. **RAN 2026-07-26 → VERDICT: deviation is NOT a viable balance lever**
  (`docs/playtest-notes/2026-07-26-deviation-balance-spike.md`). It helps the closer at 9v9 (Assault
  4%→22% at dev5, elimination-clean, Assault-mirror fair 50/50) but **reverses sign at 18v18** (Assault
  20%→2%) — the density-absorption counter-force dominates at scale — so it cannot produce soft edges
  across the scale ladder. The Skirmish mirror also degrades into a 52%-draw kite-to-clock stalemate.
  **⇒ do NOT build deviation as the R10 solution.** R6 (the balance use) is blocked on this lever; the
  deviation mechanic (R1–R5) instead proceeds inside Foundation A. Notable side-finding: the
  Assault self-mirror is already fair + elimination-decided (headroom), so a B3 agency re-gate on a
  self-mirror may need no balance detour at all.
- R0-orig (superseded). The original throwaway doctrine-balance experiment and structural-knob
  comparison are fully recorded in `docs/playtest-notes/2026-07-26-deviation-balance-spike.md`; they
  carry no remaining task or sequencing authority.

**Deviation mechanic**
- R1. Each gun carries a `deviation` accuracy stat expressed in fractions of a degree (stored as an
  angle; 0 = perfectly accurate).
- R2. On firing, the projectile's **launch velocity vector is rotated** by a random offset drawn
  uniformly from `[−deviation, +deviation]` (bounded uniform — "up to ± that amount"), applied once at
  spawn. The launch bearing is the *slewed turret facing* (`turretBody.rotation`, gated by
  `aimTolerance`), not the raw lead-solver `angleToTarget` — see Dependencies for the exact site.
- R3. The random draw is taken from the **same per-shot `Random`** already consumed at spawn
  (`nextProjectileRandom()`), so the same `(scenario, masterSeed)` reproduces the same shots (R7
  determinism / replayable sweeps). It must be a *single* draw off that one `Random` instance — no
  extra `nextProjectileRandom()` call, which would advance the per-projectile ordinal and shift every
  later shot's sub-seed.
- R4. A gun with `deviation = 0` (all currently-authored weapons) consumes **no extra draw** and
  behaves byte-identically to today — the combat-RNG stream and impact goldens are unchanged
  (regression tripwire), matching how `dragK` / `ammoType` defaults preserve legacy.

**Weapon design axis**
- R5. Deviation is authorable per weapon so light/short-range weapons can run high deviation and
  precision/long-range weapons low deviation — the fire-rate ↔ accuracy tradeoff. (Actual per-weapon
  values are a tuning task, not fixed here.)

**Retired balancing use**
- R6. **RETIRED.** Do not tune deviation to an Assault↔Skirmish win-rate target. Foundation A authors
  weapon-specific values against evasive-approach, target-size, close-range danger, and deterministic
  replay criteria; later doctrine balance consumes the resulting mechanic as fixed input.

## Success Criteria

- Weapon-authored deviation produces increasing geometric dispersion with range and preserves dangerous,
  comparatively reliable close-range fire.
- In Foundation A's isolated-heavy gate, bounded light-ship evasion measurably converts distant fire
  uncertainty into approach survivability without turning the approach into arbitrary zig-zagging.
- Target size and formation density remain observable interaction effects rather than being hidden by a
  global miss roll; any neighbour-hit absorption is recorded in scenario telemetry.
- A zero-deviation gun remains byte-identical, and authored-deviation scenarios replay identically per
  `(scenario, seed)`.
- Values pass under the curated real roster and real damage model; a doctrine win-rate change neither
  passes nor fails this mechanic.

## Scope Boundaries

- **Foundation-A range uncertainty.** Deviation supplies weapon-authored geometric scatter; active ship
  evasion is a separate behaviour but the two are accepted together in the light-approach scenario.
- **No evasion-resolver change.** `KineticImpactResolver`'s impact-time evasion roll is untouched.
- **No geometric dodge-volume model.** Foundation A may add bounded physical course correction, but does
  not require modelling a dodge-area saturation volume or proximity miss mechanic.
- **No doctrine structural knobs.** Starting separation and Assault spread are scenario/formation
  concerns, not fallbacks for tuning deviation.
- No new UI. Deviation is a sim/weapon-stat change; any accuracy readout is a later concern.

## Key Decisions

- **Angular offset at the muzzle, not a range-lookup miss table:** range-dependent unreliability falls
  out of geometry (`miss ≈ deviation × distance`), so kiting is punished with no special-casing and the
  lead-aim/drag physics stay the single source of truth for the shot.
- **Bounded uniform `[−d, +d]`, not Gaussian:** matches the "up to ± that amount" spec and is a single
  cheap deterministic draw.
- **Gate the RNG draw on `deviation > 0`:** the only way to keep legacy fleets byte-identical (R7); an
  unconditional draw would perturb every existing scenario's combat stream and re-pin every golden.
- **Behaviour first, doctrine balance later:** deviation is accepted through Foundation A's evasive
  approach and real-combat gates; doctrine outcomes cannot substitute for those observations.
- **Integrated Foundation-A feature (decided 2026-08-02):** R1–R5 are implemented and tuned alongside
  target motion, active evasion, weapon roles, and the curated roster rather than as an independent
  balance task.

## Dependencies / Assumptions

- **Injection point (corrected, code-verified):** the bullet's launch vector is computed in
  `Gun.spawnBullet` (`features/game/impl/.../data/Gun.kt`) as
  `SceneOffset(speed,0).rotate(turretBody.rotation)`, with `initialRotation = turretBody.rotation` and
  `initialVelocity = muzzleVelocity + shooterVelocity()`; the RNG is a per-shot
  `nextProjectileRandom(): () -> Random` consumed there (line ~106). Deviation rotates `muzzleVelocity`
  (and, decide, `initialRotation`) by the offset *before* adding `shooterVelocity()`, drawn from that
  same `Random`. **Not** `Turret.kt` / `angleToTarget` — that variable only feeds the slew target and
  the `aimTolerance` fire gate, never the launch vector (the earlier doc draft named the wrong site).
- Stat home is the per-gun `GunData` (verified: holds `aimTolerance` as an `AngleRadians` with
  `AngleRadiansSerializer`, reload, burst timing) — the closest precedent — and/or the projectile
  config; exact field placement is a planning detail.
- Foundation A's harness must record shot distance, intended target, actual collision target, and miss
  outcome in the reference gates so range scatter and neighbour-hit absorption can be distinguished.
- **LOAD-BEARING RISK:** range scatter and target density interact. A projectile that misses its intended
  target may strike a neighbour (`Bullet.onCollisionDetected`), so a dense formation can absorb scatter
  while a dispersed formation presents gaps. Characterize this across the varied Foundation A geometry;
  do not assume deviation benefits one tactical posture uniformly.
- Burst/HE does **not** leak here: burst geometry is ship-local and terminal on hull contact, so a shot
  that misses a hull into open space deposits zero splash. The only leak is the neighbour-hit path
  above (dense formations), not proximity splash.

## Outstanding Questions

### Resolve Before Planning
- None in this child specification; Foundation A planning owns integration ordering and thresholds.

### Deferred to Planning
- [Affects R1][Technical] Field placement: `deviation` on `GunData` vs `ProjectileStats`, and the
  angle unit/serializer (reuse `AngleRadiansSerializer`, author in degrees?).
- [Affects R2][Technical] Exact rotation of the muzzle vector in `Gun.spawnBullet` while preserving
  inherited shooter-velocity and drag/lead behaviour.
- [Affects R5][Tuning] Which curated weapons receive which deviation values, characterized against
  target size, flight range, and close-range reliability rather than doctrine win rate.

## Next Steps

No independent plan. Carry R1–R5 into Foundation A implementation planning and validate them through
that plan's isolated-heavy gate before the staged condition-change gate.
