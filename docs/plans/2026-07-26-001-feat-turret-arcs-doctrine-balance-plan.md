---
title: "feat: Turret firing arcs as the doctrine-balance (anti-kite) lever"
type: feat
status: complete
date: 2026-07-26
origin: docs/playtest-notes/2026-07-26-deviation-balance-spike.md
---

# Turret Firing Arcs — Doctrine-Balance (Anti-Kite) Lever

> **Roadmap note (2026-08-02):** implementation remains complete. Its doctrine matchup result is
> historical evidence, not a current balance target. Foundation A reuses firing arcs as the mechanic
> that makes heavy threat-facing and rear vulnerability readable.

## Overview

Author real per-hull turret **firing arcs** on the bundled fleet so that limited rear coverage
geometrically punishes kiting: a fleeing ship faces its travel direction, so its rear-blind turrets
can't bear on a pursuer, while a head-on brawler's forward guns do. This softens the
Skirmish-hard-counters-Assault imbalance toward R10's ~60/40 soft edge **across the scale ladder**, and
does so through positioning (facing matters) rather than a blanket stat nerf. It is the balance
pre-work that unblocks the battleplans B3 plan-executing enemy + agency re-gate.

Two siblings ride along: an authored per-weapon **traverse-speed** stat (R7 — heavy guns slow, light
guns fast; a slow gun can't track a fast crosser even within its arc) as a second positioning lever, and
a toggleable **arc/facing debug overlay** (R8) that lands first as a tuning aid. All three reuse the
Spinal-Weapons U1 arc foundation and the existing range-rings toggle pattern — no new mechanism.

## Problem Frame

The 2026-07-18 head-to-head showed the two MVP doctrines are hard counters, not soft edges: dispersed
ranged **Skirmish beats concentrated Assault ~80–94%** at every scale, engine confirmed fair
(self-mirrors ~50/50). R10 wants soft ~60–65% edges; a lopsided matchup also compresses the later B3
agency re-gate's headroom. Two levers were spiked (`docs/playtest-notes/2026-07-26-deviation-balance-spike.md`):

- **Projectile deviation — RULED OUT.** Helps the closer at 9v9 but **reverses sign at 18v18** (density
  absorption dominates at scale). Parked as a tracked standalone weapon-design feature
  (`docs/brainstorms/2026-07-26-projectile-deviation-doctrine-balance-requirements.md`), not the balance fix.
- **Turret arcs — PROMISING (this plan), not yet proven at target.** A global rear-blind arc softened
  the edge *in the right direction at both tested scales* (Skirmish dominance ~95%→~68–76% @9v9,
  ~81%→~56–76% @18v18) by elimination — passing the *directional* scale test deviation failed (which
  reversed sign at 18v18). **But it landed ~66–76%, above the 55–65% target, with some cap/draw
  inflation, and 36v36 was NOT run** (assumed to extend the 18v18 trend — untested). Sweet spot ≈
  ±135–150°; ±110° is too tight (lethality collapses → clock chaos). So this plan's gate (Unit 4) can
  genuinely FAIL, and may need the R2 class layer or a structural co-lever to reach target.

The spike used a throwaway *global forced* arc (`SpikeArc`, now reverted). This plan builds the real
thing: per-hull authored arcs in ship-design data, tuned to the sweet spot, with fairness + positional
validation and deliberate golden re-pins.

**Jargon (used throughout):** *clock artifact* = a battle decided by the R20 time cap (mass-attrition
adjudication / DRAW) rather than one side being destroyed — a sign lethality dropped too far. *Won by
elimination* = decided by ships destroyed before the cap (low cap-hit% + low draw%) — the wanted
outcome. *AImin* = the minimal turn-to-fire AI behaviour Unit 3 may add.

## Requirements Trace

- **R1.** Author forward-weighted firing arcs on the bundled fleet's hull weapon-mount slots
  (`WeaponMountDefinition.defaultFacing/minArc/maxArc`) — replacing the reverted global spike hack —
  tuned to the ≈ ±135–150° sweet spot against the h2h sweep.
- **R2.** *(refinement, sweep-gated)* Differentiate arcs by hull class where it shapes the soft edge:
  brawler/line hulls run forward-weighted arcs; a kite-capable archetype may keep broader/rear coverage
  **at a measured cost**. NOTE: in a mirror this is **not balance-neutral** — broad rear coverage on a
  shared hull helps the fleeing (Skirmish) doctrine more, so R2 must be gated behind a sweep proving it
  doesn't *increase* Skirmish dominance. Point-defense/anti-missile mounts are **excluded** from arc
  restriction (functional carve-out). The gate (R3) is reached via uniform primary-gun arcs; R2 is a
  refinement, not the mechanism.
- **R3.** Soft edges: the **dominant doctrine's** win rate lands ≈ **55–65%** *in each cross-matchup
  cell* — i.e. Skirmish wins 55–65% whether it plays as player (Skirmish-vs-Assault) or as enemy
  (Assault-vs-Skirmish shows Assault winning 35–45%) — across 9v9/18v18/36v36, won by **elimination**
  (cap-hit% and draw% stay low), with **self-mirrors ≈ 50/50** (no side bias). (R10's aspiration was
  ~60–65%; relaxed to 55–65% to absorb scale variance — Unit 4 pass bar governs.)
- **R4.** Positional reward, not flat nerf: ships holding station / orbiting still bring guns to bear
  normally; the lethality dip is localised to the fleeing/kiting case (the intended punishment). Add a
  minimal turn-to-fire AI behaviour **only if** validation shows an unacceptable clock/lethality artifact.
- **R5.** Determinism/R7: authoring arcs on shipped hulls **changes those fleets' combat** → not
  byte-identical. Characterization-first: pin affected goldens/digests before, re-pin deliberately in
  the authoring unit. Hulls/scenarios that author **no** arc stay byte-identical (the arc-null default).
- **R6.** Unblock B3: the softened, fair roster is the precondition for the plan-executing enemy +
  agency re-gate (separate plan).
- **R7.** *(sibling lever)* Promote turret **traverse speed** to an authored per-weapon stat
  (degrees/sec): heavy weapons slow, light weapons fast. Today `Turret.rotationSpeed` is a hardcoded
  10°/s default; thread an authored value through the same data path (default preserves 10°/s →
  byte-identical when unauthored). A slow-traversing gun can't track a fast-crossing/orbiting target
  even within its arc — a second positioning lever the balance sweep can use alongside arcs.
- **R8.** *(dev tooling)* A toggleable **arc/facing debug overlay** on the radar that draws each turret's
  firing arc + current facing, mirroring the existing range-rings toggle — a debugging aid for
  authoring/tuning arcs and understanding ship behaviour.

## Scope Boundaries

- **No new arc engine math or data model.** `TurretArc` (traverse clamp + hull-tolerant fire gate),
  the `WeaponMountDefinition` arc fields, and the `mountType` discriminator all already exist (built by
  Spinal-Weapons U1); this plan only authors data values + validates. No new arc mechanism is created.
- **A dev-facing arc/facing *debug* overlay IS in scope** (R8, toggleable like range rings). What stays
  out: the *polished, player-facing* legibility layer (CIC arc tells, enemy-arc reads, styled symbology)
  — that belongs to the battleplans B5 UI work, not here.
- **No new ship-builder UI.** Arc/facing sliders already exist (`ItemAttributesPanel.kt`, from spinal),
  so player-authored arcs are *already* possible; this plan authors the bundled-fleet data, not UI.
- **Deviation is out** (parked feature, separate track).
- **B3 itself is out** — this unblocks it.

### Deferred to Separate Tasks

- **B3 plan-executing enemy + agency re-gate** — separate plan, gated on this plan's R3 verdict.
- **Arc legibility UI** (radar arc overlays, out-of-arc tells) — future Phase-B/UI work.
- **Player-authored arcs in the ship-builder** — future, if arcs become a player design axis.

## Context & Research

### Relevant Code and Patterns

- **Arc data model:** `components/game-core/api/.../shipdesign/SlotDefinition.kt` —
  `WeaponMountDefinition(mountPoint, defaultFacing, minArc, maxArc, mountType)`; arcs are a property of
  the **hull slot** (turret ring). `mountType` distinguishes `turret` from point-defense/spinal — the
  carve-out key for R2.
- **Authoring surface (CORRECTED — code-verified):** the fleet spawns from **bundled JSON assets**
  `components/game-core/api/src/commonMain/composeResources/files/default_ships/*.json`
  (`enemy_heavy`, `enemy_light`, `enemy_medium`, `player_ship`, `falchion`, `petrel`), loaded by
  `DefaultShipDesignLoader` → `ShipDesignConverter` → `TurretConfig`. Each JSON's `weaponMount` blocks
  carry `defaultFacing` but no `minArc`/`maxArc` (arc-null = free 360° today). **Arcs are authored by
  adding `minArc`/`maxArc` to those JSON `weaponMount` blocks.** `PartsCatalog.kt` (ship-builder) only
  seeds NEW player-authored designs in the builder UI — editing it does **not** change any swept ship.
- **Data conversion (already threads arcs, no change):** `ShipDesignConverter.kt` →
  `TurretConfig(defaultFacing, minArc, maxArc)`; covered by `ShipDesignConverterTest.kt` (arc round-trip
  asserted). JSON is back-compat (`ignoreUnknownKeys`), so adding the fields is safe.
- **Engine arc behaviour (unchanged):** `features/game/impl/.../actors/Turret.kt` (`TurretArc.clampOffset`,
  `withinHullArc` fire gate; free-360° when arcs null) and `.../actors/Ship.kt` turret construction.
- **FOUNDATION — reuse the Spinal-Weapons U1 arc mechanism, don't reinvent it**
  (`docs/plans/2026-07-03-001-feat-spinal-weapons-combat-ai-plan.md`). That feature *built the general
  firing-arc system* and made authored arcs live at runtime: the `WeaponMountDefinition.minArc/maxArc/
  defaultFacing` fields, the `mountType` discriminator (`turret` vs `spinal`), the `TurretArc` clamp +
  **hull-tolerant fire gate** (a shot outside the strict arc but where the target hull subtends it still
  fires — arc widened by the target's angular half-extent + ~0.5° margin), and even the ship-builder
  arc/facing sliders (`ItemAttributesPanel.kt`). Its own plan states the enforcement "lands on **all**
  mounts — turrets with authored arcs get them too." **This plan is the second consumer of that exact
  mechanism** (fleet primary-gun arcs), using the same fields/engine path with zero new arc code — a
  spinal mount is `mountType=spinal` + micro-arc + hull-aim; a fleet gun is `mountType=turret` + a
  wide-but-rear-blind arc + normal fire-control traverse. Both clamp/gate through the same `TurretArc`.
- **Heading model (why arcs bite on kiters — with a caveat):** `features/game/impl/.../navigation/ShipNavigator.kt`
  — a ship at station faces the **combat target**; a *moving* ship steers to the drag-optimal candidate
  heading, **usually but not always travel-aligned** (it may turn broadside to scrub lateral drag). So a
  retreating kiter tends to present **stern or flank** (not its forward guns) to the pursuer — a
  heading-dependent tax, not a guaranteed pure-rear blind. Unit 3 measures the *realized* turret-to-pursuer
  bearing rather than assuming pure stern-on.
- **Measurement harness:** `.context/arc-sweep.sh` (**exists — created in the spike**) + `.context/arcspike/`
  (regenerable); `tools/sim-runner` h2h mode (`--plan/--enemy-plan`, R20 clock); mirror-ladder presets
  `MirrorLadderPresets.kt` (9v9/18v18/36v36; tiles the demo composition, which uses the `default_ships` designs).
- **Shared-design blast radius:** `enemy_heavy` is also used by `HeavyMirrorPreset` + `SpinalScenarioPresets`;
  the `default_ships` designs also back `DemoScenarioPreset` / `CommandPhase2Preset` — so arc edits re-pin
  those scenarios' goldens too (Unit 1 must enumerate all of them).
- **Traverse speed already exists (hardcoded):** `features/game/impl/.../actors/Turret.kt`
  `rotationSpeed: AngleRadians = 10f.deg.rad` slews the turret each frame via
  `currentRotation.rotateTowards(..., rotationSpeed / dt)`. R7 promotes this to an authored per-weapon
  stat (likely a `GunData` field, deg/sec) threaded `GunData → TurretConfig → Turret` — NOT the ship's
  `ShipStatsCore.turnRate` (that's hull rotation, a different quantity).
- **Toggleable-overlay pattern to mirror (R8):** `GameStateManager` owns `_showRangeRings:
  MutableStateFlow<Boolean>` (+ `setShowRangeRings`); `GameVM` mirrors it into state + a toggle intent;
  `ui/DisplayLayersControl.kt` is the toggle control, explicitly built "Extensible" for a second layer;
  `render/radar/RadarOverlay.kt` draws the rings from a lightweight snapshot (the overlay "never touches
  the squadron model"). The arc overlay adds a sibling `showTurretArcs` flag + snapshot fields (per-turret
  `defaultFacing/minArc/maxArc` + live `currentRotation`).
- **Fleet catalog / TTK targets:** `docs/fleet_design.md`, `docs/factions.md`.

### Institutional Learnings

- **Characterization-first + deliberate re-pin** — `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md`
  and the Far-band precedent (battleplans A3): pin goldens/digest before, re-pin intentionally in the
  same unit with rationale. Load-bearing here because arc authoring changes the shipped fleet.
- **Slot/data authoring** — `docs/solutions/best-practices/slot-system-authoring-patterns-2026-05-09.md`:
  behaviour authored as data, never class-sniffed (`MountType` note in `SlotDefinition.kt`); keep the
  authored set small and deterministic.
- **Physics/AI tuning** — `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`:
  a single named boundary constant (the arc half-width), tune against the sweep, prefer closed-form.

### External References

- None — fully local (existing arc infra + harness).

## Key Technical Decisions

- **Unify with the spinal arc foundation, don't reinvent.** The firing-arc system already exists
  (Spinal-Weapons U1): same `WeaponMountDefinition` fields, same `TurretArc` clamp + hull-tolerant gate,
  same `mountType`, same ship-builder sliders. This plan authors *values* on primary-gun mounts; it adds
  **no** arc mechanism, type, or engine path. Spinal mounts (already authored with a micro-arc +
  `mountType=spinal` + hull-aim) and PDC/interceptor mounts are **left untouched** — arc authoring only
  fills `null`-arc primary `turret` mounts.
- **Arc = hull-slot property, authored in the bundled `default_ships` JSON.** Reuse the existing
  `WeaponMountDefinition` arc fields; no engine change. A hull's coverage is its slot layout, so ship
  class *is* the differentiation axis.
- **Point-defense mounts are carved out.** Rear-blind arcs must apply to **primary guns only** — an
  omnidirectional PDC/anti-missile mount (e.g. `falchion.json` carries PDCs) is functionally broken by
  a forward arc. "Uniform" means uniform across primary `turret` mounts, keyed off `mountType`, not
  point-defense/interceptor mounts.
- **Balance comes from movement asymmetry, not per-side data.** In a mirror both fleets are identical;
  the Assault/Skirmish gap emerges because the doctrines *move* differently (close vs flee) under the
  same arcs. Uniform forward-weighted arcs are the primary lever; class differentiation (R2) is a
  refinement — but note it is **not balance-neutral in a mirror**: broad rear coverage on a shared hull
  helps the *fleeing* (Skirmish) doctrine more than the *closing* (Assault) one, so it can push the
  wrong way and must be sweep-gated (see R2 / Risks), not assumed neutral.
- **Sweet spot ≈ ±135–150°** (rear-blind 60–90°); ±110° over-nerfs into clock chaos. Tune the exact
  value against the sweep (a single boundary constant per hull-class arc profile). The spike reached
  only ~66–76% at this range, so hitting 55–65% (esp. at the untested 36v36) is **not guaranteed** by
  the arc constant alone.
- **Characterization-first, not additive-invisible.** Unlike prior additive battleplan work, this
  *intentionally* changes the shipped fleet's combat; affected goldens/digests re-pin deliberately.
- **Turn-to-fire AI is conditional.** The gate is reached without it (spike used plan-static). Only add
  a minimal facing behaviour if validation shows the softening is a lethality/clock artifact rather
  than genuine positional punishment.

## Open Questions

### Resolved During Planning

- **Where arcs are authored** → the bundled `default_ships/*.json` `weaponMount` blocks (loaded by
  `DefaultShipDesignLoader` → `ShipDesignConverter`), **not** `PartsCatalog.kt` (which only seeds the
  ship-builder UI and doesn't feed the swept fleet). No converter change needed.
- **Is engine work needed** → no; `TurretArc` clamp + fire gate already implement arc behaviour.
- **Does the gate need per-side/per-doctrine arcs** → no; movement asymmetry + uniform hull arcs are the
  mechanism for the mirror gate. Doctrine is a runtime battleplan, not a ship property, so arcs can't be
  "per-doctrine."

### Deferred to Implementation

- **Exact arc half-width per hull class** — tune against the sweep (R1/R3); ≈ ±135–150° is the starting bracket.
- **Which hull classes (if any) get kite-capable coverage and at what stat cost** (R2) — decide against
  the sweep once the uniform baseline lands; may be deferred to a follow-up if the uniform gate passes.
- **Whether a turn-to-fire AImin behaviour is needed AND whether it is safe** (R4) — depends on the
  measured lethality/draw profile; **and** on a directional check: turn-to-fire recovers lethality for
  *fleeing* ships too, so it may help Skirmish ≥ Assault and re-open the edge. Decide from Unit 3 data;
  if AImin lands, Unit 4 must re-run (the gate is downstream of any AI heading change).
- **Whether uniform arcs reach 55–65% at 36v36** — the spike stopped at 18v18 (~66–76%); 36v36 is the
  untested scale where the analogous mechanic (deviation) reversed. May force R2 / a co-lever.
- **Exact set of goldens/digests to re-pin** — must enumerate every scenario using the six
  `default_ships` designs (mirror ladder, HeavyMirror, Spinal presets, Demo, CommandPhase2), not just
  the mirror digest (Unit 1).

## Implementation Units

- [x] **Unit 1: Characterize current combat goldens for the affected fleet (pin before change)** —
  DONE 2026-07-26. Baseline **green** (`:tools:sim-runner:jvmTest` + `:features:game:impl:jvmTest` BUILD
  SUCCESSFUL). Re-pin set (fixed-digest combat goldens over the `default_ships`/demo fleet): primary =
  `AdmiralSeamTest.PASSIVE_GOLDEN_5EED` (= `4e3bb3b97a98`). Stay-green (determinism/round-trip, not a
  fixed value): `MasterSeedDeterminismTest`, `ScenarioInputTest`. Unaffected (synthetic fixtures / pure
  math): `BasicAICharacterizationTests`, `TurretArcTests`, `FarRangeBandTest`. Per-metric review of the
  re-pin lands in Unit 2 (compare the demo battle's impacts/shipsLost/TTK before vs after).

**Goal:** Lock the current (no-arc) combat behaviour of the hulls/scenarios this plan will edit, so the
arc change is a deliberate, reviewed re-pin rather than a silent golden churn.

**Requirements:** R5.

**Dependencies:** none.

**Files:**
- Test: every combat characterization/golden/digest suite keyed to the six `default_ships` designs —
  the mirror-ladder + `PASSIVE_GOLDEN_5EED` impact-digest suites (e.g. `AdmiralSeamTest`,
  `ScenarioInputTest`), plus `HeavyMirrorPreset` and `SpinalScenarioPresets` outcome/digest tests (they
  reuse `enemy_heavy`), and any bundled-asset/`ValidationFleet` characterization. Confirm green + record.

**Approach:** The to-be-arced hulls are known up front — the `default_ships` primary-gun mounts (Unit 2
scope), so no circular dependency. `grep` every scenario/test referencing the six design names, pin each,
and record a **per-metric baseline** (per-ship TTK, shots-fired, hit-rate, cap-hit%) — not just digest
identity — so Unit 2's re-pin is reviewed as a bounded, expected-magnitude change, not an opaque digest
swap. No production change in this unit.

**Execution note:** Characterization-first — this unit only pins; Unit 2 re-pins deliberately.

**Patterns to follow:** Far-band A3 characterization-first re-pin discipline; plan-deepening learning.

**Test scenarios:**
- Happy path: the full combat golden/digest suite is green at HEAD (baseline + per-metric baseline recorded).
- Edge case: the enumerated re-pin set covers all scenarios using the six designs (mirror ladder,
  HeavyMirror, Spinal, Demo, CommandPhase2) — not just the mirror digest.

**Verification:** a recorded baseline (digest + per-metric) + an explicit, complete list of goldens
Unit 2 will change.

- [x] **Unit 1b: Arc/facing debug overlay (toggleable, like range rings)** — DONE 2026-07-26. New
  `showTurretArcs` display layer (defaults **OFF** → combat byte-identical, golden intact), mirroring the
  range-rings toggle across `GameStateManager`/`GameVM`/`DisplayLayersControl`/`GameScreen`/`RadarOverlay`.
  Pure `TurretArcSnapshot` + `turretArcWedge()` geometry helper (draws arc wedge, null-arc→full ring,
  facing tick). Strings + icon added (no hardcoded UI text). Tests: `GameStateManagerTest` toggle
  round-trip + `TurretArcWedgeTest` (4 geometry cases). `:tools:sim-runner:jvmTest` +
  `:features:game:impl:jvmTest` green.

**Goal:** A radar overlay that draws each turret's firing arc (wedge from `defaultFacing ± min/max`) and
current facing, toggled like the range rings — a dev aid for authoring/tuning arcs (R8) and understanding
ship behaviour. Landed early so it accelerates Unit 2's tuning.

**Requirements:** R8.

**Dependencies:** none (independent of the data-authoring units; do it first as a tuning aid).

**Files:**
- Modify: `features/game/impl/.../managers/GameStateManager.kt` (add `_showTurretArcs: MutableStateFlow<Boolean>`
  + setter, mirroring `_showRangeRings`; extend the render snapshot with per-turret `defaultFacing`/`minArc`/
  `maxArc` + live `currentRotation`), `features/game/impl/.../render/radar/RadarOverlay.kt` (draw the arc
  wedge + facing tick), `features/game/impl/.../ui/DisplayLayersControl.kt` (second toggle), `.../ui/GameVM.kt`
  (mirror flag + toggle intent), `.../ui/GameScreen.kt` (pass `turretArcsVisible`).
- Strings: `components/design/.../composeResources/values/strings.xml` + `LFRes.kt` (toggle label/description —
  no hardcoded composable strings).
- Test: `features/game/impl/.../ui/GameVMTest.kt` (toggle round-trip) + a RadarOverlay arc-geometry test.

**Approach:** Mirror the `showRangeRings` round-trip exactly (manager owns the `StateFlow`, VM mirrors,
composable holds no logic). The overlay reads the same lightweight snapshot pattern (never touches the
squadron model). Draw a free-360° mount distinctly (full ring / no wedge) from an arc mount (wedge) and a
spinal mount (micro-wedge), and show `currentRotation` as a facing tick so slew (R7) is visible too.

**Patterns to follow:** `GameStateManager._showRangeRings` + `setShowRangeRings`; `DisplayLayersControl`
(the "Extensible" second-toggle hook); `RadarOverlay` range-ring draw + snapshot; `GameVM` toggle intent.

**Test scenarios:**
- Happy path: toggling the control flips `showTurretArcs` and the overlay draws/clears (VM round-trip).
- Happy path: an arc mount renders a wedge spanning `[defaultFacing+minArc, defaultFacing+maxArc]`; a
  null-arc mount renders as free-360°; a spinal mount renders its micro-wedge.
- Edge case: the facing tick tracks `currentRotation` as the turret slews (visualises R7 traverse speed).
- Edge case: default off (or a sane default) — does not alter existing default-layer behaviour/goldens.

**Verification:** the overlay toggles like range rings and correctly draws arcs + facings for arc, null,
and spinal mounts; usable to eyeball the Unit-2 arc authoring live.

- [x] **Unit 2: Author forward-weighted firing arcs on the bundled fleet's hull weapon slots** — DONE
  2026-07-26. Authored ±135° (`minArc/maxArc = ∓2.3562` rad) on both primary-gun mounts of the 4
  mirror-fleet designs (`enemy_light/medium/heavy`, `player_ship`); `falchion`/`petrel` (spinal/PDC,
  not in the mirror ladder) left untouched = sentinels. Directional sweep (9v9, 40 seeds): Skirmish
  dominance ~94% → **~65–78%** (A-vs-S assault 4%→10%, S-vs-A skirmish 94%→65%) — reproduces the ±135°
  spike, elimination (cap ≤6). Golden re-pinned deliberately: `AdmiralSeamTest.PASSIVE_GOLDEN_5EED`
  `4e3bb3b97a98` → `a8f9376dd9b2` (164 impacts/14 lost → 142/13); determinism held (`[u2/replay]` +
  `[u3/json-drive]` print the identical new digest, sibling determinism test green). Arc authoring
  guarded by the golden + `ShipDesignConverterTest` round-trip + `TurretArcTests` gate. Full tuning to
  55–65% target is Unit 4's gate.

**Goal:** Replace the reverted global spike hack with real per-hull arcs: forward-weighted
`defaultFacing/minArc/maxArc` on the fleet's turret mounts, tuned to the ≈ ±135–150° sweet spot, so
kiting is punished by geometry. Re-pin the goldens identified in Unit 1.

**Requirements:** R1, R5.

**Dependencies:** Unit 1.

**Files:**
- Modify: `components/game-core/api/src/commonMain/composeResources/files/default_ships/*.json` — add
  `minArc`/`maxArc` (and set `defaultFacing`) to the **primary-gun `turret` `weaponMount` blocks that
  currently have null arcs**. **Skip** (a) `mountType=spinal` mounts — they already author a micro-arc +
  hull-aim (Spinal-Weapons U1) — and (b) point-defense/interceptor mounts (e.g. the `falchion` PDCs).
  The rule mirrors the spike's `tc.minArc ?: …` (only fill null-arc mounts), so existing authored arcs
  are never overwritten. This is the real path to the swept fleet.
- (No change expected) `components/game-core/api/.../shipdesign/ShipDesignConverter.kt` — already threads arcs.
- (Do NOT edit for the gate) `features/ship-builder/impl/.../data/PartsCatalog.kt` — only affects
  future player-built designs; optionally align it in a follow-up for consistency, but it has no effect
  on the balance gate.
- Test: `components/game-core/api/.../shipdesign/ShipDesignConverterTest.kt` (extend if needed); re-pin
  the affected combat goldens/digests from Unit 1 (mirror ladder + HeavyMirror + Spinal + Demo).

**Approach:** Author arcs as a single named half-width constant per hull-class arc profile (physics-tuning
learning). Start uniform (all **primary-gun** turrets forward-weighted ≈ ±145°; PDCs untouched), run
`.context/arc-sweep.sh`, adjust the constant to land R3. Re-pin changed goldens **in this unit** with a
per-scenario rationale citing the per-metric deltas from Unit 1 (deliberate combat change, R5). Because
nearly the whole shipped fleet gets arcs, the "no-arc hull = byte-identical" tripwire only fires for
synthetic fixtures + PDC mounts — so **keep at least one primary-gun archetype (or scenario) un-arced as
a live regression sentinel**, and rely on the per-metric bound (not digest identity) to review the rest.

**Execution note:** Characterization-first — re-pin the Unit-1 goldens deliberately here, not incidentally;
verify each re-pin delta is within the expected magnitude, not an unexplained swing (guards against a
mis-signed `defaultFacing` or a slew-order non-determinism hiding inside the mass re-pin).

**Patterns to follow:** slot-system-authoring (data-authored, small deterministic set); Far-band re-pin;
`ShipDesignConverterTest` arc round-trip assertions.

**Test scenarios:**
- Happy path: a `weaponMount` authored with `minArc/maxArc/defaultFacing` round-trips through
  `ShipDesignConverter` into `TurretConfig` unchanged.
- Happy path: a fleet ship with forward arcs cannot fire on a target directly astern (outside arc) but
  can on a target ahead/broadside — asserted via the arc fire gate at representative bearings.
- Edge case (carve-out): a PDC/interceptor mount keeps free-360° and still intercepts a rear threat.
- Edge case (spinal untouched): a `mountType=spinal` mount keeps its authored micro-arc + hull-aim
  behaviour unchanged (arc authoring never overwrites an already-authored arc).
- Edge case (sentinel): the retained un-arced archetype/scenario keeps a byte-identical impact digest.
- Edge case: re-pinned goldens change **only** within the per-metric bound recorded in Unit 1
  (documented per-scenario rationale).

**Verification:** the fleet fights with forward-weighted primary-gun arcs headless; PDCs still cover the
rear; ShipDesignConverter round-trip green; the sentinel stays byte-identical; every re-pin is bounded
and justified.

- [x] **Unit 2b: Authored per-weapon turret traverse speed (deg/sec)** — DONE 2026-07-26 (capability;
  differentiated values tuned in Unit 4 per the deferred-to-implementation note). Added
  `GunData.traverseDegPerSec: Float = 10f` (@Serializable additive; default reproduces the historical
  hardcoded `Turret.rotationSpeed = 10f.deg.rad`); `Turret` now derives `rotationSpeed =
  gunData.traverseDegPerSec.deg.rad` (no Ship change — Turret already holds gunData). Golden
  `a8f9376dd9b2` **unchanged** (byte-identical default proven end-to-end). Tests:
  `GunDataSerializationTest` (default=10, authored value round-trips). Live slew-rate is engine-coupled
  (like the arc math) so the golden is the end-to-end guard. Authoring heavy-slow/light-fast values on
  the fleet is folded into the Unit 4 tuning gate.

**Goal:** Promote the hardcoded `Turret.rotationSpeed` (10°/s) to an authored per-weapon stat so heavy
weapons traverse slowly and light weapons quickly (R7) — a second positioning lever (a slow gun can't
track a fast crosser even within its arc) and a knob the balance sweep can turn alongside arcs.

**Requirements:** R7.

**Dependencies:** none mechanically; sequence with/after Unit 2 so the sweep can tune arcs + traverse
together. Best visualised with Unit 1b's facing tick.

**Files:**
- Modify: `components/game-core/api/.../data/GunData.kt` (add `traverseDegPerSec: Float` with a default =
  today's 10°/s → byte-identical when unauthored), `.../shipdesign/ShipDesignConverter.kt` +
  `data/ShipConfig.kt` `TurretConfig` (thread the value), `features/game/impl/.../actors/Ship.kt` (pass it
  to the `Turret` constructor), `features/game/impl/.../actors/Turret.kt` (use the authored value instead
  of the hardcoded default). Author values on the bundled `default_ships/*.json` weapon stats (heavy slow,
  light fast).
- Test: `GunData`/`ShipDesignConverterTest` (stat threads through), a `Turret` slew-rate test, and re-pin
  any goldens for weapons given a non-default traverse.

**Approach:** Additive stat with a default equal to the current constant, so unauthored weapons stay
byte-identical (like `dragK`/`ammoType`). Author heavy-gun slow / light-gun fast values on the fleet;
re-pin affected goldens deliberately (characterization-first, with Unit 1's per-metric bound). The value
is `deg/sec`, converted to the per-frame `rotateTowards` step exactly as `rotationSpeed` is today.

**Execution note:** Characterization-first for any weapon given a non-default traverse; unauthored = byte-identical.

**Patterns to follow:** `GunData` stat fields (reload/cycle/burst); `ProjectileStats` additive-default
(`dragK`) byte-identical precedent; the existing `rotationSpeed` slew math in `Turret`.

**Test scenarios:**
- Happy path: a weapon authored `traverseDegPerSec` slews at that rate (assert time-to-align vs a fast/slow value).
- Happy path: the stat threads `GunData → TurretConfig → Turret` unchanged (converter round-trip).
- Edge case: a weapon with no authored traverse keeps 10°/s and a byte-identical impact digest.
- Integration: a slow-traverse heavy gun fails to keep a fast-crossing target aligned (fire gate stays shut) while a fast-traverse light gun tracks it.

**Verification:** traverse speed is per-weapon authored; heavy guns visibly lag fast targets (via Unit 1b
overlay); unauthored weapons byte-identical; the sweep can tune traverse as a lever.

- [x] **Unit 3: Positional-reward / turn-to-fire validation (+ minimal AImin only if needed)** — DONE
  2026-07-26. **Verdict: arcs reward positioning; NO AImin needed.** Positional mechanism proven pure
  (`TurretArcTests.fleetArc_forwardAndBroadsideTargets_bearGuns` — forward/±90° broadside within the
  ±135° arc → guns bear; `fleetArc_sternTarget_isTaxed` — ~±180° stern outside → no shot, the intended
  kite tax). Lethality preserved at both scales by **elimination, not clock**: 9v9 cap ≤6/draw ≤5 (Unit 2),
  18v18 cap ≤5/draw ≤2 (A-vs-S assault 20%→45%, S-vs-A skirmish 82%→78%; Skirmish dominance ~50–78%,
  avg ~64% → toward target). So the lethality dip is localised to the retreat posture (not a general
  nerf) and does not produce a clock artifact → the conditional AImin is **not** built (its risk of
  recovering the kiter's lethality is moot). Direction asymmetry (50 vs 78) + full cap/draw guard resolve
  in the Unit 4 100-seed gate.

**Goal:** Confirm arcs *reward positioning* rather than flatly nerfing lethality — ships at station and
in orbit still bring guns to bear; the lethality dip is localised to the fleeing/kiting case. Add a
minimal turn-to-fire behaviour only if the data shows an unacceptable clock/lethality artifact.

**Requirements:** R4 (gates the AImin addition) + R3 (lethality/clock validation of the arc'd fleet).

**Dependencies:** Unit 2. (If AImin ships, Unit 4 must re-run — see Unit 4.)

**Files:**
- Test: `features/game/impl/.../squadron/` (or `ai/`) a focused test that an orbiting/holding ship with
  a ≈ ±145° arc brings guns to bear on a target at station/broadside; and a characterization of the
  fleeing case (target astern → gated off).
- (Conditional) Modify: `features/game/impl/.../navigation/ShipNavigator.kt` or `.../ai/BasicAI.kt` — a
  minimal "prefer a heading that brings a live target into arc when not committed to a travel heading",
  **only if** validation shows excess draws/lethality collapse attributable to arcs, not kiting.

**Approach:** Use the harness TTK/cap-hit/draw telemetry from Unit 2's sweep to check whether the
lethality dip is concentrated in the kiting posture (intended) or general (a nerf). **Critical safety
check (adversarial review):** turn-to-fire "rotate a firable target into arc" logic helps a *fleeing
kiter* as much as an orbiter — so before adding it, pre-register a **directional test**: does AImin
recover more win-rate for **Skirmish** than **Assault**? If it is symmetric or Skirmish-favouring, AImin
**re-opens the very edge the arcs closed** and must not ship (or must be scoped so it only fires when a
ship is *not* committed to a retreat/flee heading). Only add AImin if (a) the dip is a general clock
artifact AND (b) the directional test shows it favours the closer. Any AImin that ships makes **Unit 4 a
mandatory re-run** — the gate is downstream of every AI heading change. If the dip is localised to kiting,
no AI change; document arcs as a positional lever.

**Execution note:** Data-driven and directionally-gated — AImin is not "richness"; it can undo the
balance, so it is gated on both the clock profile *and* the Skirmish-vs-Assault recovery split.

**Patterns to follow:** `ShipNavigator` heading derivation (station→face-target, move→face-travel);
pure-object AI testing pattern.

**Test scenarios:**
- Happy path: an orbiting ship (target ~90°) with ±145° arc fires normally (guns bear).
- Happy path: a ship holding station faces the target and fires (unchanged).
- Edge case (intended punishment): a ship actively fleeing (target astern, outside arc) cannot fire —
  the kite is geometrically taxed.
- Integration (conditional AImin): with the facing behaviour on, an idle/holding ship rotates to bring
  a live in-range target into arc, recovering lethality without re-enabling free-kiting.

**Verification:** normal combat lethality preserved at station/orbit; the lethality tax is localised to
kiting; if AImin was added, the draw/cap profile improves without erasing the anti-kite effect.

- [~] **Unit 4: Balance gate — cross-scale h2h sweep + self-mirror fairness verdict** — RAN 2026-07-26,
  **VERDICT: FAIL (fairness)** (`docs/playtest-notes/2026-07-26-turret-arcs-balance-gate.md`). Cross
  soft-edge is close (mean Skirmish dominance 18v18 **62%**, 36v36 **64%** — in band, by elimination;
  9v9 hot at 73%), BUT self-mirror fairness fails in 2/4 cells (9v9 S-v-S **33/66**, 18v18 A-v-A
  **37/63**). Root cause: forward arcs expose a latent **fixed-CCW orbit-handedness** bias
  (`GameStateManager.sideFor`) that was cosmetic under 360° turrets. **Failure branch:** fix side-symmetric
  orbit handedness (AI/geometry change), then re-run the gate; the ±135° arc value + in-band 18v18/36v36
  edge are reusable. Traverse (Unit 2b) reserved for the 9v9 hot cell. **B3 remains blocked until the
  fairness fix + gate re-run pass.** **Fix attempt #1 (mirror-odd orbit-handedness tie-break) did NOT
  resolve it** (9v9 S-v-S 33/66→70/30, 18v18 A-v-A 37/63→30/70 — flipped, not fair; reverted). Handedness
  is a big driver but the residual asymmetry is deeper (arcs amplify a player/enemy execution-path or RNG
  side-asymmetry that was cosmetic under 360° turrets) → needs a focused debugging pass, not a one-liner.
  See the gate note's "Fix attempt #1" + "Deeper diagnosis".
  **RESOLVED / LOCKED IN 2026-07-26 (gate re-run #2).** Verified the lead-aim path already uses shooter
  velocity (a suspected missing-own-velocity bug did NOT hold); folded relative crossing velocity into
  `TargetSuitability` (commit `e10f273`, golden re-pin `a8f9376dd9b2`→`17da149f5e4b`) and re-ran the gate.
  Cross soft-edge now well-centred (18v18 **58%**, 36v36 **56%**, by elimination; 9v9 hot ~74%). The
  self-mirror "bias" is **variance, not a fixed side edge**: Assault mirrors fair+stable (53–55% both
  gates), Skirmish mirrors swung 33%→69% on identical seeds (knife-edge kite-to-clock equilibrium).
  Per maintainer: **lock in here.** Arc mechanic is core going forward. Caveats (future tuning, not
  blockers): 9v9 hot cell, Skirmish-mirror variance / rising 18v18 draw+cap. B3 may proceed with these
  noted.

**Goal:** The formal balance gate that unblocks B3: with authored arcs (and any Unit-3 AImin), the
Skirmish↔Assault edge is soft (~55–65%) across 9v9/18v18/36v36 by elimination, and self-mirrors stay
~50/50. Record the verdict.

**Requirements:** R3, R6.

**Dependencies:** Unit 2 (and Unit 3 if AImin landed).

**Files:**
- Modify/extend: `.context/arc-sweep.sh` (add 36v36; add self-mirror-with-arcs fairness cells at 9v9 and
  18v18; 100 seeds for the gate run) and its analyzer.
- Create: `docs/playtest-notes/YYYY-MM-DD-turret-arcs-balance-gate.md` (pre-registered thresholds, then
  results + verdict).

**Approach:** Pre-register the pass bar: the **dominant doctrine wins 55–65% in each cross-matchup cell**
(Skirmish-vs-Assault and Assault-vs-Skirmish both show Skirmish at 55–65%) at **all three scales incl.
the untested 36v36**; **cap-hit% + median-TTK not materially worse than the no-arc baseline** (the
not-a-clock-artifact guard); self-mirror 50±5 over 100 seeds. Run the sweep, compare to the spike's
50-seed read, tune the Unit-2 arc constant if needed, and record PASS/adjust. **If Unit 3 shipped an
AImin, re-run this whole gate after it.** On PASS → B3 unblocked. On a stubborn edge (esp. 36v36, where
the spike has no data) → escalate to the **traverse-speed lever (R7 / Unit 2b — slower heavy guns
punish fast crossers)**, the R2 class layer, or a structural co-lever
(`SEPARATION_SHIFT_M`/`ASSAULT_SPREAD`) — note the structural co-levers are named but **unvalidated**, so
a 36v36 miss is a real stall risk, not a guaranteed fallback.

**Execution note:** Deterministic byte-identical JSONL per `(scenario, seed)`; large sweeps run as
background scripts (the 30s MCP cap kills 100-seed runs).

**Test scenarios:**
- Happy path: 100-seed h2h at 9v9/18v18/**36v36** shows the dominant doctrine at 55–65% in each cross
  cell, by elimination.
- Edge case: self-mirror (Assault-v-Assault, Skirmish-v-Skirmish) with arcs stays 50±5 (no side bias).
- Edge case (clock guard): cap-hit% and median TTK are not materially worse than the no-arc baseline.
- Edge case (36v36): confirm the density effect that reversed *deviation* does not blunt *arcs* at the
  largest scale (the spike never tested this).
- Determinism: identical summary JSONL for a repeated `(scenario, seed)`.

**Verification:** a pre-registered, recorded verdict; soft edges across scales by elimination; fairness
held; a documented go/no-go that unblocks B3.

- [x] **Unit 5: Docs fold-back** — DONE 2026-07-26. Added `docs/fleet_design.md` §4.4 "Turret firing
  arcs & traverse (shipped)": the arc lever (±135° fleet default, reusing Spinal U1), authorable
  `traverseDegPerSec`, relative-velocity target scoring, the debug overlay, and the balance role +
  variance caveat. Gate verdict recorded in `docs/playtest-notes/2026-07-26-turret-arcs-balance-gate.md`.

**Goal:** Record the arc-per-hull-class layout + the balance decision so the fleet catalog and design
docs reflect the new combat-model axis.

**Requirements:** R1, R2 (documentation of).

**Dependencies:** Unit 4 PASS.

**Files:**
- Modify: `docs/fleet_design.md` (per-hull-class firing-arc layout + **per-weapon traverse-speed values**
  + rationale), `docs/factions.md` if arc archetypes touch faction flavour; note the new dev overlay in
  `docs/ai_workflows.md` (debugging aid); a one-line note in the battleplans plan
  (`docs/plans/2026-07-12-001-feat-battleplans-doctrine-plan.md`) that balance pre-work landed and B3 is unblocked.

**Approach:** Document the authored arc profiles, the sweet-spot value, and the gate verdict; cross-link
the spike note and this plan.

**Test scenarios:** Test expectation: none — documentation only.

**Verification:** fleet_design reflects the arc layout; the balance decision + gate verdict are recorded.

## System-Wide Impact

- **Interaction graph:** arcs flow `WeaponMountDefinition` → `ShipDesignConverter` → `TurretConfig` →
  `Ship` → `Turret`/`TurretArc` (clamp + fire gate). No new seam; the arc path already exists.
- **State lifecycle risks:** none new — arcs are static per-turret data read each tick; no allocation.
- **API surface parity:** `WeaponMountDefinition`/`TurretConfig` already carry arc fields; no signature
  change. The change is authored *values*, not new contract.
- **Integration coverage:** the cross-layer proof is the harness sweep (Unit 4) — arc data → in-fight
  behaviour → balance outcome — which unit tests alone can't establish.
- **Unchanged invariants:** the retained un-arced sentinel + PDC/interceptor mounts keep free-360° and a
  byte-identical impact digest (R5). Phase-2 squadron command + battleplan layers are untouched. The
  engine arc math is unchanged; `WeaponMountDefinition`/`TurretConfig` signatures are unchanged (values only).
- **Changed invariant (deliberate, broad):** nearly the whole bundled fleet's combat changes — every
  scenario using the six `default_ships` designs (mirror ladder, HeavyMirror, Spinal, Demo,
  CommandPhase2) re-pins in Unit 2. Because the digest tripwire is mostly consumed by the change itself,
  the review relies on the Unit-1 per-metric bounds + the sentinel, not digest identity alone.

## Risks & Dependencies

| Risk | Mitigation |
|------|------------|
| Arcs soften the edge only via a lethality drop → clock/draw artifact | Unit 4 clock guard (cap-hit% + median TTK vs baseline); Unit 3 turn-to-fire AImin if the dip is general, not kiting-localised. |
| Arcs break normal combat (orbiters/station can't bring guns to bear) | Keep ≥±135° (broadside stays in-arc); Unit 3 validates station/orbit lethality explicitly. |
| Golden churn hides an unintended behaviour change | Characterization-first (Unit 1 pin → Unit 2 deliberate re-pin with rationale); no-arc hulls byte-identical tripwire. |
| Uniform arcs don't reach 55–65%, esp. at the **untested 36v36** (spike only reached ~66–76% at 9v9/18v18) | R2 class layer or a co-lever (`SEPARATION_SHIFT_M`/`ASSAULT_SPREAD`) — but these are **unvalidated**, so Unit 4 can genuinely stall; treated as an accepted gate risk, not a guaranteed fallback. |
| **Turn-to-fire AImin (Unit 3) recovers the kiter's lethality → re-opens the edge** | Directional pre-test (Skirmish vs Assault recovery split) gates AImin; scope it to fire only when not committed to a retreat heading; Unit 4 re-runs after any AImin. |
| **Point-defense mounts broken by forward arcs** (falchion PDCs) | Carve out PDC/interceptor mounts by `mountType`; "uniform" = primary guns only; Unit 2 sentinel + Unit 1 per-metric baseline catch regressions. |
| **Class-differentiation (R2) worsens the mirror** — broad rear coverage helps the fleeing (Skirmish) doctrine more | Not neutral: state the directional hypothesis and sweep-gate R2 before shipping; treat the stat "cost" as a measured tunable, not assumed sufficient. |
| Whole-fleet re-pin hides an unintended change inside a mass digest swap | Per-metric characterization (TTK/hit-rate/cap-hit deltas) + a retained un-arced sentinel, not digest identity alone (Units 1–2). |
| Heading model overstated (ships turn broadside, not pure stern) → arc effect weaker/heading-dependent | Unit 3 measures realized turret-to-pursuer bearing; the spike already confirms a net effect empirically, so tune the constant to observed, not modelled, behaviour. |

## Documentation / Operational Notes

- `docs/fleet_design.md` records the shipped firing-arc layout and its Foundation-A role.
- Preserve the arc-balance sweep as evidence that facing changes outcomes; do not tune back to its
  July doctrine percentages before the autonomous behaviour gates pass.

## Sources & References

- **Origin / spike verdict:** `docs/playtest-notes/2026-07-26-deviation-balance-spike.md` (turret-arc section)
- Deviation feature (parked): `docs/brainstorms/2026-07-26-projectile-deviation-doctrine-balance-requirements.md`
- Head-to-head imbalance: `docs/playtest-notes/2026-07-18-doctrine-distinctiveness-headtohead.md`
- **Arc foundation (reused, not reinvented):** `docs/plans/2026-07-03-001-feat-spinal-weapons-combat-ai-plan.md`
  (Spinal-Weapons U1 — built the general `WeaponMountDefinition` arc fields + `mountType` + `TurretArc`
  clamp/gate + ship-builder sliders); spinal micro-arc spec in `docs/fleet_design.md` §4.
- Battleplans phase (B3 downstream): `docs/plans/2026-07-12-001-feat-battleplans-doctrine-plan.md`
- Arc infra: `features/game/impl/.../actors/Turret.kt` (TurretArc), `.../actors/Ship.kt`,
  `components/game-core/api/.../shipdesign/SlotDefinition.kt`, `.../shipdesign/ShipDesignConverter.kt`
- Heading model: `features/game/impl/.../navigation/ShipNavigator.kt`
- Harness/data: `.context/arc-sweep.sh`, `tools/sim-runner`, `MirrorLadderPresets.kt`, `docs/fleet_design.md`
- Learnings: plan-deepening-patterns (2026-04-17), slot-system-authoring (2026-05-09),
  physics-tuning-patterns (2026-04-17)
