---
title: "feat: Radar View — Phase 1 (The Plot Comes Alive)"
type: feat
status: complete
date: 2026-06-12
origin: docs/brainstorms/2026-06-12-radar-view-phase1-requirements.md
---

# feat: Radar View — Phase 1 (The Plot Comes Alive)

## Overview

Replace the literal top-down ship rendering with a naval tactical-plot presentation
(vector symbology in screen space), retune ship/projectile speeds to experiential anchors,
and build the small harness needed to watch AI-vs-AI battles and judge the design
checkpoint. Includes a bounded api/impl cleanup so the radar layer isn't built on muddied
boundaries, a tokenised battle theme, a thin sound-event framework, and dev time controls.

This is Phase 1 of the validation path in `docs/game_design.md` §9. The phase exists to
answer one question: *does watching two fleets maneuver and trade salvos in this
presentation, at this tempo, feel tense and legible?* A failed checkpoint stops forward
motion (see origin doc, Problem Frame).

## Problem Frame

See origin: `docs/brainstorms/2026-06-12-radar-view-phase1-requirements.md`. The v1
literal rendering never resolved realistic engagement ranges vs a readable battlefield.
The radar bet attacks the representation. Two AI fleets fight; the player only watches.

## Requirements Trace

All R-numbers refer to the origin document.

| Origin requirement | Unit(s) |
|---|---|
| R1 replace literal rendering; park as dead code | U1, U3 |
| R2 visual voice (clarity first) | U3–U5 (iterated under checkpoint guard) |
| R3 tokenised battle theme, interface in `:components:design` | U2 |
| R4 pan+zoom, constant-screen-size symbology | U3 |
| R5 class icons + fallback | U3 |
| R6 velocity vectors | U3 |
| R7 ship trails (bounded retention) | U4 |
| R8 range rings + display-layers toggle group | U4 |
| R9 projectile blips + gradient trails | U4 |
| R10 impact event markers via new emission hook | U5 |
| R11 ship status decoration | U5 |
| R12–R13 timescale retune to anchors; record outcomes | U8 |
| R14 spectator AI-vs-AI battle, settle window, single scenario | U6, U8 |
| R15 time controls (sim-rate only) | U6 |
| R16 checkpoint playtest notes with cause attribution | U8 |
| R17 mobile designed-for, not prioritised | U8 (verified at checkpoint; rule applies throughout) |
| R18 sound-event framework | U7 |
| R19 bounded api/impl cleanup | U1 |

## Scope Boundaries

- No player commands or ship selection (Phase 2). No structural damage-model changes
  (Phase 3) — numeric balance tuning is allowed per origin scope.
- No field dressing (grid/boundary/scale) — first fallback if legibility fails.
- No terrain, no music, no salvo display aggregation, no player-facing theme picker.
  Sound *assets* optional; the framework is in scope (R18).
- Radar symbology is purely graphical; any text follows strings.xml / `LFRes.String`.
  Note: icon buttons still need `contentDescription` strings via the same convention.
- Mobile: designed-for, not prioritised. Desktop-first testing; Android sanity pass
  desirable, not a gate.

### Deferred to Separate Tasks

- Moving the parked literal renderer to its own module: revisit after the checkpoint.
- Screen-space player notification system (origin R10 note): future idea space.
- Scenario Builder UX gaps (`docs/playtest-notes/2026-05-24-shipbuilder-scenario-builder-manual-test-findings.md`): not fixed here; U8 may hand-author its scenario instead.

## Context & Research

### Relevant Code and Patterns

- `features/game/impl/.../actors/Ship.kt` — hull drawn as vector `Path` in `draw()`; the
  literal draw code U1 parks. Lifecycle includes the `LiftFailed` drift state (used by R11).
- `features/game/impl/.../debug/DebugVisualiser.kt` — existing world-space vector drawing
  (range rings, velocity vectors, lead-aim); precedent for symbology, but uses a giant
  `BoxBody` workaround and scene-unit strokes (NOT constant screen size).
- `features/game/impl/.../debug/DebugOverlay.kt` — Compose overlay reading
  `ViewportManager.scaleFactor` reactively; precedent for px↔world conversion and for not
  `consume()`-ing pointer events (breaks pan/zoom if violated).
- `features/game/impl/.../actors/Bullet.kt` (impact branch ~lines 184–204) +
  `combat/KineticImpactResolver.kt` — `ImpactOutcome` resolved and consumed inline;
  available at the site: contact point, velocity, outcome, struck `Ship`, shooter team.
- `features/game/impl/.../GameStateManager.kt` — `startScene` always installs
  `InputController(selectableTeamId = TEAM_PLAYER)` (~line 110); attaches `BasicAI` per
  slot (~line 128); already owns `Ship.onLifecycleTransition` (single-subscriber callback
  — U5 emits ShipLost from *inside* this existing handler to avoid clobbering).
- `features/game/impl/.../managers/AudioManager.kt` + `audio/SoundEffect.kt` — existing
  enum→WAV mapping, prefs-gated, buffered in `onUpdate`; U7 extends this shape. Latent
  bug: `setMusicTrack` assigns a lambda instead of executing (fix in U1).
- `composeApp/.../di/AppComponent.kt` — `KUBRIKO_GAME` instance creation (ViewportManager
  scale 0.05–20); U6 adds the manual TickSource here.
- `components/game-core/api/.../shipdesign/ItemDefinition.kt` — declares
  `ItemAttributes.KeelAttributes.shipClass: String` for icon dispatch; bundled
  `default_ships/*.json` already populate it (cruiser, frigate, fighter ×2).
- `components/game-core/api/composeResources/files/turret_guns.json` — muzzle speed 600,
  dragK 0.12, expirationVelocityFraction 0.3; U8's retune surface.
- Kubriko 0.1.2 (source verified at tag `0.1.2`):
  - **`Overlay` trait** (`engine/actor/traits/Overlay.kt`): `drawToViewport()` draws in raw
    screen space above world actors; `overlayDrawingOrder` is inverted (smaller = on top).
  - **`TickSource.manual()`** (`engine/helpers/TickSource.kt`, `documentation/TICK_SOURCE.md`):
    pass to `Kubriko.newInstance(tickSource = ...)` and drive `tick(delta)` yourself —
    the sanctioned sim-rate hook. Caveat: nothing auto-ticks it; the host must drive it.
  - `Offset.toSceneOffset(viewportManager)` / `SceneOffset.toOffset(viewportManager)`
    conversion helpers; `ViewportManager.scaleFactor`/`cameraPosition` are StateFlows.
  - `Visible.shouldClip = false` disables body-size clipping (alternative to child actors).
  - `plugin-particles` already a dependency; Kubriko's Space Squadron sample uses it for
    bullet trails (perf fallback for U4).
  - Shader plugin rejected for trails: layer-scoped only, no array uniforms, Android API 33+.

### Institutional Learnings

- `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`
  — tune via single named boundary multipliers, not rewritten derivations; retuned speeds
  re-interact with stopping-distance/navigator constants (formula stays, inputs change).
- `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md` — one lifecycle
  hook carrying a sealed state, branched in-handler (shapes U5's event hook); keep the
  Result-loop spawn pattern in `startScene`.
- the battle-feel pass plan (2026-05-01, removed 2026-07-04 — git history) + cruiser-baseline playtest
  note — use the integrated drag range formula (`effectiveRangeM = (v0/dragK)·(1−expFrac)`),
  not naive `T·v0`; verify spawn gate (`mass <= lift`) after retunes; keep AI orbit radius
  `< effectiveRangeM` or the AI never fires; **the previous feel-capture TODO was never
  filled in — U8 makes it a hard exit criterion this time**.
- `docs/ai_kubriko_constraints.md` — body-local drawing, clipping, sim/presentation split.

## Key Technical Decisions

- **Radar renders as a screen-space `Overlay` actor layer** (one or few actors implementing
  `Overlay` + `Dynamic` in `features/game/impl`), querying live actor state each frame and
  converting world→screen via the viewport helpers. Rationale: constant-screen-size
  symbology falls out naturally (R4); single draw pass instead of per-actor body hacks;
  mirrors the proven DebugOverlay/DebugVisualiser read-only pattern; avoids `body.size`
  clipping entirely. Alternative (world-space actors + `shouldClip = false` +
  zoom-compensated strokes) rejected: every stroke/icon needs manual zoom compensation and
  per-ship child actors.
- **Sim-rate control via `TickSource.manual()`** driven from the game screen's frame loop
  with a multiplied delta. Rationale: sanctioned engine hook; zero per-actor changes;
  pause continues to work via `StateManager.updateIsRunning`. Fictional speeds (R12) stay
  independent of this engine-level rate (origin R15).
- **One impact hook, sealed event type** (`Ricochet`/`Deflect`/`Penetrate`/`ShipLost`),
  emitted at the existing resolution site in `Bullet` and bridged from
  `GameStateManager`'s existing lifecycle handler for ship loss. Rationale: learnings doc;
  avoids clobbering the single-subscriber `onLifecycleTransition`.
- **Trails from bounded ring buffers owned by the radar layer** (not per-ship state, not
  particles in v1). Projectile blip tails may be derived from current velocity (length ∝
  speed) instead of stored history — cheaper, and visually equivalent for fast movers;
  decide at implementation. `plugin-particles` is the documented perf fallback.
- **`BattleTheme` is an interface in `:components:design`; implementation lives in the
  game feature, bound via `AppComponent`** (origin R3 decision). All radar drawing reads
  colours exclusively from it.
- **Literal renderer parked in place behind a seam** (extracted renderer object, no module
  move yet). Rationale: module extraction costs now and the checkpoint may invalidate it.
- **Tuning via named boundary multipliers + closed-form dragK re-derivation** per the
  physics-tuning learnings; data edits in JSON, not formula rewrites.

## Open Questions

### Resolved During Planning

- R4 mechanism → screen-space Overlay layer (see Key Technical Decisions).
- R15 mechanism → `TickSource.manual()`; no native multiplier exists in Kubriko 0.1.2.
- Trail rendering efficiency → ring buffers in the overlay; particles as fallback; shaders
  rejected (no array uniforms; Android API 33 floor).
- `shipClass` population → verified: all bundled default ships populate it.
- Theme module boundary → interface in design, impl in game feature (origin decision).
- R19 concrete scope → see U1 (inventory came from repo research).

### Deferred to Implementation

- Exact icon shape language per class (origin: iterated visually under the checkpoint
  guard's bounded process, human design review per pass).
- Blip tail mechanism (velocity-derived vs short history) — pick whichever reads better
  at retuned speeds.
- Trail sample interval / retention / fade curve values — tuning tokens.
- Whether `ImpactOutcome.Miss` needs a near-miss treatment — watch in playtest (origin
  deferred question; not built unless it reads as a bug).

## High-Level Technical Design

> *This illustrates the intended approach and is directional guidance for review, not
> implementation specification. The implementing agent should treat it as context, not
> code to reproduce.*

```mermaid
flowchart LR
    subgraph sim [Simulation - unchanged update logic]
        Ship[Ship actors]
        Bullet[Bullet actors]
        GSM[GameStateManager]
    end
    subgraph hooks [New thin hooks]
        IE[BattleEvents - sealed ImpactEvent]
        TICK[ManualTickSource - scaled delta]
    end
    subgraph presentation [Radar presentation - new]
        THEME[BattleTheme tokens - interface in :components:design]
        RADAR[RadarOverlay actor - Overlay+Dynamic, screen space]
        TRAILS[Position ring buffers]
        MARKERS[Event markers TTL list]
    end
    subgraph ui [Compose HUD]
        TC[Time controls - top right]
        DL[Display layers toggle - bottom right]
        SFX[Sound event framework - no-op w/o asset]
    end
    Bullet -- impact outcome --> IE
    GSM -- ship lifecycle --> IE
    IE --> MARKERS
    IE --> SFX
    Ship -- position/heading/velocity queried per frame --> RADAR
    Bullet -- position/velocity queried per frame --> RADAR
    TRAILS --> RADAR
    MARKERS --> RADAR
    THEME --> RADAR
    TC --> TICK
    DL --> RADAR
    TICK --> sim
```

Unit dependency order: U1 → U2 → U3 → (U4, U5) → U6, U7 (parallel-friendly) → U8.

## Implementation Units

- [x] **Unit 1: Bounded api/impl cleanup + park the literal renderer (R19, R1)**

**Goal:** Tidy the boundaries the radar layer will sit on; isolate the literal renderer
as parked dead code behind a seam.

**Requirements:** R19, R1

**Dependencies:** None

**Files:**
- Modify: `features/game/impl/src/commonMain/kotlin/.../components/shared/usecases/` →
  relocate `SetGamePausedUseCase`, `RegisterActorUseCase`, `PlaySoundEffectUseCase` into a
  correctly-named game-feature package (they are game usecases mispackaged as
  `components/shared`); update imports and DI references.
- Create: `features/game/impl/.../render/literal/` — extracted literal draw code from
  `Ship.kt` / `HeadingIndicator.kt` (and `Bullet.kt`'s visual if any), KDoc-marked as the
  parked close-in-view prototype.
- Modify: `features/game/impl/.../actors/Ship.kt` — `draw()` delegates to the renderer
  seam (literal renderer remains the implementation until U3 swaps it).
- Modify: `features/game/impl/.../managers/AudioManager.kt` — fix the latent
  `setMusicTrack` lambda-assignment bug found in research.
- Modify: `docs/ai_architecture.md` — refresh the stale module list (missing
  ship-builder/scenario-builder); record the known game-core api/impl debt (executable
  code + mutable `PendingScenario` singleton in an api module) as *documented, not fixed*.

**Approach:**
- Bounded: package moves, seam extraction, doc honesty. Do NOT restructure game-core
  api/impl here — document it, schedule nothing.

**Test scenarios:**
- Test expectation: behaviour-preserving refactor — full build + existing test suite green
  (`AngleTests` etc.); manual smoke: demo battle renders identically pre/post.
- Happy path: `setMusicTrack` fix — calling it executes the track change (unit test if the
  seam allows; otherwise verified by the music preference toggle still working).

**Verification:** Build green; demo scene visually unchanged; no references to the old
mispackaged usecase paths remain.

- [x] **Unit 2: BattleTheme colour tokens (R3)**

**Goal:** Centralised, swappable colour tokens for everything the radar draws.

**Requirements:** R3

**Dependencies:** None (parallel with U1)

**Files:**
- Create: `components/design/src/commonMain/kotlin/.../theme/BattleTheme.kt` — interface:
  field/background, friendly, hostile, neutral/utility, velocity vector, ship trail,
  projectile blip + trail gradient, range ring, event colours (ricochet / penetration /
  ship loss), status decoration (damaged/disabled), plus stroke-weight scale tokens.
- Create: `features/game/impl/.../render/radar/DefaultBattleTheme.kt` — first
  implementation (modern tactical display: dark field, crisp symbology).
- Modify: `composeApp/.../di/AppComponent.kt` — provide `BattleTheme` binding.
- Test: `features/game/impl/src/commonTest/.../DefaultBattleThemeTest.kt`

**Approach:** Interface in design per origin decision; values are plain data so a palette
swap is a data change. A second throwaway palette (e.g. phosphor green) proves the swap.

**Test scenarios:**
- Happy path: swapping the bound implementation changes every radar colour with no other
  code change (acceptance check from origin R3 — can be a compile-level demonstration plus
  one test asserting two palettes differ across all tokens).
- Happy path: editing only colour values in `DefaultBattleTheme` (no draw-code changes)
  produces a visually distinct plot — the "data change only" acceptance from R3.

**Verification:** Radar units (U3+) compile against the interface only; palette swap demo
recorded.

- [x] **Unit 3: Radar plot foundation — overlay, ship icons, velocity vectors (R2, R4, R5, R6)**

**Goal:** The plot comes alive: ships render as constant-screen-size class icons with
heading and velocity vectors on a pan/zoomable continuous plot; literal rendering off.

**Requirements:** R1, R2, R4, R5, R6

**Dependencies:** U1 (seam), U2 (theme)

**Files:**
- Create: `features/game/impl/.../render/radar/RadarOverlay.kt` — `Overlay` + `Dynamic`
  actor: queries ships via `ActorManager`, converts `SceneOffset.toOffset(viewportManager)`,
  draws icons/vectors in screen space from `BattleTheme`.
- Create: `features/game/impl/.../render/radar/ShipIcons.kt` — class→icon-shape dispatch
  from `KeelAttributes.shipClass`, generic fallback shape for unknown/blank class (R5).
- Modify: `features/game/impl/.../GameStateManager.kt` — register `RadarOverlay` at scene
  start (keep the Result-loop spawn pattern).
- Modify: ship renderer seam (U1) — literal path off; radar is the game view.
- (Verified during review: bundled `default_ships/*.json` already populate `shipClass`;
  only three distinct values exist today, so the fallback shape gets little exercise until
  U8's scenario adds variety.)
- Test: `features/game/impl/src/commonTest/.../ShipIconsTest.kt`

**Approach:**
- One overlay actor drawing all ships per frame (screen-space; no `body.size` concerns).
- Velocity vector length ∝ speed with a tunable scale token; icons rotate to heading.
- Remember `overlayDrawingOrder` is inverted (smaller = on top).
- Pan/zoom continues to come from the existing `InputController`/viewport path — the
  overlay must not consume pointer events (learnings gotcha).

**Test scenarios:**
- Happy path: known `shipClass` strings map to distinct icon ids; blank/unknown → fallback.
- Happy path: world→screen conversion — a ship at camera centre draws at viewport centre
  (extract conversion into a testable helper if practical).
- Edge case: zoom at both extremes (0.05 / 20) keeps icon size constant (manual check).
- Integration: AI demo battle renders all ships as icons with no literal hulls visible.

**Verification:** Watching the existing demo scene shows the tactical plot; zooming scales
distances but not symbology.

- [x] **Unit 4: Motion & fire — trails, projectile blips, range rings, display-layer toggles (R7, R8, R9)**

**Goal:** Movement history and weapons fire become legible: fading ship trails, projectile
blips with gradient tails, toggleable range rings.

**Requirements:** R2, R7, R8, R9

**Dependencies:** U3

**Files:**
- Create: `features/game/impl/.../render/radar/TrailTracker.kt` — bounded ring buffers of
  sampled ship positions (sample interval + retention + fade as tunables).
- Modify: `features/game/impl/.../render/radar/RadarOverlay.kt` — draw trails, blips,
  blip tails, range rings.
- Create: `features/game/impl/.../ui/DisplayLayersControl.kt` — bottom-right icon group
  (self-contained component per origin R8): range-rings toggle. ("Extensible" is a layout
  convention — more buttons can be added later — not a generic toggle-registry
  abstraction; build only the one toggle now.)
- Modify: `features/game/impl/.../ui/GameScreen.kt` — host the control;
  `components/design/.../strings.xml` + `LFRes.kt` — contentDescription strings.
- Test: `features/game/impl/src/commonTest/.../TrailTrackerTest.kt`

**Approach:**
- Range ring radius from existing `Ship.maxTurretEffectiveRangeM()`; drawn per ship when
  the layer is on.
- Trail sampling advances on simulation delta gated on `StateManager.isRunning` (pause
  appends no samples; sim-rate multipliers age trails in sim time).
- Blip tails: try velocity-derived tail first (no history needed); fall back to short
  per-bullet history if it reads poorly. Watch draw cost; `plugin-particles` is the
  documented fallback if per-frame line drawing is too hot.

**Test scenarios:**
- Happy path: tracker samples at the configured interval and caps retention (oldest
  evicted at bound).
- Edge case: ship removed mid-battle → its trail buffer is released (no leak, no stale draw).
- Edge case: zero-velocity ship → no vector/tail artefacts (zero-length line handled).
- Edge case: paused game appends no trail samples.
- Happy path: toggling the range layer flips ring drawing without affecting other layers.
- Integration: a firing battle shows blips streaming between fleets with visible tails.

**Verification:** A watched battle reads as moving formations trading visible fire;
toggles work; no frame-rate collapse on desktop with the demo fleet sizes.

- [x] **Unit 5: Impact events, markers, ship status (R10, R11)**

**Goal:** Hits, deflections, and losses register as distinct world-anchored moments;
damaged ships read as damaged.

**Requirements:** R2, R10, R11

**Dependencies:** U3

**Files:**
- Create: `features/game/impl/.../combat/BattleEvents.kt` — single emission point with a
  sealed `ImpactEvent` (`Ricochet`, `Deflect`, `Penetrate`, `ShipLost`; carry position,
  ships/teams involved, magnitude where relevant).
- Modify: `features/game/impl/.../actors/Bullet.kt` — emit at the existing
  `ImpactOutcome` branch (resolution logic unchanged).
- Modify: `features/game/impl/.../GameStateManager.kt` — emit `ShipLost` from inside its
  existing `onLifecycleTransition` handling (avoids the single-subscriber clobber).
- Modify: `features/game/impl/.../render/radar/RadarOverlay.kt` — TTL'd world-anchored
  marker list with distinct symbols per event type; status decoration on ship icons from
  lifecycle state (`LiftFailed` drift at minimum — inventory actual states during
  implementation, per origin deferred question).
- Test: `features/game/impl/src/commonTest/.../BattleEventsTest.kt`

**Approach:**
- One hook, sealed type, branched at consumers (learnings doc pattern). U7's sound
  framework subscribes to the same events later.
- `Bullet` currently handles Ricochet and Deflect in one joint `when` branch — split it to
  emit distinct events (resolution logic unchanged).
- **Subscription lifecycle is scene-scoped:** subscribers attach when their actor/manager
  is added and detach on removal; the emission point is reset on `clearScene` so the
  result→restart cycle cannot accumulate stale subscribers. (Exact mechanism — callback
  list vs flow — decided at implementation.)
- **Markers age on simulation delta, gated on `StateManager.isRunning`** (mirroring
  `Bullet`'s self-gate): pause freezes TTLs; sim-rate multipliers age them in sim time, so
  tempo judgments aren't contaminated by wall-clock aging.

**Test scenarios:**
- Happy path: each `ImpactOutcome` branch (ricochet/deflect/penetrate) emits exactly one
  matching event with the contact position.
- Happy path: ship destruction emits `ShipLost`; existing victory bookkeeping still fires.
- Edge case: `ImpactOutcome.Miss` emits nothing (origin decision; near-miss treatment
  deferred).
- Happy path: markers expire after their TTL; simultaneous co-located events don't crash
  or accumulate unboundedly.
- Edge case: paused game expires no markers (TTL frozen on sim delta).
- Integration: result → restart cycle leaves no duplicate subscriptions; markers and
  trails are cleared with the scene.
- Integration: in a live battle, deflections vs penetrations are visually distinguishable
  and a ship loss is unmistakable.

**Verification:** Watching a battle, the dev can narrate "that glanced, that hit, that one
is gone" from symbols alone.

- [x] **Unit 6: Dev harness — manual tick, time controls, spectator launch (R14, R15)**

**Goal:** AI-vs-AI battles watchable with zero player input, with pause + 0.5×/1×/4×
sim-rate controls and a settle window before the result overlay.

**Requirements:** R14, R15

**Dependencies:** U1. Can run in parallel with U3–U5 (no hard dependency on the radar
units).

**Files:**
- Modify: `composeApp/.../di/AppComponent.kt` — create `KUBRIKO_GAME` with
  `tickSource = TickSource.manual()`; expose the manual source.
- Modify: `features/game/impl/.../ui/GameScreen.kt` / `GameVM.kt` — frame loop drives
  `tick(delta × multiplier)`; pause unchanged (`StateManager.updateIsRunning`).
- Create: `features/game/impl/.../ui/TimeControls.kt` — top-right icon group beside the
  pause/menu icon (self-contained component); strings for contentDescriptions.
- Modify: `features/game/impl/.../GameStateManager.kt` — `InputController` is **always
  installed**: it is the only pan/zoom implementation (`addToCameraPosition` /
  `multiplyScaleFactor`), so removing it would freeze the camera in exactly the spectator
  mode this phase evaluates. Gate the *selection* half instead: skip `registerShip`
  wiring (or gate per-slot on `!withAI`) so `handleTap` finds no selectable ships and no
  orders can be issued. Add a settle window (wall-clock — it exists for the viewer)
  between game-result detection and surfacing the result overlay.
- Test: `features/game/impl/src/commonTest/.../TickScalingTest.kt` (or equivalent VM test)

**Approach:**
- **Pre-flight check (do first):** `AppComponent` shares `@Singleton` managers
  (StateManager, MusicManager, SpriteManager, SoundManager, LoadingManager) between
  `KUBRIKO_BACKGROUND` and `KUBRIKO_GAME`. Verify a manager registered to two instances
  behaves correctly when those instances run different tick regimes (double `onUpdate`?
  pause interplay through the shared StateManager?). If not, give `KUBRIKO_GAME` its own
  manager instances before adopting the manual tick — budget for this fallback; it
  changes this unit's size, not the plan's direction.
- The manual tick source must be driven for the *whole* game lifecycle (loading, battle,
  result) — nothing auto-ticks it, and `TickSource.manual()` also needs an explicit
  `start()`. Confirm nothing outside GameScreen depends on the game instance ticking
  before the screen drives it.
- Time controls scale the engine tick only — fictional speeds are untouched (origin R15).

**Test scenarios:**
- Happy path: multiplier 4× delivers 4× accumulated delta to actors over the same wall
  time (testable at the scaling function level).
- Edge case: pause + multiplier interaction — resuming at 0.5× resumes at 0.5×, not 1×.
- Happy path: scene with all-AI slots registers no selectable ships (tap selects
  nothing); mixed scene registers human-controlled ships; pan/zoom works in both.
- Edge case: no victory within a configurable maximum duration → the harness surfaces a
  "no decision" outcome (a stub/log is fine in Phase 1) instead of hanging silently —
  this is also the stalemate detector for U8's retune candidates.
- Happy path: result detected → overlay appears only after the settle window elapses,
  with the sim still rendering during it.
- Integration: a full AI-vs-AI battle runs start→result with zero input (this also
  verifies the open risk that such battles terminate at all — do this EARLY in the unit).

**Verification:** Dev can watch, pause, slow, and fast-forward a spectator battle;
panning/zooming never selects ships or issues orders.

- [x] **Unit 7: Sound-event framework (R18)**

**Goal:** Named battle sound events that no-op without assets and make gaps inventoriable.

**Requirements:** R18

**Dependencies:** U5 (consumes `BattleEvents`); U1's `AudioManager` fix

**Files:**
- Create: `features/game/impl/.../audio/BattleSoundEvents.kt` — event→optional-asset
  mapping (salvo fired, ricochet, penetration, ship loss, …); unassigned events no-op and
  are recorded in an inventory (debug log / dev-readable list).
- Modify: `features/game/impl/.../managers/AudioManager.kt` — route battle sound events
  through the existing prefs-gated, buffered playback; preload assigned assets only.
- Test: `features/game/impl/src/commonTest/.../BattleSoundEventsTest.kt`

**Approach:** Extends the existing `SoundEffect` enum shape; WAV-only constraint noted
(Kubriko SoundManager). Subscribing to `BattleEvents` keeps call sites out of combat code.

**Test scenarios:**
- Happy path: event with an assigned asset requests playback via the existing path.
- Happy path: event without an asset is a silent no-op and appears in the inventory.
- Error path: SFX disabled in preferences → no playback, no inventory noise.
- Edge case: burst of identical events respects the existing buffering (no per-frame spam).

**Verification:** Inventory lists every fired-but-unassigned event after a battle; adding
a WAV for one event is a data-only change.

- [x] **Unit 8: Timescale retune + checkpoint evaluation (R12, R13, R16, R17)**

**Goal:** Battles hit the experiential anchors; the checkpoint is judged and recorded.

**Requirements:** R12, R13, R14 (scenario), R16, R17

**Dependencies:** U3–U7

**Files:**
- Modify: `components/game-core/api/.../composeResources/files/turret_guns.json` — muzzle
  speeds / `dragK` re-derived via `dragK = v0·(1−expFrac)/desiredRange` for 2–6 s flights.
- Modify: `components/game-core/api/.../composeResources/files/default_ships/*.json` —
  speed-affecting values via named boundary multipliers (per physics-tuning learnings).
- Create: representative spectator scenario (bundled default or hand-authored
  `PendingScenario` seed — Scenario Builder UX gaps make hand-authoring acceptable).
- Create: `docs/playtest-notes/2026-MM-DD-radar-phase1-checkpoint.md` — verdict with
  cause attribution (presentation vs tuning vs AI watchability).
- Modify: `docs/game_design.md` — fold final anchor numbers back per its maintenance rule.
- Test: extend existing stats tests (e.g. alongside `AngleTests`) with effective-range
  expectations for the retuned weapon data.

**Approach / Execution note:**
- **Feel-capture is a hard exit criterion** — the previous battle-feel pass left its
  playtest TODOs unfilled; this unit is not done until the notes and verdict exist.
- After every speed retune, verify: spawn gate (`mass <= lift`) still passes; AI orbit
  radius `< effectiveRangeM` (or the AI never fires); battles still terminate.
- Use the speed multipliers in time controls (U6) to explore tempo before committing
  numbers.

**Test scenarios:**
- Happy path: retuned `effectiveRangeM` matches the closed-form expectation per weapon.
- Edge case: every bundled ship passes the spawn gate post-retune.
- Integration: the representative scenario runs to a decisive result within ~3–8 minutes
  at 1× across several seeds/runs.

**Verification:** Playtest-notes doc exists with a recorded verdict
(pass / iterate / fail-and-reframe) and cause attribution; design-doc anchors updated.

## System-Wide Impact

- **Interaction graph:** `Bullet` impact branch gains an emission (no logic change);
  `GameStateManager` lifecycle handler additionally emits `ShipLost`; `AppComponent`'s
  `KUBRIKO_GAME` construction changes (tick source). The background Kubriko instance is
  untouched.
- **Error propagation:** event emission must never throw into combat code — consumers
  isolate their failures (markers/sound are presentation; a bad theme or missing icon
  falls back, never crashes the sim).
- **State lifecycle risks:** trail buffers and marker lists must be cleared on
  `clearScene`/restart; manual tick must keep ticking through loading and result states or
  the game freezes (biggest new failure mode — verify early in U6).
- **API surface parity:** none — no public/api-module contracts change except relocated
  internal packages (U1).
- **Integration coverage:** full AI-vs-AI battle start→result (U6); battle with live
  radar + events + sound inventory (U7/U8).
- **Unchanged invariants:** simulation update logic, impact resolution outcomes, slot/ship
  data contracts (`InternalSystemSpec.bounds` etc.), scenario data model, existing
  navigation flows.

## Risks & Dependencies

| Risk | Mitigation |
|------|------------|
| Manual tick not driven in some state → app appears frozen | Drive from the screen-level frame loop for the whole game lifecycle; smoke-test loading→battle→result early in U6 |
| AI-vs-AI battles never terminate (unverified today) | First task inside U6: run one to completion before building more harness |
| Retune degrades AI behaviour (orbit ≥ range, lead-aim misses everything) | Post-retune checks listed in U8. Note: time controls only compress *watching* — they cannot explore relative-speed ratios; the real retune loop is JSON edit + relaunch |
| Shared `@Singleton` managers across both Kubriko instances under different tick regimes | U6 pre-flight check before adopting the manual tick; fallback is dedicated manager instances for `KUBRIKO_GAME` |
| Overlay draw cost with many ships/blips | One-pass overlay; velocity-derived tails; particles plugin as fallback; desktop-first budget |
| Checkpoint cannot attribute failure | R16 cause-attribution requirement; tuning (U8) lands after presentation (U3–U5) so they're separable |
| `onLifecycleTransition` single-subscriber clobber | ShipLost emitted from within the existing handler (U5) |
| Icon/symbol iteration tar-pits | Origin checkpoint guard: bounded taxonomy→assets process, human review per pass |

## Documentation / Operational Notes

- `docs/ai_architecture.md` refreshed in U1 (stale module list; recorded game-core debt).
- `docs/game_design.md` anchors updated in U8 per its maintenance rule.
- Playtest-notes doc is the checkpoint artifact (U8).

## Sources & References

- **Origin document:** `docs/brainstorms/2026-06-12-radar-view-phase1-requirements.md`
- Parent design: `docs/game_design.md` (§6 presentation/timescale, §9 Phase 1)
- Kubriko 0.1.2 source (tag `0.1.2`): `TickSource`, `Overlay` trait, viewport conversion
  helpers, `plugin-particles`; docs: `documentation/TICK_SOURCE.md`
- Learnings: `docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`,
  `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md`
- Prior art: the battle-feel pass plan (2026-05-01, removed 2026-07-04 — git history),
  `docs/playtest-notes/2026-05-01-cruiser-baseline.md`
