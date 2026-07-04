---
title: "U1 Spike Report — Headless Sim Harness (go/no-go)"
type: spike-report
date: 2026-07-04
plan: docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md
status: GO — full combat-decided battles run headless & deterministically; carry two follow-ups to U2/U5
---

# U1 Spike — Headless AI-vs-AI Battle (go/no-go)

**Verdict: GO.** A complete AI-vs-AI battle runs to a *combat-decided* result under a real
`Kubriko` instance with **no Compose host**, driven by a `ManualTickSource` — ships move and
navigate, turrets fire, bullets collide, directional armour routes damage, and ships sink.
Measured on the shipped 9v9 `DemoScenarioPreset`:

```
result=DEFEAT ticks=8977 impacts=171 penetrations=67 shipsLost=15 survivors=0v3 speedup=8.7x
```

And it is **deterministic**: two same-seed runs produced byte-identical combat tallies
(`impacts=145, shipsLost=13` both). Reproduction (green):
`features/game/impl/src/jvmTest/.../harness/HeadlessBattleSpikeTest.kt`.

> This supersedes the initial "BLOCKED at rung (c)" reading. The engine *does* run headless;
> the initial zero-combat had two fixable, harness-side causes (below), not an architectural
> wall. No simulation code was changed (R7 holds) — the fixes are all in how the harness wires
> and drives Kubriko.

## The headless recipe (three non-obvious pieces)

1. **Register `AudioManager` (+ Kubriko `MusicManager`/`SoundManager`).** `Bullet.onAdded`
   calls `kubriko.get<AudioManager>()`. If it is not registered, that throws **inside**
   `ActorManagerImpl`'s `operationChannel` coroutine — whose `catch (_) {}` silently swallows
   the exception — so **every bullet's `add()` is dropped** and no hit ever lands. This was the
   true cause of `impacts=0`; `Ship` doesn't fetch `AudioManager`, which is why ships spawned
   fine and only *bullets* vanished. A fake `UserPreferences` with audio disabled keeps
   `AudioManager` from ever touching audio hardware headless.
2. **`ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false)`** — with no composed
   viewport the default cull judges every actor "far away" and never ticks it.
3. **Pump the engine's Main-thread flow collectors (option 1).** `ActorManager` /
   `CollisionManager` expose their actor/collidable/detector lists as
   `stateIn(scope + Dispatchers.Main, Eager)` over `flowOn(Dispatchers.Default)`. Headless
   there is no Compose/Swing-EDT pump, so those `.value` snapshots are racy/incomplete
   (collidables flickered 1/2/8 run-to-run) and `CollisionManager` never saw the actors. Fix:
   `Dispatchers.setMain(Dispatchers.Unconfined)` (Eager collectors then resume on the emitting
   Default thread) **+ a short per-tick drain** (`yield()`×4 + `delay(1)`) so the pipeline
   quiesces before the next tick reads collision state. With it, collidables stabilise (18/18
   hulls in the 9v9) and combat resolves — deterministically.

Also required (already known): `tickSource.start()` before ticking (runs
`KubrikoImpl.initializeInternal()` and flips `isRunning`); `tick()` → `onTick` →
`managers.onUpdate` runs synchronously on the caller thread.

## What the spike proved works headless

- Minimal manager set: `State`, `GameState`, `Actor`, `Collision`, `Viewport`, `Music`,
  `Sound`, `Audio` (+ auto `Metadata`). Sprite / Loading / Ui / Pointer / Persistence droppable.
- Ships spawn, move, navigate, close; the enemy `RandomAdmiral` commits squadrons; fire-control
  targets; turrets align + fire; bullets fly, collide, penetrate; ships are lost; the match
  resolves (VICTORY/DEFEAT, or the 10-min `NO_DECISION` timeout).
- **Determinism:** identical scenario + fresh manager set (same per-battle seed) → identical
  combat tally across runs. Strong early signal for R2.

## Carry-forward follow-ups (do in U2/U5, not blockers)

> **Update (2026-07-04, later):** R1 is RESOLVED (~300x) by the single-worker recipe in the
> addendum below; no Kubriko patch needed. R2's event-stream digest is still open (U2).

- **R1 throughput.** The per-tick `delay(1)` drain paces this at ~8.7x real time — below the
  ≥50x target. Options: drain every N ticks; replace `delay(1)` with a bounded
  "advance-until-quiescent" wait keyed off the operation channel / flow state; or (cleaner)
  a small Kubriko patch so `ActorManager.add` and the collidable/detector derivations are
  synchronous (the engine already has a scope-based `asStateFlow`), removing the pump entirely.
  Measure the projectile cost share here too (T2 input).
- **R2 formal proof.** Elevate the smoke-test to a byte-identical **event-stream digest**
  (U2/U4), and audit residual nondeterminism (map iteration, subscriber order) now that the
  async pipeline is quiesced per tick.

## Fold-backs (deferred until the harness lands, per plan)

`game_design.md` I3 (seeded per-consumer), `docs/ai_architecture.md` (`:tools:sim-runner` as a
second composition root), `docs/ai_workflows.md` ("run a sweep"). U2–U6 may now proceed.

## Addendum (2026-07-04, later): Kubriko 0.1.2 → 0.5.0 upgrade

The engine was upgraded to Kubriko 0.5.0 (with its forced toolchain train: Kotlin 2.4.0,
Compose MP 1.11.1, coroutines 1.11.0, KSP 2.3.9, hot-reload 1.1.1). Zero simulation-code
changes were needed; the headless recipe above survives unchanged (`operationChannel`
swallow, `asStateFlowOnMainThread`, `shouldPutFarAwayActorsToSleep`, `ManualTickSource`
are all identical in 0.5.0).

**Determinism correction to the claim above:** the "identical combat tally" result was
*scheduling luck*, not a guarantee. On 0.1.2, six same-seed runs produced `impacts=145`
every time; on 0.5.0 the same test jitters `impacts=150–154` (`shipsLost` stable at 13).
Draining to snapshot quiescence (allActors/collidables/collisionDetectors unchanged across
two consecutive windows) does **not** fix it and costs ~3x throughput — the race is inside
the engine's `Dispatchers.Default` batch processing, within the tick, not in cross-tick
visibility (`CollisionManagerImpl.onUpdate` reads the same Main-settled snapshots at both
tags).

**RESOLVED (same day, no Kubriko fork needed):** single-threading the whole pipeline fixes
both R1 and R2 harness-side, superseding the "synchronous-add Kubriko patch" idea. Recipe
piece 4: pin the coroutine scheduler to one worker
(`kotlinx.coroutines.scheduler.core.pool.size=1` + `max.pool.size=1`, jvmTest system
properties) and run the tick loop ON that worker (`runBlocking(Dispatchers.Default)`), so
engine coroutines interleave with ticks only at suspension points, in deterministic queue
order. The per-tick drain becomes pure `yield()`s (no wall-clock `delay(1)`). Result:
same-seed tallies identical on every run (now asserted in the test), the demo battle
byte-stable (`impacts=172 penetrations=69 shipsLost=15` @ tick 8960), and **~285–345x real
time** — R1 (≥50x) met, up from ~9x. The formal byte-identical event-stream digest remains
the U2 deliverable; carry this recipe into `:tools:sim-runner` (U5) as JVM args.

0.5.0 also brings direct harness-relevant goods: per-module `CLAUDE.md` docs (0.3.0),
consumer-facing zero-allocation collision extensions (`collidesWithAny`,
`firstCollisionWith`, 0.4.3), and allocation-free raycasts (`raycast`, `segmentCast`,
`raycastDistance`, 0.4.3–0.5.0) — see the upgrade commit message for the adoption
assessment.
