# Headless Sim Harness — U4 Battle Recorder & Log Schema (v1)

**Date:** 2026-07-04 · **Status:** DONE · **Plan:** `docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md` (U4)

The recorder ([`BattleRecorder`](../../tools/sim-runner/src/jvmMain/kotlin/jez/lastfleetprotocol/prototype/components/game/harness/BattleRecorder.kt) —
moved here from the game module's jvmTest by U5; the `battleStart.squadrons` shape was also corrected
in U5, see that note)
turns one headless battle into a **tick-stamped JSONL event stream** (the per-battle log) plus a
single **summary row** (the per-batch analysis unit, R4). The logs are the analysis API the agency
instrument (U6) and the battleplan matrix read.

## Design: explicit events, not inferred state

The three tactical signals U4 needs are **explicit `BattleEvent`s the sim emits at the transition**,
not values a recorder infers by reaching into live state:

- `OrderIssued` / `EngagementChanged` are emitted from `Squadron.issue`/`engage`/`disengage` — the
  single funnel *every* order and lock-on flows through (player UI, enemy admiral, and the squadron
  tick all call these), so no transition is missed and none is inferred.
- `PositionSample` is emitted from `GameStateManager.tickSquadrons` on the loop's own sim-time
  cadence (`POSITION_SAMPLE_INTERVAL_MS`, ~1 s) — the cadence belongs to the loop, so no observer
  has to poll actor state.

`BattleEvents` gained a `BattleEvent` supertype over the existing `ImpactEvent` family plus the
three tactical types, and a `subscribeAll((BattleEvent) -> Unit)` alongside the unchanged
impact-only `subscribe`. The recorder subscribes once via `subscribeAll` and switches over the whole
family; it holds **no squadron/ship references** and does no diffing. The only state reads are two
one-shot framing snapshots the *harness* hands it (opening roster, closing survivors).

**Why this way (reversing an earlier "observe, don't emit" draft):** explicit events keep the
recorder decoupled from sim internals, and the same events are what the **UI** will react to later
(order flashes, engagement indicators, squadron blips) — the reason `BattleEvents` exists ("radar
now, sound later"). It costs a `Squadron.teamId` field and emit calls at the transitions.

**R7 stays absolute.** Emission is additive: the shipped game has no `subscribeAll` subscriber, so
the tactical events broadcast to nothing (a no-op iteration of an empty list), and `emit(ImpactEvent)`
still reaches the impact-only subscribers exactly as before. Verified end-to-end: the same seed
produces a **byte-identical impact stream** (impacts/damage/losses unchanged) with the tactical
events layered on top. The idempotent-transition guards added to `engage`/`disengage` preserve
observable behaviour (setting a state to its current value was already a no-op).

## Determinism

Every line is a pure function of the (deterministic) tick number, squadron state, and event stream,
so two same-`(scenario, seed)` runs produce **byte-identical JSONL** — the recorder's own
replay-identity guarantee, one level above U2's impact-only digest. Enforced by
`BattleRecorderTest.sameSeedReplaysByteIdenticalJsonl`. A minimal, locale-free JSON writer (compact,
insertion-order keys, floats rounded to 2 dp) keeps the bytes stable without a serialization plugin.

## Log schema — v1 (`BattleRecorder.SCHEMA_VERSION`)

Per-battle JSONL: one JSON object per line, `battleStart` first, `summary` last. Every event line
carries `"t"` (sim tick; 16 ms/tick). `side` is `"player"` | `"enemy"`. Positions are canonical
scene metres (`SceneOffset.x/y.raw`), rounded 2 dp.

| `type`         | Source            | Fields (beyond `t`, `type`) |
|----------------|-------------------|-----------------------------|
| `battleStart`  | harness (roster)     | `schema`, `scenario`, `seed`, `squadrons[]` (each `{id, side, role, members, order}`) |
| `position`     | `PositionSample`     | `side`, `squadron`, `x`, `y`, `members` — every surviving squadron once per ~1 s of sim time (`POSITION_SAMPLE_INTERVAL_MS`) |
| `order`        | `OrderIssued`        | `side`, `squadron`, `order` (`StandingOrder`), `prev` — one per **issuance** (re-tasks to the same order included) |
| `engagement`   | `EngagementChanged`  | `side`, `squadron`, `state` (`Engaged`/`Unengaged`), `target` (squadron id, nullable), `orbit` (`Clockwise`/`CounterClockwise`, nullable), `prev` |
| `impact`       | `BattleEvents`    | `kind` (`ricochet`/`deflect`/`penetrate`), `shooter`, `struck`, `x`, `y`, `damage` (penetrate only) |
| `shipLost`     | `BattleEvents`    | `side`, `ship` (stable name), `class`, `cause` (`DestructionCause`), `x`, `y` |
| `systemChange` | `BattleEvents`    | `side`, `ship`, `system` (`InternalSystemType`), `state` (`DamageState`), `systemId`, `x`, `y` |
| `volatile`     | `BattleEvents`    | `side`, `ship`, `radius`, `x`, `y` |
| `summary`      | battle end        | see below (also the batch row) |

### `summary` row (per battle → one line of the batch `summary.jsonl`, U5)

`schema`, `scenario`, `seed`, `result` (`VICTORY`/`DEFEAT`/`NO_DECISION`/null), `durationTicks`,
`durationMs`, `playerSurvivors`, `enemySurvivors`, `survivorsByClass` (`"side/class" → n`),
`lostByClass`, `impacts`, `ricochets`, `deflects`, `penetrations`, `systemChanges`,
`volatileDetonations`, `shipsLost`, `ordersByPlayer`, `ordersByEnemy`, `engagementChanges`,
`damageDealtByPlayer`, `damageDealtByEnemy`. The impact sub-counts partition `impacts`.

### Sample (demo-9v9, seed `0x5EED`, v1)

```jsonl
{"t":0,"type":"battleStart","schema":1,"scenario":"demo-9v9","seed":24301,"squadrons":[{"id":"player-top-wing","side":"player","role":"gunship wing","members":3,"order":"Ready"}, ...]}
{"t":1,"type":"position","side":"player","squadron":"player-top-wing","x":-2733.33,"y":-1000,"members":3}
{"t":306,"type":"order","side":"enemy","squadron":"enemy-top-wing","order":"AttackFlank","prev":"Ready"}
{"t":995,"type":"engagement","side":"player","squadron":"player-cruiser","state":"Engaged","target":"enemy-top-wing","orbit":"CounterClockwise","prev":"Unengaged"}
...
{"type":"summary","schema":1,"scenario":"demo-9v9","seed":24301,"result":"VICTORY","durationTicks":9934,"durationMs":158944,"playerSurvivors":4,"enemySurvivors":0,"survivorsByClass":{"player/fighter":3,"player/frigate":1},"lostByClass":{"enemy/cruiser":1,"enemy/fighter":6,"enemy/frigate":2,"player/cruiser":1,"player/fighter":3,"player/frigate":1},"impacts":182,"ricochets":2,"deflects":20,"penetrations":75,"systemChanges":62,"volatileDetonations":9,"shipsLost":14,"ordersByPlayer":0,"ordersByEnemy":63,"engagementChanges":29,"damageDealtByPlayer":895,"damageDealtByEnemy":3966}
```

That one battle already shows the U6 signal in raw form: **`ordersByPlayer:0` vs `ordersByEnemy:63`**
— player squadrons auto-engage on their `Ready` order and issue nothing (the passive baseline),
while the enemy admiral actively re-tasks 63 times. (The impact stream — `impacts:182`, damage,
losses — is byte-identical to the pre-emission build; only the tactical events are new: R7.)

## Deferred / follow-ups

- **Damage by weapon class** (R4 wish-list): `ImpactEvent.Penetrate` carries `damage` and shooter
  side but **not** weapon class, so the summary buckets damage by *side* only. A per-class split
  needs a `weaponClass` field on the penetrate event — a sim change to coordinate with Phase B; not
  taken in U4 to keep additions to the bus minimal.
- **Promotion for U5:** move `BattleRecorder` (+ `HeadlessBattleHarness`) out of `jvmTest` into a
  main source set the `:tools:sim-runner` module can depend on. The recorder is already
  dependency-light; the harness's `Dispatchers.setMain` (a `kotlinx-coroutines-test` API) is the
  only jvmTest coupling to resolve.

## Verification

Full `:features:game:impl:jvmTest` green, incl. `BattleRecorderTest` (readable-story sanity read,
harness-tally reconciliation, byte-identical same-seed replay, two-row batch shape), the ~18
pure `Squadron`/AI unit tests (which now exercise the emit path with no subscriber), `BattleEventsTest`
(dual-list bus, `subscriberCount`/reset lifecycle preserved), and the U2/U3 determinism suites
(impact stream unchanged — R7).
