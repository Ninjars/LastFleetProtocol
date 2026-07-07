---
title: "feat: Spinal Weapons & Combat-Behaviour Alignment"
type: feat
status: complete
date: 2026-07-03
completed: 2026-07-07
deepened: 2026-07-05
origin: docs/fleet_design.md
---

# feat: Spinal Weapons & Combat-Behaviour Alignment

## Overview

`docs/fleet_design.md` introduces fixed spinal mounts (a bore class heavier than the hull's
turret class, ±2°–2.5° micro-traverse) and ships built around them: the **Petrel** bomber
(light keel, attack runs) and the deferred §7.5 variants (**Falchion** gun destroyer,
**Basilisk** siege monitor). None of these are flyable by the current AI. This plan makes
spinal weapons real at runtime and — since we're opening the combat-behaviour layer anyway —
audits and retunes the existing engagement behaviour so it matches the intended weapon
capabilities (range fractions vs penetration decay, posture per role, fire discipline).

Three bodies of work, smallest-first: **arc enforcement** (mechanical), **spinal aim**
(a desired-heading channel through the navigator), **attack runs** (a per-ship behaviour
state machine timed to the weapon's reload). Plus the **behaviour audit** that keeps the
rest of the fleet honest.

## Current-code grounding (re-verified 2026-07-05, post-harness + post-Kubriko-0.5.0)

All 2026-07-03 claims re-confirmed against current main; exact paths added.

- `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/actors/Turret.kt`:
  turrets track 360° at `rotationSpeed = 10°/s` (constructor default); fire gate is
  range-only, measured to the *lead-aim point* (`gun.angleToTarget` set iff aim distance
  ≤ `effectiveRangeM`). **`WeaponMountDefinition.minArc/maxArc/defaultFacing` exist in
  `components/game-core/api/.../gamecore/shipdesign/SlotDefinition.kt`, flow through
  `ShipDesignConverter.kt`, are builder-editable — and are ignored at runtime.** The new
  `features:ship-builder` module even has arc/facing sliders (`ItemAttributesPanel.kt`),
  so enforcement makes user-authored arcs live for the first time.
- `features/game/impl/.../game/navigation/ShipNavigator.kt`: heading is always derived —
  combat target if valid, else the destination plan via the `selectHeading` candidate
  scorer, else the velocity vector. **No caller can request a heading independently of
  position.** Turn rate = `angularThrust / mass × TURN_RATE_SCALE` (250f), clamped per
  frame. Single caller: `Ship.update` (`actors/Ship.kt`).
- `features/game/impl/.../game/ai/BasicAI.kt`: `SquadronCommand` (HoldAndFire /
  Repositioning / Committed(posture, orbitDirection)) drives an exhaustive `when`.
  Movement behaviours are Orbit and Chase only. Constants: `ORBIT_RANGE_FRACTION = 0.8f`,
  `CLOSE_RANGE_FRACTION = 0.4f`, `ORBIT_SIDE_OFFSET_FRACTION = 0.3f`.
- Target selection is nearest-valid, retarget every 500 ms (`updateFireControl`); no
  weapon-vs-target suitability anywhere. Per-ship evasive movement does not exist
  (squadron drift only).
- Tests (all jvmTest in `:features:game:impl`, `.../game/ai/`):
  `BasicAICharacterizationTests.kt` (golden Phase-1 behaviour — goldens are hand-updated,
  no regeneration flag), `BasicAIControlInversionTests.kt`, `FocusFireTargetingTests.kt`,
  shared fixtures in `BasicAITestShips.kt`.
- Ship data: authored JSON at
  `components/game-core/api/src/commonMain/composeResources/files/default_ships/*.json` +
  `turret_guns.json` (formatVersion 4; keel `attributes.slots[].weaponMount` carries
  mountPoint/defaultFacing/minArc/maxArc). Parsing/schema in `gamecore/shipdesign/`
  (`ShipDesign.kt`, `ItemDefinition.kt`, `SlotDefinition.kt`, `ShipDesignConverter.kt`),
  round-trip precedent in `ShipDesignSerializationTest.kt`. **No shipped JSON authors
  arcs today** (grep-verified) — U1 changes no existing ship's behaviour.

## Validation infrastructure (landed 2026-07-05, after this plan was drafted)

The headless harness (`:tools:sim-runner`, plan 2026-07-04-001, `docs/ai_workflows.md`
Workflow 6) is now the primary validation lever for this plan — it constructs the real
`GameStateManager`, so sweeps exercise U1–U6 automatically:

- **CLI:** `--scenario <preset|path>` (repeatable), `--seeds 0..99`, `--ticks` (40 000
  beats the 37 500 stalemate cap), `--out`, `--player-admiral passive|random|scripted`.
  `--scenario` resolves preset names against the Kotlin `ScenarioPresets`
  (`components/game-core/api/.../gamecore/scenarios/`), else treats the token as a
  filesystem path to a Scenario JSON — the JSONs under
  `tools/sim-runner/src/jvmTest/resources/scenarios/` are parity test fixtures, not
  runtime-discoverable. New scenarios are passed by path (or added as Kotlin presets).
- **Outputs:** `summary.jsonl` (`BattleRecorder.Summary` schema v2: outcome incl. DRAW,
  duration, survivors-by-class, damage-by-side) + per-battle event streams + a 64-bit
  FNV-1a **`eventDigest`, byte-identical per `(scenario, seed)`** — the proof instrument
  for behaviour-neutral refactors (U2) and the tripwire for accidental behaviour change.
- **Discipline (Workflow 4 + U6 report):** a retune without a before/after sweep on fixed
  seeds is a guess; compare against `docs/fleet_design.md` §8 bands; beware zero-variance
  mirror scenarios. Behaviour-changing units *legitimately* shift the
  `AdmiralSeamTest` `PASSIVE_GOLDEN_5EED` digest — re-pin it deliberately, per-unit,
  never silently. Any new RNG must draw from a decorrelated `BattleSeeds.Consumer`
  sub-seed (R7).
- **Baselines invalidated by this plan** (re-establish in U7): passive 16% / random 62%
  agency delta, heavy-mirror ~5 s TTK annihilation
  (`docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md`).

## Design contracts

### C1 — Spinal mounts are hull-aimed weapons with a micro-arc

A spinal mount authors `minArc/maxArc = ∓2.5°` about `defaultFacing` (per `fleet_design.md`
§4). The arc exists to *forgive* small alignment error, not to replace aiming: the hull is
the mount, so the ship's AI must produce the alignment. Arc enforcement applies to all
mounts (turrets with authored arcs get them too — sponson/wing arcs become real).
**Hull-tolerant fire gate (decision 2026-07-06):** when the centre lead-aim solution
falls outside the arc but the target's hull still subtends it (arc widened by the
target's angular half-extent at current range), clamp to the arc edge and fire — a hit
anywhere on the hull beats a held shot. This is what keeps the ±2.5° gate workable at
close range, where lead-point LOS rates can briefly outrun hull turn rate.

### C2 — The attack run (light spinal craft, e.g. Petrel)

Light craft must stay fast (evasion is their armour — doubly so once `fleet_design.md` R-D
speed-scaled evasion lands). The bomber therefore fights in a loop, timed to its weapon:

```
          ┌─────────────► REPOSITION ────────────┐
          │        (full speed, out to run-start  │
          │         point off target's rear/flank │
          │         quarter, ~1.1–1.3 × weapon    │
          │         range; gun reloading)         │
          ▼                                       │
        BREAK ◄──── RUN ◄─────────────────────────┘
   (hard turn away,   (turn in; desired heading =
    keep speed, past   firing solution; FIRE when
    min-range floor    arc + range gates open)
    ~0.3 × range)
```

- **Weapon model (decision 2026-07-06):** attack-run spinals are **burst-magazine**
  weapons — a magazine of N rounds fired at a short intra-burst interval, then a long
  rearm (the over-sized-ammunition tax on a small hull). The craft empties the magazine
  across the RUN window and rearms on the way back out. Rearm begins on BREAK entry
  regardless of rounds remaining (premature reload of the *spent* rounds, duration
  proportional to rounds spent) — **unspent rounds never block or delay the next pass**.
  See U4a.
- **Timing contract:** begin the turn-in when
  `timeToAlign + timeToClose ≈ remainingRearm + buffer`, so the magazine comes ready as
  the solution opens; the buffer is proportional to rearm time (~10–20%, tunable). The
  tuning target is **≥ 80% of the magazine expended per pass** (replaces the draft's
  fire-rate-vs-cycle target, which was geometrically unreachable — see Open questions).
  `timeToAlign = headingError / turnRate` (turn rate from `angularThrust/mass`). Neither
  timing input is AI-visible today — `TURN_RATE_SCALE` is private to `ShipNavigator` and
  magazine/rearm state is private to `Turret`'s `Gun` — so U4a/U4 expose them through
  small accessors. The turn-in is a **continuously evaluated predicate, not a scheduled
  event**: re-check per frame with current mass/thrust, because Phase-3 damage changes both
  mid-run.
- **Facet selection:** bias the run-start point toward the target's **rear hemisphere**
  (rear armour multiplier 0.7–0.8 is the design's reward for this); accept a side aspect
  when the rear is unreachable within the timing budget (e.g. target turning with you).
- **Never stall:** if the run overshoots inside the min-range floor, break immediately —
  fly *through* the pass rather than braking to hold alignment. Speed at the moment of fire
  should be ≥ ~70% of max (test invariant).
- **State & transition rules** (flow analysis 2026-07-05):
  - Entry state is REPOSITION — on spawn, on acquiring a target, on entering `Committed`.
  - Runs exist only under `Committed`. Any other command aborts to a REPOSITION-flavoured
    idle: station-keep with the squadron, turrets fight normally, the spinal fires only at
    targets of opportunity that cross its arc.
  - The run target is **latched at RUN entry**; retargeting (incl. U6 suitability, 500 ms
    cadence) applies only in REPOSITION. Target dies mid-RUN/BREAK → complete the BREAK,
    then REPOSITION against the new target. No mid-run geometry thrash.
  - The loop is timed to the **primary spinal only** (largest spinal-type mount, C4); all other
    mounts stay under normal fire control throughout the loop.
  - Target already inside the min-range floor at REPOSITION start → extend the outbound
    leg first. Head-on closers and faster targets fall under the reposition cap (below).
  - Primary spinal offline (`weaponModuleOperational` false, Phase-3 module damage) →
    hold in REPOSITION-idle until it recovers.

### C3 — Spinal aim (medium/heavy spinal ships, e.g. Falchion, Basilisk)

These are line ships, not strafers: existing **Chase posture + close range** is the right
movement, with one change — while `Committed` and within ~1.2× weapon range, the ship's
desired heading is the **lead-aim solution bearing** for its primary spinal weapon, not the
travel direction. Translation still solves the range band (lateral thrust pays the cost of
holding aim while manoeuvring — that inefficiency is the class's designed tax).
**Hysteresis:** enter spinal-aim at 1.2× effective range, exit at ~1.35× (pair tunable) —
a single threshold flip-flops the heading source for ships translating near the boundary.

### C4 — Behaviour is authored data, not class-sniffed

Per `game_engine_principles.md` (data-driven values): ship JSON gains a
`combatBehaviour: "line" | "attack_run"` field (default `"line"`), and
`WeaponMountDefinition` gains an authored `mountType: "turret" | "spinal"` discriminator
(default `"turret"`; decision 2026-07-06 — extensible later to missiles/torpedoes). The
"primary spinal weapon" is the largest `spinal` mount, ties broken by stable slot order.
No behaviour keyed off ship class names, no arc-width heuristics. The field lives in the `:components:game-core:api` shipdesign schema and threads
into `features/game/impl` via `ShipSpec.fromConfig` — a cross-module contract change,
updated cohesively per CLAUDE.md.

## Requirements

- **R1.** `minArc/maxArc` enforced at runtime: turret rotation clamped to arc; fire
  suppressed when the aim solution falls outside the arc. Null arcs = unrestricted (current
  behaviour; characterization tests stay green).
- **R2.** `ShipNavigator.navigate()` accepts an optional independent `desiredHeading`;
  when present it overrides derived heading while thrust continues to solve position.
- **R3.** Spinal-aim: ships with a primary spinal weapon supply the firing-solution bearing
  as `desiredHeading` while engaged in range (C3).
- **R4.** Attack-run behaviour state machine (C2), selected by `combatBehaviour: "attack_run"`,
  with rearm-synchronised run timing (burst-magazine weapon model, U4a) and rear-facet bias.
- **R5.** Engagement-range audit & retune: posture fractions matched to design bands and to
  penetration decay (see U5 table); per-ship default posture authored in fleet JSON.
- **R6.** Turret target suitability (minimal): turrets prefer the candidate with the best
  `hitChance × penetration-efficiency` rather than blind nearest — the PDC shoots the
  interceptor, the Ram shoots the cruiser. Squadron focus-fire lock still constrains as today.
- **R7.** Seeded `:tools:sim-runner` validation sweeps for each new behaviour (Workflow 6);
  results folded back into `fleet_design.md` §8 and mechanics docs per the docs-never-rot
  rule; harness baselines re-established.

Out of scope: squadron-level formation changes, enemy-admiral logic, missile/beam anything,
per-ship jink/evasive micro beyond the attack-run loop, predictive fire-holding (see U6 note),
and the battleplan-era command-verb rework (early flank call-in, abort-push/pull-back, lane
shifts — recorded in the battleplans brainstorm, D4).

## Implementation units

- [x] U1 — Arc enforcement in `Turret`
- [x] U2 — Desired-heading channel in `ShipNavigator`
- [x] U3 — Spinal-aim behaviour
- [x] U4a — Burst-magazine spinal weapon model
      *(Execution note 2026-07-06: `Gun` already had the magazine/burst/auto-reload model
      — `magazineCapacity`/`burstCycleMilliseconds`/`reloadMilliseconds` ≈ the planned
      `magazineSize`/`burstIntervalMs`/`rearmMs`, so no schema fields were added. U4a added the
      two genuinely-missing pieces: **premature rearm** + AI-visible accessors, and extracted the
      ammo bookkeeping into a pure `Magazine` for testability.)*
- [x] U4 — Attack-run state machine
      *(Execution note 2026-07-06: structure landed — REPOSITION→RUN→BREAK with C2 transition
      rules, `combatBehaviour: "attack_run"` schema field, per-ship state in `BasicAI`. Geometry +
      timing in pure `AttackRunGeometry`; state machine in `AttackRunBehaviour`. Per-pass gates
      (a)–(c) [≥80% magazine, ≥70% rear hits, speed≥70%] are physics/authoring-dependent and
      deferred to U7 harness sweeps, per the plan's own "re-pinnable, U7-validated" note.)*
- [x] U5 — Engagement-range audit & retune
      *(Execution note 2026-07-07: `ORBIT_RANGE_FRACTION` 0.8 → 0.65 (single RHO constant; mirrors in
      `DebugVisualiser`/`DemoScenarioPreset` moved with it). `Committed.posture` made **optional** with
      the fallback chain landed: authored per-ship `combatPosture` (`"standoff"`/`"close"`) on the keel
      → `ShipConfig` → `ShipSpec.defaultCombatPosture` → `Ship`; `Squadron.posture` is now nullable
      (spawns unspecified), `stateRecord()` displays `Default` so the command bar/UI is untouched;
      `Committed.resolvedPosture(ship)` picks explicit-order-else-authored-default. `RandomAdmiral`
      (`setsPosture`) + `ScriptedAdmiral` (`pressPosture`) gained the authored-default variant. Default
      ships authored (cruiser `close`, screens `standoff`). Characterization goldens updated to 0.65;
      new `BasicAIPostureFallbackTests` (heterogeneous fallback + explicit override) + admiral-variant
      tests. `PASSIVE_GOLDEN_5EED` deliberately re-pinned `55fbca6294f0` → `f92f68eb0053`. Sanity sweep
      healthy (no stalemates). **Carried to U7:** heavy-mirror is no longer a ~5 s mutual-annihilation
      DRAW — the retune + authored `close` cruiser makes it a deterministic decisive result
      (`BattleOutcomeTest` repurposed to pin the terminal outcome); re-establish the heavy-mirror TTK
      and passive/random agency-delta baselines on 100-seed sweeps in U7.)*
- [x] U6 — Turret target suitability
      *(Execution note 2026-07-07: `updateFireControl` now calls `mostSuitableTarget` instead of
      `nearestValidTarget` (the latter still serves the attack-run REPOSITION pick). Pure scorer
      `TargetSuitability.score = hitChance(evasion − toHit) × expectedDamage`, where `expectedDamage`
      is a **mean-value, RNG-free proxy** of `KineticImpactResolver`'s AP/HE branches (reuses its
      published shaping constants, so it can't drift from the real model); drag decay uses the
      closed-form `effAP = AP × (1 − dragK·d/speed)`. New AI-visibility accessors: `Turret.projectileStats`,
      `Ship.expectedArmourToward(source)` (belt armour resolved via `ArmourStats.forNormal` toward the
      shooter — so AP hunters prefer softer facings) + cached `beltArmour`, `Ship.evasionModifier`.
      **Tie-break (R7):** score desc, then nearer, then list order — flat suitability (incl. all-zero /
      out-of-range) degenerates to today's nearest, so behaviour is preserved wherever the score can't
      distinguish. New `TargetSuitabilityTests` (PDC→interceptor / Ram→cruiser over a nearer wrong
      target, focus-fire lock still constrains, flat→nearest, order-independence). `PASSIVE_GOLDEN_5EED`
      deliberately re-pinned `f92f68eb0053` → `3ffeb1d0e480` (143 impacts/11 lost → 120/10 — fewer
      wasted no-fuse shots is the intended effect); harness determinism assertions still green.
      **Carried to U7:** measure the suitability effect on a mixed-arms sweep (does the PDC-shoots-
      interceptor redirect actually change TTK / screen survival?).)*
- [x] U7 — Validation sweeps & fold-back
      *(Execution note 2026-07-07: **plan complete.** Baselines re-established post-U5/U6 on 100-seed
      demo-9v9 sweeps — passive 7% / random 55% / scripted 23% (agency delta +48 pts, passivity
      punished harder than the U6 16%); heavy-mirror now a decisive 100/100 VICTORY @13.7 s, no
      longer the ~5 s annihilation DRAW. `PASSIVE_GOLDEN_5EED` unchanged (`3ffeb1d0e480`) — U7 adds
      only fixtures, no behaviour code. Hand-authored **test fixtures** (not the production roster):
      `petrel.json` (attack_run + burst-magazine `spinal_lance`), `falchion.json` (line + sustained
      heavy spinal), `DefaultShipDesignLoader` registry entries, scenarios under
      `ScenarioPresets` (`SpinalScenarioPresets`, run by name / from the in-game Test Scenarios menu).
      Spinal stories validated: Petrel×3 vs heavy 96–98% W (RUN→BREAK
      loop confirmed from the trajectory stream); screens counter bombers (82% under random, soft 56%
      under scripted); Falchion spinal-aim 77–90% W taking zero pen damage. **Deferred (tech-debt):**
      U4 gates (a)/(b)/(c) need a recorder schema-v3 telemetry pass (facet + shooter-speed +
      rounds-fired) — deferred not weakened, backed by loop-trajectory + unit tests + outcome sweeps;
      petrel-vs-screen hard-counter tuning (min-range floor); the real §4.1-scale fleet-catalog data
      pass. Report: `docs/playtest-notes/2026-07-07-spinal-weapons-u7-validation.md`.)*

### U1 — Arc enforcement in `Turret` (R1)

Clamp `currentRotation` to `[minArc, maxArc]` about `defaultFacing`; suppress
`gun.angleToTarget` when the lead-aim solution lies outside the **hull-tolerant** gate
(arc widened by the target's angular half-extent, C1; plus ~0.5° margin so the gate and
the clamp agree — clamped-to-edge shots still pass the gate). Author `∓2.5°` arcs on spinal mounts in the
data pass. Null arcs preserve today's free-traverse behaviour exactly.
*Files:* modify `features/game/impl/.../game/actors/Turret.kt` (rotate block + fire gate).
**Cross-module scope (verified):** arc data does *not* reach `Turret` today —
`ShipDesignConverter.kt` builds `TurretConfig`
(`components/game-core/api/.../gamecore/data/ShipConfig.kt`) from
`slot.weaponMount.mountPoint` only and discards facing/arcs. U1 therefore also adds
nullable `defaultFacing/minArc/maxArc` to `TurretConfig` (Kotlin-level; no JSON schema
change), populates them in `ShipDesignConverter.kt` — transforming `defaultFacing` with
the same parent-placement transform as `mountPoint`, or mirrored slots get mis-oriented
arcs — and threads them through `Ship.kt` turret construction: one cohesive change, same
rule as U4/U5. Test fixtures gain one arc-limited mount.
*Tests:* new `TurretArcTests.kt` in `features/game/impl/src/jvmTest/.../game/` —
arc-limited turret fires only within arc; clamp holds under a crossing target; hull-clip
shot (centre solution just outside the arc, hull extent overlapping) fires at the clamped
edge; null-arc turret behaviour unchanged; characterization suite untouched and green; a
`ShipDesignConverterTest.kt` case covering arc/facing threading incl. a mirrored slot.
*Constraints:* per-tick arc math must stay allocation-free (`docs/ai_kubriko_constraints.md`
— hot update path). No shipped JSON authors arcs, so the default fleet is behaviour-neutral;
**user-persisted ship-builder designs with authored arcs silently gain enforcement** —
acceptable (the sliders finally mean something) but note it in the U7 fold-back.
*Risk:* the runtime gate is additive at an existing seam; the config threading is
mechanical but cross-module.

### U2 — Desired-heading channel in `ShipNavigator` (R2)

Add optional `desiredHeading: Float?` to `navigate()`; when non-null, `rotateToward()`
targets it and thrust projection continues against the actual heading (already how
`applyUsefulThrust()` works). No caller passes it yet → behaviour-neutral refactor.
*Files:* modify `features/game/impl/.../game/navigation/ShipNavigator.kt`; single call
site `features/game/impl/.../game/actors/Ship.kt` threads the new (nullable, default-null)
parameter.
*Tests:* navigator holds a fixed heading while translating to a lateral destination;
heading-null path identical to current behaviour.
*Verification:* run demo-9v9 + heavy-mirror sweeps (fixed seeds) before/after —
**`eventDigest` byte-identical per `(scenario, seed)`** proves neutrality; cheaper and
stronger than golden-file archaeology.
*Constraints:* per `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`,
the navigator's oscillation history came from a controller chasing a setpoint physics
already enforced — the override must be **turn-rate-clamped convergence on the existing
rotation path, not a new damping/PID loop**, and must not resurrect angular-momentum state.
Inject the override *as* the sole heading candidate (bypassing `selectHeading`) rather
than post-hoc correction.
*Risk:* thrust efficiency drops when heading is forced off the velocity vector — intended
(C3 tax), but assert the motion model still converges (no orbit-stall around the
destination).

### U3 — Spinal-aim behaviour (R3, needs U1+U2)

`BasicAI`: when the ship has a primary spinal weapon and is `Committed` with the target
inside the C3 envelope, pass the spinal lead-aim bearing as `desiredHeading` — with the
C3 hysteresis pair (enter 1.2×, exit ~1.35×) so the heading source doesn't flip-flop at
the boundary. Outside that envelope, normal navigation (you still have to *get* there
nose-out). Works under existing Chase/close posture — no new command surface.
*Files:* modify `features/game/impl/.../game/ai/BasicAI.kt`; primary-spinal detection
(largest fixed mount) as a small pure helper next to it.
*Tests:* extend `features/game/impl/src/jvmTest/.../game/ai/` — spinal ship converges
heading onto a moving target's firing solution and fires through the micro-arc;
disengaged/out-of-range ship navigates normally; boundary-straddling ship keeps one
heading source (hysteresis holds).

### U4a — Burst-magazine spinal weapon model (R4 prerequisite, independent)

The weapon mechanics that make the attack run arithmetically honest (decision
2026-07-06): spinal weapon data gains `magazineSize`, `burstIntervalMs`, `rearmMs`.
Firing consumes rounds at the burst interval while the arc/range gates are open; an
empty magazine auto-rearms; the AI can command **premature rearm** with a partial
magazine (duration proportional to rounds spent — unspent rounds are kept and never
block the refill). A non-magazine weapon degenerates cleanly (`magazineSize = 1`,
rearm = today's cycle time), so existing turret guns are untouched.
*Files:* weapon fields in the `:components:game-core:api` gun schema (`turret_guns.json`
+ its parsing types); cycle logic in the `Gun`/`Turret` pair
(`features/game/impl/.../game/actors/Turret.kt`); Ship-level accessors for
`roundsRemaining`/`remainingRearm` (mirroring the `Ship.maxTurretEffectiveRangeM()`
pattern).
*Tests:* burst of N rounds at the authored interval while gates stay open; gate closes
mid-burst → remaining rounds held, no auto-rearm; empty magazine auto-rearms; premature
rearm with a partial magazine takes proportional time and refills to full; degenerate
magazineSize-1 weapon behaves identically to today (digest sweep proves it).
*Data:* the authored numbers (magazine size, burst interval, rearm time — and the loop
geometry they must fit) are a `fleet_design.md` §4 authoring decision, validated in U7.

### U4 — Attack-run state machine (R4, needs U1+U2+U4a)

New behaviour module selected by `combatBehaviour: "attack_run"` (C4), implemented as the
C2 loop: REPOSITION → RUN → BREAK with the reload-timing contract, rear-facet bias, and
the C2 state & transition rules (entry state, Committed-only, run-target latch, per-frame
turn-in predicate, primary-spinal timing, offline-weapon hold).
Reuses `Committed` posture input: `orbitDirection` seeds break/reposition side;
`range=Close` shrinks the run-start distance (aggressive passes), `Effective` widens it.
Squadron cohesion: attack-run ships satisfy station-keeping only in REPOSITION (loose
tether — accepted and documented; a tight anchor would kill the run geometry).
*Files:* create `features/game/impl/.../game/ai/AttackRunBehaviour.kt` (name directional);
modify `BasicAI.kt` (behaviour selection). Schema (cross-module, one cohesive change):
`combatBehaviour` field in `components/game-core/api/.../gamecore/shipdesign/`
(`ShipDesign.kt`/`ItemDefinition.kt`), threaded through `ShipDesignConverter.kt` and
`features/game/impl/.../ShipSpec.kt` (`fromConfig` currently omits it); round-trip case in
`components/game-core/api/src/commonTest/.../ShipDesignSerializationTest.kt`.
AI-visibility accessors for the timing predicate: the U4a
`roundsRemaining`/`remainingRearm` accessors plus an effective turn-rate helper shared
with `ShipNavigator` (today `TURN_RATE_SCALE` is private to its companion).
*State & determinism:* per-ship state lives inside the per-`Ship` `BasicAI`/behaviour
instance (dies with the actor on `clearScene` — no respawn leakage; **do not** introduce
an injected manager, see the game-state dual-instance solution doc). Timers are
tick-driven; any randomness draws a `BattleSeeds.Consumer` sub-seed (R7). If the state
machine needs observability, emit `BattleEvent`s at transitions through the single funnel
with idempotent guards (`docs/solutions/best-practices/emit-explicit-domain-events-instead-of-diffing-state-2026-07-05.md`)
— run-in/breakaway events also serve the radar-legibility risk below.
*Tests:* (a) ≥ 80% of the magazine expended per pass vs a straight-line target;
(b) ≥ 70% of hits on rear/side facings vs a slow turner; (c) speed at fire ≥ 70% max;
(d) no stall inside min-range floor (position never dwells < 0.3× range for > 2 s);
(e) transition edges — target dies mid-RUN (BREAK completes, then re-engage), command
drops to HoldAndFire mid-run (aborts to idle), spinal offline (holds in REPOSITION).
**Gates (a)–(c) are re-pinnable thresholds** — reachable only once the U4a magazine/rearm
numbers are authored to fit the loop geometry (`fleet_design.md` §4, U7-validated).
*Risk:* the timing contract vs a manoeuvring target can degenerate (endless reposition).
Mitigation: budget the reposition leg as rearm time + the proportional buffer; if the
run-start geometry isn't achieved within that budget, run at whatever aspect is
available — a suboptimal pass beats no pass.

### U5 — Engagement-range audit & retune (R5, independent)

The audit table that motivates the retune — shell arrival speed is
`1 − 0.7 × (d/R)` of muzzle (drag model), and AP effectiveness scales with it:

| Range fraction d/R | Arrival speed | AP verdict | Current user |
|---|---|---|---|
| 0.8 (`ORBIT_RANGE_FRACTION`) | 44% | AP effectively dead; HE fine | every engaged orbiter |
| 0.65 (design "effective" band) | 55% | marginal AP vs same tier | — |
| 0.4 (`CLOSE_RANGE_FRACTION`) | 72% | AP earns its margins | close posture |

Changes: `ORBIT_RANGE_FRACTION 0.8 → 0.65` (into the §5 design band of 50–75%); keep
`CLOSE_RANGE_FRACTION 0.4`; author per-ship default posture in fleet JSON (screens/HE ships
→ Effective+Orbit; AP hunters → Close+Chase; per `fleet_design.md` roster roles — the
posture field is a small game-core api schema addition, same cohesive-change rule as C4).
**Precedence (decided 2026-07-06):** `Committed.posture` becomes optional — an explicit
admiral posture wins while it stands; when unspecified, each ship falls back to its
authored default (its self-knowledge of weapon ranges and facings). This is the bottom
of the battleplan-era chain *manual order > plan directive > authored default* (see Open
questions). `RandomAdmiral`/`ScriptedAdmiral` gain the unspecified-posture variant so
sweeps exercise both paths. Document in `docs/ship.md` that *range choice is ammunition
doctrine*: HE ships stand off, AP ships close for margin. Keep the fraction a **single named constant** consumed
everywhere (RHO pattern from the physics-tuning solution doc).
*Files:* modify `features/game/impl/.../game/ai/BasicAI.kt` (constants) and the known 0.8
mirrors — `DebugVisualiser.kt` (`RANGE_RING_ORBIT_FRACTION`, or range rings lie) and
`DemoScenarioPreset.kt` (spawn geometry documented as 0.8-derived); posture field in
`components/game-core/api/.../gamecore/shipdesign/` + `default_ships/*.json`.
*Tests:* characterization goldens are pinned to 0.8 — update them **deliberately in this
unit** (that's what characterization tests are for), noting the design-band rationale.
New: posture-less `Committed` falls back to each ship's authored default (mixed squadron
behaves heterogeneously); an explicit posture overrides every ship's default.
*Verification:* before/after sweep on fixed seeds (Workflow 4 — "a retune without a sweep
is a guess"): demo-9v9 + heavy-mirror, compare TTK/outcome distributions vs
`fleet_design.md` §8 bands.

### U6 — Turret target suitability, minimal (R6, after U5)

Replace nearest-valid with best-of: `score = hitChance(evasion − toHit) ×
penEfficiency(effAP vs expected facing hardness; HE scores by strip/pierce state)`,
evaluated at the 500 ms retarget cadence, only among targets already permitted by the
squadron lock/filter. Deliberately **not** doing: holding fire on predicted no-fuse
(passivity risk — a no-fuse chip still weakens, which is the combined-arms currency;
revisit only if playtests show wasted-salvo feel-bad).
*Files:* modify `features/game/impl/.../game/ai/BasicAI.kt` (`updateFireControl`).
*Determinism:* scores are floats — use a **stable tie-break** (existing `targetProvider`
list order) and no hash-keyed collections in the selection path; add a same-seed-twice
digest check for the new behaviour (R7).
*Tests:* extend `FocusFireTargetingTests.kt` / new suitability tests — mixed target set:
PDC picks the interceptor over a nearer cruiser; Ram picks the cruiser over a nearer
interceptor; focus-fire lock still overrides; equal-score candidates resolve stably.

### U7 — Validation sweeps & fold-back (R7, last)

Harness-based (this replaces the draft's bespoke "scenario scripts" — the sweep
infrastructure landed 2026-07-05). Author Scenario JSONs and run seeded sweeps
(`--seeds 0..99 --ticks 40000`, schema-v2 outcomes):

- **Petrel flight (×3) vs Redoubt** — flank-silencing story (`fleet_design.md` §8 row);
  fire-rate-utilisation and rear-facet stats from the recorder event stream (the schema-v2
  recorder captures impacts, not shots-fired or impact facet — budget for a recorder/schema
  addition if these stats need it).
- **Harrier vs Petrels** — screens must still hard-counter attack runners; if runs defeat
  PDC screens, retune run min-range vs PDC envelope.
- **Falchion vs Bastion duel** — spinal-aim viability (use `--player-admiral scripted`
  where a fixed order beat serves the duel better than `random`).
- **Mixed-line regression** — demo-9v9 + heavy-mirror sweeps: §11 fleet battles still land
  in TTK bands after the U5 retune; **re-establish the invalidated harness baselines**
  (passive/random agency delta, heavy-mirror TTK) and re-pin `PASSIVE_GOLDEN_5EED` — the
  digest constant pinned in `tools/sim-runner`'s `AdmiralSeamTest`. *Re-establish* means:
  re-run the baseline sweeps on fixed seeds post-retune, record the new outcome/TTK
  distributions in `fleet_design.md` §8, and update the pinned digest in the same commit.

*Files:* create scenario JSONs and pass them by path via `--scenario` (the jvmTest
resources dir holds parity fixtures only — promote a scenario to a Kotlin
`ScenarioPresets` entry if it earns preset status); hand-authored spinal test ship
design(s) as test fixtures.
Fold outcomes into `fleet_design.md` §7.5/§8, `docs/ship.md`, `docs/weapons.md`; record
baked-in assumptions (timing constants, loose tether, hysteresis pair, builder-arc
enforcement note) in `docs/tech-debt.md`.

## Sequencing & dependencies

```
U1 (arcs) ──┬──► U3 (spinal aim) ──► U7
U2 (heading)┘└──► U4 (attack run) ──► U7
U4a (burst-magazine) ──► U4
U5 (range retune) ──► U6 (suitability) ──► U7
```

U1+U2 are small and behaviour-neutral — land first (U2's neutrality is digest-proven).
U4a is independent and digest-neutral for existing guns — land any time before U4.
U5 can proceed in parallel.
**Cross-dependency:** `fleet_design.md` R-D (speed-scaled evasion) should ideally land
before U4 *tuning* (the break/reposition speeds are what R-D rewards); U4 *structure*
doesn't depend on it. The fleet-catalog data pass (new ships/weapons JSON) is a separate
effort; U1–U6 are testable against the current validation fleet plus one hand-authored
spinal test ship.

## System-wide impact

- **Interaction graph:** `ShipNavigator.navigate()` has exactly one caller (`Ship.update`);
  `Turret` is instantiated only by `Ship`. Player-team and enemy ships share the same
  `Ship`+`BasicAI` path (player "control" is squadron orders via `BasicAI.setCommand` —
  no manual steering path), so every unit here affects both sides symmetrically. The
  background viewport hosts no ships — unaffected.
- **Harness coverage:** `HeadlessBattleHarness` drives the real `GameStateManager`, so
  every sweep exercises U1–U6 end-to-end for free.
- **Determinism (R7):** the digest folds impact events only — AI state never enters it, so
  U4's state machine is R7-safe iff its inputs are (tick timers, `BattleSeeds` sub-seeds).
  U6 is the main risk (float score ties, collection ordering). Behaviour-changing units
  shift goldens/digests *legitimately* — re-pin per-unit, never silently.
- **Parity surfaces:** ship-builder arc sliders become live (U1); `DebugVisualiser` range
  rings and `DemoScenarioPreset` spawn geometry mirror `ORBIT_RANGE_FRACTION` (U5).
- **State lifecycle:** per-ship AI state dies with the actor (`clearScene` resets
  squadron/event state); harness tears down Kubriko per battle — no cross-battle leakage.
- **Unchanged invariants:** `SquadronCommand` surface and player command flow (one
  decided exception: `Committed.posture` becomes optional in U5 — explicit order wins,
  unspecified falls back to the authored default); focus-fire resolution still filters *before* U6
  scoring; `SquadronController` station-keeping untouched except U4's documented loose
  tether; UI/MVI layer untouched.

## Open questions

### Resolved during planning

- **Where does `combatBehaviour` live?** `:components:game-core:api` shipdesign schema,
  threaded via `ShipSpec.fromConfig` — cross-module cohesive change (C4).
- **Validation vehicle for R7?** `:tools:sim-runner` sweeps (Workflow 6), not bespoke
  scripts — the harness landed after the draft and drives the identical simulation.
- **Attack-run ship under non-Committed commands?** REPOSITION-flavoured idle; runs are
  Committed-only (C2 rules).

### Resolved 2026-07-06 (design decisions)

The 2026-07-05 review surfaced four blocking decisions; all four are now settled:

- **Attack-run loop arithmetic** (was: 5 s lance cycle vs ~35–40 s loop made the ≥ 80 %
  utilisation gate impossible and the 1.5×-cycle reposition cap the steady state) →
  resolved by the **burst-magazine weapon model** (C2, U4a): utilisation is measured
  per-magazine-per-pass, the reposition leg is budgeted as rearm + proportional buffer,
  and the magazine/rearm numbers are authored in `fleet_design.md` §4 where the loop
  geometry can be fitted deliberately.
- **Fixed-mount discriminator** → authored `mountType: "turret" | "spinal"` on
  `WeaponMountDefinition` (C4); extensible later to missiles/torpedoes.
- **Turn-rate budget at min range** (crossing passes at 0.3× range can demand ~9°/s of
  hull traverse, briefly outrunning turn rate) → accepted, made workable by the
  **hull-tolerant fire gate** (C1) plus the U4a rule that unspent rounds never block the
  next pass. Keep a U7 probe verifying passes actually connect at close range.

- **Posture precedence** → decided via the battleplan direction (2026-07-06): the
  standing chain is *manual admiral order > (future) battleplan/element directive >
  authored ship self-knowledge*. In this plan that means `Committed.posture` becomes
  **optional** — an explicit order wins while it stands; unspecified falls back to the
  ship's authored default (U5), which is exactly the "squadron self-knowledge about
  weapon ranges and facings" layer the battleplans phase builds on. Manual commands trend
  toward rare critical-moment interventions, not ongoing management. The command-verb
  rework this implies (plan-scoped verbs: early flank call-in, abort-push/pull-back,
  lane shifts) belongs to the battleplans phase — recorded in
  `docs/brainstorms/2026-07-04-battleplans-doctrine-requirements.md` (D2/D4).

### Deferred to implementation

- Exact geometry/timing constants — run-start multiplier (~1.1–1.3×), min-range floor
  (~0.3×), turn-in margin, rearm buffer fraction, hysteresis pair: all provisional, tuned
  against U7 sweep results, recorded in `docs/tech-debt.md`.
- Magazine size / burst interval / rearm time authoring for the spinal catalog —
  `fleet_design.md` §4 data decision, fitted to the loop geometry, validated in U7.
- Whether attack runs need run-in/breakaway `BattleEvent` decorations for radar legibility
  (I1) — decide after watching a live playtest; the event-funnel pattern makes it cheap.
- Scripted-vs-random admiral choice per U7 scenario — depends on how much order variance
  each story needs.
- `fleet_design.md` R-D (speed-scaled evasion) — external prerequisite for U4 *tuning*
  (not structure); schedule before or alongside U7.

## Risks

- **Characterization-test churn** (U5): pinned goldens encode the old 0.8 fraction; update
  them in the same unit with rationale, never incidentally.
- **Digest/golden churn discipline** (U1/U3–U6): every behaviour-changing unit re-pins
  `PASSIVE_GOLDEN_5EED` and any affected goldens deliberately, with the unit that caused
  it — a silent re-pin hides a real regression.
- **Forced heading vs motion model** (U2/U3): watch for oscillation when the heading target
  and velocity plan disagree; inject the override *as* the sole heading candidate rather
  than post-hoc, and do not add damping/PID (physics-tuning solution doc).
- **Attack-run legibility at radar zoom**: runs must read as runs (fast blip, lunge, break).
  If the loop looks like noise, that's an I1-class narration problem — consider a
  run-in/breakaway event decoration before adding more behaviour complexity.
- **Screen counter preserved**: the bomber's counter must survive its new competence (U7
  scenario is the gate, min-range floor is the knob).
- **Magazine/rearm authoring vs loop geometry** (U4a/U4): the burst-magazine model makes
  the loop arithmetic honest only if the authored numbers fit the geometry — fit them
  deliberately in `fleet_design.md` §4 and validate in U7, or the U4 gates get quietly
  weakened to pass.

## Sources & references

- **Origin:** `docs/fleet_design.md` (§4 spinal mounts, §5 range bands, §7.5 variants,
  §8 matchup stories, §11 fleet battles)
- Harness: `docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md`,
  `docs/ai_workflows.md` (Workflows 4 & 6),
  `docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md`
- Solutions: `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`,
  `docs/solutions/best-practices/emit-explicit-domain-events-instead-of-diffing-state-2026-07-05.md`,
  `docs/solutions/best-practices/slot-system-authoring-patterns-2026-05-09.md`
- Constraints: `docs/ai_kubriko_constraints.md` (allocation-free hot paths)
