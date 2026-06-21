---
title: "feat: The Admiral's Hand — Phase 2: Squadrons + Command"
type: feat
status: completed
date: 2026-06-17
origin: docs/brainstorms/2026-06-16-command-phase2-requirements.md
command_model_superseded_by: docs/plans/2026-06-20-001-feat-fleet-relative-command-model.md
---

> **Command-model note (2026-06-20):** The squadron/AI/spawn/radar foundation here shipped and stands.
> The *command vocabulary* — tap-to-point movement (Advance/Reposition), the explicit Engage commit,
> and the Unit 7/8 command-surface details — is **superseded** by
> [`2026-06-20-001-feat-fleet-relative-command-model.md`](2026-06-20-001-feat-fleet-relative-command-model.md):
> fleet-relative orders (Ready/Hold/Assault/Attack-Flank/Withdraw) × combat state (Unengaged/Engaged),
> with contact-driven lock-on engagement. That reverses the C1 "explicit commit" decision recorded below.

# The Admiral's Hand — Phase 2: Squadrons + Command

## Overview

Phase 2 puts the player's hand into the battle. Phase 1 rendered two AI fleets the player could
only watch through the radar view; Phase 2 adds a **squadron** layer (the unit of command) and a
**command** layer above the existing per-ship autonomy, so the player groups ships, issues broad
orders, and watches ships execute them intelligently. The opposing side runs on an
aggression-weighted **RandomAdmiral**.

The phase exists to answer one checkpoint question (design doc §9): does issuing broad orders at
the §5 cadence feel like *being the reason your fleet wins* — agency without micro? The agency
line under test (locked, C1) is **force composition + commitment timing — geometry over the whole
battle**: where squadrons are pointed, when to commit vs hold vs withdraw. Everything the ship-AI
does autonomously exists to make that read legible, never to make the decision for the player.

The single load-bearing change is a **control inversion of `BasicAI`**: today it re-decides
move-and-engage every frame; Phase 2 makes it *consume* an externally-set squadron order and gate
its move-to-engage on a **committed** state. Everything else (squadron model, command input, radar
command layer, RandomAdmiral, smoother starts) builds around that seam.

## Problem Frame

(See origin: `docs/brainstorms/2026-06-16-command-phase2-requirements.md`.)

The codebase today has **no squadron, order, intent, stance, or commit concept**. Sides are two
flat lists (`playerShips`/`enemyShips`) keyed by `teamId`. The only command path is the Phase 1
single-ship tap-to-move in `InputController`. Per-ship autonomy is the seed: `BasicAI` orbits and
engages the nearest valid target via `ship.moveTo()` + `ship.setTarget()`, re-issued every frame;
turrets auto-aim and fire in range. Phase 2 adds the squadron + command tiers *above* this — not a
rewrite of `BasicAI`, but a control inversion plus new layers that drive it.

The v1 lesson (recorded in the design doc) was *structure outrunning the feel gate*. Phase 2
therefore ships the **minimum-viable command surface** that can answer the checkpoint, deferring
richer verbs, named formations, the discipline dial, and a competent Admiral AI until play shows
they are needed.

## Requirements Trace

- **R1.** Ships grouped into squadrons; orders issued at squadron level only (no per-ship override).
- **R2.** Squadrons are role/class-coherent, composed at setup (mixed-class out of scope).
- **R3.** Squadron composition defined in scenario/battle data (hand-authored; setup UI is Phase 4).
- **R4.** Player commands one side; the other runs on RandomAdmiral. Both draw from one squadron model.
- **R5.** Tier 1 movement verbs: **advance**, **hold**, **withdraw/disengage**, **reposition-to-point**.
- **R6.** Tier 2 engagement posture (committed only): movement behaviour **Orbit | Chase** × range
  **Effective (50–75%) | Close (30–40%)** of main-weapon range. Two orthogonal MVP axes.
- **R7.** **Focus-fire** on a designated enemy squadron/ship — built but judged in play against a
  falsifiable keep/cut bar.
- **R8.** Station keeping (cluster-and-move): ships hold a rough offset around a squadron
  anchor + heading; named formation shapes deferred.
- **R9.** Formation cohesion via a single **hardcoded drift tolerance**; per-squadron discipline
  dial deferred to Phase 3.
- **R10.** Target selection autonomous within fire intent (current nearest-target seed),
  constrained by focus-fire when set.
- **R11.** Self-preservation drift: a damaged ship drifts toward the *disengaged* side of the
  formation axis (cheap heuristic).
- **R12.** **Commit seam:** held = hold station + fire freely, never close/chase/break formation;
  committed = release R6 engagement movement. The `BasicAI` move-to-engage runs **only when committed**.
- **R13.** Player may re-issue/redirect any order at any time (no player-side commit-lock) —
  deliberately asymmetric with R14's guard.
- **R14.** RandomAdmiral: aggression-weighted random order stream at randomised intervals, with a
  "don't reorder a squadron once committed" guard.
- **R15.** Desktop gets full expression; the coarse tap/click interface carries the full vocabulary.
- **R16.** Mobile designed-for (touch-feasible), not first-pass-prioritised.
- **R17.** Command layer renders into the radar view; squadron state legible **without selecting**;
  **idle/awaiting-orders** visually distinct from explicit **hold**.
- **R18.** Smoother battle starts: dynamic separation (longest weapon range + padding) and non-zero
  cruising velocity at spawn.
- **R19.** Phase 2 checkpoint captured as a playtest-notes doc with **cause-attribution** across the
  five confounds, folded back into the design doc.

## Scope Boundaries

- **Tier 3 command vocabulary is out** — strike craft, fighter screens, missile salvos. No code
  references in Phase 2 (future-vocabulary note already in the design doc).
- **Conditional / auto-releasing orders are out** — no "hold until X then advance."
- **Per-ship player override is cut** — squadron-level command only.
- **Named formation shapes are out** — cluster-and-move only (one shape).
- **Per-squadron discipline stat/dial is out** — one hardcoded drift tolerance (Phase 3 owns the dial).
- **Genuine cover-geometry self-preservation is out** — cheap drift heuristic only.
- **Competent Admiral AI is out** — RandomAdmiral only.
- **Light-ship survivability / evasion stat is deferred to Phase 3.** Phase 2 validates command feel
  with fragile ships; the checkpoint guards against mis-attributing this confound (R19).
- **Armour-facing, impact-model crits, directional armour, sinking-out are Phase 3.**

### Deferred to Separate Tasks

- **Full skirmish-setup UI for assembling squadrons:** Phase 4.
- **Tactical-pause as a player mechanic (design doc T4):** carried as an open question — watch in
  play before committing (see Open Questions → Deferred to Implementation).
- **Coarse TTK floor tuning (R19 escape hatch):** only if play proves commit timing genuinely
  cannot be felt due to survivability; in-phase tuning of existing damage numbers, *reactive not
  pre-emptive*.

## Context & Research

### Relevant Code and Patterns

Module split: game data models in `:components:game-core:api` (`Scenario`, `SpawnSlotConfig`,
`MovementConfig`, `ShipConfig`); simulation in `:features:game:impl` (`actors/`, `ai/`,
`navigation/`, `input/`, `render/radar/`). Callers depend on `api`; only `:composeApp` wires `impl`.

- **`features/game/impl/.../ai/BasicAI.kt`** — `class BasicAI(...) : AIModule`. `update(ship, deltaMs)`
  re-targets every `retargetIntervalMs` (~500ms) via `findNearestValidTarget`, then **every frame**
  calls `ship.moveTo(calculateEngagementPosition(...))` + `ship.setTarget(target)`. Orbit range is
  ship-specific: `ORBIT_RANGE_FRACTION (0.8f) × ship.maxTurretEffectiveRangeM()`. This every-frame
  re-issue is the control-inversion target (R12).
- **`features/game/impl/.../actors/Ship.kt`** — `Ship(spec, initialPosition, teamId,
  targetProvider: () -> List<Ship>, aiModules: List<AIModule>, initialVelocity = SceneOffset.Zero, …)`.
  Exposes `moveTo(destination)`, `setTarget(Targetable?)`, `var velocity`, `combatTarget`,
  `maxTurretEffectiveRangeM()`, `teamId`, `shipClass`, and `lifecycle: ShipLifecycle`
  (Active / LiftFailed / Destroyed). `targetProvider` currently returns the **whole opposing team**;
  selection picks globally nearest — this is the focus-fire seam gap (R7/R10). Constants
  `TEAM_PLAYER` / `TEAM_ENEMY`.
- **`features/game/impl/.../actors/Turret.kt`** — `target: Targetable?`, `effectiveRangeM`,
  `setFiringEnabled(enabled)`. Auto-aims via `LeadAim.computeAimPoint`; fires only within
  `effectiveRangeM`. Held-squadron fire-control already works through `setTarget` alone.
- **`features/game/impl/.../navigation/ShipNavigator.kt`** — `navigate(movementConfig, physics, body,
  combatTarget, destination, deltaMs)`. Null destination → hold/rotate; non-null → closed-form
  velocity plan + thrust to alignment, arrival at `<50m AND <2 m/s`. **Reuse its closed-form
  primitives** (`stoppingDistanceUnderDrag`) for order-driven movement; do not add a velocity-chasing
  controller (see learnings).
- **`components/game-core/api/.../scenarios/Scenario.kt`** — `@Serializable Scenario(name,
  formatVersion = CURRENT_VERSION, slots: List<SpawnSlotConfig>, terrain)`;
  `SpawnSlotConfig(designName, position, teamId, withAI, drawOrder, rotationDegrees = 0f)`. **No
  velocity field, no squadron grouping.** Bump `formatVersion` and reject legacy at load (see learnings).
- **`features/game/impl/.../GameStateManager.kt`** — `startScene()` / `startDemoScene` spawns via
  `createShip(config, position, rotation, teamId, targetProvider, aiModules, drawOrder)`; constructs
  `RadarOverlay`, adds to `actorManager`. Spawn loop is the **Result-loop boundary** (degrade per
  ship, never crash the scene). `DemoScenarioPreset.SLOTS` is the current hand-authored 9v9.
- **`features/game/impl/.../input/InputController.kt`** — `InputController(selectableTeamId)
  : PointerInputAware, Dynamic`. `registerShip(ship)`; `handleTap` (tap < 20px, < 300ms): tap a
  selectable ship → `selectedShip = it`; tap elsewhere with selection → `selectedShip.moveTo(scenePos)`.
  Drag pans, zoom scales. `var selectedShip: Ship?` is the only selection concept today.
- **`features/game/impl/.../render/radar/RadarOverlay.kt`** — `RadarOverlay(theme: BattleTheme,
  showRangeRings) : Overlay, Dynamic`, screen-space; `drawToViewport()` paints background then
  symbology. **Extend this for the command layer.** `RadarProjection.worldToScreen(worldPosition,
  cameraPosition, scaleFactor, viewportCenter)` is the transform. `ShipIcons.drawShipIcon(...)` /
  `iconFor(shipClass)`. `TrailTracker`, `ImpactMarkerTracker`.
- **`features/game/impl/.../render/radar/DefaultBattleTheme.kt`** — `BattleTheme` tokens (faction
  friendly/hostile/neutral colours, motion/event/status colours, stroke weights). Add squadron/order
  command tokens here.
- **UI strings** — `components/design/src/commonMain/composeResources/values/strings.xml`, referenced
  via `LFRes.String.<id>` and `stringResource(...)`. All new user-visible text goes here (see
  `LandingScreen.kt`). Existing game strings: `game_paused`, `game_victory`, etc.

### Institutional Learnings

From `docs/solutions/best-practices/`:

- **`plan-deepening-patterns-2026-04-17.md`** (high) — **Pattern A: sealed-state hook + exhaustive
  `when`.** Model the squadron order + commit status as a **single sealed type** consumed by
  `BasicAI` via one `when`, *not* parallel boolean flags or twin callbacks. **Pattern B: Result-loop
  spawn boundary** — the extended spawn path must iterate `Result`s with a post-loop fallback so the
  flightworthiness recheck stays reachable; degrade per ship, never crash the scene. **Pattern C:
  shared interface across a sealed hierarchy** for squadron-membership behaviour.
- **`physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`** (medium) — Don't add a
  velocity-chasing controller; expose thrust to *alignment* and let drag cap speed. Initial spawn
  velocity must respect the quadratic-drag terminal-velocity model / `RHO` in `ShipStatsCore.kt`
  (velocity above terminal just decays). Reuse `stoppingDistanceUnderDrag` for arrival/braking; keep
  per-frame work allocation-free and deterministic across Android + Desktop.
- **`slot-system-authoring-patterns-2026-05-09.md`** (moderate) — Reference entities by **stable
  scoped IDs**, never list index or display name → squadron↔ship membership must use stable IDs so
  reordering spawns doesn't reassign squadrons. Keep new schema categories small; reject legacy
  formats at the load boundary.

### External References

None used — internal architecture on the existing Kubriko engine, strong local patterns, three
directly-relevant documented learnings, deliberately MVP scope.

## Key Technical Decisions

- **Commit is an explicit, separate act — never an automatic consequence of a movement verb.**
  Advance/Reposition/Withdraw move the cluster (Tier-1 geometry) and never auto-commit on arrival or
  contact; **Engage/Commit** is the distinct act that releases R6 target-relative movement. Rationale:
  the locked agency line (C1) is *commitment timing*; auto-commit-on-contact would silently make the
  one decision the phase exists to test. *Alternative rejected:* Advance-to-enemy auto-commits on
  weapon contact (common RTS choice) — rejected because it removes the player commit decision. (This
  is the single most load-bearing UX decision; flagged for confirmation in post-plan review.)
- **Squadron order + commit state is one sealed type, consumed by `BasicAI` via an exhaustive `when`**
  (learnings Pattern A). `BasicAI` reads the order; its move-to-engage branch runs only on the
  committed case; the held/repositioning cases run fire-control (and cluster movement) only.
- **Held and Idle are behaviourally identical (hold-station + fire freely) but distinct *states*.**
  R17 demands they be visually distinct; the ship-AI behaviour is the same. Idle = "no current player
  order / order just completed — awaiting direction" (drives the cadence prompt); Held = "player
  explicitly ordered hold." This keeps ship-AI simple while satisfying the legibility requirement.
- **`LiftFailed` ships are excluded from squadron anchor/heading/offset math and from member-count**,
  but remain rendered/drifting. Prevents a dying ship from skewing the cluster and making repositions
  read as broken (the most likely "orders look dumb" bug — R19 ship-AI confound).
- **Engagement posture (R6) is two orthogonal enums**, each a minimum-viable set with room to grow
  (`MovementBehaviour { Orbit, Chase }`, `EngagementRange { Effective, Close }`). Supersedes the
  design doc §5 single aggressive/defensive stance (fold-back already applied).
- **Cluster-and-move reuses the existing closed-form navigator** (`ship.moveTo` + arrival/braking
  primitives); no new velocity-chasing loop, per-frame allocation-free (learnings + Kubriko constraints).
- **Scenario format gains squadron grouping via a `formatVersion` bump** (grouping only — initial
  cruising velocity is *computed at spawn from fleet data*, not serialized; see Unit 9); membership by
  `squadronId` on the slot; legacy versions rejected at load.
- **Command + selection state is MVI-owned, not held in the input actor.** Squadron selection and the
  command state machine live in `GameStateManager` (or a `SquadronCommandManager` it owns), exposed as a
  `StateFlow` combined into `GameState`; the command bar reads that flow and dispatches `GameIntent`s
  through `GameVM.accept`; `InputController` only forwards plot taps. This mirrors the existing
  `showRangeRings`/`setRangeRingsVisible` round-trip and honours CLAUDE.md's "composable contains no
  business logic" rule.
- **Both admirals drive the same squadron model** — one command surface, two admiral kinds (player
  input vs RandomAdmiral). The squadron + order layer is admiral-agnostic; admirals only *produce*
  orders.

## Open Questions

### Resolved During Planning

These were surfaced by flow analysis of the command state machine and resolved from the locked
C1–C4 decisions (none are product blockers):

- **Per-verb completion + post-completion state** → A single table governs it (see High-Level
  Technical Design). Movement verbs (Advance-to-point, Reposition, Withdraw) complete when the
  **squadron anchor** reaches its target (within an arrival radius derived from the drift tolerance,
  not all-ships-on-station) and transition the squadron to **Idle** (hold-and-fire, awaiting orders).
  Hold has no completion (terminal until re-ordered). Withdraw's target is a fall-back point/direction
  (away from threat centroid by a fixed distance), then Idle. **Nothing auto-commits.**
- **Held → committed trigger** → only the explicit **Engage/Commit** act (Key Decision above).
- **What runs when held/idle vs committed** → Held/Idle: fire-control only (R10 autonomous targeting +
  R7 focus-fire if set), plus cluster station-keeping; no target-relative movement. Repositioning:
  fire-control + cluster movement toward the anchor target. Committed: fire-control + R6
  target-relative movement (orbit/chase at effective/close).
- **Re-order carry-over** → Posture (R6) and focus-fire (R7) **persist** across a new movement order
  unless explicitly changed; re-issuing the same verb to a new point is a pure retarget (keeps
  committed flag, posture, focus). Withdraw clears the committed flag (un-commits). (See carry-over
  table in High-Level Technical Design.)
- **Focus-fire termination** → designated target destroyed → fall back to autonomous nearest-target
  (R10). Focus-fire on a *squadron* re-picks the nearest surviving member. A **held** squadron whose
  focus-fire target leaves range cannot chase (R12) → reverts to in-range autonomous targets.
- **Empty / wiped-out squadron** → when no Active *or* LiftFailed members remain, the squadron is
  **Eliminated**: removed from the selectable set and no longer rendered as a command entity. Selecting
  a squadron whose membership is changing under selection is tolerated (selection holds the squadron id;
  rendering reads live member state).
- **Member death mid-reposition** → recompute per-ship offsets so the squadron visibly re-tightens
  (better "coherent manoeuvre" legibility).
- **Gesture grammar** → contextual: tap own squadron = select; with a selection, tap empty space =
  **deselect** (squadron movement is the explicit Reposition verb, *not* tap-to-move — deliberate
  break from the Phase 1 single-ship behaviour); positional verbs are two-step (choose verb → tap
  point); posture is an immediate toggle; tap an enemy with own squadron selected + focus-fire mode =
  designate focus-fire. Full state machine in Unit 7.
- **Command-UI visual surface** → resolved in the **Command-UI Design (resolved)** section: a contextual
  command bar + per-state radar symbology (idle pulse ≠ held dim ring), selection bracket, awaiting-point
  ghost reticle, focus-fire toggle, and cancel path. Settled here because R17 makes legibility a
  requirement and the surface shapes Units 7 and 8.

### Deferred to Implementation

- Exact `BasicAI` method/field names after the control inversion lands.
- Final cluster-offset math constants (anchor derivation, per-class spacing, the single drift
  tolerance value) — tuned against the validated Phase 1 movement feel during execution.
- RandomAdmiral's exact interval ranges, aggression weights, and any guards beyond
  "don't-reorder-committed" (e.g. don't-withdraw-a-winning-squadron) — tuned in play.
- The dynamic-separation padding constant and the cruising-velocity fraction (R18) — tuned for the
  opening-orders window, respecting terminal velocity.
- Whether a **player tactical-pause** (design doc T4) is needed to hit 8–15 decisions in a 5-min
  real-time battle — **watch in play before building** (success-criteria research item).
- Whether **focus-fire (R7) is kept or cut** — the build-then-judge verb; decided at the checkpoint
  against its falsifiable bar (Unit 5 + R19).

## High-Level Technical Design

> *This illustrates the intended approach and is directional guidance for review, not implementation
> specification. The implementing agent should treat it as context, not code to reproduce.*

**Layering — the command stack drives existing per-ship autonomy:**

```mermaid
flowchart TD
  PlayerInput[InputController: selection + order issuance] -->|orders| SQ
  RandomAdmiral -->|orders| SQ
  SQ[Squadron runtime object\norder + posture + commit state\nanchor + heading + offsets] -->|per-ship destination + target + commit flag| BAI
  BAI[BasicAI - inverted: consumes order, gates move-to-engage on committed] --> Ship
  Ship -->|moveTo / setTarget| Nav[ShipNavigator + Turret]
  SQ -.->|live state read| Radar[RadarOverlay command layer]
```

**Squadron order / state — one sealed shape (directional):**

```
SquadronOrder (sealed):
  Idle                         // no order / just completed — hold-and-fire, prompts a decision
  Hold                         // explicit hold — hold-and-fire
  Advance(toPoint | toEnemy)   // cluster moves to anchor target; on arrival -> Idle
  Reposition(point)            // cluster moves to point; on arrival -> Idle
  Withdraw(direction)          // cluster falls back; un-commits; on arrival -> Idle
  Engage                       // explicit commit (no-arg); the committed flag is set as a
                               // consequence of processing Engage, never an input to it

EngagementPosture = MovementBehaviour{Orbit, Chase} x EngagementRange{Effective, Close}  // committed only
FocusFire = none | ship(id) | squadron(id)
```

**Per-verb completion + resulting state:**

| Verb | Completion predicate | Resulting state | Commit flag |
|---|---|---|---|
| Advance(point/enemy) | anchor within arrival radius of target | Idle (hold-and-fire) | unchanged |
| Reposition(point) | anchor within arrival radius of point | Idle | unchanged |
| Withdraw(dir) | anchor fell back fixed distance / out of all threat ranges | Idle | cleared |
| Hold | never (terminal until re-ordered) | Held | cleared |
| Engage/Commit | never (terminal until re-ordered/withdrawn) | Committed | set |

**Re-order carry-over (what survives a redirect, R13):**

| New order | Posture (R6) | Focus-fire (R7) | Commit flag |
|---|---|---|---|
| New movement verb | persist | persist | persist (unless Withdraw → clear) |
| Same verb, new point | persist | persist | persist |
| Posture toggle | changed | persist | persist |
| Focus-fire designate/clear | persist | changed | persist |
| Withdraw | persist | persist | **clear** |

**What runs per state (the commit seam, R12):**

| State | Fire-control (R10/R7) | Cluster movement | R6 target-relative move |
|---|---|---|---|
| Idle / Held | yes | station-keep only | no |
| Repositioning (Advance/Reposition/Withdraw) | yes | move to anchor | no |
| Committed (Engage) | yes | follow target | **yes (orbit/chase × effective/close)** |

## Command-UI Design (resolved)

> *Resolved in a design pass (the gesture grammar is in Open Questions; this is the visual surface
> and affordances R17 asks planning to settle). Directional for review — exact pixel forms, sizes, and
> animation curves are an implementation detail; the structure below is the decision.*

**Surface — a contextual command bar.** When a squadron is selected, a fixed **command bar** appears
along the bottom screen edge (clear of the existing bottom-right `DisplayLayersControl`). It is the one
surface for the whole vocabulary on both platforms. The radar plot is never occluded by command
chrome — only this bar and lightweight on-plot symbology carry commands. Rejected: radial menu on the
selected squadron (occludes the tactical read at the moment you make it) and per-verb buttons floating
on the plot (clutter, poor touch targets).

*Layout contract:* the bar occupies the bottom edge minus a fixed right margin reserved for
`DisplayLayersControl`; if that margin can't hold both at finger-sized targets on a narrow (phone)
width, the layers control relocates (e.g. to top-right) while the bar is active — they never overlap.
The bar's control set (state readout, 4 movement verbs, Engage, 2 posture toggles, focus-fire) must
fit at touch-target size or wrap to two rows on narrow widths; no horizontal scrolling.

The bar contains, for the selected squadron:
- **Identity + state**: squadron name/role and its current state (Idle / Held / Repositioning /
  Committed) — mirrors the on-plot symbology so the bar and plot agree.
- **Movement verbs** (large buttons): Advance, Reposition, Withdraw, Hold. Positional verbs (Advance/
  Reposition) arm awaiting-point mode; Hold/Withdraw issue immediately.
- **Engage/Commit**: an explicit button (the load-bearing act). Enabled when not committed; **disabled
  (greyed) while committed** — un-commit is via Withdraw, not a second Engage tap (keeps Withdraw the
  single un-commit path; consistent with the transition tables).
- **Posture**: two segmented toggles — Movement `[Orbit | Chase]` and Range `[Effective | Close]` —
  both immediate (single tap), always visible while selected (they set the *standing* posture the
  squadron uses on commit, so they can be pre-set). Rendered **dim while not committed** (showing the
  standing pre-set) and at **full intensity while committed** (actively executing) so the player can
  tell a pre-set from a live posture.
- **Focus-fire**: a toggle that arms focus-fire mode (then tap an enemy to designate); shows the
  current designation; tapping it again clears.

**On-plot symbology — per state** (drawn via `RadarProjection.worldToScreen`, `BattleTheme` tokens,
constant screen size; a squadron marker at the anchor, distinct from per-ship icons):
- **Idle (awaiting orders):** a **static, distinct ring** — hollow / brighter accent, visibly different
  from Held's solid dim ring — the persistent "needs direction" state (satisfies R17 idle≠hold with no
  animation). **Plus an *event* pulse**: a brief one-shot pulse fires only when a squadron *transitions
  into Idle by completing an order* (the actionable "I just freed up, redirect me" moment). The pulse is
  **not** a persistent per-idle-squadron nag and is **suppressed for squadrons that start Idle at battle
  open** — otherwise the whole plot pulses at the opening (when the player has the most to read) and the
  cue degrades to noise / manufactures cadence. (Resolves the multi-squadron-pulse and
  cadence-inflation concerns; keeps the time-varying element minimal.)
- **Held (explicit hold):** a **solid, dim, static ring** (+ a small hold tick) — calm, "parked on
  purpose"; unmistakably different from Idle's hollow ring (R17 idle≠hold).
- **Repositioning:** an **intent vector** — a dashed line + arrowhead from the anchor to the
  destination, with the squadron ring shown travelling; fades on arrival.
- **Committed:** a **bold/filled ring** + a **posture glyph** (Orbit = circular-arrow; Chase = forward
  chevron; range shown as a small `E`/`C` tag or ring-radius tint). A **lock-line is drawn only when
  focus-fire is explicitly set** (to the designated target); without focus-fire the bold ring + posture
  glyph alone represent the committed state — autonomous engagement is not a single-target lock.
- **Eliminated:** no command symbology (only the Phase 1 dying/destroyed ship markers remain).

**Selection indicator:** the selected squadron gets a distinct **selection bracket** (corner brackets
/ heavier double-ring), drawn in **screen space at constant size** (like the other symbology, so it
stays visible at any zoom), in a neutral accent (not faction cyan/red), so selected reads instantly
against unselected-but-active. One squadron selected at a time.

**Awaiting-point feedback:** while a positional verb is armed, show a **ghost destination reticle** at
the cursor/finger, the armed verb highlighted in the bar, and a mode label ("Tap a destination —
Reposition"). Desktop: ghost follows the mouse; touch: follows last touch, confirms on tap. A live
preview intent-vector (anchor→cursor) is **optional polish, deferred** — the reticle + the post-tap
Repositioning intent vector (above) cover the read for the gate.

**Focus-fire entry:** the bar's Focus-fire toggle arms the mode (label "Tap an enemy to focus"); the
next enemy tap designates and the enemy gets a focus highlight. When the target dies the squadron
**silently reverts** to autonomous fire — that is acceptable to ship for the gate; an explicit
lost-target acknowledgement (a ~1.5 s timed flash on the focus-fire toggle + lock-line fade, no new
event-plumbing) is **optional and only worth building if R7 survives the checkpoint** (per the
focus-fire-off baseline judgement in Unit 10).

**Cancel path:** the cancel gesture is **re-tapping the armed verb, a bar Cancel affordance, or Esc**
(desktop) — *not* an empty-space tap. In **awaiting-point**, an empty-space tap is the destination
(open space is the normal place you reposition to), so it issues the order; if the tapped point is an
invalid destination (out-of-bounds / terrain), it cancels back to selected-idle without issuing (the
reticle may tint to signal invalidity where feasible). In **focus-fire-arm**, tapping empty space or a
friendly = cancel (there is no "destination" to place). In **selected-idle**, an empty-space tap =
deselect. The current mode disambiguates the identical gesture.

**Touch-feasibility:** every control is a fixed, finger-sized target in the bar or a coarse plot tap;
no hover-only or precision-drag affordance is required (R15/R16).

## Implementation Units

Five phases. Phase A is the data + state foundation; Phase B is the load-bearing AI control
inversion and execution; C is the opponent; D is the command surface; E is starts + the checkpoint
harness. Dependency order: A → B → (C ‖ D) → E. D depends on A (for the squadron state to render and
command) but not on B; C depends on A + B (it issues orders that the inverted AI executes).

```mermaid
flowchart LR
  U1[U1 Squadron model + order types] --> U2[U2 Scenario grouping]
  U1 --> U3[U3 BasicAI control inversion]
  U2 --> U3
  U3 --> U4[U4 Squadron tick + cluster-and-move]
  U4 --> U5[U5 Target seam + focus-fire + drift]
  U4 --> U6[U6 RandomAdmiral]
  U1 --> U7[U7 Command input]
  U1 --> U8[U8 Radar command layer]
  U2 --> U9[U9 Smoother battle starts]
  U4 --> U10[U10 Playtest scenario + checkpoint doc]
  U7 --> U10
  U8 --> U10
  U6 --> U10
```

---

### Phase A — Foundation: model & data

- [x] **Unit 1: Squadron runtime model + order/posture/state types**

**Goal:** Introduce the squadron as the unit of command and the sealed order/posture/commit state it
carries — the vocabulary every other unit consumes.

**Requirements:** R1, R2, R5, R6, R7, R12.

**Dependencies:** None.

**Files:**
- Create: `features/game/impl/src/commonMain/kotlin/.../squadron/SquadronOrder.kt` — the **runtime**
  `SquadronOrder` sealed type, `MovementBehaviour`, `EngagementRange`, `FocusFire`. These are pure
  runtime simulation state with no cross-module consumer, so they live in `impl`, not the data API
  (CLAUDE.md: "new behavior goes in `impl`; expose only required contracts in `api`"). Only the
  squadron *data identity* (id + role/class + member refs) is scenario data and belongs in game-core
  api — see Unit 2.
- Create: `features/game/impl/src/commonMain/kotlin/.../squadron/Squadron.kt` — runtime squadron
  object owning member ships, derived anchor + heading, per-ship offsets, current `SquadronOrder`,
  posture, focus-fire, and commit/lifecycle state (Idle/Held/Repositioning/Committed/Eliminated).
- Test: `features/game/impl/src/jvmTest/kotlin/.../squadron/SquadronStateTests.kt`
- Test: `features/game/impl/src/jvmTest/kotlin/.../squadron/SquadronOrderTransitionTests.kt` for the
  state-transition table (with the order types in `impl`, the test hosts there too — not in `composeApp`).

**Approach:**
- Model order + commit state as **one sealed type** consumed via exhaustive `when` (learnings
  Pattern A) — not parallel booleans. Encode the per-verb completion + resulting-state table and the
  carry-over table from the High-Level Technical Design.
- The runtime `Squadron` derives anchor/heading from **Active members only** (exclude `LiftFailed`,
  `Destroyed`); exposes a canonical state record for rendering: `{state, verb, posture, focusTarget?,
  survivingMemberCount}` (R17).
- Idle and Held share hold-and-fire behaviour but are distinct states (Key Decision).
- Eliminated when no Active *or* LiftFailed members remain.

**Patterns to follow:** Sealed-state hook + `when` (`docs/solutions/.../plan-deepening-patterns-2026-04-17.md`,
Pattern A); `ShipLifecycle` sealed shape in `actors/Ship.kt`.

**Test scenarios:**
- Happy path: a new squadron with N active members starts **Idle**; anchor is the centroid of active members.
- Happy path: issuing Reposition → state Repositioning; reaching arrival radius → transitions to Idle.
- Happy path: Engage → Committed (commit flag set); Withdraw clears the commit flag and → Repositioning then Idle.
- Edge case: a `LiftFailed` member is excluded from anchor/heading/member-count; a Destroyed member likewise.
- Edge case: last active member destroyed → squadron Eliminated; canonical state record reflects 0 survivors.
- Edge case: re-order carry-over — issuing a new movement verb preserves posture + focus-fire; same-verb-new-point is a pure retarget; Withdraw clears commit.
- Error path: issuing an order to an Eliminated squadron is a no-op (does not resurrect / does not throw).

**Verification:** All transition-table and carry-over-table rows are covered by passing tests; the
canonical state record is derivable from the runtime squadron at any time without selection.

---

- [x] **Unit 2: Scenario squadron grouping (data + spawn)**

**Goal:** Hand-author squadron composition in scenario data and build runtime squadrons at spawn,
for both sides, from one model.

**Requirements:** R1, R2, R3, R4.

**Dependencies:** Unit 1.

**Files:**
- Modify: `components/game-core/api/src/commonMain/kotlin/.../scenarios/Scenario.kt` — add a
  **`squadronId` (+ role) field directly on `SpawnSlotConfig`**: each slot declares which squadron it
  belongs to. `SpawnSlotConfig` has **no stable id today** (only the scenario-builder's transient
  `SlotEntry.id` exists and is dropped by `toSpawnSlotConfig()`), so declaring the squadron on the slot
  is the minimal way to bind membership without index/name references. Bump `CURRENT_VERSION`.
- Modify: `features/game/impl/src/commonMain/kotlin/.../GameStateManager.kt` — in the spawn path
  (`startScene(slots: List<SpawnSlotConfig>)`), group spawned ships into runtime `Squadron`s by
  `squadronId`; assign each squadron to an admiral side.
- Test: `components/game-core/impl/src/jvmTest/kotlin/.../ScenarioSquadronParseTests.kt`
- Test: `features/game/impl/src/jvmTest/kotlin/.../SquadronSpawnTests.kt`

**Approach:**
- Reference membership by the **`squadronId` on each slot**, never slot index/name (learnings).
- **Spawn-path reality:** the path Phase 2 actually uses is `GameStateManager.startScene(slots)`, fed by
  the hand-authored `DemoScenarioPreset.SLOTS` (pure Kotlin) — *not* JSON. The `formatVersion` bump +
  "reject legacy at load" guard protects the JSON `Scenario` path (`:features:scenario-builder`'s
  `FileScenarioRepository`) for when authored scenarios gain squadrons; the hand-authored preset gets
  its grouping directly. Make sure squadron grouping reaches **both** paths (preset and JSON), not just
  the serialized one.
- Spawn loop stays a **Result-loop**: a bad slot degrades to a skipped ship, never crashes the scene;
  squadrons form from successfully-spawned members (learnings Pattern B).
- Keep grouping minimal — `squadronId` + role + members; no speculative command fields in data (orders
  are runtime, not authored).

**Patterns to follow:** `slot-system-authoring-patterns-2026-05-09.md` (stable IDs, reject legacy,
minimal schema); existing `DemoScenarioPreset.SLOTS` authoring; Result-loop spawn (Pattern B).

**Test scenarios:**
- Happy path: a scenario with two squadrons per side parses; runtime squadrons contain the right members keyed by id.
- Happy path: both sides draw squadrons from the same model (player side + enemy side both populated).
- Edge case: a slot referencing an unknown squadron id is rejected/skipped (degrades, does not crash).
- Edge case: an empty squadron (all member slots failed to spawn) does not produce a live command squadron.
- Error path: a legacy `formatVersion` scenario is rejected at load with a clear failure, not silently mis-parsed.

**Verification:** A hand-authored multi-squadron scenario loads on both Android and Desktop; runtime
squadrons reflect the authored grouping; legacy scenarios are rejected.

---

### Phase B — Execution: AI control inversion

- [x] **Unit 3: `BasicAI` control inversion — the commit seam**

**Goal:** Invert `BasicAI` from self-deciding move-and-engage to **consuming** an externally-set
squadron order, gating its move-to-engage on the **committed** state. This is the one change Phase 2
must get exactly right (R12).

**Requirements:** R12, R10.

**Dependencies:** Unit 1, Unit 2.

**Files:**
- Modify: `features/game/impl/src/commonMain/kotlin/.../ai/BasicAI.kt` — accept an externally-set
  order/commit/posture (set by the squadron tick); branch via exhaustive `when`: committed → existing
  orbit-and-engage move; held/idle/repositioning → fire-control only (target selection + `setTarget`),
  no move-to-engage. Movement destinations during repositioning come from the squadron tick (Unit 4),
  not from `BasicAI`'s own target read.
- Test: `features/game/impl/src/jvmTest/kotlin/.../ai/BasicAIControlInversionTests.kt`

**Approach:**
- Preserve the validated Phase 1 movement/firing feel: the **committed** branch reuses the current
  `calculateEngagementPosition` / `ORBIT_RANGE_FRACTION` orbit behaviour unchanged. The inversion is
  *control* (who decides), not the numeric movement model.
- Fire-control (re-target on `retargetIntervalMs`, `setTarget`) runs in **all** non-eliminated states;
  only the `moveTo`-to-engage call is gated on committed.
- A held squadron must never call `moveTo` toward a target on its own — the explicit gate that keeps
  *commit* a player act.

**Execution note:** **Characterization-first.** Before inverting, add characterization tests pinning
the current committed-equivalent orbit-and-engage behaviour (target selection cadence, orbit position,
fire-in-range) so the refactor provably preserves the Phase 1 feel. Validate across Android + Desktop
(high-risk simulation/render-loop change per CLAUDE.md).

**Patterns to follow:** Sealed-state + exhaustive `when` (Pattern A); existing `BasicAI.update`
orbit math (preserve for the committed branch); `physics-tuning-patterns` (no velocity-chasing).

**Test scenarios:**
- Characterization (single-ship): a committed ship reproduces the pre-refactor orbit-and-engage position and fire cadence (golden behaviour).
- Characterization (squadron-level): a committed *full squadron* with cluster cohesion neutralised (drift tolerance ∞ / single-member) reproduces the Phase 1 emergent engagement geometry within tolerance — so "feel preserved" is judged at the fleet level, not just one isolated ship. Per-ship orbit equivalence does not by itself prove the multi-ship feel the Phase 1 checkpoint actually validated.
- Happy path: a held ship with a valid in-range target fires (`setTarget` non-null) but never issues a move-to-engage `moveTo`.
- Happy path: committing a held squadron starts move-to-engage on the next tick.
- Edge case: held ship with no in-range target holds station and fires at nothing (`setTarget` null), no movement.
- Edge case: `BasicAI`'s internal mutable state (`retargetTimerMs`, `currentTarget`) behaves sanely across held↔committed transitions — committing does not wait a full retarget interval to acquire, and un-committing does not strand a stale target.
- Edge case: a `LiftFailed` ship runs neither fire-control nor movement (disabled per lifecycle).
- Integration: order set on the squadron (Unit 1) propagates to member `BasicAI` and changes whether `moveTo`-to-engage is called — proves the seam end to end, not just per-AI state.
- Error path: order/posture unset (defensive) defaults to hold-and-fire, never auto-commits.

**Verification:** Committed ships behave identically to Phase 1 at **both** the single-ship and
squadron-emergent level; held ships fire but never close; the commit transition is the only thing
that starts engagement movement; both platforms validated.

---

- [x] **Unit 4: Squadron tick — order translation + cluster-and-move station keeping**

**Goal:** Translate a squadron order into per-ship destinations/targets each tick, with cluster-and-move
station keeping so a reposition reads as one coherent manoeuvre (R8), bounded by a hardcoded drift
tolerance (R9).

**Requirements:** R5, R6, R8, R9, R12.

**Dependencies:** Unit 3.

**Files:**
- Modify/Create: `features/game/impl/src/commonMain/kotlin/.../squadron/Squadron.kt` (or a
  `SquadronController`) — per-tick: derive anchor + heading, assign per-ship offsets, push each member
  its destination (during repositioning) and its order/commit/posture (always), apply drift tolerance.
- Modify: `features/game/impl/src/commonMain/kotlin/.../GameStateManager.kt` — tick squadrons in the
  sim loop. **Intra-frame ordering must be guaranteed:** Kubriko's `ActorManager` does not promise
  update order between the squadron-tick `Dynamic` and each member's `Ship.update`/`BasicAI`, so a
  naively-registered tick can leave a member acting on a one-frame-stale order/commit flag — fatal for
  the commit seam (a stale flag starts or suppresses move-to-engage at the wrong instant). Resolve with
  a **manager/`Unique`-level squadron tick that writes each member's order/destination in a step
  guaranteed to run before the per-ship `Ship.update`/`BasicAI` pass** — *not* by having the squadron
  "own and tick" its members (ships are independent `Dynamic` actors in the `actorManager` graph that
  `RadarOverlay` and collision child actors scan; removing them or double-ticking breaks rendering and
  collision). Kubriko has no documented per-frame ordering between `Dynamic`s, so the concrete primitive
  (a manager-level pre-update tick vs. writing next-frame-buffered state the ships read) is an execution
  choice to pin — but ships stay in the actor graph either way.
- Test: `features/game/impl/src/jvmTest/kotlin/.../squadron/ClusterAndMoveTests.kt`

**Approach:**
- **Cluster-and-move:** each member targets `anchor + heading-rotated offset`; reuse `ship.moveTo` and
  the closed-form navigator arrival/braking — **no velocity-chasing loop** (learnings).
- **Re-push destinations per-frame while repositioning:** `ShipNavigator.navigate` returns `null` and
  clears the destination on arrival (within `ARRIVAL_THRESHOLD`/`ARRIVAL_SPEED`). With `BasicAI` no
  longer re-issuing every frame for the non-committed branches, the squadron tick must re-push each
  member's destination each frame until the squadron-level arrival predicate holds, or a member will
  silently strand at its last arrival point.
- A **single hardcoded drift tolerance** governs how far engagement may pull a ship off station before
  the squadron re-anchors / re-tightens; the per-squadron discipline dial is Phase 3.
- Anchor/offset math runs over **Active members only**; recompute offsets when membership changes so
  the cluster re-tightens (resolved gap).
- Posture (R6) is passed through to each member's `BasicAI` for the committed branch; it does not move
  ships itself.

**Execution note:** Tune cluster spacing and drift tolerance against the validated Phase 1 movement
feel during execution (deferred constants).

**Patterns to follow:** `physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md` (closed-form
primitives, allocation-free per-frame, deterministic cross-platform); existing `ShipNavigator` arrival.

**Test scenarios:**
- Happy path: a 3-ship squadron given Reposition moves as a cluster; each member's destination is `anchor + its offset`; anchor reaches the point → Idle.
- Happy path: heading rotates the offset frame so the cluster faces its travel/threat direction.
- Edge case: a member pulled off-station beyond the drift tolerance is steered back toward its offset.
- Edge case: member destroyed mid-move → offsets recomputed; squadron visibly re-tightens (no permanent gap).
- Edge case: a 1-ship squadron repositions to the point directly (degenerate cluster).
- Integration: a committed squadron with Orbit/Effective posture orbits the target while staying a cluster (posture + cluster compose).
- Performance/determinism: tick allocates no per-frame garbage and produces identical results on JVM (Android parity validated manually).

**Verification:** A reposition reads as a coherent squadron manoeuvre on both platforms; ships hold a
rough cluster within tolerance; no per-frame allocation regressions.

---

- [x] **Unit 5: Target-filter seam, focus-fire, and self-preservation drift**

**Goal:** Add the squadron-scoped target seam (absent today), wire focus-fire (R7, build-then-judge),
and add the cheap damaged-ship drift (R11).

**Requirements:** R7, R10, R11.

**Dependencies:** Unit 4.

**Files:**
- Modify: `features/game/impl/src/commonMain/kotlin/.../actors/Ship.kt` — introduce a target-filter
  seam so selection can be constrained (today `targetProvider` returns the whole opposing team and
  picks globally nearest).
- Modify: `features/game/impl/src/commonMain/kotlin/.../ai/BasicAI.kt` — apply the focus-fire
  constraint within target selection; fall back to autonomous nearest on termination.
- Modify: `features/game/impl/src/commonMain/kotlin/.../squadron/Squadron.kt` — self-preservation:
  bias a damaged member's offset toward the *disengaged* side of the formation axis (R11).
- Test: `features/game/impl/src/jvmTest/kotlin/.../ai/FocusFireTargetingTests.kt`
- Test: `features/game/impl/src/jvmTest/kotlin/.../squadron/SelfPreservationDriftTests.kt`

**Approach:**
- **Target-filter seam:** `Ship.targetProvider` is bound once at `createShip` as a closure over the
  whole opposing team and is awkward to re-point. Rather than re-bind it, add a **mutable per-ship
  target-filter field** (settable by the squadron tick, default = identity) that `BasicAI` applies on
  top of `targetProvider()` before picking nearest; default = whole team (R10 preserved). Focus-fire
  sets the filter to a ship/squadron; on target death the filter clears → autonomous nearest. Focus-fire
  on a *squadron* re-picks the nearest surviving member each retarget tick. A held squadron whose
  focus-fire target leaves range cannot chase → reverts to in-range autonomous (resolved gap).
- **Self-preservation drift** is a cheap offset bias (toward the disengaged formation side) for a
  damaged member — ~90% of the "shielded by squadmates" read; genuine cover-geometry deferred.
- R7 is instrumented for the **keep/cut judgement** (R19): make it observable whether focus-fire
  measurably redirects target priority vs autonomous selection.

**Patterns to follow:** existing `findNearestValidTarget` selection; `isValidTarget()` / lifecycle gating.

**Test scenarios:**
- Happy path: focus-fire on an enemy ship redirects all squadron members' `setTarget` to it (when in range).
- Happy path: focus-fire on an enemy squadron picks the nearest surviving member; re-picks when that member dies.
- Edge case: focus-fire target destroyed → members fall back to autonomous nearest (R10).
- Edge case: held squadron's focus-fire target leaves range → no chase; members target nearest in-range or hold fire.
- Edge case: damaged member's offset biases toward the disengaged side; an undamaged member's offset is unchanged.
- Integration: focus-fire set on the squadron object (Unit 1) flows through the target seam to actual turret targets — proves the seam, not just AI state.
- Error path: focus-fire designating a friendly or already-dead target is rejected/no-op.

**Verification:** Focus-fire observably redirects targeting in a way autonomous selection would not
(the data the keep/cut bar needs); damaged ships visibly slip toward safety; R10 default behaviour
intact when no focus-fire is set.

---

### Phase C — Opponent

- [x] **Unit 6: RandomAdmiral**

**Goal:** Drive the enemy side with an aggression-weighted random order stream that manufactures
readable forward pressure (R14), so the player has developing situations to react to.

**Requirements:** R14, R4.

**Dependencies:** Unit 4 (orders must execute), Unit 1 (vocabulary).

**Files:**
- Create: `features/game/impl/src/commonMain/kotlin/.../squadron/RandomAdmiral.kt` — a `Dynamic` that,
  per enemy squadron, issues orders from the R5–R7 vocabulary at randomised intervals, weighted toward
  forward/closing behaviour, with the "don't reorder a squadron once committed" guard.
- Modify: `features/game/impl/src/commonMain/kotlin/.../GameStateManager.kt` — register the
  RandomAdmiral over the enemy-side squadrons.
- Test: `features/game/impl/src/jvmTest/kotlin/.../squadron/RandomAdmiralTests.kt`

**Approach:**
- **Aggression-weighted distribution:** skew toward advance / reposition-forward / Commit / Chase /
  Close over hold/withdraw, so contact and forward pressure keep coming (not intent modelling — there
  is no plan to read; the forward momentum is what makes situations punishable).
- **Guard:** do not re-order a committed squadron until its manoeuvre completes (asymmetric with the
  player's free re-order, R13). Optional extra guards (e.g. don't-withdraw-a-winning-squadron) tuned in
  play (deferred).
- Determinism: seed the randomness (no `Math.random()` per Kubriko constraints / for reproducible tests).

**Patterns to follow:** existing AI/`Dynamic` update cadence; squadron order API from Unit 1.

**Test scenarios:**
- Happy path: over a fixed seed + interval, the admiral issues orders to each enemy squadron at randomised intervals within the configured range.
- Happy path: the order distribution is measurably skewed toward forward/closing verbs (assert on counts over a seeded run).
- Edge case: a committed squadron is not re-ordered until its manoeuvre completes (guard holds).
- Edge case: an Eliminated enemy squadron receives no orders.
- Determinism: same seed → same order stream (reproducible).

**Verification:** The enemy continually generates contact and forward pressure; committed enemy
manoeuvres complete rather than thrash; runs are reproducible under a fixed seed.

---

### Phase D — Command surface

- [x] **Unit 7: Command input — squadron selection + order issuance**

**Goal:** Replace the Phase 1 single-ship tap-to-move with a squadron command grammar: select a
squadron, issue any R5–R7 order, set posture, designate focus-fire — coarse tap/click carrying the
full vocabulary, touch-feasible, with free re-order at any time (R13).

**Requirements:** R13, R15, R16, R5, R6, R7.

**Dependencies:** Unit 1.

**Files:**
- Create: `features/game/impl/src/commonMain/kotlin/.../managers/SquadronCommandManager.kt` (or fold
  into `GameStateManager`) — **owns** squadron selection (by `squadronId`) and the verb/mode state
  machine (selected-idle → verb chosen → awaiting-point → issued), exposed as a `StateFlow<CommandUiState>`.
  This is the MVI seam: selection/command state must NOT live as plain fields on the `InputController`
  actor (it is unreachable from the VM/Compose side and has no flow). Follow the `showRangeRings`
  precedent in `GameStateManager`/`GameVM`.
- Modify: `features/game/impl/src/commonMain/kotlin/.../ui/GameVM.kt` — combine the command flow into
  `GameState`; add `GameIntent`s (`SelectSquadron`, `IssueVerb`, `ArmPositionalVerb`, `TogglePosture`,
  `DesignateFocusFire`, `Cancel`) routed via `accept` → manager (mirrors `setRangeRingsVisible`).
- Modify: `features/game/impl/src/commonMain/kotlin/.../input/InputController.kt` — **forward plot taps
  only** to the command manager (armed-mode destination/enemy taps, squadron-hit selection); **preserve**
  pan (`onPointerDrag`), zoom (`onPointerZoom`), and the spectator gate (`isSelectableSlot`/`registerShip`
  — when no player squadrons are commandable, taps issue no orders). The selectable set is now the
  player-side squadron ids, derived from the registered ships' squadrons.
- Create: the **contextual command bar** composable (per Command-UI Design) — reads `GameState`,
  dispatches `GameIntent`s; **must not install `Modifier.pointerInput`** on a full-size sibling (the
  `DebugOverlay` precedent: doing so silently kills `KubrikoViewport` pan/zoom). Sibling to
  `DisplayLayersControl`.
- Modify: `components/design/src/commonMain/composeResources/values/strings.xml` + `LFRes.kt` — all
  user-visible command labels (verb names, posture toggles, mode prompts like "Tap a destination").
- Test: `features/game/impl/src/jvmTest/kotlin/.../managers/SquadronCommandStateTests.kt`

**Approach:**
- **Gesture grammar (mode-disambiguated):** tap own squadron = select; in **selected-idle**, tap empty
  space = **deselect** (squadron move is the explicit Reposition verb — deliberate break from Phase 1
  tap-to-move); positional verbs (Advance/Reposition/Withdraw) are two-step (choose verb → enters
  **awaiting-point** → tap point issues); in **awaiting-point** a tap on empty space is the *destination*
  (the mode disambiguates the identical gesture from deselect); posture (Orbit/Chase, Effective/Close)
  is an immediate toggle; Commit/Engage is an explicit act; tap an enemy in focus-fire mode = designate.
- **Cancel path:** awaiting-point must be abortable back to selected-idle without issuing an order
  (mis-tap / changed mind) — define an explicit cancel gesture (e.g. re-tapping the chosen verb, or a
  cancel affordance), especially for touch.
- **No player commit-lock (R13):** any order can be re-issued/redirected mid-manoeuvre; the state
  machine never blocks on in-flight manoeuvres.
- The same coarse interface carries the full vocabulary (no desktop-only command set, R15/R16);
  desktop is first-pass test, gestures must stay touch-feasible.

**Command-UI surface:** implement the **Command-UI Design (resolved)** section — the contextual command
bar, posture segmented toggles, focus-fire toggle, awaiting-point ghost reticle + mode label, and the
cancel path. Build the bar's behaviour off `CommandInputState`; keep all labels in string resources.

**Patterns to follow:** existing `InputController` tap detection (`<20px`, `<300ms`), `toSceneOffset`,
selection state; string-resource pattern (`LandingScreen.kt`, `LFRes.String`).

**Test scenarios:**
- Happy path: tap a friendly squadron → selected; choose Reposition → tap point → squadron gets a Reposition order to that point.
- Happy path: posture toggle while selected updates the squadron posture without changing its movement order.
- Happy path: Commit/Engage on a held squadron sets it committed.
- Edge case: in selected-idle, tap empty space → deselect (no order); in awaiting-point, tap empty space → issue the positional order to that point (empty space is the normal destination); cancel is via re-tapping the armed verb / Cancel affordance / Esc, not via empty-space tap.
- Edge case: re-issue Reposition to a new point mid-manoeuvre → pure retarget (posture + focus-fire preserved).
- Edge case: posture toggled on a not-yet-committed squadron sets the standing posture used on the next Engage.
- Edge case: selecting a squadron that becomes Eliminated under selection → selection clears gracefully.
- Edge case: focus-fire mode + tap own/empty → cancel/no designation; + tap enemy → designate.
- Error path: issuing an order with no selection is a no-op.

**Verification:** A player can select any squadron and issue every R5–R7 order via coarse taps on
desktop; re-ordering mid-manoeuvre works with no commit-lock; the grammar is touch-feasible.

---

- [x] **Unit 8: Radar command layer — squadron/order legibility**

**Goal:** Render the command layer into the Phase 1 radar view: squadron selection, current order +
posture, movement intents, and the **idle-vs-hold** distinction — readable without selecting (R17).

**Requirements:** R17, R15, R16.

**Dependencies:** Unit 1 (canonical squadron state); Unit 5 for the focus-fire/self-preservation state
the layer also surfaces (the idle/hold/committed legibility core needs only Unit 1).

**Files:**
- Modify: `features/game/impl/src/commonMain/kotlin/.../render/radar/RadarOverlay.kt` — draw squadron
  grouping/selection, current order + posture, movement-intent vectors, and per-squadron state from the
  canonical state record (Unit 1).
- Modify: `features/game/impl/src/commonMain/kotlin/.../render/radar/DefaultBattleTheme.kt` — add
  command/order/selection symbology tokens (colours, strokes) in the existing `BattleTheme` language.
- Create (optional): `features/game/impl/src/commonMain/kotlin/.../render/radar/CommandSymbology.kt` —
  draw helpers for order/selection markers (mirroring `ShipIcons`).
- Test: `features/game/impl/src/jvmTest/kotlin/.../render/radar/CommandSymbologyTests.kt` (pure
  symbology mapping/derivation, not pixel rendering).

**Approach:**
- Reuse `RadarProjection.worldToScreen` and `BattleTheme` tokens; keep constant-screen-size symbology.
- **Idle ≠ Hold** rendered distinctly (Key Decision): idle/awaiting-orders must visually read as
  "needs direction" so unattended squadrons don't silently starve the decision cadence (R17). Squadron
  state derivable and rendered **without selection**.
- Show movement-intent (destination/heading) for repositioning/committed squadrons; show posture for
  committed; draw the committed lock-line only when focus-fire is set (per Command-UI Design). A
  lost-focus-target acknowledgement ships **silent for the gate** (optional polish if R7 survives).

**Symbology:** implement the per-state symbology, selection bracket, intent vector, and focus-target
treatments specified in the **Command-UI Design (resolved)** section — Idle (pulsing attention ring),
Held (solid dim ring), Repositioning (dashed intent vector), Committed (bold ring + posture glyph +
lock-line), Eliminated (none). The plot symbology must agree with the command bar's state readout.

**Patterns to follow:** `RadarOverlay.drawToViewport`, `ShipIcons`, `TrailTracker`,
`DefaultBattleTheme` token structure; recent "radar legibility pass" markers/blips/icons work.

**Test scenarios:**
- Happy path: each canonical squadron state (Idle/Held/Repositioning/Committed) maps to a distinct symbology spec; Idle and Held are distinguishable.
- Happy path: a selected squadron renders a distinct selection treatment vs unselected.
- Edge case: an Eliminated squadron renders no command symbology.
- Edge case: a squadron with mixed Active/LiftFailed members renders state from Active members only.
- Integration: a state change on the squadron object (Unit 1) is reflected in the derived symbology spec — proves the read-without-selection requirement.
- Test expectation: pixel-level draw output is verified manually on Android + Desktop (symbology *derivation* is unit-tested; rendering is visual).

**Verification:** On both platforms a viewer can tell each squadron's order/state — especially
idle-vs-hold — without selecting it; selection and movement intents are legible in the plot language.

---

### Phase E — Battle start & checkpoint harness

- [x] **Unit 9: Smoother battle starts**

**Goal:** Start fleets at a dynamic separation (longest weapon range + padding) with a non-zero
cruising velocity, giving the player room and time to issue opening orders (R18).

**Requirements:** R18.

**Dependencies:** Unit 2.

**Files:**
- Modify: `features/game/impl/src/commonMain/kotlin/.../GameStateManager.kt` — compute dynamic
  separation and cruising velocity **at spawn from the fleet composition**, and pass `initialVelocity`
  to `createShip` (currently defaults to `SceneOffset.Zero`). **No `SpawnSlotConfig` schema field and no
  extra `formatVersion` bump:** R18 is a *dynamic* value derived from fleet data, with exactly one
  consumer (`GameStateManager`) and no authoring story for per-slot velocities — storing it in
  serialized scenario data would be speculative scope. Keep it computed in the spawn path only.
- Test: `features/game/impl/src/jvmTest/kotlin/.../BattleStartSeparationTests.kt`

**Approach:**
- Dynamic separation = f(max `maxTurretEffectiveRangeM` across the fleet, padding); cruising velocity =
  fraction of the slowest ship's max speed, **respecting terminal velocity** (velocity above terminal
  just decays — learnings); so the fleet is closing at a believable cruise, not from a dead stop.
- This is a new spawn-path seam, not a data-model change (`createShip` does not pass velocity today;
  velocity is computed, not authored).
- **Opening-window vs hold-and-fire:** the separation must leave room to issue opening orders, but it
  interacts with held-squadron fire (a held squadron beyond all weapon ranges has *nothing to fire at* —
  hold-and-fire is empty in the opening window). Tune padding so the opening read is meaningfully
  pre-contact yet contact is reached promptly once squadrons advance/commit; confirm whether at least
  the longest-range squadron can return fire near contact rather than only after commit.

**Patterns to follow:** `physics-tuning-patterns` (terminal velocity / `RHO` in `ShipStatsCore.kt`);
existing `createShip` spawn path; Result-loop spawn.

**Test scenarios:**
- Happy path: separation scales with the longest weapon range + padding (longer-range fleet → larger gap).
- Happy path: ships spawn with the computed cruising velocity (non-zero), not at rest.
- Edge case: a cruising velocity above terminal is clamped/decays to terminal (does not produce a runaway start).
- Edge case: a single-class fleet (uniform range) still computes a sane separation.
- Verification: the opening window gives time to issue orders before contact (validated in play, R18).

**Verification:** Battles open with the fleets cruising toward each other at a believable separation;
the "dead-stop at awkward range" feel from the Phase 1 checkpoint is gone; both platforms validated.

---

- [x] **Unit 10: Phase 2 playable scenario + checkpoint playtest doc** *(Complete — checkpoint played
  2026-06-21; verdict **INCONCLUSIVE on agency** in `docs/playtest-notes/2026-06-17-command-phase2-checkpoint.md`,
  folded into `docs/game_design.md` §9. Phase 2 closed.)*

**Goal:** Author the hand-authored squadron skirmish that exercises the command loop end-to-end, and
create the checkpoint playtest-notes document with the R19 cause-attribution structure.

**Requirements:** R19, R3, success criteria.

**Dependencies:** Units 4, 6, 7, 8 (the full loop must run).

**Files:**
- Create/Modify: scenario data — a hand-authored Phase 2 squadron skirmish (player side vs
  RandomAdmiral side), class-coherent squadrons (R2), under
  `components/game-core/api/src/commonMain/composeResources/files/` and/or the scenario preset in
  `features/game/impl/.../GameStateManager.kt` (alongside `DemoScenarioPreset`).
- Create: `docs/playtest-notes/2026-MM-DD-command-phase2-checkpoint.md` — verdict against the phase
  question with cause-attribution across the five R19 confounds plus the three design-introduced
  attribution traps (below); INCONCLUSIVE where a confound's lever was infeasible.
- Test: covered by Units 1–9 tests; this unit is content + the checkpoint artifact.

**Approach:**
- The scenario is the **feel harness**: enough squadrons per side to produce the 8–15-decision cadence
  over ~5 minutes, class-coherent, both sides from one model (one player-commanded, one RandomAdmiral).
  It must **script a reliable overextension where withdraw/refuse-a-flank is the winning read** — author
  it into the setup (e.g. an enemy squadron positioned/ordered to over-commit), *not* left to emergent
  RandomAdmiral behaviour under a seed (which may never bait), so the hold/withdraw half of the C1
  vocabulary is actually exercised.
- **Ablation levers (so cause is isolated, not just narrated), kept feel-gate-sized.** A single
  hand-authored playtest cannot separate the confounds by introspection — the v1 lesson. Wire cheap
  toggles so one confound can be varied while others are held: (a) a **coarse durability scalar** — the
  *same R19-sanctioned coarse-TTK numeric multiplier on existing ship stats*, reused as an ablation, **not
  new damage-model code** and not the deferred Phase-3 survivability stat; it doubles as a **timing-window
  generator** (raise TTK to confirm the harness *can* exhibit timing sensitivity at all, then read
  whether timing matters at baseline); (b) a **RandomAdmiral mode toggle** (pure-random vs
  aggression-weighted, rides the Unit 6 seam) to isolate opponent legibility; (c) a **focus-fire-OFF
  baseline run** (just don't call R7) so the agency read is observed without R7's competing-agency
  confound — judge R7 keep/cut only after the focus-fire-off verdict. **Bound the run set:** a baseline
  run plus one varied dimension at a time, expanded *reactively* only when the baseline is ambiguous —
  this stays a feel-gate, not a full factorial study. If a lever is genuinely infeasible, the verdict is
  **INCONCLUSIVE for that confound — it may not be recorded as a command-design PASS** (the
  observational-only fallback blocks a pass, not just a weak result).
- **Primary gate must demonstrate commit *timing*, not just the commit act.** The win-feeling under test
  is *"committed at the right moment"* — so the doc must identify at least one **observed** moment where
  *when* the player committed changed the outcome (an early commit that overextended, a late one that
  caught a squadron in disarray). Live player timing is not bit-reproducible across runs, so the bar is
  "observed and explicable", not "reproducible". If no such moment can be produced **even with the
  durability lever widening the timing window**, treat the survivability confound as confirmed (verdict
  INCONCLUSIVE on agency) before concluding the command design passed.
- The playtest doc records the **primary gate (agency read)**, the secondary cadence signal, and
  **attributes cause** across: command-vocabulary/agency (the thing under test), ship-AI competence,
  opponent illegibility, survivability/balance (coarse-TTK escape hatch, reactive-only), presentation,
  **plus three attribution traps this design introduces** — (i) *cadence inflated by UI prompting*: even
  with the idle pulse reduced to a completion-event cue, distinguish battle-driven orders from
  prompt-driven ones; (ii) *tempo vs autonomy*: pre-define the in-session signal distinguishing
  "real-time too fast → needs the deferred tactical-pause (T4)" from "too autonomous → screensaver", so a
  low cadence count is not mis-attributed to the command design; (iii) *command-surface attention cost*:
  the bottom command bar adds an eyes-off-plot / look-down-then-back loop per order — watch (and ideally
  instrument time-to-issue) so a weak agency read traceable to the *surface* is not blamed on the command
  *design*. (A lighter, gaze-preserving plot-anchored surface is the staged fallback if the bar reads as
  the problem — deferred, not built now.) Note that survivability/tempo issues are **carried forward from
  Phase 1** (pre-existing confounds), not introduced by Phase 2. Fold the verdict back into
  `docs/game_design.md` per its maintenance rule.

**Execution note:** This unit closes the phase — it is written *after* play, not before. The scenario
is built early (to playtest); the checkpoint doc is the artifact of the playtest itself.

**Patterns to follow:** `docs/playtest-notes/2026-06-15-radar-phase1-checkpoint.md` structure;
`DemoScenarioPreset` authoring; design-doc §10 maintenance/fold-back rule.

**Test scenarios:**
- Test expectation: none — content authoring + a documentation artifact (behaviour is covered by Units 1–9).

**Verification:** A full skirmish is playable start-to-finish through the radar view; the playtest
doc records a verdict with explicit cause-attribution; the design doc is updated per its fold-back rule.

---

## System-Wide Impact

- **Interaction graph:** The squadron tick (Unit 4) becomes a new per-frame `Dynamic` sitting between
  input/admiral and `BasicAI`; `BasicAI.update` (Unit 3) now reads externally-set state; `RadarOverlay`
  (Unit 8) reads squadron state every draw. The Phase 1 `InputController` tap-to-move path is replaced
  (Unit 7), not extended — confirm nothing else depends on single-ship `moveTo` from input.
- **Error propagation:** Spawn/grouping degrades per ship (Result-loop), never crashing the scene; an
  Eliminated squadron is a normal terminal state, not an error; an order to a dead squadron is a no-op.
- **State lifecycle risks:** `LiftFailed` ships must be excluded from squadron math but kept rendered;
  membership changes mid-order must recompute offsets without leaving stale anchors; selection holds a
  squadron id, not a snapshot, so it survives membership churn.
- **API surface parity:** Both admirals (player input, RandomAdmiral) drive the **same** squadron order
  API — any vocabulary change must apply to both; no admiral-specific command path (R4, R15).
- **Integration coverage:** The commit seam (order set on squadron → `BasicAI` gates movement) and the
  focus-fire seam (squadron focus → turret target) need explicit cross-layer tests (Units 3, 5) —
  per-AI unit tests alone won't prove the squadron→ship→turret chain.
- **Unchanged invariants:** `ship.moveTo` / `ship.setTarget` / `ShipNavigator` / `Turret` auto-aim and
  the committed-branch orbit math are **unchanged** — Phase 2 inverts *control*, not the movement/firing
  model, to protect the validated Phase 1 feel. Turret fire-in-range, `ShipLifecycle`, and the radar
  coordinate transform are untouched.

## Risks & Dependencies

| Risk | Mitigation |
|------|------------|
| The `BasicAI` control inversion destabilises the validated Phase 1 movement/firing feel | Characterization-first (Unit 3) at both single-ship and squadron-emergent level; committed branch reuses the existing orbit math unchanged; validate on both platforms |
| Intra-frame ordering: squadron tick and per-ship `BasicAI` update in undefined order → a one-frame-stale commit flag mis-fires the commit seam | Drive member order/destination writes from the squadron in a guaranteed-prior step, not via actor-update order (Unit 4); test the commit transition for off-by-one-frame behaviour |
| Explicit-commit-as-separate-act inflates tap count → fails the cadence gate as "too needy / RTS", confounding the very signal it serves | Checkpoint distinguishes mechanical commit/posture taps from genuine commitment reads (Unit 10); if the commit-tax dominates, the explicit-commit Key Decision — not the command design — is implicated (a designer decision flagged for confirmation) |
| Orders "look dumb" (R19 ship-AI confound) — e.g. a `LiftFailed` ship skews the cluster, or repositions scatter | Exclude `LiftFailed`/Destroyed from cluster math; recompute offsets on member death; tune drift tolerance against Phase 1 feel |
| Commit seam silently auto-commits (removing the agency under test) | Explicit Key Decision: commit is a separate act; held squadrons never call move-to-engage; covered by Unit 3 tests |
| RandomAdmiral reads as noise, not readable pressure (R19 opponent confound) | Aggression-weighting (R14); if still noise at the checkpoint, attribute to *this* cause, not the command design (R19) |
| Cadence target (8–15 decisions / 5 min) unmet → may need tactical-pause | Carried as a deferred research item; watch in play before building T4 |
| Focus-fire (R7) duplicates autonomous targeting (no added value) | Built-then-judged against a falsifiable keep/cut bar at the checkpoint; instrumented in Unit 5; cut if it fails the bar |
| Per-frame allocation in the squadron tick hurts Android | Reuse closed-form navigator primitives; allocation-free per-frame; deterministic cross-platform (learnings) |
| Initial cruising velocity above terminal produces a runaway/odd start | Respect terminal velocity / `RHO`; clamp; Unit 9 edge-case test |
| Scenario `formatVersion` bump breaks old scenarios | Reject legacy at the load boundary with a clear failure (Unit 2) |

## Documentation / Operational Notes

- **Design-doc fold-back already applied** (2026-06-17, per origin doc): §8 C1–C4 resolutions, §5
  two-axis posture superseding the single stance, Tier 3 future-vocabulary note, and a future Admiral AI
  phase on the roadmap. No further fold-back needed at planning time; the **checkpoint verdict** (Unit
  10) folds back per the §10 maintenance rule after play.
- All new user-visible strings go in `components/design/.../strings.xml` + `LFRes.String` (no hardcoded
  text in composables) — verb/posture labels in Unit 7.
- High-risk simulation/render-loop changes (Units 3, 4, 8): validate on **both Android and Desktop**.
- Keep `docs/solutions/` in mind for a post-phase compounding note if the control-inversion surfaces a
  reusable Kubriko AI-driving pattern.

## Sources & References

- **Origin document:** [docs/brainstorms/2026-06-16-command-phase2-requirements.md](docs/brainstorms/2026-06-16-command-phase2-requirements.md)
- Design + phase context: `docs/game_design.md` (§5 command vocabulary, §8 C1–C4, §9 validation path/checkpoint, §10 maintenance rule)
- Phase 1 checkpoint: `docs/playtest-notes/2026-06-15-radar-phase1-checkpoint.md`
- Key code seams: `features/game/impl/.../ai/BasicAI.kt`, `actors/Ship.kt`, `actors/Turret.kt`,
  `navigation/ShipNavigator.kt`, `input/InputController.kt`, `render/radar/RadarOverlay.kt`,
  `GameStateManager.kt`; `components/game-core/api/.../scenarios/Scenario.kt`
- Learnings: `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md`,
  `physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`,
  `slot-system-authoring-patterns-2026-05-09.md`
- Kubriko constraints: `docs/ai_kubriko_constraints.md`
