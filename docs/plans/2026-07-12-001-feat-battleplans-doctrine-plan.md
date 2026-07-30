---
title: "feat: Battleplans / doctrine layer (Phase 4)"
type: feat
status: active
date: 2026-07-12
origin: docs/brainstorms/2026-07-04-battleplans-doctrine-requirements.md
---

# Battleplans / Doctrine Layer (Phase 4)

## Overview

Add an **L3 Battleplan + L2 Division** command layer above the existing Phase-2 squadron command.
A fleet executes a chosen battleplan by default; the player (or AI admiral) intervenes to exploit
what the plan can't see. A battleplan is precisely *an `Admiral` that issues Phase-2 orders by
doctrine* (P1 — no rewrite of shipped command), so it attaches at the existing `Admiral.command`
seam. The phase exists to make **player agency measurable**: after the 2026-07-12 re-test showed
crude orders can't beat a competent passive fleet at small scale, agency must come from
doctrine-level reads + timed intervention, and is hypothesised to **rise with engagement scale**
(concentrate and defeat-in-detail).

**Delivery is phased with a hard gate.** Phase A builds the *minimum* to run a corrected
three-control-rung agency sweep — the Division/battleplan interpreter, **two** plans (Assault +
Skirmish), the **scripted intervention policy that defines `plan-active` vs `plan-static`** (the
gate's numerator), the Far engagement band, the R20 battle clock, and the harness plumbing — and runs
it against **pilot-anchored, pre-registered pass/fail thresholds**. This gate tests the
*concentration + intervention* half of the thesis against a passive enemy; **the doctrine-reading half
(vs a plan-executing enemy) is a separate Phase-B gate**. Phase B (the remaining 3 plans, the
pentagram, the enemy plan-selector, player verbs, and UI legibility) proceeds **only if the Phase-A
agency gate passes**. A failing gate triggers the documented failure branch (origin R19b), not a large
stranded build.

## Problem Frame

Phase 2 left agency **INCONCLUSIVE** (passive play viable). The post-spinal re-test
(`docs/playtest-notes/2026-07-12-agency-retest-post-spinal.md`) confirmed crude orders (random +38→
scripted) collapse to +15 over a 28% competent-passive floor once the under-fire reflex lands — so
"issue more orders" cannot carry agency. Battleplans reframe the thesis to **"reading the enemy's
doctrine and intervening at the right moment = winning,"** with default plan execution as the
measurable baseline. The Phase-3 impact model (directional armour, geometry-punishing damage) is
merged and **§9-checkpointed PROCEED** (`docs/playtest-notes/2026-07-12-damage-phase3-checkpoint.md`),
so the mechanical foundation the geometry doctrines pay off through is validated.

See origin: `docs/brainstorms/2026-07-04-battleplans-doctrine-requirements.md`.

## Requirements Trace

Carried from the origin brief (R-numbers are the brief's):

- **R1–R4, R2b** — data-authored battleplan model: divisions carry a **role** (role library) that
  bundles movement directive + engagement policy + risk posture + default posture and resolves to
  Phase-2 orders; plan phase state machine; macro-event reactions. *(Phase A: minimal model + 2
  plans; Phase B: full 5.)*
- **R5, R7** — Assault + Skirmish plans (the Phase-A pair). R6/R8/R9 (Line/Encircle/Flank) → Phase B.
- **R7 Far band** — new L0/L1 max-range engagement behaviour (the one sanctioned new behaviour).
- **R10, R11** — soft-edge pentagram + asymmetry exploitation. *(Phase B validation; R11 is the
  load-bearing agency pillar.)*
- **R12–R14** — legibility: enemy tells, CIC callout, own-plan symbology, available-verb legibility.
  *(Phase B.)*
- **R15–R17, R21** — player verbs (plan-gated, plan-relative), decision cadence, anti-micro cooldown.
  *(Phase B; R21 measurement-fairness constraint applies to the Phase-A agency admiral.)*
- **R18, R18b** — plan-executing enemy admiral v1; resolve the static-readable-enemy tension. *(Phase B.)*
- **R19, R19b** — validation: 3-control-rung sweep (`plan-active − plan-static`), scale ladder
  9v9/18v18/36v36, passive control, pre-registered thresholds, fixed clock across agency rungs,
  failure branch, tell-legibility probe, pentagram at 18v18. *(Phase A gate = the agency curve;
  Phase B = pentagram + tell probe.)*
- **R20 (D1)** — battle clock + proportional-attrition adjudication + draw band + balance-bar UI.
  *(Phase A: engine + harness scoring; Phase B: UI bar.)*
- **D2/D3/D4** — role-based bundle; "Division" term; plan-gated verbs + R21.

## Scope Boundaries

- **Adaptive enemy admiral is out** — static plan-execution only (R18); adaptation is the future
  AI-admiral phase.
- **Under-fire reflex tuning is out** — the reflex stays fixed and is measured around; it is a
  reserved knob for the failure branch only (origin R19b).
- **No new squadron/ship behaviours** beyond P2 parameterization — **one sanctioned exception:** the
  Far engagement band (R7).
- **No plan-authoring UI** — plans are dev-authored data (R4).
- **Named formation shapes within squadrons remain deferred** — divisions arrange *squadrons*, not ships.
- **Faction doctrine flavour is out** — role library scoped to the v1 roles only (faction seam is a
  note, not a design driver).
- **Terrain stays parked.**

### Deferred to Separate Tasks

- **Phase B (full roster + pentagram + enemy selector + player verbs + UI legibility)** — planned
  here at unit granularity but **gated on the Phase-A agency gate (Unit A6)**; its units firm up
  after the gate result, since a failing gate reshapes them (failure branch).
- **Recorder telemetry schema-v3 → v4 extras** beyond attrition (per-ship TTK, facet/speed) — origin
  spinal carry-forward, not this phase.

## Context & Research

### Relevant Code and Patterns

- **Admiral seam (the attach point):** `features/game/impl/.../squadron/Admiral.kt`
  (`interface Admiral { fun command(ownSquadrons, opposingSquadrons, deltaMs) }`, `PassiveAdmiral`),
  `RandomAdmiral.kt` (richer `tick(...)` path), `ScriptedAdmiral.kt`. Dispatched in
  `GameStateManager.startScene(slots, masterSeed, playerAdmiral, enemyAdmiral)` and per-tick
  (player admiral runs same-frame before the squadron tick — no lag).
- **Squadron command surface (P1 target vocabulary):** `.../squadron/Squadron.kt`
  (`issue`/`engage`/`disengage`/`updateUnderFire`/`anchor`), `StandingOrder.kt`
  (Ready/Hold/Assault/AttackFlank/Withdraw), `CombatState.kt`, `SquadronOrder.kt`
  (`MovementBehaviour{Orbit,Chase}`, **`EngagementRange{Effective,Close}`**, `EngagementPosture`).
  Player funnel: `.../managers/SquadronCommandManager.kt`.
- **Fleet-relative geometry / movement anchors:** derived per-frame in `GameStateManager.tickSquadrons`
  (fleet-geometry helper: `flankDistance`, `axis()`, `sideFor`, `FLANK_PADDING_M`,
  `WITHDRAW_DISTANCE_M`); movement-target derivation from `StandingOrder` lives here.
- **Seeds:** `.../combat/BattleSeeds.kt` (`Consumer{COMBAT(0x01),ENEMY_ADMIRAL(0x02),PLAYER_ADMIRAL(0x03)}`,
  `derive(masterSeed, consumer)`).
- **Win condition:** `GameStateManager.kt` — `enum GameResult{VICTORY,DEFEAT,NO_DECISION}`,
  `RESULT_SETTLE_MS`, elimination tally `playerShips.none { isContesting() }` (`isContesting =
  Active||Withdrawing`), `resolveResult`, `NO_DECISION` timeout path.
- **Mass (no tonnage field exists):** `game-core/api/.../data/ShipConfig.kt` (`hullMass + Σ mass`),
  `stats/ShipStatsCore.kt` (`totalMass`), `data/HullDefinition.kt`, `shipdesign/ItemDefinition.kt`.
- **Events:** `combat/BattleEvents.kt` (`sealed BattleEvent`, `ImpactEvent`, tactical `OrderIssued`/
  `EngagementChanged`/`UnderFireChanged`/`PositionSample`; `subscribe` vs `subscribeAll`).
  Under-fire: `squadron/UnderFire.kt`.
- **Scenario / authoring:** `game-core/api/.../scenarios/Scenario.kt` (`formatVersion=2`,
  `SpawnSlotConfig{... squadronRole}`), `ScenarioJson.kt`, `ScenarioPresets.kt` (+ per-preset slot
  files; corpus round-trip test-locked by `ScenarioInputTest`/`ScenarioPresetsTest`), `AdmiralKind.kt`,
  `PendingScenario.kt`.
- **Harness (`tools/sim-runner`):** `HeadlessBattleHarness.kt` (`run(..., playerAdmiral)`, `maxTicks`
  loop = clock hook), `BattleRecorder.kt` (schema v3, `onBattleStart` roster snapshot, `Summary`),
  `BattleOutcome.kt` (`classifyBattleOutcome`), `Main.kt` CLI (`--player-admiral`, `parseAdmiralKind`).
- **UI:** `features/game/impl/.../ui/GameScreen.kt` (overlay root, result card), `SquadronCommandBar.kt`,
  `GameVM.kt`; `render/radar/` (`RadarOverlay.kt`, `CommandSymbology.kt`, `DefaultBattleTheme.kt`).
  Strings: `components/design/.../composeResources/values/strings.xml` + `LFRes.kt`.
- **DI:** `composeApp/.../di/AppComponent.kt` (kotlin-inject; `sim-runner` = sanctioned 2nd root).

### Institutional Learnings

- **Emit explicit domain events at the transition, don't diff state** —
  `docs/solutions/best-practices/emit-explicit-domain-events-instead-of-diffing-state-2026-07-05.md`.
  Add doctrine/plan-phase signals via the additive `BattleEvent` supertype + `subscribeAll`; no
  subscriber = broadcasts to nothing → impact digest stays byte-identical (R7). **Load-bearing for
  this whole phase.**
- **Managers resolved from >1 site must be `@Singleton`** —
  `docs/solutions/best-practices/kotlin-inject-manager-singleton-scoping-2026-06-19.md`. Any new
  doctrine/command manager (and R20 clock state read by both tick loop and UI) must be `@Singleton`.
- **Physics/AI tuning** — `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`:
  prefer closed-form AI math over per-frame PID; a band threshold (Far) is a single boundary
  constant; range-keeping AI reads equilibrium, don't chase a setpoint.
- **Slot/data authoring** — `docs/solutions/best-practices/slot-system-authoring-patterns-2026-05-09.md`:
  keep authored role/plan enums deliberately small (no speculative doctrine slots before behaviour
  lands); reject legacy formats at load; stable deterministic ids.
- **Sealed-state "the moment" + gated retally** —
  `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md`: model plan phases / division
  roles as sealed hierarchies; the victory retally is gated so it can't re-fire (respect when adding
  the clock).
- **Kubriko/R7 contract:** `docs/ai_kubriko_constraints.md` (additive-only, byte-identical digest,
  allocation-free hot paths). Codebase discipline: **engine-coupled logic → pure `internal object`**
  (TurretArc/SpinalAim/AttackRunGeometry/Magazine) + direct unit tests.

## Key Technical Decisions

- **A battleplan is an `Admiral`.** The interpreter implements `Admiral.command(...)` and calls only
  the Phase-2 surface (`Squadron.issue/engage`, posture, movement-anchor derivation). No Phase-2
  rewrite (P1). Same seam drives the player side (Phase A) and the enemy side (Phase B, R18).
- **Decision cadence is throttled, never per-frame.** Doctrine decides on a 10–30 s cadence and
  compiles to Phase-2 orders; the 16 ms squadron/ship tick stays allocation-free. Geometry math lives
  in pure `internal object`s.
- **Data model in `game-core:api`, executor in `features/game/impl`** — mirrors the existing
  `AdmiralKind`(api) / `RandomAdmiral`(impl) split, so the sim-runner, launcher, and UI all see the
  plan/role/division *definitions* while the executing `Admiral` stays in impl.
- **New `BattleSeeds.Consumer.DOCTRINE` tag** (append, never renumber) for any doctrine RNG.
- **Proportional attrition scores on computed `mass`, not tonnage** (no tonnage field). Snapshot each
  side's starting total mass at `startScene`; adjudicate on *fraction of enemy start-mass destroyed
  vs own lost*. On symmetric mirrors this collapses to raw mass (equal start), so the agency ladder
  is unperturbed.
- **R20 is isolated behind a flag/rollback gate.** It modifies `GameStateManager`'s victory path
  (adds `DRAW` to `GameResult`, converts the `NO_DECISION` timeout into a clock-adjudicated result)
  — not additive — so it ships flag-gated and defaults off outside battleplan scenarios until proven.
- **Far band is characterization-first.** It threads through every `EngagementRange` `when`; pin
  goldens/`PASSIVE_GOLDEN_5EED` before, re-pin deliberately after, in the same unit.
- **Agency metric = `plan-active − plan-static`** (3 control rungs: passive / plan-static /
  plan-active), pre-registered thresholds, clock held fixed across the three scale rungs.

## Open Questions

### Resolved During Planning

- **MVP plan pair** → **Assault + Skirmish** (Assault tests concentrate-and-defeat-in-detail;
  Skirmish exercises the clock win path and one R10 edge). User confirmed pulling R20 into Phase A.
- **Where the doctrine data model lives** → `game-core:api` (research: needed by sim-runner + UI).
- **`EngagementRange` location** → `squadron/SquadronOrder.kt` (origin doc said `Posture.kt`; no such
  file — corrected).
- **Attrition currency** → computed `mass`/`totalMass` snapshot (no tonnage field).

### Deferred to Implementation

- Exact doctrine decision-cadence interval and the role→Phase-2-order resolution table (tune in A2
  against the sweep; closed-form geometry per the physics-tuning learning).
- Far-band range fraction + hysteresis constants (A3 tuning dials).
- Draw-band width, cap length, and the exact attrition-ratio formula (A4/A5 harness tuning; clock
  length **fixed** across agency rungs per R19c″).
- Pre-registered threshold *numbers* — working targets ≥ +25 pts `plan-active − plan-static` at
  36v36 + monotonicity (A6 sets the committed values before running).
- Whether R20 needs a `Scenario.formatVersion` bump or a sibling doctrine file (A1 — likely a new
  field on `Scenario` + a plan-assignment block ⇒ bump).

## High-Level Technical Design

> *This illustrates the intended approach and is directional guidance for review, not implementation
> specification. The implementing agent should treat it as context, not code to reproduce.*

```
Authority ↓                         Information ↑ (discrete BattleEvents via subscribeAll)
L4 Admiral (player / enemy)   ── plan choice, phase timing, interventions (Phase B)
      │  picks/executes
L3 Battleplan  (data-authored: divisions + roles + phase state machine)   ── NEW (game-core:api model)
      │  BattleplanAdmiral.command() throttled ~10–30s                     ── NEW (features/game/impl executor)
L2 Division (role → lane/station + movement directive + engagement policy + risk posture)
      │  emits ONLY Phase-2 orders  ↓  (P1)
L1 Squadron.issue/engage/posture   (Phase 2, UNCHANGED)
L0 Ship  (piloting/targeting; + NEW Far engagement band)

Battle end:  elimination  OR  clock cap → proportional-attrition adjudication (mass-fraction) → VICTORY/DEFEAT/DRAW
Validation (harness):  player policy ∈ {passive, plan-static, plan-active} × scale ∈ {9v9,18v18,36v36}
                       agency = win%(plan-active) − win%(plan-static)   [NOT − passive]
```

## Implementation Units

### Phase A — Prove the agency mechanism (GATED)

- [x] **Unit A1: Doctrine data model + role library (game-core:api)**

**Goal:** Data-authored `Battleplan` / `Division` / role definitions + plan phase state machine
types, visible to sim-runner, UI, and the executor. Minimal (Assault + Skirmish roles only).

**Requirements:** R1, R2, R2b, R4, D2, D3.

**Dependencies:** none.

**Files:**
- Create: `components/game-core/api/src/commonMain/kotlin/.../scenarios/Battleplan.kt`
  (`Battleplan`, `Division`, `DivisionRole` enum — **only the roles the 2 MVP plans actually assign**
  (Assault: Van + Hammer; Skirmish: Screen/dispersed) — no speculative roles (Horn etc.) until their
  plan lands in B1, per the slot-authoring learning; `PlanPhase` sealed state, phase-transition
  trigger types), and a
  `DoctrineKind`/plan-id registry alongside `AdmiralKind.kt`.
- Modify: `components/game-core/api/.../scenarios/Scenario.kt` (add an **optional nullable** per-side
  battleplan-assignment field, defaulting to null — **additive, do NOT bump `formatVersion`**;
  `requireSupportedVersion` is exact-match, so a bump would reject the whole test-locked v2 corpus and
  contradict the back-compat test below), `ScenarioJson.kt` (encode/decode the optional field).
- Test: `components/game-core/api/src/jvmTest/kotlin/.../scenarios/BattleplanModelTest.kt`.

**Approach:** Keep the enum/role set deliberately small (slot-authoring learning). Roles are pure
data that A2 resolves to orders. Stable deterministic plan/division ids. Legacy scenarios (no
battleplan) must still decode (default = no doctrine / passive).

**Patterns to follow:** `Scenario`/`SpawnSlotConfig` shape; `AdmiralKind` api placement;
slot-authoring-patterns (small enums, reject legacy, stable ids).

**Test scenarios:**
- Happy path: a Battleplan with 2 divisions (Assault) round-trips through `ScenarioJson` encode→decode
  unchanged.
- Edge case: a `formatVersion`-2 scenario with NO battleplan block decodes to a no-doctrine default
  (back-compat).
- Edge case: an unsupported/legacy `formatVersion` is rejected at the load boundary.
- Happy path: division→role assignment resolves role metadata (movement directive, engagement policy,
  default posture) deterministically.

**Verification:** model compiles in `game-core:api`; existing scenario corpus still decodes; new
battleplan JSON round-trips; no impl dependency leaked into api.

- [x] **Unit A2: Battleplan interpreter as an Admiral + Assault & Skirmish plans (features/game/impl)**

**Goal:** `BattleplanAdmiral` implementing `Admiral.command(...)` that reads fleet geometry + macro
events on a throttled cadence and emits only Phase-2 orders per division roles, executing the two
MVP plans.

**Requirements:** R1, R2b, R3, R5, R7 (plan shape), P1, P2, P3.

**Dependencies:** A1; A3 (Skirmish needs the Far band — can land A3 first or in parallel).

**Files:**
- Create: `features/game/impl/src/commonMain/kotlin/.../squadron/BattleplanAdmiral.kt` (the executor;
  throttled `command`), `.../squadron/doctrine/DoctrineGeometry.kt` (pure `internal object` —
  lane/station targets from inter-fleet axis, concentrate-on-weakest-wing pick for Assault,
  disperse/hold-at-max-range for Skirmish), `.../squadron/doctrine/PlanPhaseMachine.kt` (pure phase
  transitions).
- Modify: `.../combat/BattleSeeds.kt` (append `Consumer.DOCTRINE`), `GameStateManager.startScene`
  — **seam change (feasibility, code-verified):** `startScene(slots, masterSeed, playerAdmiral:
  AdmiralKind, enemyAdmiral: AdmiralKind)` selects admirals by *enum* and never receives the
  `Scenario`, so an `AdmiralKind` value **cannot carry the battleplan data**. Add an explicit
  `battleplan: Battleplan?` (per side) parameter threaded from `Scenario` → launcher/harness →
  `startScene` → `BattleplanAdmiral` construction. Decide here whether `plan-static`/`plan-active`
  are new `AdmiralKind` variants or an orthogonal policy flag (see A2b) — the harness `--player-admiral`
  is also an `AdmiralKind`, so reconcile both.
- Test: `features/game/impl/src/commonMain/kotlin/.../squadron/doctrine/DoctrineGeometryTest.kt`,
  `.../squadron/BattleplanAdmiralTest.kt`.

**Approach:** Decide on a 10–30 s cadence (accumulate deltaMs), never per-frame; between decisions
emit nothing. All geometry closed-form in the pure object (physics-tuning learning). Division roles
resolve to `StandingOrder` + posture + engage targets via the A1 role table. Reuse the fleet-geometry
helper's axis/side/flank math. Emit `OrderIssued`/plan-phase `BattleEvent`s through the existing
funnel (event-emission learning) so the recorder and later CIC callout read the same stream. Any RNG
via `BattleSeeds.derive(seed, DOCTRINE)`. **R3 macro-event reactions** (e.g. "no enemy in my lane →
per plan: envelop / hold / merge") are authored on the plan and evaluated here on the decision
cadence — this is the *authored, faithful* half of the plan (executes in both plan-static and
plan-active; the A2b intervention layer is what distinguishes the two).

**Execution note:** Extract all geometry/phase logic into the pure `internal object`s and test those
directly (codebase pattern for engine-coupled AI); `BattleplanAdmiral` itself is thin field-I/O,
drivable via test squadrons without Kubriko.

**Patterns to follow:** `RandomAdmiral`/`ScriptedAdmiral` (`command` seam, per-squadron cadence);
`AttackRunGeometry`/`SpinalAim` pure-object + direct-test pattern; emit-explicit-events.

**Test scenarios:**
- Happy path (Assault): a division tasked "concentrate on weakest enemy wing" issues Assault + engage
  against the fewest-member enemy squadron; a second division follows as hammer.
- Happy path (Skirmish): divisions hold at Far range with dispersed anchors; no division closes while
  Ready+unengaged-and-not-under-fire.
- Edge case: cadence throttle — `command` called every frame issues at most one order-set per
  interval (assert order-emission count over N frames).
- Integration: `BattleplanAdmiral` issuing to real `Squadron`s produces the intended `StandingOrder`/
  posture and emits `OrderIssued` events captured via `subscribeAll`.
- Determinism: same `(scenario, masterSeed)` → identical order stream (digest), divergent across seeds.

**Verification:** a battleplan-driven side fights coherently headless (via harness); order stream is
deterministic per seed; the 16 ms tick allocates nothing new (spot-check the pure objects are
allocation-free).

- [x] **Unit A2b: Scripted intervention policy + `plan-static` vs `plan-active` definition (the gate's numerator)**

**Goal:** Build and operationally define the thing the agency gate actually measures. Without this,
A6 has no `plan-active` rung to run — the review's central finding.

**Requirements:** R19b (agency isolation), R11 (concentration lever). Enables A5/A6.

**Dependencies:** A2.

**Files:**
- Create: `features/game/impl/src/commonMain/kotlin/.../squadron/doctrine/ScriptedInterventionPolicy.kt`
  (pure `internal object` — live-geometry reads that re-target concentration and re-time plan phases),
  and a `PlanExecutionMode { STATIC, ACTIVE }` seam consumed by `BattleplanAdmiral`.
- Modify: `.../squadron/BattleplanAdmiral.kt` (accept a `PlanExecutionMode`).
- Test: `.../squadron/doctrine/ScriptedInterventionPolicyTest.kt`.

**Approach — the operational line (resolves the adversarial "boundary undefined" P1):**
- **`plan-static`** = the authored plan runs its **fixed phase timeline + authored R3 triggers only**;
  it does NOT re-read live geometry to re-target or re-time. This is faithful execution — the "a plan
  that never deviates" control.
- **`plan-active`** = plan-static PLUS the scripted intervention policy: **re-target concentration
  onto the currently-weakest enemy wing and advance/delay phase commits off live geometry reads**
  (the operational stand-in for a human's timed intervention).
- **Agency = `plan-active − plan-static`** is therefore a *semantic* difference (different targeting/
  timing decisions), asserted in tests as more than an order-count delta.

**Execution note:** Pure `internal object` policy tested directly; the STATIC/ACTIVE switch is thin.

**Patterns to follow:** `AttackRunGeometry`/`SpinalAim` pure-object pattern; the A2 role table.

**Test scenarios:**
- Happy path: on a board where the weakest enemy wing shifts, `plan-active` re-targets concentration
  to the new weakest wing; `plan-static` holds its original assignment.
- Edge case: `plan-static` and `plan-active` diverge **semantically** on the same seed (assert the
  chosen engage-targets/phase-timing differ, not merely the order count).
- Edge case: with no exploitable geometry change, `plan-active` ≈ `plan-static` (no spurious churn).
- Determinism: both modes deterministic per `(scenario, seed)`.

**Verification:** the harness can run all three rungs (passive / plan-static / plan-active) with a
well-defined, semantically-distinct `plan-active`; the delta measures intervention, not noise.

- [x] **Unit A3: Far engagement-range band (new L0/L1 behaviour)**

**Goal:** Add `EngagementRange.Far` (kite at max range, neutral/negative closure) threaded through
every consuming site — the one sanctioned new squadron behaviour, required by Skirmish.

**Requirements:** R7 (Far), origin Scope exception.

**Dependencies:** none (but A2 Skirmish consumes it).

**Files:**
- Modify: `features/game/impl/.../squadron/SquadronOrder.kt` (`EngagementRange{Effective,Close,Far}`),
  `.../squadron/ai/BasicAI.kt` (range→`ORBIT_RANGE_FRACTION` `when` gains Far fraction),
  `.../squadron/ai/AttackRunBehaviour.kt` (RUN_START fraction `when`), `.../actors/ShipSpec.kt`
  (`CombatPosture`→posture mapping), `.../managers/SquadronCommandManager.kt` (Range toggle
  Effective↔Close → 3-cycle), `render/radar/CommandSymbology.kt` + `ui/SquadronCommandBar.kt`
  (enum comparisons / glyph).
- Test: `features/game/impl/src/commonMain/kotlin/.../squadron/FarRangeBandTest.kt`; update the
  characterization/golden suite that pins `EngagementRange` behaviour.

**Approach:** Far fraction is a single named boundary constant (physics-tuning learning); range-keeping
reads equilibrium (hold at ~max effective range with hysteresis), does not chase a setpoint. Every
`when(range)` becomes exhaustive over three values — compiler enforces no site is missed.

**Execution note:** Characterization-first — pin the existing goldens/digest, add Far, then re-pin
`PASSIVE_GOLDEN_5EED` (and any affected goldens) deliberately in this unit with rationale. Shipped
fleets author no `Far`, so the default digest should stay unchanged (verify).

**Patterns to follow:** the U5 spinal engagement-range retune (single RHO constant; mirrored debug
visualiser fraction); characterization-test discipline.

**Test scenarios:**
- Happy path: a squadron on `Far` holds at ~max weapon range and does not close on an approaching
  enemy (neutral/negative closure).
- Edge case: `togglePosture(Range)` cycles Effective→Close→Far→Effective.
- Edge case: no-authored-Far fleets produce a byte-identical impact digest (regression tripwire).
- Integration: a Skirmish plan (A2) using Far keeps its divisions dispersed at range in a headless run.

**Verification:** three-way range behaviour distinct in play; default digest unchanged; goldens
re-pinned intentionally.

- [x] **Unit A4: Battle clock + proportional-attrition adjudication (R20, flag-gated)**

**Goal:** A hard time cap that adjudicates on relative mass-attrition instead of `NO_DECISION`, with
a `DRAW` outcome and draw band — isolated behind a flag so it doesn't change other modes' win
condition until proven.

**Requirements:** R20, D1.

**Dependencies:** none (A5 mirrors the scoring into the harness).

**Files:**
- Modify: `features/game/impl/.../managers/GameStateManager.kt` (`GameResult` gains `DRAW`; capture
  per-side starting total `mass` snapshot at `startScene`; add a sim-time clock; at cap →
  `adjudicateOnAttrition(...)` instead of `NO_DECISION`). *(The live balance value for the UI bar is
  Phase B / Unit B5 — A4 stays engine + harness scoring only.)*
- Create: `features/game/impl/src/commonMain/kotlin/.../combat/AttritionAdjudicator.kt` (pure
  `internal object`: fraction-of-start-mass-destroyed per side → VICTORY/DEFEAT/DRAW within a draw band),
  and a `BattleClockConfig`/feature-flag seam (default off outside battleplan scenarios).
- Test: `features/game/impl/src/commonMain/kotlin/.../combat/AttritionAdjudicatorTest.kt`;
  characterization for `GameStateManager` result path.

**Approach:** Snapshot start-mass from `ShipConfig.mass`/`ShipStatsCore.totalMass` at scene start
(Withdrawing counts as not-yet-destroyed for scoring consistency with `isContesting`). Adjudicator is
pure and deterministic. Respect the gated retally pattern (don't re-fire). Clock is sim-time (tick
count), not wall-clock, to preserve R7 replay. Flag defaults off so non-battleplan scenarios keep
elimination-only resolution.

**Execution note:** Characterization-first on the `GameStateManager` victory path — pin current
elimination behaviour, add the clock/adjudication behind the flag, confirm flag-off = unchanged.

**Patterns to follow:** `isContesting`/`.none{}` tally + gated retally (plan-deepening learning);
pure `internal object` + direct test; sim-time determinism.

**Test scenarios:**
- Happy path: at the cap, the side that destroyed a larger fraction of enemy start-mass wins.
- Edge case: equal fractions within the draw band → `DRAW`.
- Edge case (asymmetric): an inferior-mass fleet that destroyed a high-value ship and lost less
  fraction wins on points (hit-and-run).
- Edge case (symmetric mirror): proportional == raw mass differential (collapses cleanly).
- Regression: flag OFF → win condition byte-identical to current elimination-only behaviour.
- Determinism: same seed → same adjudicated result.

**Verification:** clock cap yields VICTORY/DEFEAT/DRAW by mass-fraction; flag-off unchanged; a
mirror battle that previously hit `NO_DECISION` now adjudicates.

- [x] **Unit A5: Harness — 3-control-rung agency sweep + mirror ladder + attrition recording**

**Goal:** Make the sim-runner run the corrected agency measurement: player policy ∈ {passive,
plan-static, plan-active} across 9v9/18v18/36v36 mirrors, recording per-side start-mass + attrition
and adjudicated outcome.

**Requirements:** R19, R19b (metric plumbing), R20 (harness scoring parity).

**Dependencies:** A1, A2, A2b, A4.

**Files:**
- Modify: `tools/sim-runner/.../harness/HeadlessBattleHarness.kt` (accept a battleplan + a
  plan-static-vs-plan-active flag as the player policy; honour a fixed tick cap = the battle clock),
  `.../harness/BattleRecorder.kt` (schema v3→v4: per-side `startMass`, `massDestroyedFraction`,
  `adjudicatedOutcome`, `playerPolicy`), `.../harness/BattleOutcome.kt` (**`BattleOutcome.DRAW`
  already exists** — add a `GameResult.DRAW` branch to `classifyBattleOutcome` + proportional
  classification), `tools/sim-runner/.../Main.kt` (`--player-admiral` gains `plan-static|plan-active`;
  `--plan <name>` arg), `ScenarioPresets.kt` (+ `MIRROR_18V18`, `MIRROR_36V36` presets + committed
  corpus JSON).
- Test: `tools/sim-runner/src/jvmTest/kotlin/.../harness/AgencySweepHarnessTest.kt`;
  `ScenarioPresetsTest`/`ScenarioInputTest` corpus additions.

**Approach:** The three player policies use the A2b `PlanExecutionMode`: `passive` (control),
`plan-static` (faithful — fixed timeline + authored R3 triggers, no live re-reads), `plan-active`
(plan-static + A2b scripted intervention policy). **The enemy side runs `passive` (locally-reacting
via the shipped under-fire reflex)** for the Phase-A gate — this measures the *concentration +
intervention* half of the thesis; **doctrine-reading against a plan-executing enemy is a Phase-B gate
(needs B3), NOT this gate** (see A6 restatement). **Apply an R21 placeholder cooldown to the
plan-active policy** (measurement fairness — a conservative fixed value now; B4 re-verifies with the
tuned value) so A6 doesn't certify a delta a throttled human can't reproduce. **Clock length fixed
across the three scale rungs** (record timer-end frequency as a caveat). Recorder snapshots start-mass
at `onBattleStart`.

**Execution note:** Deterministic byte-identical JSONL per `(scenario, seed, policy)` — assert in a
small run; large sweeps run as background scripts (ctx MCP 30 s cap kills 100-seed sweeps).

**Test scenarios:**
- Happy path: `--player-admiral plan-active --plan assault --scenario mirror-18v18` runs 100 seeds and
  emits summary rows with `playerPolicy`, `massDestroyedFraction`, `adjudicatedOutcome`.
- Edge case: `plan-static` vs `plan-active` differ **semantically** on the same seed (per A2b), not
  just in order count; the plan-active policy respects the R21 placeholder cooldown.
- Edge case: 36v36 mirror terminates within the fixed cap (or records a timer-end).
- Determinism: identical JSONL for repeated `(scenario, seed, policy)`.
- Integration: schema-v4 summary parses; `survivorsByClass` + attrition fields co-present.

**Verification:** one command produces a policy×scale sweep with the corrected metric fields;
determinism holds; 18v18/36v36 presets round-trip in the corpus.

- [x] **Unit A6: Pre-registered agency gate + verdict (checkpoint)** — **VERDICT: FAIL.** agency
(`active−static`) = −14/−1/−1 at 9v9/18v18/36v36 (never positive, no rise) vs pre-registered ≥+25 at
36v36 + monotonic rise. Not a clock artifact (win-by-timer ≤9%); 36v36 playable (~150×). Root cause: a
**passive enemy gives intervention nothing to read** — the doctrine-reading half is untested here (needs
B3). → origin R19b failure branch; **Phase B not authorized as scoped.** See
`docs/playtest-notes/2026-07-15-battleplans-phaseA-agency-gate.md`.

**Goal:** Commit pass/fail thresholds, run the sweep, record the verdict — the phase's go/no-go for
Phase B.

**Requirements:** R19b, R19c′, R19b failure branch.

**Dependencies:** A5.

**Files:**
- Create: `docs/playtest-notes/YYYY-MM-DD-battleplans-phaseA-agency-gate.md` (pre-registered
  thresholds *written before running*; then results + verdict).
- Test expectation: none — this is a validation/checkpoint unit executed in `ce:work`, not code.

**Approach:**
- **What this gate tests (restated honestly — review):** the *concentration + intervention* half of
  the thesis — does an actively-intervening admiral (`plan-active`) beat faithful execution
  (`plan-static`) and a passive fleet, and does that edge **rise with scale**? The *doctrine-reading*
  half (reading a plan-executing enemy) is **explicitly a Phase-B gate** (needs B3's enemy selector);
  A6 does not authorize Phase B on the doctrine-reading claim.
- **Anchor the threshold with a cheap pilot BEFORE pre-registering (review):** run one scale, few
  seeds, to observe the actual `plan-active − plan-static` magnitude (the +15 anchor was
  `commanded − passive` at 9v9, a metric we reject). Only then commit: minimum top-rung delta (a
  grounded number, working ~≥ +25 pts at 36v36), required monotonicity 9→18→36, and the explicit FAIL
  definition. Document the pilot as the anchor so the pre-registration isn't theatre.
- **Kite-equilibrium disqualifier (review — the flag is ON during the sweep):** because R20 clock +
  attrition is active in these battleplan scenarios, a rung that wins primarily on **timer-end /
  range-hold** (Skirmish kite-to-clock, the flagged anti-goal) is **disqualified** — record cap-hit
  frequency and win-by-timer share per rung; a delta driven by clock-exploitation doesn't count.
- **Confirm the 36v36 per-tick cost before authorizing Phase B (review):** the thesis rests on 36v36;
  measure the decision-tick cost (staggered vs synchronized cadence) — a frame spike at scale
  invalidates the gate's premise.
- Run the A5 sweep (passive control as balance-drift baseline). On PASS → Phase B. On FAIL → the origin
  R19b branch (reflex-posture-gating in scope, else re-rest on legibility/competence). Explicitly check
  whether the passive fleet's under-fire reflex re-concentrates at 36v36 (the mechanism risk).

**Verification:** a pilot-anchored, pre-registered verdict; kite-disqualifier and 36v36-cost checks
recorded; a documented Phase-B go/no-go scoped to the concentration+intervention claim.

### Phase B — Full doctrine build (only if A6 passes; units firm up post-gate)

> **A6 FAILED (2026-07-15) → B3 re-gate PASSED (2026-07-29).** A6's `active − static` was −14/−1/−1 vs a
> **passive** enemy (nothing to intervene on). Unit B3 pulled the plan-executing enemy forward and, after
> strengthening the intervention with a physical mass-concentration lever (Round 2), measured
> `active − static` = **+1 / +18 / +14** at 9v9/18v18/36v36 — positive, scale-present, elimination-driven.
> **The concentration+intervention (R11) pillar holds → Phase B is authorized on that claim**
> (`docs/playtest-notes/2026-07-29-battleplans-b3-agency-regate.md`). B3 was **de-coupled from B1** (used
> the existing Assault + Skirmish pair). B1/B2/B4–B6 may now proceed; the *doctrine-reading* (classify +
> counter) half still firms up via B2 + an enemy plan-selector. **Balance stance (maintainer, 2026-07-29):**
> current matchups are measured on an unfinished design (formations aren't intelligently positioned;
> evasive movement, shot deviation × ship-size, and ship resilience/TTK are all unlanded and will move
> interactions substantially). So the re-gate uses a **basic, non-onerous matchup collection covering a
> reasonable variety of interactions**, reads the agency signal **directionally**, and is willing to make
> a go/no-go call **not 100% pinned by the win-rate outcome**. The deeper design-space features are
> tracked below (see *Design-space backlog*), not blockers for B3.
>
> **Phase B sequencing decision (post-B3, 2026-07-30).** With the concentration+intervention pillar
> validated via a *scripted* proxy, the product goal is to let a **human** do what the proxy did. So we
> **lead Phase B with B4 → B5** (player plan-relative verbs + legibility UI) on the *existing* Assault +
> Skirmish roster, and **DEFER B1** (the 3 extra plans Line/Encircle/Flank) and its balancing until the
> combat design-space lands (formations, evasion, deviation×size, resilience/TTK — see *Design-space
> backlog*). Rationale: more plans = more matchups to balance, and the maintainer's stance is that
> balancing the current combat model is premature; B4/B5 deliver the actual agency (human-in-the-loop) and
> depend only on the shipped sim + the two MVP plans. **B2** (doctrine classifier / CIC read) can slot
> before or alongside B5 (it feeds the legibility callout). Revised order: **B4 → B5 (+ B2) →
> [design-space features] → B1 → B6 validation.** B4's stated dependency on B1 is relaxed to A2 + the MVP
> roster.

- [ ] **Unit B1: Remaining plans (Line, Encircle, Flank) + role-library completion**

**Goal:** Author the other three plans + any additional division roles; close the 5-plan roster.
**Requirements:** R6, R8, R9, R2b. **Dependencies:** A6 PASS. **Files:** extend `Battleplan.kt` roles,
`DoctrineGeometry.kt` (rear-arc envelop / pincer / formed-line geometries), new preset plans + corpus.
**Test scenarios:** each plan's characteristic geometry (Encircle horns reach rear arc; Flank refuses
centre; Line advances as a formed front) in headless runs; determinism per seed. **Verification:** all
5 plans execute coherently headless.

- [ ] **Unit B2: Geometry classifier + CIC intel seam (one classifier, two consumers)**

**Goal:** A classifier (cluster count, spread, closure, bearing drift) that names the enemy doctrine
with firming confidence — feeding both the CIC callout and the future AI admiral.
**Requirements:** R12, R13. **Dependencies:** B1. **Files:** pure `internal object DoctrineClassifier`
+ test; event/state seam consumed by UI (B5). **Test scenarios:** each of the 5 plans' first-60 s
signature classifies correctly; confidence rises over time; ambiguous early frames read low-confidence.

- [x] **Unit B3: Agency re-gate vs a plan-executing enemy (R19b failure-branch, pulled forward)** —
  **DONE 2026-07-29. Round 1 FAIL → Round 2 PASS (directional).** Round 1 (focus-fire-only ACTIVE) was
  outcome-neutral (`active − static = +0`, streams differ 100/100 but 0/100 winner flips) — diagnosed as a
  *policy-quality* problem (Assault is single-phase → re-time inert; re-target moved only focus-fire, a
  wash in a symmetric mirror), not the opponent. Maintainer chose **(A) strengthen the policy**: added a
  physical **mass-concentration** lever (`DoctrineGeometry.flankSideTowardWeakest` → ACTIVE sends the
  hammer onto the weakest enemy wing's side; STATIC stays lane-aware, byte-identical). Re-measured
  (AvA ladder, 100 seeds): `active − static` = **+1 / +18 / +14** at 9v9/18v18/36v36 — positive,
  scale-present (flat at 9v9 as predicted; > the ~+10 watch-line at scale), **elimination-driven**
  (cap-hit ≤1%, win-by-timer 0), 36v36 playable. → **concentration+intervention (R11) pillar holds; Phase B
  authorized on that claim.** Lever is Assault-specific by design (Skirmish has no concentrating role). The
  `static − passive` backbone from Round 1 stands (+54 at 36v36). See
  `docs/playtest-notes/2026-07-29-battleplans-b3-agency-regate.md`.

**Goal:** Re-run the 3-control-rung agency measurement (`passive` / `plan-static` / `plan-active`
*player* policy) but with the **enemy executing a battleplan** instead of sitting passive, so its
concentration/weak-wing structure genuinely *evolves* and there is something for `plan-active`
intervention to read. Record a directional verdict on the load-bearing R11 doctrine-reading claim that
the A6 passive-enemy gate could not test. **This is the phase's real go/no-go**; a positive, scale-rising
`active − static` re-authorizes the rest of Phase B (B1/B2/B4–B6), a flat/negative one sends us to the
remaining R19b options (reflex-posture-gating; re-rest on legibility).

**Requirements:** R18 (enemy executes a plan — *execution already built*), R19, R19b (the corrected
`active − static` metric), R11 (doctrine-reading). R18b (static-readable-enemy tension) is **noted, not
resolved here** — full pre-commit legibility is a B4/B5 concern.

**Dependencies:** A2 (interpreter), A2b (`PlanExecutionMode`), A4 (clock), A5 (sweep). **NOT B1** — the
existing Assault + Skirmish pair is sufficient to give the enemy an evolving structure.

**What already exists (verified 2026-07-29 — most of the original B3 is done):**
- Enemy plan *execution* is wired **both** in the harness (`--enemy-plan <name>`, `Main.kt`) **and
  in-game** (`GameStateManager.startScene` builds a `BattleplanAdmiral` for `TEAM_ENEMY` when
  `battleplans.enemy` is set, `GameStateManager.kt:1391`).
- The `--enemy-plan` path currently forces `gateMode` (fixed clock) and runs the enemy `plan-static`.
- The 3-rung player-policy sweep (A5) and determinism harness exist.

**Remaining work (minimal, per the maintainer's minimal-scope call):**
- **The CLI already composes** `--player-admiral {passive|plan-static|plan-active} --plan <player>
  --enemy-plan <enemy>` (verified 2026-07-29): the enemy plan is an independent, already-wired axis, and
  both plans running turns on gate mode (fixed clock). So **no harness/Main change is needed** — the
  re-gate is a *sweep script* looping the three player policies with `--enemy-plan` set (the enemy runs
  `plan-static`, faithful, so the player's active/static contrast is the only moving part).
- Add one **determinism/honoured-axis test** (`AgencySweepHarnessTest`) locking (1) byte-identical JSONL
  per `(scenario, seed, player-policy, enemy-plan)` and (2) that a plan-executing enemy produces a
  *different* battle than a passive one (it emits its own orders) — the guard that the sweep measures
  intervention against an evolving foe. **DONE.**
- **Composition-weighted enemy plan-*selector* is DEFERRED** to a later B-unit (in-game use / R18b). For
  the gate the enemy plan is set explicitly per matchup cell — a selector would only add noise to the
  numerator.
- An R21 placeholder cooldown already applies to `plan-active` (A5) — keep it.

**Matchup collection (basic, non-onerous, variety over rigor — maintainer stance):**
- **Primary (agency numerator):** player doctrine == enemy doctrine (**symmetric**, engine-fair ~50/50
  baseline) so `active − static` isolates *intervention*, not the Skirmish≫Assault counter-matchup
  (2026-07-18 head-to-head). Run **Assault-v-Assault** across the 9v9 / 18v18 / 36v36 ladder — the
  concentration weak-wing *shifts* as both sides manoeuvre, the exact structure A6's passive enemy lacked.
- **Second symmetric read:** **Skirmish-v-Skirmish** (kite equilibrium; here intervention = *when to
  close*), at least at the top and bottom of the ladder.
- **Cross-doctrine colour (not a pass/fail rung):** one **Assault-v-Skirmish** cell — expected imbalanced,
  recorded to see whether active intervention narrows a losing matchup at all.
- Keep the seed count adequate for direction (≥ ~50–100/rung; sweeps run in background at ~150× realtime),
  but do **not** expand the matchup matrix chasing significance — the design underneath is unfinished.

**Pre-registration (directional, written before running — anti-post-hoc, but not a hard statistical bar):**
- **Direction:** the primary symmetric rung should show `active − static > 0` and **non-decreasing with
  scale** (the "concentrate + defeat-in-detail rises with numbers" thesis). Working watch-line ≈ **+10 pts
  at 36v36** — treated as a *signal*, not a certification threshold (contrast A6's committed +25 vs a
  passive enemy).
- **Kite-disqualifier** still applies: record cap-hit% / win-by-timer% per rung; a delta driven by
  clock-exploitation doesn't count.
- **Explicit judgment clause (maintainer stance):** a *weak-but-present, correctly-signed and
  scale-rising* delta on an admittedly unfinished design is grounds to **proceed** with the doctrine-
  reading half of Phase B; a *flat or wrong-signed* delta even here sends us to the remaining R19b options.

**Files:**
- Test: `tools/sim-runner/.../harness/AgencySweepHarnessTest.kt` — enemy-plan axis honoured + byte-
  identical per `(scenario, seed, player-policy, enemy-plan)`. **DONE** (no production code change: the
  `--enemy-plan` × `--player-admiral` composition already exists in `Main.kt`).
- Create: `docs/playtest-notes/YYYY-MM-DD-battleplans-b3-agency-regate.md` (pre-registration → results →
  directional verdict), and a `.context/` sweep script (resumable, background).

**Test scenarios:** enemy holds its plan across all three player rungs deterministically; `plan-active`
vs `plan-static` diverge **semantically** vs a *plan-executing* (not passive) enemy; symmetric matchup
baseline is ~50/50 for `plan-static`-v-`plan-static`; determinism per `(scenario, seed, policy, enemy-plan)`.

**Verification:** one sweep command produces the enemy-plan × player-policy × scale matrix with the
corrected metric fields; a directional, pre-registered re-gate verdict is recorded; the doctrine-reading
half of the thesis is tested against the opponent it actually requires.

- [~] **Unit B4: Player interaction — plan-gated verbs + R21 cooldown + detach/release + re-plan + pre-battle selection**

  - [x] **B4.1 — "command your doctrine" (DONE 2026-07-30, layer-on-top).** The player runs a battleplan
    (`startScene(battleplans.player)`, STATIC by default) *and* can trigger the mass-concentration
    intervention B3 validated via a fleet-level **Concentrate** verb, gated by an R21 cooldown — the human
    doing, on demand, what the scripted ACTIVE proxy did. `BattleplanAdmiral` gains a human-toggled
    `manualIntervening` latch that reuses the exact `intervening` path (STATIC-without-toggle stays
    byte-identical → sweeps/determinism untouched); new `DoctrineCommandManager` (`bind`/`toggle`/`tick`
    cooldown + `DoctrineCommandUiState`) owned by `GameStateManager`; `GameIntent.ToggleDoctrineConcentration`
    + VM routing; `DoctrineCommandBar` (top-left, self-hides w/o a plan, disable-with-reason on cooldown);
    strings in `:components:design`. Free-form per-squadron bar stays (layer-on-top). Reachable via the
    launcher doctrine ladder (pick a Player doctrine). Tested: admiral latch 5/5, manager 4/4, geometry 5/5;
    composeApp compiles. **Deferred to later B4 slices:** detach/release, re-plan, richer plan-gated verb
    set, a dedicated pre-battle plan-picker UI (B4.1 uses the existing launcher assignment). R21-on-harness
    re-verify N/A (manual verb isn't in the headless sweep; the sweep already respects the ACTIVE path).

**Goal:** The agency verbs (R16): plan-gated/plan-relative tempo verbs from the plan phase machine +
universal set (retreat, reassign-to-division) + detach/release escape hatch + re-plan (physical
re-form) + pre-battle plan choice (R15); enforce R21 per-squadron move-order cooldown.
**Requirements:** R15, R16, R17, R21. **Dependencies:** A2, B1. **Files:** `SquadronCommandManager`
extensions, a doctrine/command manager (`@Singleton`), pre-battle selection in the launcher/setup.
**R21 constraint:** the same cooldown must apply to the harness agency admiral (measurement fairness —
re-verify the A6 delta survives the throttle). **Test scenarios:** a verb is available only when the
plan affords it; move-order cooldown blocks a second order within the window; detach drops a squadron
to raw Phase-2 control; re-plan forces physical re-form (no abstract lockout).

- [ ] **Unit B5: UI legibility — balance bar + battle-time bar, plan tells, CIC callout, verb affordances**

**Goal:** Make doctrine + adjudication legible on the radar: top-edge balance bar (blue/red, draw-band
shaded) above a battle-time bar (R20 UI); own-plan lanes/division brackets + plan-phase announcements
(R14); CIC callout with low-confidence/no-read states (R13); plan-gated verb affordances (disable-not-
hide + reason); R21 cooldown indicator; a radar declutter/priority rule at 36v36.
**Requirements:** R12–R14, R20 UI, R21 UI. **Dependencies:** A4, B2, B4. **Files:** `render/radar/`
(new overlays), `ui/GameScreen.kt`, `CommandSymbology.kt`, `DefaultBattleTheme.kt` tokens; strings in
`components/design/.../strings.xml` + `LFRes.kt` (no hardcoded composable strings). **Test scenarios:**
compose/UI tests for balance-bar mapping incl. draw band; verb disabled-state renders a reason;
cooldown indicator distinct from under-fire state. **Verification:** an observer names both plans from
the radar picture inside the counter-window.

- [ ] **Unit B6: Full-phase validation — pentagram (18v18) + tell-legibility probe (9v9 & 36v36) + §9 checkpoint**

**Goal:** Run the 5×5 pentagram at 18v18 (soft edges ≈ 60–65%, with a committed fallback if edges
won't tune), the tell-legibility probe at 9v9 AND 36v36, plus the felt-agency human signal; write the
Phase-4 §9 checkpoint note + design-doc fold-back. **Requirements:** R10, R11, R19d–g, R12/R13.
**Dependencies:** B1–B5. **Files:** harness pentagram scenarios; `docs/playtest-notes/...-phase4-checkpoint.md`;
`docs/game_design.md` §9/§10 fold-back. **Verification:** pentagram within tolerance (or documented
fallback); tell probe ≥ ~80% at both scales; §9 verdict recorded.

### Design-space backlog (surfaced at B3 kickoff, 2026-07-29 — must land before doctrine balance is meaningful)

The maintainer's B3 balance stance rests on this: **current matchup outcomes are measured on an
unfinished combat model.** Several features will move large/small-ship and concentrate/disperse
interactions enough that tuning to soft pentagram edges (R10) now would be premature. These are tracked
here as **upcoming plan segments** (own brainstorm→plan each; not blockers for the B3 re-gate), roughly
in dependency order:

- **Intelligent starting-formation positioning.** Spawn formations (Tier-1 concentrate/disperse) place
  ships by simple rule, not by role/threat geometry. A doctrine's opening shape is a big lever on the
  Assault-crosses-the-gap problem (2026-07-18). *→ separate plan; likely extends `Battleplan` formation
  data + `GameStateManager` spawn.*
- **Evasive ship movement (esp. large-vs-small).** Ships don't actively evade; small ships should exploit
  agility vs large ships. This interacts strongly with the next two. *→ separate plan; L0 piloting.*
- **Shot deviation × ship-size interaction.** The projectile-deviation mechanic is spiked but unlanded
  (`docs/brainstorms/2026-07-26-projectile-deviation-doctrine-balance-requirements.md`,
  `docs/playtest-notes/2026-07-26-deviation-balance-spike.md`); combined with evasion it reshapes
  large-vs-small hit rates. *→ its own feature (built regardless, per prior direction).*
- **Ship resilience / TTK tuning.** Ships die faster than the maintainer wants; raising resilience will
  significantly change every interaction (kiting value, concentration risk, clock relevance). *→ separate
  balance pass; touches `fleet_design.md` TTK targets + resolver.*

**Implication for B3:** read the re-gate as *directional evidence on an evolving base*, re-validate the
pentagram/balance only **after** these land (B6 or a later balance phase), and do not hard-tune matchups
to the current numbers.

## System-Wide Impact

- **Interaction graph:** the `Admiral.command` seam now has a third implementer (`BattleplanAdmiral`)
  on both player and enemy sides; `GameStateManager.startScene`/tick dispatch and the victory path are
  the hubs. Events flow up via `subscribeAll` (recorder + future CIC).
- **Error propagation:** doctrine decisions must degrade gracefully (a plan whose division has no
  squadrons falls back to a defined macro-event rule, not a crash/no-op that strands ships).
- **State lifecycle risks:** R20 clock/attrition state read by tick loop *and* UI/harness → any owning
  manager must be `@Singleton` (learning #2); start-mass snapshot must be captured exactly once at
  scene start; gated retally must not re-fire with the added clock path.
- **API surface parity:** `GameResult` gains `DRAW` — every `when(GameResult)` (result card in
  `GameScreen`, harness `BattleOutcome`, `onGameResult` consumers) must handle it. `EngagementRange`
  gains `Far` — every exhaustive `when` must handle it (compiler-enforced).
- **Integration coverage:** determinism (byte-identical JSONL per `(scenario, seed, policy)`) is the
  cross-layer guard the unit tests can't fully prove — the harness suite carries it.
- **Unchanged invariants:** Phase-2 squadron command surface is **untouched** (P1) — detaching a
  squadron drops the player into exactly the shipped Phase-2 game. Impact digest byte-identical for
  no-doctrine / flag-off scenarios (R7).

## Risks & Dependencies

| Risk | Mitigation |
|------|------------|
| Agency curve doesn't rise (thesis fails) | Phase-A gate (A6) with **pre-registered thresholds** + documented failure branch (reflex-gating, then re-rest on legibility) BEFORE the Phase-B build. |
| Metric confounds plan-quality with intervention | 3-control-rung sweep; agency = `plan-active − plan-static`, not `commanded − passive` (A5). |
| R20 rewrites every mode's win condition | Flag-gated + `internal object` adjudicator; flag-off = byte-identical elimination (A4 regression test). |
| Kite-to-clock / mutual-hit-and-run reintroduces passivity | Analyse Skirmish-vs-Skirmish equilibria in the sweep; design a non-enemy-dependent non-engagement penalty (deferred design item, flagged in A6/B). |
| Determinism drift (R7) breaks replay/agency measurement | New `BattleSeeds.Consumer.DOCTRINE`; pure `internal object` doctrine logic; harness digest suite; characterization re-pins are deliberate + in-unit. |
| Per-frame doctrine cost on Android | Throttled 10–30 s cadence; closed-form geometry; no allocation in the 16 ms tick. |
| Far band misses an exhaustive site | Compiler-enforced `when` exhaustiveness across all `EngagementRange` sites (A3). |
| Clock length confounds the scale curve | Clock **fixed** across the three agency rungs (A5). |
| Pentagram won't tune to soft edges | Committed fallback (reduced roster / one allowed hard counter / tuning-budget cap) in B6. |

## Documentation / Operational Notes

- On Phase-B completion: §9 fold-back inserts **Phase 4 — battleplans** (renumber sectional design to
  Phase 5), records the consensual-battle premise + R20 clock + R21 cadence as battle-structure
  decisions (origin fold-back spec).
- `docs/ai_workflows.md` Workflow 6: document the 3-control-rung agency sweep + `plan-static/plan-active`
  policies + the fixed-clock rule.
- `docs/ai_kubriko_constraints.md`: the doctrine layer honours additive-only / byte-identical-digest.

## Sources & References

- **Origin document:** [docs/brainstorms/2026-07-04-battleplans-doctrine-requirements.md](docs/brainstorms/2026-07-04-battleplans-doctrine-requirements.md)
- Agency re-test: `docs/playtest-notes/2026-07-12-agency-retest-post-spinal.md`
- Phase-3 §9 checkpoint (PROCEED): `docs/playtest-notes/2026-07-12-damage-phase3-checkpoint.md`
- Harness plan + Workflow 6: `docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md`, `docs/ai_workflows.md`
- Solutions: emit-explicit-domain-events (2026-07-05), kotlin-inject-manager-singleton-scoping (2026-06-19),
  physics-tuning-patterns (2026-04-17), slot-system-authoring (2026-05-09), plan-deepening-patterns (2026-04-17)
- Constraints: `docs/ai_kubriko_constraints.md`; fleet/faction: `docs/fleet_design.md`, `docs/factions.md`
