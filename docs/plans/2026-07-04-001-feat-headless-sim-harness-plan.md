---
title: "feat: Headless AI-vs-AI Simulation Harness"
type: feat
status: U6 DONE — baseline sweep + agency delta v0 (report `docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md`). Player-admiral seam (passive/random/scripted), R7 byte-identical. Headline: on a mirrored 9v9, issuing orders is worth ~+38–46 win-rate pts over passive (16%→62%); scripted-v0 underperforms random. Mirror engine is FAIR (same-order-stream control = 54/46 ≈ 50/50; the 62/38 was an order-stream sampling artifact, not an engine bias). ALL SIX UNITS COMPLETE — plan done.
date: 2026-07-04
origin: conversation 2026-07-04 (highest-impact priorities); companion to
  docs/brainstorms/2026-07-04-battleplans-doctrine-requirements.md
---

> **U1 outcome (2026-07-04): GO.** A full 9v9 battle runs to a combat-decided result headless
> (`DEFEAT, impacts=171, penetrations=67, shipsLost=15`) and is deterministic (same seed twice →
> identical tally). No simulation code changed (R7 holds). The headless recipe (all harness-side
> wiring): register `AudioManager` (+ Kubriko Music/Sound) so `Bullet.onAdded` doesn't throw and
> get its `add()` silently dropped; `ActorManager(shouldPutFarAwayActorsToSleep = false)`;
> `tickSource.start()` before ticking; and pump the engine's `Dispatchers.Main` flow collectors
> (`setMain(Unconfined)` + a short per-tick drain) so the collision snapshots materialize.
> Full write-up: `docs/playtest-notes/2026-07-04-headless-sim-harness-u1-spike.md`; reproduction:
> `features/game/impl/src/jvmTest/.../harness/HeadlessBattleSpikeTest.kt`.
> **Two follow-ups fold into U2/U5, not blockers:** (R1) the per-tick drain paces it at ~8.7×
> (below 50×) — tune the drain or patch Kubriko's `add`/collidable derivation to be synchronous;
> (R2) elevate the determinism smoke-test to a byte-identical event-stream digest. U2–U6 may
> proceed.

# Headless AI-vs-AI Simulation Harness

## Overview

A JVM CLI that runs batches of complete battles with no UI, at uncapped speed, from
serialized initial conditions matching real player battles, emitting machine-readable logs
for agentic analysis. It turns the project's statistical design questions — damage pacing
(I4), TTK tuning, snowballing, the Phase 2 passivity confound, and eventually the battleplan
matchup matrix — into measurable sweeps instead of solo live playtests.

**Why now:** Phase 3's open questions are statistical, not perceptual. A single human
playtest cannot distinguish "badly tuned" from "wrongly designed." Phase 2's checkpoint
verdict (INCONCLUSIVE on agency — passive play viable) explicitly waits on an instrument
that can measure whether intervention beats non-intervention. This is that instrument.

**Why it's cheap:** the architecture scan (see Context & Research) found the hard parts
already exist: `KUBRIKO_GAME` runs on a `ManualTickSource` (tick control is already
decoupled from the render loop), simulation consumes integer `deltaMs` with no wall-clock
usage, all RNG is constructor-injected seeded `Random`, squadron/admiral/AI logic is plain
Kotlin already tested headlessly in jvmTest, and a `BattleEvents` observer bus already
carries impact/loss events. The harness is mostly *wiring*, plus one genuine unknown (U1).

## Requirements

- **R1. Headless & fast.** A battle runs to completion with no Compose host, no rendering,
  no audio, driven by fixed-timestep manual ticks. Target ≥ 50× real time per battle
  (a 5-minute battle in ≤ 6 s), measured in U1 and treated as a budget thereafter.
- **R2. Deterministic replay.** `(scenario, seed) → identical event stream`, verified by
  digest comparison in CI. A master seed propagates to every RNG consumer (admirals, impact
  resolvers, spread). Divergent seeds must produce divergent battles (no accidental
  seed-sharing that collapses variance).
- **R3. Scenario parity.** Initial conditions are the *same* serialized scenario format the
  game loads (extending `Scenario`/`SpawnSlotConfig` presets, e.g. `DemoScenarioPreset`,
  `CommandPhase2Preset`). A harness battle is a real battle; no parallel format that can
  drift.
- **R4. Two-layer output.** Per battle: a JSONL event log (tick-stamped orders, engagement
  transitions, impacts, module damage, crits, sinkings, position samples at a fixed cadence).
  Per batch: one summary row per battle (winner, duration, survivors and tonnage by side,
  damage dealt by weapon class, event counts) so a 200-battle sweep is analyzable without
  opening 200 logs.
- **R5. Batch CLI.** One command: scenario file(s) × seed range × tick budget → output
  directory. Runs N battles unattended; deterministic given inputs.
- **R6. Baseline metrics + the agency instrument.** A first sweep establishes sanity
  baselines (side symmetry on mirrored fleets, TTK distribution vs the 30–90 s anchor,
  battle duration vs the ~5 min anchor) and implements **agency delta v0**: win rate of an
  order-issuing admiral vs a passive one (no orders after spawn) on the same scenario/seeds.
  This is the number the Phase 2 re-test and the battleplan phase (R19 there) build on.
- **R7. Zero behavioural impact on the shipped game.** Additive only. Seed plumbing must
  preserve current default behaviour; no simulation code paths fork on "headless mode."

## Scope Boundaries

- **No replay viewer / visualization** — logs only. (A radar-view replay of a logged battle
  is an attractive future tool; explicitly out.)
- **No auto-tuner / optimization loop** — the harness measures; it does not search parameter
  space. Optimization workflows can sit on top later.
- **No battleplan content** — that is the companion brainstorm; this plan only promises the
  instrumentation battleplans will consume.
- **T2 (salvo aggregation) is decided** (individual sim ratified —
  `docs/brainstorms/2026-07-04-t2-salvo-aggregation-decision.md`); U1/U5 report per-battle
  projectile cost share to feed that record's perf guardrail (semantics-preserving
  optimizations only if the budget is missed).
- **No Android/mobile target** — JVM desktop CLI only.
- **In-process parallelism is optional** — v1 may run battles sequentially; at ≥50× real
  time, 100 battles ≈ ≤ 10 min, acceptable. Parallel workers only if isolation is proven
  trivial (see Open Questions).

## Context & Research

Architecture facts (verified 2026-07-04):

- **Tick control:** `KUBRIKO_GAME` is created with a `ManualTickSource`
  (`composeApp/.../di/AppComponent.kt` ~L245–312); managers receive
  `update(deltaTimeInMilliseconds: Int)`. `GameStateManager.tickSquadrons()` advances
  squadron state machines on integer `deltaMs`. **No wall-clock usage in simulation.**
- **Pure-Kotlin sim layer:** `Squadron`, `RandomAdmiral`, `BasicAI`
  (`features/game/impl/.../squadron/`, `.../ai/`) have no Kubriko dependency and are already
  covered by ~18 jvmTest files instantiating them directly (`RandomAdmiralTests`,
  `SquadronOrderTransitionTests`, `ClusterAndMoveTests`, …).
- **Engine-coupled layer:** `Ship` (Kubriko `Dynamic`, registers with `ActorManager` across
  lifecycle Active → LiftFailed → Destroyed), `Bullet` (`Dynamic`, `Visible`,
  `CollisionDetector` — the collision path *is* the damage path), `Turret` (Kubriko `Actor`).
  This is the layer U1 must prove runs without a composition host.
- **RNG:** all seeded-`Random` constructor params (`RandomAdmiral`,
  `KineticImpactResolver`, `ArcDamageRouter`); no `Random.Default`, no
  `currentTimeMillis`. Missing piece: a single master-seed entry point through DI —
  tests pass `Random(seed)` directly; the app currently wires defaults.
- **Events:** `BattleEvents` (`features/game/impl/.../combat/BattleEvents.kt`) — sealed
  `ImpactEvent` (`Ricochet`/`Deflect`/`Penetrate`/`ShipLost`), subscribe/unsubscribe,
  emission from `Bullet` collision and lifecycle transitions. Orders and engagement-state
  changes are **not** yet on the bus.
- **Scenarios:** `Scenario`/`SpawnSlotConfig` are `@Serializable`; `DemoScenarioPreset` is
  a symmetric AI-vs-AI 9v9; `CommandPhase2Preset` is the player-vs-RandomAdmiral setup.
- **Module fit:** a new `:tools:sim-runner` JVM module is clean — depends on
  `:components:game-core:api` + `:features:game:impl`. Note this *is* a deliberate exception
  to "only :composeApp wires impl modules": the runner is a second composition root, not a
  feature; record it in `docs/ai_architecture.md`.
- **Coordination (updated 2026-07-04):** Phase 3 merged to `main` 2026-07-03 (through U11 —
  AP/HE split, directional armour, two-texture loss), so the damage path and any Phase 3
  additions to `BattleEvents` are stable to build against. Re-survey the event surface at U4
  before designing the log schema. Phase 3's numeric-feel playtest passed pre-merge, but its
  balance surface (TTK bands, damage pacing, stalemate tendency) has only been smoke-tested —
  sweeping it is the harness's first customer, alongside the queued spinal-weapons plan.

## Implementation Units

### U1 — Spike: one headless battle (go/no-go)

Stand up a JVM `main` that builds the game's manager set without a Compose host, loads
`DemoScenarioPreset` (AI vs AI), and drives `ManualTickSource` at fixed 16 ms ticks until a
side wins or a tick budget expires. Print outcome + ticks/sec.

- **The one real unknown:** do `Ship`/`Bullet`/`Turret` actors and the collision/damage path
  run under `ActorManager` with no viewport/composition? Fallback ladder if not:
  (a) instantiate only the managers the sim needs (drop Sprite/Music/Sound/PointerInput);
  (b) stub `ViewportManager`; (c) escalate — if the collision core itself cannot run
  headless, stop and reassess (that would also block CI-testing Phase 3's impact model,
  so it is worth knowing immediately).
- **Exit criteria:** battle completes headless; ticks/sec measured against R1; obstacles
  documented. **A failed U1 stops the plan** (v1 lesson: don't build on unvalidated ground).

### U2 — Determinism: master seed + replay-identity test — ✅ DONE (2026-07-04)

Thread a single master seed from the entry point through DI/factories to every RNG consumer
(derive per-consumer sub-seeds, e.g. `masterSeed xor consumerTag`, so consumers stay
decorrelated). Add a jvmTest: same scenario+seed twice → identical event-stream digest;
different seeds → different digests. Audit residual nondeterminism (map iteration order,
float accumulation, subscriber ordering).

- **Exit criteria:** digest test green in CI; default game behaviour unchanged (R7).
- Resolves design-doc **I3** (RNG model → per-consumer seeded) — fold back on completion.

> **Outcome (2026-07-04): DONE.** `GameStateManager.startScene(slots, masterSeed: Long? = null)`
> is the seam. When a master seed is supplied, `BattleSeeds.derive(seed, Consumer)` splits it (via
> the existing `CombatRandom.mixSeed` SplitMix64 finalizer) into decorrelated sub-seeds for the two
> stochastic subsystems: `CombatRandom` (per-projectile impact resolution) and the enemy
> `RandomAdmiral` (order stream — previously pinned to a constant `DEFAULT_SEED`, so the seed now
> reaches it too). **R7 held:** with no master seed the shipped game keeps its exact per-battle
> `nextBattleSeed` lifecycle and the admiral's own default seed — the override is purely additive,
> no headless/mode fork, full `:features:game:impl:jvmTest` suite green.
> **R2 met** by `MasterSeedDeterminismTest` over a 64-bit FNV-1a fold of the ordered, tick-stamped
> `ImpactEvent` stream (in the shared `HeadlessBattleHarness`, extracted from the U1 spike):
> same seed `0x5EED` → identical digest `74002f80409d` (137 impacts, 10 lost) twice; seed `0xBEEF`
> → `635b5e722b41` (88 impacts) — the seed genuinely reaches every consumer, no variance collapse.
> Residual-nondeterminism audit: the single-worker recipe (U1 piece 4) already fixes async
> interleave order; `BattleEvents` subscriber list is insertion-ordered; no `Random.Default` /
> wall-clock in sim; sub-seed derivation is integer-only (cross-platform). The full JSONL recorder
> (order/engagement/position events) is U4 — U2's digest rides the existing impact stream.

### U3 — Scenario input: serialized initial conditions — ✅ DONE (2026-07-04)

CLI accepts a scenario JSON (the game's own `Scenario` format, extended if squadron/admiral
config needs it), seed or seed-range, and tick budget. Presets exportable to JSON so the
harness corpus starts from exactly the battles the player sees (R3).

- **Exit criteria:** the same file drives a harness battle and loads in-game; format
  version bumped per existing convention.

> **Outcome (2026-07-04): DONE.** The harness now runs battles from the game's *own* serialized
> `Scenario`, with no schema change — a v2 scenario already fully expresses an AI-vs-AI battle
> (slots are the whole story; `terrain` is a reserved placeholder), so **no `formatVersion` bump**
> was warranted (the convention is "bump only on a breaking schema change"; version discipline
> already lives at the load boundary). Seed and tick budget stay *run* parameters (the U5 CLI's
> job), deliberately kept out of the scenario file so a harness scenario file is byte-for-byte the
> same artifact the game loads (R3).
> **New seam:** `ScenarioJson` (`:components:game-core:api`) is the single encode/decode codec —
> `decode` enforces the supported version at the read site. `FileScenarioRepository` was folded
> onto it (pure dedup: `ScenarioJson.format` matches its historical `Json` config byte-for-byte, so
> on-disk bytes and the null-on-error / loud-reject behaviour are unchanged — R7). `ScenarioPresets`
> lifts `DemoScenarioPreset` / `CommandPhase2Preset` into named `Scenario`s (the corpus seed).
> **Harness entry points:** `HeadlessBattleHarness.run(scenario)` and `runFromJson(source, json, …)`
> (decode-then-run, same path as an in-game load). **Corpus:** committed
> `features/game/impl/src/jvmTest/resources/scenarios/{demo-9v9,command-phase-2}.json`, byte-pinned
> to `ScenarioJson.encode(preset)` by a self-generating golden test (delete a file + re-run to
> regenerate). **Tests:** `ScenarioPresetsTest` (pure round-trip + legacy-version reject) proves
> format faithfulness = "loads in-game"; `ScenarioInputTest` proves the encoded scenario drives a
> combat-decided battle (`runFromJson`, 12k-tick budget) and replays byte-identically under a fixed
> seed (JSON-fed battles inherit U2's determinism). Full `:features:game:impl:jvmTest`,
> `:components:game-core:api:jvmTest`, `:features:scenario-builder:impl:jvmTest` green.

### U4 — Battle recorder: JSONL events + summary row — ✅ DONE (2026-07-04)

A recorder subscribes to `BattleEvents` and writes tick-stamped JSONL. Add the missing
emissions the analysis needs: `OrderIssued` (admiral → squadron, incl. which admiral),
`EngagementChanged` (Unengaged↔Engaged, target squadron), periodic `PositionSample`
(configurable cadence, default ~1 s of sim time). Emit a final summary record (R4 fields) +
a batch-level `summary.jsonl`.

- **Exit criteria:** schema documented in the plan's companion note (versioned); log of a
  known battle passes a sanity read (events reconstruct the battle's story).
- Keep additions to `BattleEvents` minimal — coordinate with Phase B (see Context).

> **Outcome (2026-07-04): DONE.** `BattleRecorder`
> (`features/game/impl/src/jvmTest/.../harness/BattleRecorder.kt`) turns one headless battle into a
> tick-stamped JSONL event stream + one summary row. **Design — explicit events, not inferred state**
> (per Jez, reversing a first "observe, don't emit" draft that diffed squadron state): the three
> tactical signals are real `BattleEvent`s the sim emits at the transition. `OrderIssued`/
> `EngagementChanged` fire from `Squadron.issue`/`engage`/`disengage` — the single funnel all orders
> and lock-ons flow through — and `PositionSample` fires from `GameStateManager.tickSquadrons` on the
> loop's own ~1 s sim-time cadence. `BattleEvents` gained a `BattleEvent` supertype over the existing
> `ImpactEvent` family plus the three tactical types, and `subscribeAll((BattleEvent) -> Unit)`
> alongside the unchanged impact-only `subscribe`. The recorder subscribes once via `subscribeAll`,
> holds **no** squadron/ship references, does no diffing (only two one-shot framing reads — opening
> roster, closing survivors — handed in by the harness). This keeps the recorder decoupled and makes
> the same events available for the **UI** to react to later (the reason `BattleEvents` exists).
> **R7 holds:** emission is additive — the shipped game has no `subscribeAll` subscriber, so tactical
> events broadcast to nothing and `emit(ImpactEvent)` reaches impact subscribers exactly as before;
> verified by a **byte-identical impact stream** for a fixed seed (impacts/damage/losses unchanged,
> tactical events layered on top). Cost: a `Squadron.teamId` field + emit calls + idempotent-transition
> guards (behaviour-preserving). **Determinism one level up:** the whole JSONL replays byte-identically
> for a fixed seed (locale-free compact writer, floats 2 dp), enforced by `BattleRecorderTest`.
> **Schema v1** documented in `docs/playtest-notes/2026-07-04-headless-sim-harness-u4-recorder.md`
> (`battleStart` / `position` / `order` / `engagement` / `impact` / `shipLost` / `systemChange` /
> `volatile` / `summary`). **Open-Q [U4] answered:** a single `SCHEMA_VERSION` const on
> `battleStart`/`summary`, bumped on breaking shape changes; Phase B's damage events extend the same
> stream. **Deferred:** damage-by-weapon-class (needs a `weaponClass` field on `ImpactEvent.Penetrate`
> — Phase B-coordinated; U4 buckets damage by side only). Tests: `BattleRecorderTest` +
> `BattleEventsTest` (dual-list bus) + the ~18 `Squadron`/AI unit tests (exercise the emit path) —
> full `:features:game:impl:jvmTest` green. **First signal visible:** demo-9v9 seed `0x5EED` logs
> `ordersByPlayer:0` vs `ordersByEnemy:63` — the raw passive-vs-active number U6 formalizes.

### U5 — Batch runner CLI (`:tools:sim-runner`) — ✅ DONE (2026-07-05)

Gradle-runnable CLI (`./gradlew :tools:sim-runner:run --args=...`): scenario × seeds × tick
budget → output directory (`summary.jsonl` + `battles/<seed>.jsonl`). Sequential v1;
document per-battle wall time and the projectile-count cost share (T2 input).

- **Exit criteria:** 100 battles, one command, unattended, deterministic; R1 budget met or
  the miss explained.

> **Outcome (2026-07-05): DONE.** New JVM-only module `:tools:sim-runner` — a deliberate *second
> composition root* (recorded in `docs/ai_architecture.md`): it depends directly on
> `:features:game:impl` because it drives the same sim the game does. The U1/U4 harness
> (`HeadlessBattleHarness` + `BattleRecorder`) and its four tests were **lifted out of the game
> module's jvmTest into this module unchanged** (as the recorder KDoc anticipated); the game module's
> jvmTest is now free of harness code and its build is untouched. The CLI (`Main.kt`, dependency-free
> arg parsing) takes `--scenario <preset-name|json-path>` (repeatable), `--seeds <A..B,list,0x-hex>`,
> `--ticks`, `--out`, resolves presets via `ScenarioPresets` or decodes a JSON file through the
> in-game `ScenarioJson` path (R3), and runs each `(scenario, seed)` sequentially on its own
> Kubriko instance, writing `<out>/battles/<seed>.jsonl` + one `<out>/summary.jsonl` row per battle
> (per-scenario subdir when >1 scenario). The single-worker scheduler recipe is pinned via JVM args
> on both the `run` and `test` tasks. **Exit criteria met:** `--scenario demo-9v9 --seeds 0..99`
> ran 100 battles in **39.4 s (0.39 s/battle), median ~434× real time** (min 214×, max 559× — R1's
> 50× budget cleared with wide margin, sequential; parallelism Open-Q [U5] not needed), 70/100
> combat-decided within the 12k-tick budget (30 stalemates — the heavy-fleet tendency U6 quantifies).
> **Deterministic:** separate CLI invocations of the same seeds produce byte-identical per-battle
> JSONL (verified in-run; underwritten by the harness's replay tests). **Projectile cost share
> (T2 input):** the run report prints impacts/battle (~182) and penetrations, explicitly labelled
> *collisions resolved, not bullets spawned* — a true spawned-projectile counter needs an additive
> sim counter, deferred and coordinated with T2/Phase B (same deferral posture as U4's weapon-class
> damage split). **Schema fix folded in:** the `battleStart.squadrons` field was a schema-v1
> double-encoding bug (squadron briefs written as *escaped JSON strings* inside the array); U5 fixed
> the recorder's JSON writer so they render as proper nested objects. Kept schema v1 (the field was
> never correctly v1 and has no consumer yet — U6 is the first). Full `:tools:sim-runner:jvmTest`
> (the 4 moved harness tests) + `:features:game:impl:jvmTest` + `:components:game-core:api:jvmTest`
> green. Write-up: `docs/playtest-notes/2026-07-05-headless-sim-harness-u5-batch-runner.md`.

### U6 — Baseline sweep + agency delta v0

Run and write up (as a `docs/playtest-notes/`-style report): (a) mirrored-fleet sanity sweep
(side win rates ~50/50, else a systemic bias exists — find it); (b) anchor check (TTK
30–90 s, duration ~5 min — quantifying the known heavy-vs-heavy stalemate tendency from
Phase 1); (c) **agency delta v0**: passive admiral vs RandomAdmiral vs a small scripted
"active" admiral on identical scenario/seeds. Document the agent-analysis workflow (the logs
are the API).

- **Exit criteria:** report exists with numbers; agency-delta methodology written down —
  this becomes the reusable gate for the Phase 2 re-test and the battleplan phase.

> **Outcome (2026-07-05): DONE.** Report:
> `docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md`. Built the **player-admiral
> seam** (additive, R7-verified byte-identical): an `Admiral` interface with `PassiveAdmiral` /
> `RandomAdmiral` / `ScriptedAdmiral`, selected via `startScene(..., playerAdmiral: AdmiralKind = PASSIVE)`
> and the CLI `--player-admiral` flag; a decorrelated `BattleSeeds.Consumer.PLAYER_ADMIRAL` sub-seed. Swept
> `demo-9v9` (perfect point-mirror), seeds 0..99, budget 40 000 ticks (every battle terminates).
> **(c) Agency delta v0 — the deliverable number:** on identical fleets/seeds, *issuing orders beats
> issuing none by +46 win-rate points* (passive **16%** → random **62%**); the scripted concentrate-on-weak-wing
> heuristic is **29%** (+13 vs passive but −33 vs random — an honest "measure, don't assume" result; it's a
> v0 probe, not the future AI admiral). Directly informs the Phase 2 INCONCLUSIVE agency verdict: passive
> play is *not* viable against an active opponent. **(a) Mirror sanity — engine is FAIR:** with *different*
> decorrelated order streams per side it looks 62/38 player-skewed, but that's an order-stream sampling
> artifact — `RandomAdmiral` order-selection is pure seed+cadence (ignores board state), so seeding *both*
> mirror fleets identically is the clean control, and it gives **54/46 ≈ 50/50** (within noise at n=100).
> No engine bias; the ordering swaps stayed at 62/38 only because they never changed which seed each fleet
> got. Methodology fix folded into the gate: a mirror control must equalize the order stream. **(b)
> Anchors:** time-to-first-blood 31–43 s (inside the 30–90 s band); decided battles run 82–167 s
> (shorter than the ~5-min *felt* anchor); **active command eliminates stalemates** (passive 7% → commanded
> 0%). Agency-delta methodology + the "logs are the API" workflow written into the report and
> `docs/ai_workflows.md` (new Workflow 6). Tests: `AdmiralTests` (5, game impl) + `AdmiralSeamTest` (2,
> sim-runner, incl. the R7 golden-digest tripwire); full suites green. **Follow-ups filed:** a heavy-mirror
> stalemate sweep, a per-ship `onset→destroyed` TTK recorder field, and a better scripted admiral. (The
> earlier "bias hunt" was resolved in-note — the apparent mirror skew was order-stream luck, not an engine
> bias.) **This closes all six units — the plan is DONE.**

## Success Criteria

- One command runs N seeded battles at ≥50× real time and produces analyzable logs.
- Same seed twice → byte-identical event digests (CI-enforced).
- The baseline report quantifies at least one thing previously only felt in playtests
  (e.g. the stalemate tendency), and the agency-delta instrument produces a defensible
  number distinguishing passive from active admirals.
- Nothing about the shipped game changes (R7).

## Open Questions

- [U1] Which manager subset is the minimal headless set? (Spike answers.)
- [U2] ~~Sub-seed derivation scheme + where the master seed lives in DI.~~ **Resolved:**
  `BattleSeeds.derive` (SplitMix64 finalizer, per-`Consumer` tag); the seed enters via a
  `startScene(slots, masterSeed)` parameter, not DI — the harness is a direct caller and the shipped
  game never supplies one (R7). A DI-level default is unnecessary and would risk the additive-only rule.
- [U4] ~~Event schema versioning discipline once Phase B's damage events merge.~~ **Resolved:**
  a single `BattleRecorder.SCHEMA_VERSION` const stamped on `battleStart`/`summary`, bumped on any
  breaking shape change; Phase B's damage events extend the same JSONL stream under that discipline.
- [U5] ~~Parallel battles in-process (multi-Kubriko isolation) vs sequential — only revisit
  if sequential misses the R1 budget.~~ **Not needed:** sequential v1 hit ~434× median (0.39 s/battle)
  on the demo 9v9, well inside the R1 budget; 100 battles run in ~40 s. Parallelism stays deferred.
  (Note the single-worker scheduler pin the recipe relies on would need per-battle isolation to
  parallelise — revisit only if a much larger sweep makes wall time the bottleneck.)
- [U6] Scripted "active" admiral: minimal heuristic that exercises geometry (e.g. always
  flank the weaker wing) without pretending to be the future AI admiral.

## Fold-backs on completion

- `game_design.md` §8 I3: resolved (seeded, per-consumer).
- `docs/ai_architecture.md`: record `:tools:sim-runner` as a second composition root.
- `docs/ai_workflows.md`: add "run a sweep" to the validation toolbox; harness numbers are
  admissible evidence at phase checkpoints alongside the subjective reads.
