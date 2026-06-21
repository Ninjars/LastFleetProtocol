---
title: Managers resolved from more than one injection site must be @Singleton
date: 2026-06-19
category: docs/solutions/best-practices/
module: composeApp (di/AppComponent) + features/game/impl (managers)
problem_type: best_practice
component: service_object
severity: high
applies_when:
  - adding a custom kotlin-inject @Inject manager that the engine ticks AND a ViewModel/use-case drives
  - a manager's per-frame onUpdate runs but its state looks empty/stale
  - state mutated through one path (VM, command surface) never reaches the ticked instance
  - giving an existing single-consumer manager a second consumer
tags: [kotlin-inject, dependency-injection, singleton, scoping, kubriko, managers, mvi, kmp, game-state]
---

# Managers resolved from more than one injection site must be @Singleton

> **Note on `component:`** — the `component` enum is Rails-shaped. `GameStateManager` is a stateful
> engine-side domain object that is also driven by the MVI ViewModel layer; `service_object` is the
> closest analogue. Update if a game/manager enum is added.

## Symptom

A Kubriko `Manager` subclass appears wired correctly: it's in the `KUBRIKO_GAME` manager list, its
`onUpdate` runs every frame, and the ViewModel calls its methods (selection, orders, spawn) without
error. Yet the per-frame logic reads **empty/stale state**: in the Phase 2 squadron work, ships fired
but never moved and the enemy never manoeuvred, even though selection, the command panel, and the
radar symbology all worked. Diagnostic `println`s inside the per-frame tick never printed (they were
iterating empty collections on the ticked instance).

## Root cause

`GameStateManager` was annotated `@Inject` only — **not `@Singleton`** — but it was resolved from
**three** injection sites: the `gameKubriko` provider (added to the engine's manager list → the
instance whose `onUpdate` the engine ticks), `GameVM`, and `SetGamePausedUseCase`.

kotlin-inject creates a **fresh instance per resolution** for an unscoped `@Inject` class. So there
were two live `GameStateManager`s:

- **VM instance** — `startScene` spawned ships (into the *shared* `@Singleton` `ActorManager`, so
  combat still worked), built the squadron bindings, registered the `InputController`, and handled
  orders + selection + the radar snapshot provider. All squadron state lived here.
- **Engine instance** — the one the manual tick actually called `onUpdate` on. Its squadron bindings
  were **empty**.

The per-frame squadron tick + RandomAdmiral ran on the empty engine instance → no member ever
received a command or a `moveTo`, and the admiral had no squadrons to order. Everything that read
state via the VM instance (selection, panel, radar) looked fine; only the *ticked* behaviour was dead.

This was a latent hazard that became fatal in Phase 2: pre-Phase-2 the second consumer
(`SetGamePausedUseCase`) only routed pause through the shared `@Singleton` `StateManager`, so which
`GameStateManager` instance it hit didn't matter. Phase 2 made the VM instance own state the engine
instance needed to read — and the split surfaced.

## The rule

**A custom `@Inject` manager must be `@Singleton` if it is resolved from more than one injection
site.** Otherwise each consumer gets its own instance and shared state silently diverges.

This matches the established pattern in this codebase — confirmed across every game manager:

| Manager | Injection sites | Annotation |
|---|---|---|
| `UiManager` | 1 (gameKubriko only) | `@Inject` only — correct, single instance regardless |
| `LoadingManager` | 3 | `@Singleton @Inject` |
| `AudioManager` | 4 | `@Singleton @Inject` |
| `GameStateManager` | 3 (gameKubriko + GameVM + SetGamePausedUseCase) | `@Singleton @Inject` (this fix) |

`@Singleton` is `jez.lastfleetprotocol.prototype.di.Singleton`, the scope on the `@Singleton @Component
AppComponent`. Engine managers from the Kubriko factories use the sibling form
`@Singleton @Provides fun x() = X.newInstance(...)`; custom `@Inject` manager *classes* carry
`@Singleton` on the class itself (as `LoadingManager`/`AudioManager` do).

The single-consumer exception is real: `UiManager` stays `@Inject`-only because nothing but the
engine list resolves it. The moment a second consumer is added, it must be promoted to `@Singleton`.

## Fix

```kotlin
@Singleton            // <-- add; jez.lastfleetprotocol.prototype.di.Singleton
@Inject
class GameStateManager(
    ...
)
```

## How to verify / catch it next time

- **Before adding a second consumer** of any `@Inject` manager, check its annotation — promote to
  `@Singleton` if it isn't already.
- **When a ticked manager's `onUpdate` runs but its state is empty:** suspect a second, unticked
  instance. A throttled log of identity + collection sizes at `onUpdate` entry confirms it fast
  (engine instance shows `size == 0` while the VM instance holds the data).
- A lightweight guard test could assert every `Manager` subclass under `managers/` that is referenced
  by both `AppComponent`'s Kubriko list and any VM/use-case carries `@Singleton`.

## Related

- [[plan-deepening-patterns-2026-04-17]] — sealed-state + exhaustive `when` for the squadron order
  model this manager ticks.
