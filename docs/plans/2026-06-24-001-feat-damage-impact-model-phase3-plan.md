---
title: "feat: Damage Impact Model — Phase 3 (Damage Tells Stories)"
type: feat
status: active
date: 2026-06-24
origin: docs/brainstorms/2026-06-21-damage-impact-model-phase3-requirements.md
---

# feat: Damage Impact Model — Phase 3 (Damage Tells Stories)

## Overview

Phase 3 overhauls kinetic combat resolution into a legible, dramatic, capability-driven impact
model, and adds the radar narration layer that makes it perceptible at icon zoom. Ships stop
dying by a flat process and start dying *with a story you can read*: turrets silenced, a facing
stripped open, a reactor cascade, a cripple limping off the plot. Kinetic deepens via an **AP vs
HE ammunition split**; damage flows through a single **area-burst** primitive; armour is
**directional and degradable**; loss is **two coupled textures** (a recoverable withdrawal vs a
permanent kill); and **damage control** is a clean saturable dial.

This is a **brownfield overhaul** — Phase 1/2 shipped real combat code (`KineticImpactResolver`,
`ArcDamageRouter`, `BattleEvents`/`ImpactEvent`, `Ship`/`ShipSystems`, the radar overlay). The
plan reconciles against it rather than starting clean.

Delivery is **phased behind the §9 legibility gate (R17)**: a minimum narratable model lands and
is checkpointed *first*, then the full simulation depth.

## Problem Frame

Phase 2's agency checkpoint was **inconclusive** — passive stationary focus-fire is viable, so
"the win was mine" can't be proven (see origin: `docs/brainstorms/2026-06-21-damage-impact-model-phase3-requirements.md`).
The fix is a richer, legible damage model where killing demands committing and sustaining
pressure. The phase question: **when a ship dies, do you know why, does it feel earned, and do
battles produce different stories run-to-run?** Depth is the project's core driver; legibility is
what delivers it — the two are co-equal.

## Requirements Trace

Carried from the origin requirements doc (R1–R17). Each is advanced by the units noted.

- R1. Shared kinetic front-end: to-hit → resolve vs struck armour segment, branch by ammo type — *Unit 7*
- R2. AP resolution: deflect / no-fuse struck-segment / depth-proportional pierce → terminal burst; true-overpen tail — *Unit 7*
- R2b. HE resolution: non-pierce armour-segment strip; pierce-once-compromised → random-depth burst — *Unit 7*
- R3. One area-burst primitive (circle → modules + armour-segment weakening), source-placed; replaces the residual chain — *Units 4, 7*
- R4. Hybrid front/side/rear armour profile, geometry-derived per perimeter segment — *Unit 5*
- R5. Persistent armour weakening (defence value + slowly hardness); AP no-fuse hits also chip; combined-arms currency — *Units 5, 7*
- R6. Meaningful-modules-only model; runtime taxonomy beyond the 4-value enum; weapons + multi-instance representable — *Unit 6*
- R7. Per-module state machine: healthy → damaged → disabled (≥⅔ HP) → destroyed — *Unit 1*
- R8. Optional `volatile destruction {area, strength}` → area burst on destruction (cascade) — *Units 7, 9*
- R9. Two-texture loss: offline-criticals → `Withdrawing`; destroyed criticals → permanent kill — *Unit 9*
- R10. Damage control: `damageControlTeams`, repair-priority queue, saturable dial, destroyed permanent — *Unit 8*
- R11. Concussive deferred (out of scope) — *n/a*
- R12. Module-status icon strip under blips (impaired-only, yellow/red/dark-red) — *Unit 3*
- R13. Extend existing `BattleEvents`/`ImpactEvent` seam + console-logger sink — *Unit 2*
- R14. Two kinetic archetypes (HE/AP) across a hand-authored validation fleet; HE-coverage invariant — *Unit 11*
- R15. Light-ship evasion stat feeding to-hit (the real focus-fire disperser) — *Unit 10*
- R16. Survivability / TTK retune; DC repair-rate balance lever — *Unit 11*
- R17. Legibility checkpoint is a hard gate: narratable model first, full sim after — *Phase A / B boundary*

## Scope Boundaries

- **Kinetic only, AP + HE.** Concussive, beam, thermal, and heat all deferred (origin §Scope).
- **No mid-combat ammo switching** — archetypes are per-weapon; switchable ammo modes are a future idea.
- **No magazine/fuel filler modules.**
- **No hardcoded instant-kill rule** — permanent kills come from destroying criticals + volatile cascades.
- **No damage-report panel** in v1 (icons + event seam carry legibility).
- **Sinking-out is a mechanical state transition**, not yet a polished "moment" (FX/audio hook the R13 seam later).
- **No player-facing ship designer / roster expansion** (Phase 4). Validation fleet is hand-authored JSON.

### Deferred to Separate Tasks

- **Ship-AI competence fix** (whole-fleet aggro on first contact) and **cohesion formation shapes + discipline** — command-layer work, a future Phase 2 follow-up. The Phase 3 agency *re-test* depends on the AI fix and happens after this phase.
- **Concussive family** — returns alongside fighters/missiles.
- **Sinking-out FX/audio "moment"** — later polish on the R13 seam.

## Context & Research

### Relevant Code and Patterns

Combat pipeline (`features/game/impl/.../components/game/combat/`):
- `KineticImpactResolver.kt` — stateless `object`; **already implements R1** (to-hit → ricochet → penetration), returns sealed `ImpactOutcome` (`Miss`/`Ricochet`/`Deflect`/`Penetrate`); takes an injectable `Random` (defaults `Random.Default`). The AP/HE branch extends this.
- `ArcDamageRouter.kt` — `object`; arc → single `InternalSystemType` with `shuffled(random)` overflow. **Replaced by the area-burst primitive (R3); do not strand `Bullet`.**
- `BattleEvents.kt` — scene-scoped `subscribe/emit/reset` seam + sealed `ImpactEvent` (data, not actor refs). **Extended by R13.**
- `actors/Bullet.kt` — projectile actor (`CircleCollisionMask`, drag); calls resolver → `BattleEvents.emit` → `ArcDamageRouter.routeDamage` → `actorManager.remove`.

Ship model:
- `features/game/impl/.../actors/Ship.kt` — actor; `update()` branches on `lifecycle`; `isValidTarget() = lifecycle is Active`; `updateLifecycle(dt)`, single `onLifecycleTransition` hook, `DRIFT_WINDOW_MS`; holds `shipSystems`, `turrets`, `hullColliders` from `hullBoundsForClass`.
- `actors/ShipLifecycle.kt` — sealed `Active`/`LiftFailed`/`Destroyed(cause)`. **Add `Withdrawing` (R9).**
- `systems/ShipSystems.kt` — `Map<InternalSystemType, InternalSystem>` (one-per-type); `applyDamage`, `isReactorDestroyed`/`isKeelDestroyed`/`canMove`/`hasFireControl`. **Re-keyed to instances (R6).**
- `systems/InternalSystem.kt` — `currentHp`, `takeDamage`, computed `isDisabled`/`isDestroyed`; **no state machine/repair (R7/R10 net-new).**
- game-core **api** `gamecore/data/`: `InternalSystemSpec.kt` (unused-by-combat `bounds`), `InternalSystemType.kt` (REACTOR/MAIN_ENGINE/BRIDGE/KEEL), `ArmourStats.kt` (uniform hardness+density), `CombatStats.kt` (evasion), `GunData.kt`, `ShipConfig.kt` (TurretConfig). `ExternalPartAttributes`/`SerializableArmourStats` across `HullAttributes`/`KeelAttributes` — **extend for directional armour.**

Ship-design + converter (game-core **api** `gamecore/shipdesign/`):
- `ShipDesignConverter.kt` — v4 `SlotAssignment` → runtime; builds `InternalSystemSpec` incl. transformed `bounds` from `SlotDefinition.vertices`. `DefaultShipDesignLoader.kt`, `TurretGunLoader.kt`.
- JSON: `game-core/api/.../composeResources/files/default_ships/{player_ship,enemy_light,enemy_medium,enemy_heavy}.json` + `files/turret_guns.json`.

Radar + events (`features/game/impl/.../render/radar/`, `managers/`):
- `RadarOverlay.kt` (subscribes `BattleEvents`), `ShipIcons.kt` (`DrawScope.drawShipIcon`, screen-space — **icon strip R12 hooks here**), `ImpactMarkerTracker.kt`, `TrailTracker.kt`.
- `managers/GameStateManager.kt` — victory is evaluated **inline in the `onShipLifecycleTransition` handler** (a `when` over `playerShips.none { it.lifecycle is ShipLifecycle.Active }` / `enemyShips.none { … }`), fired on each lifecycle transition — **there is no `retallyMatchResult` function**. **Key subtlety (verified):** any non-`Active` state (incl. today's `LiftFailed`) *already* counts as defeated the instant it is entered. So R9's real work is the **inverse** of "make Withdrawing count toward defeat": a `Withdrawing` ship must keep counting as **still contesting** (treated as alive in the tally) until its timer removes it, so its side isn't instantly defeated while a cripple is still on the plot.
- `audio/BattleSoundEvents.kt`.

### Institutional Learnings

- `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md` — **no per-frame allocation / no simulated rollouts on the hot path; closed-form math; deterministic on JVM+Android.** Absorb engine-unit vs tuning-unit mismatch in one named boundary constant (the `RHO` pattern) — applies to AP/HE damage + penetration falloff.
- `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md` — `ShipLifecycle` is already sealed with **one** `onLifecycleTransition` hook; **add `Withdrawing` as a variant, branch in the existing `when` — do NOT add a second hook (tried and reverted).** Victory lives in `GameStateManager.retallyMatchResult`. Directional armour should **extend `ExternalPartAttributes`/`SerializableArmourStats`**, not cast.
- `docs/solutions/best-practices/slot-system-authoring-patterns-2026-05-09.md` — `SlotDefinition.vertices` → transformed `InternalSystemSpec.bounds` (ship-local) is the intended damage geometry; **reuse it, don't invent parallel "combat bounds."** `WEAPON` slots split geometry (`vertices`) from pivot (`WeaponMountDefinition.mountPoint`). Damage Control is a deliberate new slot category needing converter round-trip + transformed-bounds tests. Reject legacy v3 at load.

### External References

None — internal simulation logic on an established engine with strong local patterns; no external-API/security surface. (External research deliberately skipped.)

## Key Technical Decisions

- **KTD1 — Phase behind the R17 legibility gate.** Phase A lands the narratable model (state machine + icon strip + event seam) over the *existing* `ArcDamageRouter` hit path and is checkpointed for legibility before Phase B builds the full AP/HE/armour/DC/loss simulation. Honours "fix legibility before adding simulation" structurally.
- **KTD2 — Instance-keyed `ShipSystems`.** Replace `Map<InternalSystemType, InternalSystem>` with an instance-keyed collection (stable id + type), so weapons-as-modules and multi-instance auxiliaries (R6/R12/R14) are representable and individually iconned. *Alternative rejected:* a parallel turret damage model — fragments the state machine, icon strip, and event seam across two code paths.
- **KTD3 — One coordinate frame (amended 2026-06-25: faithful per-piece polygons).** Reconcile slot/keel/hull geometry into one canonical frame at conversion time so collision contact, AP/HE ray placement, area-burst placement, and overlap tests all share it. Resolves the verified mismatch (geometry authored for the old ~100×100 close-in view). **The canonical frame is the real, faithfully-scaled hull — a *uniform* metric scale that fits the authored length onto the class nominal length and preserves true proportions** (NOT an anisotropic squash into the thin class rectangle). The class rectangle (`hullBoundsForClass`) is retained only as the **degenerate single-piece fallback collider + debug outline**. This keeps the **composite concave-collider** path open: `HullCollider` is already per-piece `PolygonCollisionMask`, ships are a `List<HullDefinition>`, and modules carry parent-piece linkage — so a concave hull composes from convex sub-pieces. Two pieces of that path are net-new design targets for the units that consume geometry: **(a) external-perimeter vs internal-edge tagging** on hull geometry, and **(b) penetrating-ray traversal across convex sub-parts until an external edge is re-crossed** — built as abstractions in U5 (armour segments per *perimeter* edge) and U7 (ray primitive), with the rectangle/single-piece as the trivial case. **Staging:** U4 makes the *damage geometry* (`bounds`) faithful-uniform now (dormant until U7, so no live-gameplay change); switching the live collider to faithful per-piece polygons and reconciling turret mounts into the frame lands in U6/U7 (turret rework + ray consumption), each behind a legibility checkpoint.
- **KTD4 — One area-burst primitive.** A circle (radius ∝ payload) overlapping module bounds + armour segments, *placed by source* (AP fuse terminus / HE detonation / volatile-module destruction). Replaces `ArcDamageRouter`; `Bullet` calls the new path.
- **KTD5 — Directional armour on the existing interface.** Extend `ExternalPartAttributes`/`SerializableArmourStats` with a front/side/rear profile; each perimeter segment derives armour by its normal's alignment to the ship axes. Weakening reduces defence value and, more slowly, hardness — no permanent safe-zone.
- **KTD6 — `Withdrawing` on the single lifecycle hook.** Add `Withdrawing` to `ShipLifecycle`; branch in the existing `onLifecycleTransition` `when`. Decouple `isValidTarget` from `Active` (Withdrawing is targetable but uncommandable). Update the inline victory tally in `GameStateManager.onShipLifecycleTransition` so a `Withdrawing` ship is treated as **still contesting** (not yet defeated) until removed — only removal/destruction drops it from the tally — and recovery can flip it back to `Active`. (Today's `none { is Active }` predicate would instant-defeat a side the moment its last ship left `Active`; Withdrawing must dodge that.) Retire/fold the existing single-system instakill (`LiftFailed`/reactor→`Destroyed(HULL)`) into this model — see Unit 9.
- **KTD7 — DC is a clean saturable dial; destruction is the kill ratchet.** No hidden max-HP erosion. Per-tick DC servicing runs before loss evaluation so a claw-back isn't pre-empted; destroyed criticals are permanent/DC-proof and provide monotonic progress. Repair *rate* is the balance lever.
- **KTD8 — Seeded RNG seam.** Thread a deterministic `Random` (battle seed → per-projectile sub-seed) through `KineticImpactResolver` and area-burst placement; closed-form, zero per-frame allocation; verified identical on JVM + Android. Enables replay/balance tooling and is a cheap multiplayer hedge.

## Open Questions

### Resolved During Planning

- *Weapons-as-modules vs parallel turret model?* → Instance-keyed `ShipSystems` (KTD2).
- *Burst/overlap coordinate space?* → Reconcile to the class-rectangle frame at conversion (KTD3).
- *Where does the `Withdrawing` state and victory change live?* → `ShipLifecycle` + single hook + `GameStateManager.retallyMatchResult` (KTD6).
- *DC tick ordering principle?* → DC services **before** loss evaluation so a claw-back isn't pre-empted (KTD7). *(The concrete interleaving — DC as a pre-pass in `Ship.update` vs inside `updateLifecycle`, and how it coexists with the instakill until Unit 9 removes it — is spelled out in Unit 8/9, not a runtime discovery.)*
- *RNG determinism?* → Seeded `Random` seam threaded through resolver + burst (KTD8).
- *Does abandoning the residual chain strand callers?* → `Bullet` re-pointed to the area-burst primitive; `ArcDamageRouter` retired (Unit 7).

### Deferred to Implementation

- Tuning constants: TTK floor, AP depth formula coefficients + light-armour overpen cutoff, HE pierce-compromise threshold + random-depth distribution, burst radii, `damageControlTeams` repair rates, weakening rates. (All playtest-tuned; R16.)
- Exact icon glyph set + strip layout (max icons, overflow, screen-anchored vs heading-rotated), and repair-complete / sink-out transition feedback.
- Whether bounds are re-authored in JSON or scaled at runtime in the converter (KTD3 chooses the frame; the mechanism is an implementation detail proven by converter tests).
- Exact per-projectile seed derivation from the battle seed.
- Event-burst ordering/throttle once a real (non-console) sink exists.

## High-Level Technical Design

> *This illustrates the intended approach and is directional guidance for review, not implementation specification. The implementing agent should treat it as context, not code to reproduce.*

Kinetic resolution flow (Unit 7), placing the shared area-burst primitive:

```
shell hits ship ─ to-hit (toHit+rand vs evasion) ─ miss ▶ continue, may hit others
  │ HIT → resolve vs struck armour segment (incidence + armour value/hardness), branch by ammo:
  ├─ AP: shallow ▶ DEFLECT | too-thick ▶ no-fuse, damage+weaken struck segment
  │      pierce ▶ trace depth ∝ damage × overpen-margin
  │              terminus inside ▶ AREA-BURST | exits far side (light armour) ▶ true-overpen (little)
  └─ HE: non-pierce ▶ area-damage + strip armour segments (kills exposed turrets)
         pierce (segment compromised) ▶ trace random short depth ▶ AREA-BURST (big payload)

AREA-BURST(center, r∝payload): for each module-bounds ∩ circle → damage module
                               for each armour-segment ∩ circle → weaken (defence value, slow hardness)
  placed by: AP terminus | HE detonation | volatile-module destruction (cascade)

module destroyed + volatile{area,strength} ▶ AREA-BURST (cascade)
per tick: DC services disabled/damaged by repair-priority (saturable) → THEN evaluate loss:
  offline criticals (disabled+destroyed) > DC capacity ▶ Withdrawing (targetable, uncommandable, drifts, timer→removed)
  destroyed criticals / cascade ▶ permanent kill
```

Unit dependency graph (phase gate between A and B):

```mermaid
graph TD
  subgraph PhaseA["Phase A — narratable model (R17 gate)"]
    U1[U1 state machine R7]
    U2[U2 event seam R13]
    U3[U3 icon strip R12]
    U1 --> U2 --> U3
  end
  CP{{Legibility checkpoint}}
  U3 --> CP
  subgraph PhaseB["Phase B — full impact model"]
    U4[U4 coordinate reconciliation R3]
    U5[U5 directional armour R4/R5]
    U6[U6 instance systems + weapons-as-modules R6]
    U7[U7 AP/HE + area-burst R1-R3/R8]
    U8[U8 damage control R10]
    U9[U9 two-texture loss + Withdrawing R9]
    U10[U10 evasion R15]
    U11[U11 validation fleet + balance R14/R16]
  end
  CP --> U4
  U4 --> U5
  U4 --> U6
  U5 --> U7
  U6 --> U7
  U1 --> U6
  U7 --> U8
  U7 --> U9
  U8 --> U9
  U7 --> U10
  U9 --> U11
  U10 --> U11
```

## Implementation Units

### Phase A — Minimum narratable model (gated by the §9 legibility checkpoint, R17)

Phase A narrates damage over the **existing** `ArcDamageRouter` hit path (the 4 current type-keyed systems) — no AP/HE, armour, or DC yet. The goal is to prove module-level damage reads as a story at radar zoom *before* building the full sim.

> **What the Phase A checkpoint can and cannot certify (read before relying on it).** Phase A runs on the 4 core systems (REACTOR/MAIN_ENGINE/BRIDGE/KEEL) over arc-direction routing. It therefore certifies **only** that *core-system state* (disabled/destroyed) reads at radar zoom. It does **not** certify (a) **weapon/turret legibility** — turrets aren't damageable modules until Unit 6, so "turrets silenced" (the marquee story) is unreachable here; nor (b) **spatial damage attribution** — arc routing isn't the spatial area-burst placement that ships (Units 4/7). Because Unit 6 re-keys systems to instances, the icon-strip data contract (per-type → per-instance snapshot, mapping, overflow) **changes after the gate**. So a Phase A pass is a *cheap early signal*, not terminal: **re-run the legibility check after Units 6–7** on the instance roster + spatial bursts. Determinism guarantees (KTD8) likewise apply from Unit 7 onward — Phase A's `shuffled(random)` arc overflow is not certified reproducible cross-platform.

- [x] **Unit 1: Per-module damage state machine (R7)**

**Goal:** Give each internal system an explicit `healthy → damaged → disabled (≥⅔ HP lost) → destroyed` state, exposed for narration and loss logic.

**Requirements:** R7

**Dependencies:** None

**Files:**
- Modify: `components/game-core/api/.../gamecore/data/InternalSystemSpec.kt` (if a state enum belongs in api contracts) — otherwise keep state in impl
- Modify: `features/game/impl/.../components/game/systems/InternalSystem.kt` (derive state from `currentHp`/max; expose `DamageState`)
- Modify: `features/game/impl/.../components/game/systems/ShipSystems.kt` (expose per-system state snapshot for narration)
- Test: `features/game/impl/.../components/game/systems/InternalSystemTest.kt` (new), extend `systems/ShipSystemsTest.kt`

**Approach:**
- Introduce a `DamageState` enum (healthy/damaged/disabled/destroyed). Derive from HP thresholds (disabled at ≥⅔ HP lost, matching `ship.md`); keep it computed to avoid a second source of truth, but expose a stable snapshot for the icon strip and events.
- Do not add repair/recovery here (Unit 8). Do not change routing here.

**Patterns to follow:** existing computed `isDisabled`/`isDestroyed` in `InternalSystem.kt`; closed-form, no allocation.

**Test scenarios:**
- Happy path: HP at max → `healthy`; HP just below max → `damaged`; HP at exactly ⅔ lost → `disabled`; HP at 0 → `destroyed`.
- Edge case: boundary at the ⅔ threshold (just above vs at/below) resolves deterministically; already-destroyed system ignores further damage (no state regression).
- Edge case: a system with no damage taken never reports `damaged`.

**Verification:** `ShipSystems` reports a correct per-system `DamageState` snapshot for a ship taking incremental damage; existing combat tests still pass.

- [x] **Unit 2: Combat-event seam extension + console-logger sink (R13)**

**Goal:** Emit module-level narration events through the existing `BattleEvents`/`ImpactEvent` seam, with a console-logger sink as a debug instrument and the foundation for later audio/FX.

**Requirements:** R13

**Dependencies:** Unit 1

**Files:**
- Modify: `features/game/impl/.../components/game/combat/BattleEvents.kt` (extend `ImpactEvent` with system-state-change variants carrying `{ship/squadron ref, system id+type, event-nature}`; or a sibling event type if the position-keyed `ImpactEvent` shape doesn't fit — decide in-unit)
- Create: `features/game/impl/.../components/game/combat/CombatEventLogger.kt` (console-logger subscriber)
- Modify: caller that detects state transitions (likely `ShipSystems`/`Ship`) to emit
- Test: extend `features/game/impl/.../components/game/combat/BattleEventsTest.kt`; `CombatEventLoggerTest.kt` (new)

**Approach:**
- Extend the existing seam — do **not** build a parallel system (origin KTD/learnings). Keep events as plain data (not actor refs), consistent with the current `ImpactEvent` (markers outlive actors).
- Event-nature covers: system-disabled, system-destroyed, area-burst/volatile-cascade (Phase B), ship sinking-out (Phase B). Phase A emits at least disabled/destroyed.
- Console sink subscribes via `BattleEvents.subscribe` in `onAdded`, unsubscribes in `onRemoved` (RadarOverlay idiom).

**Patterns to follow:** `BattleEvents` subscribe/emit; `RadarOverlay` stable-subscriber-reference idiom (no per-frame lambdas).

**Test scenarios:**
- Happy path: a system transitioning to disabled emits exactly one system-disabled event with the right system id/type + ship ref; to destroyed emits system-destroyed.
- Edge case: no duplicate event on repeated damage that doesn't change state.
- Integration: subscribing the console sink receives emitted events; unsubscribe stops delivery; `reset` clears subscribers.

**Verification:** driving a ship to disable/destroy a system prints structured lines via the sink and delivers typed events to subscribers.

- [x] **Unit 3: Module-status icon strip on ship blips (R12)**

**Goal:** Render the always-on, glanceable per-ship capability state — one symbol per impaired module, colour-coded yellow → red → dark-red, hidden when healthy.

**Requirements:** R12

**Dependencies:** Unit 1 (state), Unit 2 (**required** — the gate evaluates "strip + event stream", so the event channel must be live for the checkpoint)

**Files:**
- Modify: `features/game/impl/.../components/game/render/radar/ShipIcons.kt` (draw the strip beneath the blip)
- Modify: `features/game/impl/.../components/game/render/radar/RadarOverlay.kt` (feed per-ship `DamageState` snapshot into the draw)
- Create/Modify: a module→symbol mapping (impl-side render concern)
- Modify: `components/design/.../composeResources/values/strings.xml` + `.../ui/resources/LFRes.kt` (any user-visible labels)
- Test: extend `features/game/impl/.../components/game/render/radar/` tracker tests where logic is unit-testable (icon-selection mapping, impaired-only filtering)

**Approach:**
- Strip shows symbols **only** for impaired modules (no clutter). Colour ramp maps to `DamageState`.
- Keep layout/anchoring decisions (screen-anchored vs heading-rotated, max icons + overflow) in-unit; render is screen-space like `drawShipIcon`.
- Pure-draw code isn't unit-tested; extract the icon-selection/colour-mapping logic so it *is* testable.

**Execution note:** Verify legibility visually at radar zoom on JVM (and sanity-check Android icon scale) — this is the checkpoint surface.

**Patterns to follow:** `DrawScope.drawShipIcon`, `iconFor(class)`; string-resource rule (no hardcoded UI text).

**Test scenarios:**
- Happy path: a ship with one disabled + one destroyed module yields a two-symbol strip with red + dark-red; a healthy ship yields an empty strip.
- Edge case: many simultaneously-impaired modules apply the overflow rule deterministically; mapping is stable per module type.
- Edge case: colour mapping is exhaustive over `DamageState` (no unmapped state).

**Verification:** running a battle shows impaired-only colour-coded strips that update as systems degrade; healthy ships stay uncluttered. **§9 legibility checkpoint runs here.**

> **Phase gate (R17):** do not start Phase B until the legibility checkpoint passes — can a watcher read *why* a ship is failing from the strip + event stream? If not, fix narration or model depth before adding simulation. (Scope per the Phase A note above: this certifies core-system narration only; weapon + spatial legibility is **re-checkpointed after Units 6–7**.)

### Phase B — Full impact model (post-checkpoint)

> **Unit 4 is the Phase B anchor.** It is load-bearing infrastructure, not a simulation feature — Units 5, 6, and 7 all depend on its single coordinate frame, so it must land first. It does not affect the Phase A legibility gate (it could even be prepped before the gate); it is placed in Phase B because its value is only realised once the full sim builds on it.

- [x] **Unit 4: Coordinate-space reconciliation (KTD3, R3 prerequisite)**

**Goal:** Put collision contact, ray placement, burst placement, and slot/segment overlap into one coordinate frame (the class rectangle).

**Requirements:** R3 (prerequisite), R1/R4 (geometry)

**Dependencies:** Legibility checkpoint passed

**Files:**
- Modify: `components/game-core/api/.../gamecore/shipdesign/ShipDesignConverter.kt` (scale/transform `bounds` into class-rectangle frame, or emit a frame-tagged bounds)
- Modify: `features/game/impl/.../components/game/actors/Ship.kt` / `ShipClassBounds.kt` (ensure `hullBoundsForClass` and module bounds agree)
- Test: extend `components/game-core/api/.../gamecore/shipdesign/ShipDesignConverterTest.kt` (transformed bounds follow parent position/rotation/mirroring and land within the class rectangle)

**Approach:**
- Choose the class-rectangle frame as canonical. Decide re-author-in-JSON vs scale-in-converter in-unit; prove with converter tests.
- The current contact point is a crude bullet-to-centre approximation — improve to a usable surface/contact point in the canonical frame (feeds Unit 7).

**Patterns to follow:** existing transformed-bounds logic in `ShipDesignConverter`; slot-system authoring learnings (reuse `bounds`, no parallel combat geometry).

**Test scenarios:**
- Happy path: a slot polygon converts to bounds wholly inside the class rectangle for each ship class; centroid maps to the expected relative position.
- Edge case: mirrored/rotated slot assignments keep bounds consistent with parent transform.
- Edge case: a point sampled at a known hull location maps to the same coordinates whether reached via collision or via bounds lookup.

**Verification:** converter tests show module bounds and class-rectangle hull share one frame; a hit point and a bounds-overlap test agree on which module is where.

- [x] **Unit 5: Directional hybrid armour + weakening (R4, R5)**

**Goal:** Front/side/rear armour profile, derived per perimeter segment by normal alignment; persistent weakening of defence value and (slowly) hardness.

**Requirements:** R4, R5

**Dependencies:** Unit 4

**Files:**
- Modify: `components/game-core/api/.../gamecore/data/ArmourStats.kt` + `SerializableArmourStats`/`ExternalPartAttributes` (add front/side/rear profile)
- Create: `features/game/impl/.../components/game/systems/ArmourSegments.kt` (runtime per-segment armour state: derived value/hardness + weakening)
- Modify: `ShipDesignConverter.kt` (derive segment armour from profile + geometry)
- Modify: `features/game/impl/.../components/game/combat/KineticImpactResolver.kt` (resolve against the struck segment's armour)
- Test: `ArmourSegmentsTest.kt` (new); extend `KineticImpactResolverTest.kt`

**Approach:**
- Extend the existing cross-hierarchy `ExternalPartAttributes`/`SerializableArmourStats` interface (learnings) — no casting.
- Segment classification by outward-normal alignment to ship longitudinal/lateral axes; **flag the front-vs-rear robustness + oblique/chord-angle behaviour** (avoid an exploitable hardness discontinuity at facing boundaries).
- Weakening: persistent (battle-long) reduction of defence value, slower reduction of hardness; applied by area bursts, HE non-pierce, and AP no-fuse hits (Unit 7 calls in).

**Patterns to follow:** `ExternalPartAttributes` interface; closed-form, no per-frame allocation; the `RHO` single-boundary-constant idiom for any unit conversions.

**Test scenarios:**
- Happy path: a head-on hit uses the front value; a beam hit uses the side value; a stern hit uses the rear value.
- Edge case: a segment whose normal sits between facings classifies deterministically (no flicker), and the oblique boundary has no exploitable hardness cliff.
- Edge case: repeated hits on one segment monotonically reduce defence value (and, more slowly, hardness); weakening persists and never restores within a battle.
- Error path: malformed/missing profile falls back to a sane default (uniform), not a crash.

**Verification:** the resolver reads correct directional armour per hit; sustained fire on a facing measurably opens it (defence value then hardness) and the change persists.

- [x] **Unit 6: Instance-keyed systems + weapons-as-modules (R6)**

**Goal:** Replace the one-per-type system map with an instance-keyed model so weapons and multi-instance auxiliaries are damageable, individually iconned modules.

**Requirements:** R6 (enables R12 turret status, R14 archetypes, R7 over the full roster)

**Dependencies:** Unit 1 (state machine), Unit 4 (bounds frame)

**Files:**
- Modify: `features/game/impl/.../components/game/systems/ShipSystems.kt` (instance-keyed collection: stable id + type. Migrate **every** type-keyed caller, incl. the `getSystem(type)`-backed ones the first cut missed: `applyDamage`, `isReactorDestroyed`, `canMove`, `hasFireControl`, **`isPowered`, `isKeelDestroyed`, `canReceiveOrders`**. Define the `getSystem(type)` contract under multi-instance — today it's `Map.getValue` (throws on miss); decide throw / first / replace-with-by-id.)
- Modify: `components/game-core/api/.../gamecore/data/InternalSystemSpec.kt` (the `InternalSystemType` enum is **co-located here**, not a standalone file — expand taxonomy: weapon, fire-control, significant auxiliaries, meaningful modules only)
- Modify: `features/game/impl/.../components/game/actors/Turret.kt` + `ShipConfig.kt`/`TurretConfig` (turrets gain bounds + HP/state, or are represented as weapon-type systems with bounds)
- Modify: `ShipDesignConverter.kt` (emit weapon/aux systems with bounds + HP; **remove** the duplicate-type guard at `:232` `assignedSystemTypes` *and* the parallel `slot.category.accepts()` check + the "at most one per type" KDoc invariant, in lockstep)
- Test: extend `ShipSystemsTest.kt`, `ShipDesignConverterTest.kt`; `TurretAsModuleTest.kt` (new)

**Approach:**
- Stable per-instance ids; type becomes a classifier, not a key. Preserve existing helper semantics (e.g. `isReactorDestroyed` = any reactor-type instance destroyed).
- Turrets become damageable modules (bounds for burst overlap, HP/state for icon + silencing). A disabled/destroyed weapon module stops its turret firing — wire to `Turret`.
- Keep the roster minimal (meaningful modules only; no filler). The exact v1 roster is finalized here against the validation fleet (Unit 11).

**Execution note:** Characterization-first — capture current `ShipSystems` behaviour (reactor/keel/move/fire-control predicates) in tests before re-keying, since this is load-bearing legacy.

**Patterns to follow:** `WEAPON` slot geometry/pivot split (slot learnings); existing `applyDamage` density-vs-AP absorption.

**Test scenarios:**
- Happy path: a ship with two weapon modules + reactor + engine + bridge exposes all five as distinct instances with independent state; destroying one weapon silences its turret only.
- Edge case: two instances of the same type coexist (e.g. dual engines) and are tracked/iconned independently.
- Edge case: `isReactorDestroyed`/`canMove`/`hasFireControl` preserve prior semantics under the instance model (characterization parity).
- Integration: converter builds weapon/aux systems with bounds in the canonical frame; a burst overlapping a turret's bounds damages that turret module and emits its event.

**Verification:** the full meaningful-module roster is damageable and individually narratable; turret destruction silences fire; legacy predicates behave unchanged.

> **U7 collision decision (confirmed 2026-06-28):** keep the **class-rectangle collider as the
> broad phase** (cheap Kubriko trigger) and add a **precise inner-hull gate**: on a broad-phase hit,
> map the contact into the canonical ship-local frame and test it against the faithful hull polygon.
> A projectile that clears the rectangle but misses the real hull **flies through unaffected**
> (treated like `Miss` — not consumed, continues to other targets), so the rectangle's slop never
> manufactures phantom hits. The precise gate also yields the real struck-segment outward normal
> (feeds directional armour + burst placement), replacing the bullet-to-centre normal approximation.
> We deliberately do **not** switch the live Kubriko collider to faithful polygons in U7 (lower
> regression risk); the broad/precise split is the long-term system.

- [x] **Unit 7: AP/HE resolution + area-burst primitive (R1, R2, R2b, R3, R8)**

**Goal:** Replace `ArcDamageRouter` with the AP/HE-branched resolution and the shared area-burst primitive; add the projectile stat fields and the seeded RNG seam.

**Requirements:** R1, R2, R2b, R3, R5 (weakening applied here), R8

**Dependencies:** Unit 4 (frame), Unit 5 (armour), Unit 6 (module targets)

**Sub-unit staging (added 2026-06-28).** U7 is the deepest unit, so it is delivered in five
sub-units across separate commits. The first three are **additive and compile/test independently**;
the last two (`c` + `e`) are one **coupled** change — enriching `ImpactOutcome` forces the resolver,
`impactEventFor`, `Bullet`, and the resolver tests to move in lockstep, so they cannot land as
separately-compiling commits.

- [x] **U7a — projectile data.** `ProjectileStats` gains `ammoType` (AP/HE) + burst radius/payload +
  AP depth/overpen + HE pierce-compromise/depth fields (defaults preserve pre-U7 JSON). `turret_guns.json`
  tagged (heavy/standard = AP, light = HE; placeholders, U11 tunes). Serialization round-trip test.
  *(commit `9579df5`)*
- [x] **U7b — seeded RNG seam.** `CombatRandom`: battle seed → deterministic per-projectile sub-seed
  (SplitMix64), one `Random`/projectile at spawn (no per-frame alloc), cross-platform pinned (KTD8).
  *(commit `9579df5`)*
- [x] **U7d — area-burst infra + faithful-hull gate** *(reordered before c/e as load-bearing infra)*.
  Converter emits `HullDefinition.canonicalVertices`; `AreaBurst` circle-overlap primitive
  (`Geometry2D` helpers); `Ship` builds `ArmourSegments`, the **precise inner-hull gate**
  (`isWorldPointInFaithfulHull` — broad-phase rectangle slop no longer fabricates hits; near-misses
  fly through), world→canonical mapping, and `struckSegmentFor` (true struck-facing normal);
  `ShipSystems.applyDamageTo(instance,…)`. `AreaBurstTest` + `ShipFaithfulHullTest`. *(commit `7f66406`)*
- [x] **U7c — resolver AP/HE branch** *(coupled with U7e)*. `ImpactOutcome` reshaped to
  `Miss`/`Ricochet`/`NoFuse`(AP chip+weaken)/`Overpenetrate`(AP clean-through)/`Burst`(AP pierce-to-depth
  + HE surface-strip `depth=0` / HE pierce-once-compromised); `resolve` branches on `ammoType` and reads
  the **pre-resolved struck-facing current armour** the caller supplies (resolver no longer calls
  `forNormal` — fixes the latent rotated-ship bug; directional resolution stays in `ArmourSegments`).
  AP/HE shaping fractions are named placeholder constants (R16/U11 tunes). `KineticImpactResolverTest`
  rewritten (low-AP→`NoFuse`+weaken).
- [x] **U7e — Bullet re-point + retire `ArcDamageRouter`** *(coupled with U7c)*. `Bullet`: precise-hull
  gate (`isWorldPointInFaithfulHull` — near-miss flies through, not consumed) → `struckSegmentFor` →
  resolve → branch → place `AreaBurst` at the contact advanced `depth` along the canonical travel
  direction + weaken the struck segment; seeded per-projectile `Random` threaded
  Ship→Turret→Gun→Bullet from a battle-scoped `CombatRandom` in `GameStateManager` (reset per scene).
  `impactEventFor` maps the new outcomes onto the existing Ricochet/Deflect/Penetrate markers; tests
  updated. **`ArcDamageRouter` + its test removed.** Built + tested JVM (green) and Android compile (green).
  **To-hit is rolled once per ship** (`rolledAgainstShips` latch): Kubriko re-tests collisions every
  overlapping frame (not enter-only), so a lingering shell would otherwise re-roll each frame —
  inflating hit chance and making the seeded RNG draw-count framerate-dependent. A missed ship is
  latched out; *other* ships remain hittable; a precise-hull fly-through does **not** latch (no roll
  happened), so a ship that later moves onto a still-flying shell still resolves. `BulletToHitLatchTest`.

**Files:**
- Modify: `components/game-core/api/.../gamecore/data/ProjectileStats.kt` (add ammo type, secondary/burst payload + radius, AP depth params, HE pierce params — fields only; tuning deferred)
- Modify: `features/game/impl/.../components/game/combat/KineticImpactResolver.kt` (branch AP vs HE per R2/R2b)
- Create: `features/game/impl/.../components/game/combat/AreaBurst.kt` (the shared circle-overlap primitive: damage modules + weaken segments; source-placed)
- Create: `features/game/impl/.../components/game/combat/CombatRandom.kt` (seeded RNG seam: battle seed → per-projectile sub-seed)
- Modify: `features/game/impl/.../components/game/actors/Bullet.kt` (call resolver → AP/HE branch → AreaBurst; retire `ArcDamageRouter` call)
- Remove: `features/game/impl/.../components/game/combat/ArcDamageRouter.kt` (+ its test) once `Bullet` is re-pointed
- Modify: `game-core/api/.../files/turret_guns.json` (ammo type + new stat fields)
- Test: extend `KineticImpactResolverTest.kt`; `AreaBurstTest.kt` (new); `CombatRandomTest.kt` (new); update/replace `ArcDamageRouterTest.kt`; `ProjectileStats` serialization test

**Approach:**
- AP: deflect / no-fuse struck-segment (also weakens, R5) / pierce-trace depth ∝ damage × overpen-margin → terminal `AreaBurst`; true-overpen tail vs light armour (exits → little damage).
- HE: non-pierce armour-segment strip (kills exposed turret modules) / pierce-once-compromised → random-depth `AreaBurst`.
- `AreaBurst(center, radius)` overlaps module bounds (Unit 6) + armour segments (Unit 5), placed by source; volatile-module destruction (R8) also triggers it (Unit 9 wires the cascade-on-destroy).
- Seeded RNG threaded through every stochastic draw (to-hit, deflect/incidence, AP depth, HE depth, burst placement). Closed-form, zero per-frame allocation; verify JVM == Android for a fixed seed.

**Execution note:** Start with a failing test pinning the AP-vs-HE branch outcomes and burst overlap for a fixed seed (deterministic contract).

**Patterns to follow:** existing `KineticImpactResolver` `ImpactOutcome` sealed return + injectable `Random`; hot-path closed-form rule; `RHO` boundary-constant for unit conversions.

**Test scenarios:**
- Happy path (AP): shallow incidence → deflect; thick armour → no-fuse struck-segment damage + weakening; clean pierce → burst at depth ∝ damage × overpen-margin.
- Happy path (HE): non-pierce → armour-segment strip + exposed-turret kill; pierce on a compromised segment → random-depth burst with large payload.
- Edge case (AP true-overpen): very light armour → trace exits far side → little/no damage (AP poor vs light craft).
- Edge case: AP-only sustained fire on a thick facing eventually opens it via R5 chip (no permanent stalemate).
- Edge case (area-burst): a burst overlapping multiple modules + segments damages all of them; a burst overlapping none is a no-op.
- Integration: `Bullet` collision → resolver → Ap/HE branch → `AreaBurst` → module/segment state changes + events; `ArcDamageRouter` no longer referenced.
- Determinism: identical seed → identical full resolution sequence on JVM and Android.

**Verification:** AP and HE produce visibly different damage stories; bursts damage modules + weaken armour in one frame; a fixed seed is reproducible cross-platform; no `ArcDamageRouter` references remain.

- [x] **Unit 8: Damage control (R10)**

**Goal:** A saturable repair dial — `damageControlTeams` servicing damaged/disabled systems by repair priority; destroyed is permanent.

**Requirements:** R10

**Dependencies:** Unit 7 (so destruction exists as the DC-proof endpoint)

**Files:**
- Modify: `components/game-core/api/.../gamecore/data/InternalSystemSpec.kt` (repair-priority field) + ship-level `damageControlTeams` (likely `CombatStats`/`ShipStatsCore`)
- Modify: `features/game/impl/.../components/game/systems/ShipSystems.kt` / `InternalSystem.kt` (HP restoration to damaged/disabled; re-enable; never to destroyed)
- Modify: `features/game/impl/.../components/game/actors/Ship.kt` (per-tick DC servicing in `update`, before loss evaluation)
- Modify: `game-core/api/.../files/default_ships/*.json` (`damageControlTeams`, repair priorities)
- Test: `DamageControlTest.kt` (new); extend `ShipSystemsTest.kt`

**Approach:**
- Queue ordered by repair priority (loss-critical systems first); `damageControlTeams` (default 1) = concurrent repairs. Restore HP to damaged/disabled, re-enabling; **destroyed is beyond DC**.
- No hidden max-HP erosion (KTD7) — the kill ratchet is destruction. Repair rate is the balance lever (Unit 10 tunes).
- Servicing runs before the loss check so a claw-back isn't pre-empted in the same tick.

**Patterns to follow:** per-tick `Ship.update` entry; closed-form, no allocation.

**Test scenarios:**
- Happy path: a disabled (not destroyed) system is repaired to online over ticks; priority ordering services the highest-priority disabled critical first.
- Edge case: `damageControlTeams = 1` services exactly one at a time; 2+ disabled criticals → only capacity-many recover, the rest stay offline.
- Edge case: a destroyed system is never repaired.
- Edge case: concentrated damage out-paces repair on one system (HP keeps falling → destroyed); dispersed damage is held/recovered.
- Integration: DC servicing runs before loss evaluation so a same-tick claw-back keeps a ship out of `Withdrawing`.

**Verification:** DC visibly saves ships and lets cripples fight on without immortality; destroyed systems stay destroyed; concentration beats DC, dispersion doesn't.

- [x] **Unit 9: Two-texture loss + `Withdrawing` lifecycle (R9, R8 cascade)**

**Goal:** Capability-driven loss — offline criticals beyond DC capacity → a recoverable `Withdrawing` state; destroyed criticals / volatile cascades → permanent kill.

**Requirements:** R9, R8

**Dependencies:** Unit 7 (bursts/destruction), Unit 8 (DC capacity defines the threshold)

**Files:**
- Modify: `features/game/impl/.../components/game/actors/ShipLifecycle.kt` (add `Withdrawing`; **retire or fold `LiftFailed`** — it and `Withdrawing` are near-identical drifting-uncommandable-timer-removed states, so collapse to one to avoid divergent victory/targeting semantics)
- Modify: `features/game/impl/.../components/game/actors/Ship.kt` (`updateLifecycle`: **replace** the existing single-system instakill branches — `isReactorDestroyed`→`Destroyed(HULL)` and keel→`LiftFailed` — with the two-texture evaluation; `isValidTarget` decoupled from `Active`; withdrawal presentation — guns cease, uncommandable, drift, evasion may rise, timer→removed; single `onLifecycleTransition` branch)
- Modify: `features/game/impl/.../components/game/actors/Turret.kt` (treat `Withdrawing` as a valid target consistently — it also calls `isValidTarget()`)
- Modify: `features/game/impl/.../components/game/managers/GameStateManager.kt` (inline tally in `onShipLifecycleTransition`: `Withdrawing` is **still contesting** until removed — not an instant defeat; recovery flips to `Active`)
- Modify: combat path to trigger volatile-module cascade burst on destruction (R8) — `AreaBurst` from Unit 7
- Test: extend `ShipLifecycleTest.kt`, `GameStateManagerTest.kt`; `WithdrawingStateTest.kt` (new)

**Approach:**
- Loss threshold = offline (disabled + destroyed) criticals over the engine/reactor/bridge-class set vs DC hold capacity; disabled part recoverable, destroyed part permanent (monotonic).
- **This unit removes the current instakill, it doesn't sit beside it** — the reactor-destroyed and keel branches are subsumed by the capability threshold + volatile cascades (scope: "no hardcoded instant-kill rule"). Decide whether `LiftFailed` is renamed to `Withdrawing` or retired outright.
- `Withdrawing`: targetable (finishable for a permanent kill) but uncommandable + unselectable-for-orders; **counts as still-contesting in the victory tally until removed** (so it doesn't instant-defeat its side); recovery (DC claws criticals back before the trip) returns to `Active`.
- Single hook + in-handler `when` (no second hook — learnings). Volatile cascade: destroying a `{area,strength}` module fires an `AreaBurst` that can chain into neighbours → may cross the threshold.

**Execution note:** Characterization-first on the inline `GameStateManager` victory tally and `isValidTarget` (consumed by `Bullet`, `BasicAI`, *and* `Turret`) before changing the `Active`-pivot, since both victory and targeting depend on it.

**Patterns to follow:** sealed `ShipLifecycle` + single `onLifecycleTransition`; `DRIFT_WINDOW_MS` for the withdrawal timer.

**Test scenarios:**
- Happy path: offline criticals exceed DC capacity → ship enters `Withdrawing` (guns cease, uncommandable, drifts); timer expiry → removed.
- Happy path: destroying enough criticals (or a volatile cascade) → permanent kill, distinct from withdrawal.
- Edge case: a `Withdrawing` ship is still a valid weapons target but rejects commands and isn't selectable for orders.
- Edge case: DC claws a critical back before the trip → ship stays/returns `Active` (recovery).
- Edge case: volatile reactor destruction bursts into neighbours and can push past the threshold (cascade), without a hardcoded instakill.
- Integration: a side with only `Withdrawing`/destroyed ships counts as defeated; a single `Withdrawing` ship does **not** trigger instant victory while it's still on the plot.

**Verification:** both loss textures occur and read distinctly; withdrawal is recoverable and finishable; victory/targeting behave correctly with the new state.

**Implementation notes (landed 2026-07-02).** `LiftFailed` was folded into `Withdrawing`
(`DestructionCause.LIFT_FAILURE` → `WITHDRAWN`). Two decisions taken during execution (both tunable
in U11): **(1)** the hard-critical (permanent-kill) set is **REACTOR / MAIN_ENGINE / KEEL** only —
destroying any one is `Destroyed(HULL)` (`Ship.PERMANENT_KILL_DESTROYED_CRITICALS = 1`). The
**BRIDGE is *not* hard-critical**: a bridge going offline (disabled *or* destroyed) forces
`Withdrawing` (uncommandable); a destroyed bridge is DC-proof so that ship is stuck withdrawing and
exits on the timer unless finished off, while a disabled bridge is recoverable. Withdrawal also
trips when disabled hard-criticals exceed `damageControlTeams`. **(2)** Volatile cook-off has a short
**presentation fuse** (`Ship.VOLATILE_FUSE_MS = 333`) before detonation and emits a distinct
`ImpactEvent.VolatileDetonation` explosion VFX (radar marker + `theme.eventVolatile` + sound event);
fuses are serviced per-frame in `Ship.update` (between DC and loss eval), a per-module
`hasFiredVolatileBurst` latch prevents double-fire, and a ship hard-killed with an un-cooked-off
volatile module still booms at the kill frame.

- [x] **Unit 10: Light-ship evasion stat (R15)**

**Goal:** Wire light-ship evasion into the to-hit check — the real focus-fire disperser. A discrete, testable code change, delivered independently of the iterative balance pass.

**Requirements:** R15

**Dependencies:** Unit 7 (resolution)

**Files:**
- Modify: `components/game-core/api/.../gamecore/data/CombatStats.kt` (evasion already present — ensure it feeds to-hit)
- Modify: `features/game/impl/.../components/game/combat/KineticImpactResolver.kt` (to-hit consumes evasion)
- Test: extend `KineticImpactResolverTest.kt`

**Approach:**
- Evasion raises miss-rate; light/fast ships are costly to hold under concentrated fire (this — not armour stripping — is what disperses focus-fire). Closed-form, seeded.

**Patterns to follow:** existing `CombatStats.evasionModifier`; `KineticImpactResolver` to-hit.

**Test scenarios:**
- Happy path: higher evasion → higher miss-rate against a fixed to-hit, over a fixed seed sequence.
- Edge case: zero evasion reproduces current behaviour; clamp at sane bounds (no negative/over-100% hit).

**Verification:** evasion measurably reduces hits against a fast light ship vs a stationary heavy; deterministic for a fixed seed.

- [x] **Unit 11: Validation fleet authoring + balance/TTK retune (R14, R16)**

**Goal:** Author the hand-authored AP/HE validation fleet and tune survivability so battles last long enough to read the stories. The final integration + iterative-playtest unit.

**Requirements:** R14, R16

**Dependencies:** Unit 9 (loss), Unit 10 (evasion); exercises Unit 7/8

**Files:**
- Modify: `game-core/api/.../files/default_ships/{enemy_light,enemy_medium,enemy_heavy,player_ship}.json` (ship roles, armour profiles, modules, `damageControlTeams`, repair priorities)
- Modify: `game-core/api/.../files/turret_guns.json` (AP + HE archetype stats)
- Test: `data/ShipConfigTest.kt` / scenario tests for the validation fleet; a balance **resolve-within-band** smoke test (the unit's automated done-criterion)
- Validate: JVM + Android playtest (manual)

**Approach:**
- Distribute HE (armour-stripping, anti-surface) and AP (deep-critical, fail-prone) across contrasting roles; **enforce the fleet-authoring invariant** — any force meant to beat thick armour fields HE coverage.
- Tune TTK floor + DC repair rate so battles last long enough to read the icon strip / event stream (R16). Tuning constants are deferred-to-implementation; this unit lands the authored values and the guard test.

**Execution note:** Tuning is iterative against playtest — land starting values + the resolve-within-band smoke test as the convergence/exit criterion, and expect to revisit (origin: revisit DC if it stalls battles).

**Patterns to follow:** existing default-ship JSON + `TurretGunLoader`; scenario test conventions.

**Test scenarios:**
- Happy path: validation fleet loads; light ships have meaningful evasion, heavies have deep modules + thick armour; HE and AP turrets carry distinct stats.
- Edge case: an authored force expected to beat thick armour includes HE coverage (invariant guard).
- Integration (smoke): a scripted skirmish resolves (one side all-offline/destroyed) **within a TTK band** — not instantly, not never. This band is the unit's automated exit criterion.

**Verification:** battles run on JVM + Android, last long enough to read the stories, produce different outcomes across seeds, and resolve within the TTK band; no AP-only-vs-thick stalemate in the authored scenarios.

**Implementation notes (landed 2026-07-03).** Two authoring paths the runtime needed but JSON lacked
were wired first: **per-ship evasion** (`KeelAttributes.evasionModifier` → converter → `CombatStats`;
the fleet was uniformly at the `1.0` fallback, i.e. ~90–95% miss) and **volatile cook-off**
(`ModuleAttributes.volatile` via a `SerializableVolatile` DTO → `InternalSystemSpec.volatile`; the
cascade runtime existed but no design could trigger it). The fleet now authors directional armour
(front > rear), per-class evasion (light 0.40 > frigate 0.15 > cruiser 0.05), DC teams + repair
rates, repair priorities, volatile reactors, and combined-arms loadouts (player + frigate carry
AP + HE; the light fighter is HE PDC; the cruiser is deep-critical AP). Four turret archetypes in
`turret_guns.json`: `turret_light` (HE PDC), `turret_he_medium` (HE opener), `turret_standard`
(AP main), `turret_heavy` (deep AP, over-penetrates light craft). **Two balance levers set during
execution (both flagged tunable):** (1) `ArmourSegments` weaken rates dropped 1.0→0.04 / 0.25→0.01 so
payload-scaled `weakenAmount` (tens–hundreds) doesn't strip single-digit armour in one hit — combined
arms now takes a sustained few hits; (2) AP guns gained an explicit `burstDamage` (55 / 90) decoupled
from `damage` (which drives depth/weakening/overpen), because AP payload had defaulted to full
`damage` (200) and one-shot 50-HP modules. Tests: `ValidationFleetTest` (game-core api jvmTest) guards
the shipped-JSON authoring invariants (both ammo archetypes fielded, HE-coverage invariant, per-class
evasion ordering, directional armour, volatile reactors); `SkirmishBalanceTest` (impl) is the
resolve-within-band smoke test — a headless engagement driving the real resolver/area-burst/DC/loss to
a kill within a coarse `[4, 300]`-shot band (not instant, not never) and deterministically for a fixed
seed. **Numeric feel still needs manual JVM/Android playtest** (the R16 iterate-and-revisit criterion);
the guard tests only catch the two failure modes tuning must never ship — instant-kill and unkillable
stalemate. Docs: `weapons.md` (AP/HE + area-burst supersede the single-line trace) and `ship.md`
(directional armour, state machine, DC, `Withdrawing`, volatile, evasion) updated.

## System-Wide Impact

- **Interaction graph:** `Bullet` → `KineticImpactResolver` → `AreaBurst` → `ShipSystems`/`ArmourSegments` → `BattleEvents` → `RadarOverlay` + `CombatEventLogger` + `BattleSoundEvents`; `Ship.update` (DC + loss) → `ShipLifecycle` → `GameStateManager`. The `Active`-pivot change touches both targeting (`Bullet`/AI `isValidTarget`) and victory (`GameStateManager`).
- **Error propagation:** malformed ship-design armour/module/ammo data must fail at the load boundary (converter) with a clear `ShipDesignLoadError`, not mid-battle; runtime resolution must be total (no crash on degenerate geometry — overpen/no-overlap are valid no-ops).
- **State lifecycle risks:** DC servicing vs loss-evaluation ordering (claw-back not pre-empted); `Withdrawing` ↔ `Active` recovery transitions; volatile cascades must not double-fire on the same destruction.
- **API surface parity:** `isValidTarget` is consumed by `Bullet` collision, `BasicAI` targeting, **and `Turret` firing** — all three must treat `Withdrawing` consistently (targetable, not commandable). The inline victory tally must match (Withdrawing = still contesting).
- **Integration coverage:** burst-overlaps-turret → turret silenced (cross-layer); DC claw-back keeps a ship `Active` (cross-tick); `Withdrawing` ship counts toward defeat but not instant-win (manager + lifecycle).
- **Unchanged invariants:** the Phase 1/2 radar presentation, squadron command model, and projectile drag/flight (`ProjectileStats.dragK`/`effectiveRangeM`) are not changed by this plan — only damage *resolution* and *narration* change. `BattleEvents` plumbing is extended, not replaced.

## Risks & Dependencies

| Risk | Mitigation |
|------|------------|
| Instance-keyed `ShipSystems` (Unit 6) breaks load-bearing predicates (`isReactorDestroyed`, `canMove`, `hasFireControl`) | Characterization tests before re-keying; preserve helper semantics; parity tests |
| Coordinate-space mismatch (Unit 4) silently mis-places bursts | Reconcile to one frame first; converter tests assert bounds inside the class rectangle; a hit point and bounds lookup must agree |
| Area-burst overlap tests in the hot path cost too much in dense battles | Closed-form, zero per-frame allocation; size the perf budget against the canonical frame; cap radii sensibly |
| `Withdrawing` state mis-wired → instant-win or unkillable ghost ships | Characterize `retallyMatchResult` + `isValidTarget` first; explicit integration tests for defeat-counting and targetability |
| AP/HE + no-switching stalemate (AP-only vs thick) | AP no-fuse hits chip armour (R5); fleet-authoring HE-coverage invariant guard (Unit 10) |
| DC tuned too strong → battles stall (immortality) | Destruction is the DC-proof ratchet (KTD7); repair-rate balance lever + resolve-within-band smoke test; revisit flag |
| Determinism drift JVM vs Android (seeded RNG) | Single seeded `Random` seam; cross-platform determinism test for a fixed seed |
| Phase A rework when Unit 6 re-keys systems | Accepted staging cost (R17) — Phase A proves legibility cheaply on the existing 4 systems |

## Documentation / Operational Notes

- Update `docs/weapons.md` (kinetic flow → AP/HE + area-burst; retire the residual-chain description) and `docs/ship.md` (directional armour, module state machine, damage control, `Withdrawing`) as the model lands.
- Fold the locked decisions back into `docs/game_design.md` per its §10 maintenance rule (impact-model answers to I1–I5).
- After the phase, compound new learnings (RNG/determinism seam, kotlin-inject scoping for any new combat manager, radar icon-strip patterns) into `docs/solutions/` — flagged as current gaps.
- Validate on **both JVM/desktop and Android** (game-loop = high-risk Workflow 3); JVM is the primary dev path, Android `assemble` needs compileSdk 37 cmdline-tools.

## Sources & References

- **Origin document:** [docs/brainstorms/2026-06-21-damage-impact-model-phase3-requirements.md](docs/brainstorms/2026-06-21-damage-impact-model-phase3-requirements.md)
- Design: `docs/game_design.md` (§4 impact model, §8 I1–I5, §9 Phase 3), `docs/weapons.md`, `docs/ship.md`
- Learnings: `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`, `plan-deepening-patterns-2026-04-17.md`, `slot-system-authoring-patterns-2026-05-09.md`
- Constraints: `docs/ai_kubriko_constraints.md`, `docs/ai_architecture.md`, `docs/ai_workflows.md`
- Prior phases: `docs/plans/2026-06-17-001-feat-squadrons-command-phase2-plan.md`, `docs/plans/2026-06-12-001-feat-radar-view-phase1-plan.md`
