---
date: 2026-07-26
topic: projectile-deviation-doctrine-balance
---

# Projectile Deviation — Weapon-Design Feature (balance-lever use RULED OUT)

> **STATUS (2026-07-26):** The R0 spike ruled deviation OUT as the doctrine-balance lever (it reverses
> sign with scale — see `docs/playtest-notes/2026-07-26-deviation-balance-spike.md`). Per the
> standalone-feature decision, deviation remains a **tracked wanted feature** (the fire-rate↔accuracy
> weapon axis, R1–R5) for a later, independent build — this doc is now its spec, with R6 (balance use)
> and the B3-sequencing framing dropped. The doctrine-balance problem moves to a different lever
> (turret firing arcs — see the anti-kite exploration). Mechanic details (R1–R5, injection point,
> R7-gating) below remain the reference for building the feature.


## Problem Frame

The battleplans agency gate (Phase A) FAILED because agency was dead vs a passive enemy; the fix is
to re-run it vs a **plan-executing enemy** (B3). But the 2026-07-18 head-to-head
(`docs/playtest-notes/2026-07-18-doctrine-distinctiveness-headtohead.md`) showed the two MVP doctrines
are **hard-counters, not soft edges**: dispersed ranged **Skirmish beats concentrated Assault ~80–94%
at every scale**, won by elimination (kiting the wedge to death), engine confirmed fair
(self-mirrors ~50/50). A 90/10 matchup **plausibly compresses the agency delta's dynamic range** — in the gate
both player rungs (`plan-static`, `plan-active`) run the *same* doctrine vs the same enemy, so when the
matchup is nearly decided by doctrine there is little headroom for intervention to show. R10 wants soft
~60–65% edges.

**Epistemic caveat (review):** the *recorded* Phase-A FAIL (active−static ≈ 0) was measured against a
**passive** enemy — that is direct evidence for the "nothing to read" cause (which B3 fixes), and
**zero** evidence that doctrine *compression* suppresses the delta. Compression is a plausible
*hypothesis*, not a measured fact. The de-risking spike (R0) is therefore the gate on whether this
whole detour is warranted, and the sequencing question (does balance need to precede B3 at all, vs.
re-gating on an already-fair self-mirror) is an open decision, not settled here.

The root mechanical cause: long-range fire is currently **perfectly reliable**. A ship holding at
`FAR_RANGE_FRACTION = 0.9×` max range lands shots as accurately as one at point-blank, so kiting has
no accuracy cost — only upside. There is no in-fiction reason a gun should be pinpoint at maximum
range.

## Solution Direction

Introduce **projectile deviation**: a per-gun accuracy stat (measured in fractions of a degree) that
applies a bounded random **angular offset to each fired projectile's vector at the muzzle**. Because
`linear miss ≈ angular deviation × flight distance`, deviation makes fire **unreliable in proportion to
range** — purely through geometry, no range-lookup. This nerfs the Skirmish kite (longest flight →
widest scatter) while a closed-in Assault groups tightly, rewarding closure. It also opens a real
weapon design axis: **fire-rate ↔ accuracy** (light brawlers spray with high deviation; precision
long-range guns trade rate of fire for a tight cone).

Deviation is **orthogonal to the existing evasion system**: evasion (`KineticImpactResolver`) is a
*range-independent probabilistic negation at impact* (a small ship dodges an on-target round);
deviation is a *range-dependent geometric scatter at the muzzle* (the round physically flies off-axis
and may never reach the target box).

```
                        muzzle  ──────── flight ────────►  target
Deviation (NEW):   ±angle offset here → scatter widens with range → geometric miss at long range
Evasion (EXISTS):                                          ↑ probabilistic negation AT impact (flat vs range)
```

## Requirements

**De-risking spike (do this FIRST, before the full build)**
- R0. **RAN 2026-07-26 → VERDICT: deviation is NOT a viable balance lever**
  (`docs/playtest-notes/2026-07-26-deviation-balance-spike.md`). It helps the closer at 9v9 (Assault
  4%→22% at dev5, elimination-clean, Assault-mirror fair 50/50) but **reverses sign at 18v18** (Assault
  20%→2%) — the density-absorption counter-force dominates at scale — so it cannot produce soft edges
  across the scale ladder. The Skirmish mirror also degrades into a 52%-draw kite-to-clock stalemate.
  **⇒ do NOT build deviation as the R10 solution.** R6 (the balance use) is blocked on this lever; the
  standalone deviation feature (R1–R5) may still proceed on its own track. Notable side-finding: the
  Assault self-mirror is already fair + elimination-decided (headroom), so a B3 agency re-gate on a
  self-mirror may need no balance detour at all.
- R0-orig (superseded). The deviation *mechanic* (R1–R5) is a wanted standalone feature and is built regardless (decided
  — see Key Decisions). What the spike gates is the **balance use**: run a throwaway spike — hardcode a
  single deviation value on the mirror-ladder weapons and run **one** `.context/h2h-sweep.sh` pass,
  **alongside a structural-knob comparison run** (a run that instead lowers `SEPARATION_SHIFT_M` /
  loosens `ASSAULT_SPREAD`). The spike answers: (a) does the Assault↔Skirmish edge move toward ~60/40;
  (b) does it move for the *right reason* (elimination, not cap-hit/TTK inflation); (c) does
  **target-density absorption** cancel it (see Assumptions — a scattered shot into the concentrated
  wedge still hits a neighbour, while Assault's own scatter flies into the dispersed screen's gaps, so
  the density axis pushes *against* the range axis); (d) does self-mirror fairness hold with deviation
  authored. The spike verdict decides **whether balance-tuning must precede B3** (R6) and **which
  lever(s)** carry it — not whether deviation is built.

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

**Balancing use**
- R6. Author deviation onto the mirror-ladder fleet's weapons and iterate with `.context/h2h-sweep.sh`,
  tuning deviation (falling back to the reserved structural levers only if needed — see Scope) until
  the Assault↔Skirmish edge softens toward ~60/40 while self-mirrors stay ~50/50 and the win is by
  elimination, not the clock (cap-hit stays low).

## Success Criteria

- The Assault-vs-Skirmish and Skirmish-vs-Assault win rates move from ~80–94% toward **~55–65%** (soft
  R10 edge), at 9v9 / 18v18 / 36v36, without inverting into an Assault hard-counter.
- **Fairness invariant holds:** self-mirrors stay within a **stated band (e.g. 50 ± 5 over N seeds)**,
  re-baselined **with deviation authored** (deviation adds per-shot RNG variance, so the self-mirror
  spread must be re-measured, not assumed from the zero-deviation baseline) — deviation must not
  introduce a side bias.
- **Not a clock artifact:** the softened edge is still won by elimination; **cap-hit% and median TTK do
  not rise materially vs the head-to-head baseline**. Because deviation lowers long-range kill rate for
  both sides, a 60/40 reached via longer time-outs is the forbidden failure — if softening only arrives
  through cap-hits, the deviation value is over-tuned and a structural lever must share the load.
- **Gate matchup is actually soft:** the soft-edge target must hold across whichever doctrine pairings
  B3's composition-weighted selector can produce — not just the single Assault-vs-Skirmish cell tuned
  here (else the selector can converge on a still-dominant doctrine and the re-gate stays lopsided).
- **R7 preserved:** the no-deviation impact digest / goldens are byte-identical; a deviation sweep is
  reproducible per `(scenario, seed)`.
- Doctrine balance is soft enough that the later B3 agency re-gate has headroom for an intervention
  delta to register (the reason this work precedes B3).

## Scope Boundaries

- **Deviation-only kite-nerf.** Deviation ships purely as the range-reliability lever. It does **not**
  interact geometrically with evasion in this work; a high-deviation weapon simply misses more (its
  "hits on evaders" come later from rate-of-fire volume, not from spread catching jukes).
- **No evasion-resolver change.** `KineticImpactResolver`'s impact-time evasion roll is untouched.
- **Deferred — geometric "spray beats evasion".** Reworking evasion into positional juke/hitbox so a
  wide pattern saturates a dodge area is explicitly out (the richer vision, revisit later).
- **Deferred — lateral evasive behaviour for pursuing ships** (the user-stated *next* step after this):
  closing/pursued ships juking laterally to exploit attacker deviation is a separate follow-on mechanic.
- **Structural levers held in reserve, not the primary lever.** The scenario-only knobs from the
  head-to-head note — `SEPARATION_SHIFT_M = 2500` (doubled start gap) and `ASSAULT_SPREAD = 0.55`
  (concentration = fatter target) — stay available as fallback if deviation alone can't reach soft
  edges, but deviation is tried first.
- **B3 itself is out of this doc** — this is the R10 pre-work that unblocks it; B3 (composition-weighted
  plan-executing enemy + R18b) + the agency re-gate follow once edges are soft.
- No new UI. Deviation is a sim/weapon-stat change; any accuracy readout is a later concern.

## Key Decisions

- **Angular offset at the muzzle, not a range-lookup miss table:** range-dependent unreliability falls
  out of geometry (`miss ≈ deviation × distance`), so kiting is punished with no special-casing and the
  lead-aim/drag physics stay the single source of truth for the shot.
- **Bounded uniform `[−d, +d]`, not Gaussian:** matches the "up to ± that amount" spec and is a single
  cheap deterministic draw.
- **Gate the RNG draw on `deviation > 0`:** the only way to keep legacy fleets byte-identical (R7); an
  unconditional draw would perturb every existing scenario's combat stream and re-pin every golden.
- **Deviation first, structural levers second:** deviation is the mechanic the user wants and gives a
  principled in-fiction accuracy model; the scenario constants are a blunt fallback.
- **Deviation is a standalone feature, built regardless (decided 2026-07-26):** it is a wanted
  fire-rate↔accuracy weapon-design mechanic on its own merit; softening the doctrine matchup is a bonus
  outcome, not the sole justification. So R1–R5 are not gated on the balance spike — only R6 (the
  balance-tuning use) and the balance-precedes-B3 sequencing are.
- **Spike-first on the sequencing (decided 2026-07-26):** the recorded Phase-A FAIL measured a *passive*
  enemy, so "doctrine compression suppresses agency" is an untested hypothesis; the R0 spike's data —
  not assertion — decides whether balance-tuning must precede B3 or B3 proceeds in parallel.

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
- Measurement instrument `.context/h2h-sweep.sh` exists and emits the 3×2 cross-doctrine matrix at
  9v9/18v18/36v36 + self-mirror fairness controls (verified). Note: self-mirror controls currently run
  at 18v18 only — extend to 9v9/36v36 if the per-scale fairness criterion must be verified everywhere.
- **LOAD-BEARING RISK (was under-weighted): the mechanism may cancel or reverse.** Deviation's net
  effect is a *race* between two axes: range-scatter (hurts the long-range kiter) **vs. target-density**
  (a scattered shot into the *concentrated* Assault wedge still strikes a neighbouring hull —
  `Bullet.onCollisionDetected`: "a shell that misses one ship may still strike others" — so the fat
  target absorbs scatter, while Assault's own scatter into the *dispersed* Skirmish screen flies into
  the gaps and misses more). The density axis pushes **against** Assault, opposite the range axis, so
  the net could be near-zero or wrong-signed. This is the reason for the R0 spike, and why deviation may
  need `ASSAULT_SPREAD` to move with it. **Do not assume "nets out favouring the closer" — prove it.**
- Burst/HE does **not** leak here: burst geometry is ship-local and terminal on hull contact, so a shot
  that misses a hull into open space deposits zero splash. The only leak is the neighbour-hit path
  above (dense formations), not proximity splash.

## Outstanding Questions

### Resolve Before Planning
- *(resolved 2026-07-26 — see Key Decisions: deviation is a standalone feature built regardless; the R0
  spike decides the balance-precedes-B3 sequencing. Nothing remains blocking.)*

### Deferred to Planning
- [Affects R1][Technical] Field placement: `deviation` on `GunData` vs `ProjectileStats`, and the
  angle unit/serializer (reuse `AngleRadiansSerializer`, author in degrees?).
- [Affects R2][Technical] Exact rotation of the aim vector at the spawn site in `Turret.kt` (rotate the
  angle before `Bullet` construction) while preserving inherited shooter-velocity + drag lead math.
- [Affects R6][Needs research] Whether a single deviation value reaches soft edges, or deviation must
  be weapon-differentiated (kite weapons higher) — a tuning sweep, not a pre-decidable number.
- [Affects R6][Needs research] Whether deviation alone suffices or a structural fallback lever must be
  co-applied to avoid over/under-shooting the ~60/40 target.

## Next Steps
No blocking questions remain. Recommended order:
1. **R0 de-risking spike** — hardcoded deviation + a structural-knob comparison, one
   `.context/h2h-sweep.sh` pass; read the (a)–(d) verdict.
2. **/ce:plan for the deviation mechanic (R1–R5)** — proceeds regardless (standalone feature); the
   spike informs the tuning/design targets, not go/no-go.
3. **Balance use (R6) + B3 sequencing** — decided by the spike: if deviation (±structural knobs) softens
   the edge for the right reason, tune to ~60/40 then B3; if not, B3 proceeds in parallel and balance
   becomes an independent track.
