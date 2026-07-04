---
title: "U1 Spike Report — Headless Sim Harness (go/no-go)"
type: spike-report
date: 2026-07-04
plan: docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md
status: BLOCKED (rung c) — reassess before U2+
verdict_seed: 0 combat impacts headless; engine boots/ticks/resolves fine
---

# U1 Spike — Headless AI-vs-AI Battle (go/no-go)

**Verdict: BLOCKED at the plan's fallback-ladder rung (c).** The Kubriko engine boots,
ticks, and resolves a battle headless — fast — but the **collision/damage core does not
function headless**, so no battle can be decided by combat. Per the plan ("a failed U1 stops
the plan"), we stop and reassess before building U2+.

Reproduction: `features/game/impl/src/jvmTest/.../harness/HeadlessBattleSpikeTest.kt`.
The engine-boot test (`demo 9v9 runs headless…`) is a **green gate**. The two duel tests are
`@Ignore`d **reproductions of the blocker** (un-ignore to see `impacts=0`).

## What works headless (proven, green)

Standing up a real `Kubriko.newInstance` with **no Compose host** and driving a
`ManualTickSource` synchronously works, with a minimal manager set:

- Managers: `StateManager`, `GameStateManager`, `ActorManager`, `CollisionManager`,
  `ViewportManager` (+ auto-added `MetadataManager`). `Sprite/Audio/Music/Sound/Loading/
  Ui/Pointer/Persistence` are all droppable.
- Two headless-only **wiring** steps — construction flags, **not** sim-code forks (R7-clean):
  1. `ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false)` — with no composed
     viewport the default viewport-cull judges every actor "far away" and never ticks it.
  2. `manualTickSource.start()` before ticking — runs `KubrikoImpl.initializeInternal()`
     (manager `onAdded`/scope) and flips `isRunning`, otherwise `tick()` is a no-op.
- `tick(deltaMs)` → `KubrikoImpl.onTick` → `managers.onUpdate` runs **synchronously** on the
  caller thread (good for the R2 determinism ambition).
- Ships spawn, move, navigate, and close; **fire-control acquires targets (9/9 enemies)**;
  the battle resolves — the 10-min `MAX_BATTLE_DURATION_MS` `NO_DECISION` stalemate timeout
  fires at exactly 600 000 ms.
- **Performance: ~200–1000× real time** (~15k–64k ticks/s), far above the R1 ≥50× budget.

So the plan's cited "hard parts already exist" premise (ManualTickSource, integer deltaMs,
seeded RNG, pure-Kotlin squadron/AI) held up. The unknown it flagged is the one that bit.

## The blocker (fallback-ladder rung c)

`ActorManager` and `CollisionManager` expose their actor / collidable / detector lists as:

```kotlin
// Manager.kt
protected fun <T> Flow<T>.asStateFlowOnMainThread(initialValue: T) =
    stateIn(scope + Dispatchers.Main, SharingStarted.Eagerly, initialValue)
```

i.e. `stateIn` on **`Dispatchers.Main`** (the Swing EDT on desktop), several with `.debounce`,
upstream `flowOn(Dispatchers.Default)`, and actor `add()` routed through an async
`operationChannel` on `Dispatchers.Default`. `CollisionManagerImpl.onUpdate` reads
`collisionDetectors.value` / `collidables.value` — i.e. these Main-collected snapshots.

Outside the Compose/EDT render pump these collectors run only **partially and racily**:

- Even static ships' hull colliders **flicker in and out** of the snapshot —
  `maxCollidables` measured 1, 2, and 8 across identical runs (should be constant).
- Short-lived **bullet `CollisionDetector`s never enter the snapshot at all** —
  `maxDetectors = 0` every run, in every scenario.
- ⇒ `CollisionManager.onUpdate` never tests a bullet against a hull ⇒ **`impacts = 0`** ⇒
  no penetrations, no `ShipLost`, no combat-decided outcome. The 9v9 demo only ever ends via
  the stalemate timeout, 9v9 survivors.

**It is not a "sim too fast" problem.** Pacing the loop to ~real time (4 ms/tick, ~2.8×) did
**not** help — the paced duel still recorded `impacts = 0`, `maxDetectors = 0`. The actor set
is simply not deterministically visible to the sim without the UI frame pump driving Main.

This also means the pipeline, even if coaxed to populate, is **non-deterministic** — a direct
threat to R2 (byte-identical replay).

### Not blocked: unit-level combat logic

Turret targeting, `RandomAdmiral`, squadron ticks, and the Phase 3 impact resolvers are plain
Kotlin already tested in `jvmTest` without the Kubriko collision loop. Only the **full engine
collision loop** is blocked headless — so CI-testing Phase 3's impact model at the unit level
is unaffected (contrary to the plan's worry that rung c would also block that).

## Reassessment options (for Jez)

1. **Headless dispatcher, pumped deterministically.** Replace `Dispatchers.Main` (via
   `Dispatchers.setMain(...)`) with a dispatcher the harness drains to quiescence after each
   `tick()`, so every Main-dispatched `stateIn` collector settles synchronously before the
   next tick reads `.value`. Must prove all engine flows (incl. `.debounce`) settle and that
   the result is deterministic. Lowest code footprint; determinism is the open risk.
2. **Patch/fork Kubriko for a headless mode.** Swap `asStateFlowOnMainThread` for the
   scope-based `asStateFlow` the engine **already defines** (`Manager.kt:176`), and/or make
   `ActorManager.add`/collision synchronous. Cleanest for determinism; adds a maintained fork
   (project already consumes Kubriko via jitpack, so a fork is low-friction). Best candidate
   to also upstream.
3. **Reassess feasibility / scope.** If neither is tractable on 0.1.2, the headless-batch
   harness as specified may need upstream engine support first, or a narrower "tick the pure
   sim + a hand-rolled synchronous collision pass" design that doesn't reuse Kubriko's
   collision loop (larger engine-glue effort; contradicts "extend existing patterns").

Recommendation: try **(1)** as a 1–2 hour follow-up spike (cheap, and it directly answers
whether determinism survives); fall back to **(2)** if Main can't be pumped to quiescence.

## Fold-backs deferred

`game_design.md` I3, `docs/ai_architecture.md` (`:tools:sim-runner`), and `docs/ai_workflows.md`
(the "run a sweep" toolbox entry) stay unwritten — they presume a working harness. Revisit
after the reassessment lands.
