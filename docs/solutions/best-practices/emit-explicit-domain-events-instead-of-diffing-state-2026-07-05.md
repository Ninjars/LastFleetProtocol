---
title: "Emit explicit domain events at the transition; don't infer state changes from an observer"
date: 2026-07-05
category: docs/solutions/best-practices
module: features/game/impl (combat / squadron / managers)
problem_type: best_practice
component: service_object
severity: medium
applies_when:
  - "an observer/recorder needs to know when domain state changed (order issued, engagement, position)"
  - "you are tempted to diff or poll live state each tick to infer transitions"
  - "a single mutation funnel exists where all transitions of a kind pass through"
  - "the change must stay additive so existing consumers and shipped behaviour are unchanged"
related_components:
  - testing_framework
tags:
  - domain-events
  - event-driven
  - decoupling
  - observer-pattern
  - additive-api
  - single-funnel
  - deterministic-sim
  - kubriko
---

# Emit explicit domain events at the transition; don't infer state changes from an observer

> **Note on `component`:** the schema's `component` enum is Rails-centric; the real subject here is a
> Kotlin event bus (`BattleEvents`) plus the `Squadron.issue`/`engage`/`disengage` mutation funnel.
> `service_object` is the least-wrong fit (a shared domain/observability service), not a Rails service.

## Context

While implementing the U4 battle recorder for the headless sim harness, the first draft made the
recorder *infer* tactical activity by reaching into live simulation state each tick: it diffed
`Squadron.order` and `Squadron.combatState` against the previous tick's snapshot to guess "an order
was issued" / "engagement changed," and read live squadron anchors to synthesise position samples.
The pitch for that draft was "zero `commonMain` changes."

The maintainer reversed it, for two reasons:

1. **The observer shouldn't reach out and read live state to infer changes** — it entangles the
   recorder with the producer's internals (which fields to poll, how to interpret a delta), making
   the observer brittle and the coupling implicit.
2. **Explicit events are reusable** — the same `OrderIssued` / `EngagementChanged` / `PositionSample`
   events the recorder logs can later drive UI (order flashes, engagement indicators, squadron
   blips). A diff living inside the recorder helps nothing else.

The recorder is now purely event-driven; its own docstring states it "never reaches into live
squadron/ship state to *infer* what happened. Every tactical signal it logs is an explicit event the
sim emits at the transition."

## Guidance

**Principle: prefer emitting an explicit domain event at the point of a state transition over having
an observer poll or diff live state to infer what changed.**

Sub-principles:

- **Emit from the single funnel** every mutation passes through, so no transition is missed and none
  is double-emitted. Orders flow only through `Squadron.issue`; that is where `OrderIssued` fires.
- **Make emission additive and non-breaking.** Introduce a supertype over the existing event family
  and add a *parallel* subscribe API; leave the old surface untouched. Here that satisfied a hard
  "zero behavioural impact on the shipped game" rule (R7): with no `subscribeAll` subscriber, the new
  tactical events broadcast to nothing and the impact stream stayed byte-identical for a fixed seed.
- **Emit only on genuine change** (idempotent-transition guards) so the stream stays deterministic
  and quiet.
- **Explicit beats diffing on fidelity:** a per-tick diff sees only *net* state; emission at the
  transition captures every issuance (including same-order re-issues) and intermediate transitions a
  diff would collapse.

**Before — observer infers (rejected):**

```kotlin
// recorder, each tick — entangled with Squadron internals
if (squadron.order != prevOrder[squadron.squadronId]) {
    logOrder(squadron.squadronId, squadron.order)   // net-only; misses re-issues
    prevOrder[squadron.squadronId] = squadron.order
}
```

**After — producer emits at the funnel (`Squadron.issue`):**

```kotlin
fun issue(newOrder: StandingOrder) {
    if (isEliminated()) return
    val previousOrder = order
    val previousState = combatState
    order = newOrder
    combatState = CombatState.Unengaged
    BattleEvents.emit(OrderIssued(teamId, squadronId, order, previousOrder, anchor()))
    // a new order breaks any lock — surface that as an explicit change too
    if (previousState != combatState) {
        BattleEvents.emit(EngagementChanged(teamId, squadronId, combatState, previousState, anchor()))
    }
}
```

`engage` / `disengage` guard the idempotent case explicitly so no-ops emit nothing:

```kotlin
if (next == previousState) return  // idempotent re-lock — no state change, no event
```

**Additive supertype + parallel bus** (existing `ImpactEvent` consumers untouched):

```kotlin
sealed interface BattleEvent
sealed interface ImpactEvent : BattleEvent { /* existing family, unchanged */ }
data class OrderIssued(/* teamId, squadronId, order, previousOrder, anchor */) : BattleEvent

object BattleEvents {
    private val impactSubscribers = mutableListOf<(ImpactEvent) -> Unit>()
    private val battleSubscribers = mutableListOf<(BattleEvent) -> Unit>()

    fun subscribe(s: (ImpactEvent) -> Unit)    { impactSubscribers += s }  // old, unchanged
    fun subscribeAll(s: (BattleEvent) -> Unit) { battleSubscribers += s }  // new

    fun emit(event: ImpactEvent) { dispatchImpact(event); dispatchBattle(event) } // fans out to both
}
```

The observer then consumes one stream with a single switch and **no state reads**:

```kotlin
fun onBattleEvent(event: BattleEvent) = when (event) {
    is ImpactEvent       -> onImpact(event)
    is OrderIssued       -> { /* log */ }
    is EngagementChanged -> { /* log */ }
    is PositionSample    -> { /* log */ }
}
```

## Why This Matters

- **Decoupling.** The observer no longer knows *which* fields mean "a change" or how to interpret a
  delta. It receives a typed event describing the transition (`order`, `previousOrder`, `anchor`).
  The producer owns the meaning of its own state changes.
- **Reusability.** The event is a first-class domain fact, not a recorder-private inference. The same
  `OrderIssued` stream can flash an order indicator in the UI later — no second code path.
- **Determinism and fidelity.** Every logged line is a pure function of the deterministic tick number
  and the deterministic event stream, so same-`(scenario, seed)` runs produce byte-identical output.
  Emitting at the transition also captures re-issues and intermediate states a net per-tick diff
  silently drops (in this battle, order events rose 52→63 and engagement changes 21→29 once emitted
  explicitly rather than diffed).
- **Additive / non-breaking.** The supertype-plus-`subscribeAll` shape lets new signals ride an
  existing bus while existing consumers compile and behave identically — proven by a byte-identical
  impact digest under R7.

## When to Apply

Prefer an explicit emitted event when:

- The change carries **semantics an observer would otherwise re-derive** (a re-task vs. a same-order
  refresh; a lock broken *because* a new order arrived).
- **Every occurrence matters**, including repeats and intermediate transitions a net diff would
  collapse.
- There is a **single funnel** all mutations pass through, so one emission call covers every path.
- **More than one consumer** wants the signal now or plausibly later (recorder + UI + sound).

Polling / diffing (or a periodic emitted snapshot) is fine when:

- You genuinely want a **periodic snapshot on the loop's own cadence**, not per-transition — this is
  why `PositionSample` is emitted by the sim loop (`GameStateManager`, `POSITION_SAMPLE_INTERVAL_MS`)
  rather than on every position mutation. The cadence belongs to the producer, but it is still
  *emitted*, not polled by the observer.
- The producer is third-party / unmodifiable and cannot be given an emission seam.
- The state has no meaningful "transition" (continuous quantities read once for a report).

## Examples

**Before — recorder diffing live state (rejected).** The recorder held per-squadron previous-order /
previous-combat-state maps and reached into `Squadron.order`, `Squadron.combatState`, and
`Squadron.anchor()` every tick to infer and synthesise order/engagement/position records.

**After — sim emits, recorder consumes.**

- `Squadron.issue` / `engage` / `disengage` emit `OrderIssued` / `EngagementChanged` at the
  transition, guarded so idempotent no-ops emit nothing (snippets above). `Squadron` gained a small
  dependency on `BattleEvents` and a `teamId` field to stamp events — acceptable coupling that
  mirrors the pre-existing pattern where the `Bullet` actor already emits `ImpactEvent`s.
- `GameStateManager` emits `PositionSample` on a fixed sim-time cadence from its tick loop.
- `BattleRecorder.onBattleEvent` is a single `when` over `BattleEvent`; its only live-state reads are
  two harness-supplied one-shot framing snapshots (`onBattleStart` roster, `onBattleEnd` survivors),
  not the ongoing stream.

Source files:

- `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/combat/BattleEvents.kt`
- `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/squadron/Squadron.kt`
- `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/managers/GameStateManager.kt`
- `features/game/impl/src/jvmTest/kotlin/jez/lastfleetprotocol/prototype/components/game/harness/BattleRecorder.kt`

## Related

- `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md` — **companion, with a
  distinction to hold.** Its Pattern A ("sealed-state lifecycle hook with in-handler branching")
  argues one generic `onLifecycleTransition(sealed state)` seam that a subscriber *interprets* is
  right for an **intra-class lifecycle with a single co-located consumer**. This doc is the
  cross-cutting complement: for **genuinely decoupled consumers** (a recorder in jvmTest, the UI, a
  future sound layer) prefer **explicit named domain events**, which the older doc explicitly
  reserves that case for. Different consumer topologies, not a contradiction.
- `docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md` — origin (U4 battle recorder); the
  reversal is recorded in the U4 outcome note.
- `docs/playtest-notes/2026-07-04-headless-sim-harness-u4-recorder.md` — the recorder's JSONL schema
  (v1) and the R7 / byte-identical-impact-stream verification.
- `docs/ai_kubriko_constraints.md` — the R7 (zero shipped-behaviour change), determinism, and
  additive-only constraints this pattern must satisfy.
