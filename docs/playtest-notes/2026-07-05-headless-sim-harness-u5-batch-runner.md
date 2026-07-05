# Headless Sim Harness — U5 Batch Runner CLI (`:tools:sim-runner`)

**Date:** 2026-07-05 · **Status:** DONE · **Plan:** `docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md` (U5)

One command turns `scenario(s) × seed range × tick budget` into an output directory of
machine-readable logs (R5) — the instrument U6's baseline sweep and agency-delta measurement, and
later the battleplan matchup matrix, read. "The logs are the API."

## What shipped

A new **JVM-only module `:tools:sim-runner`**, a deliberate *second composition root* (see
`docs/ai_architecture.md`): it depends directly on `:features:game:impl` because it drives the same
simulation the game does. The U1/U4 headless harness —
[`HeadlessBattleHarness`](../../tools/sim-runner/src/jvmMain/kotlin/jez/lastfleetprotocol/prototype/components/game/harness/HeadlessBattleHarness.kt)
and [`BattleRecorder`](../../tools/sim-runner/src/jvmMain/kotlin/jez/lastfleetprotocol/prototype/components/game/harness/BattleRecorder.kt) —
was **lifted out of the game module's jvmTest into this module unchanged** (as the recorder's KDoc
anticipated), along with its four tests (`HeadlessBattleSpikeTest`, `MasterSeedDeterminismTest`,
`ScenarioInputTest`, `BattleRecorderTest`) and the scenario corpus. The game module's jvmTest is now
free of harness code; its `build.gradle.kts` is untouched.

## CLI

```
./gradlew :tools:sim-runner:run --args="--scenario demo-9v9 --seeds 0..99"
./gradlew :tools:sim-runner:run --args="--scenario battles/x.json --seeds 0x5EED,0xBEEF --ticks 16000 --out runs/x"
```

- `--scenario <name|path>` (repeatable): a built-in preset name (`demo-9v9`, `command-phase-2`,
  resolved via `ScenarioPresets`) **or** a path to a scenario JSON file, decoded through the *same*
  in-game `ScenarioJson` path (R3 — a harness battle is a real battle).
- `--seeds <spec>`: comma-separated tokens, each a single value or an inclusive `A..B` range;
  decimal or `0x`-hex (full unsigned 64-bit). e.g. `0..99` | `1,2,3` | `0..49,0x5EED`.
- `--ticks N` (default 12000 ≈ 3.2 min sim), `--out DIR` (default `sim-out`).

Output: `<out>[/<scenario>]/summary.jsonl` (one summary row per battle) +
`<out>[/<scenario>]/battles/<seed>.jsonl` (the per-battle event stream). A single scenario writes
flat under `--out`; multiple scenarios get a per-scenario subdir. Battles run **sequentially**, each
on its own Kubriko instance; `BattleEvents` (a process-wide bus) is reset between battles. The sim's
combat narration to stdout is muted during each (blocking) run so the batch's own progress stays
readable. `--out` and scenario paths resolve relative to the **repo root** (the `run` task pins its
working dir there, overriding JavaExec's module-dir default).

The single-worker scheduler recipe (Kubriko 0.5.0 note; the property that makes a fixed seed replay
byte-identically) is pinned via `-Dkotlinx.coroutines.scheduler.*.pool.size=1` JVM args on both the
`run` task and the `test` task.

## Exit criteria — met

`--scenario demo-9v9 --seeds 0..99` (100 battles, one command, unattended):

| metric | value |
| --- | --- |
| wall time | **39.4 s** (0.39 s/battle) |
| speedup vs real time | **median ~434×** (min 214×, max 559×) — R1 budget ≥ 50× cleared |
| combat-decided within 12k ticks | 70/100 (30 NO_DECISION) |
| impacts/battle | ~182 (7281 penetrations total) |

**Deterministic:** re-running the same seeds produces **byte-identical** per-battle JSONL (spot-checked
seeds 0–4 across separate invocations; underwritten by the harness replay tests). So the CLI is
reproducible given its inputs.

The 30/100 stalemates (NO_DECISION at the tick budget) are the **first quantified sighting** of the
heavy-fleet stalemate tendency that was previously only *felt* in Phase 1 playtests — exactly the
kind of thing U6 formalizes.

## Notes for U6 / follow-ups

- **Projectile cost share (T2 input):** the run report prints impacts/battle and total penetrations,
  explicitly labelled *collisions resolved, not bullets spawned*. A true spawned-projectile counter
  needs an additive sim counter (an event or tally on fire), deferred and coordinated with T2 /
  Phase B — same posture as U4's deferred weapon-class damage split.
- **Schema fix (folded into U5):** `battleStart.squadrons` was a schema-v1 double-encoding bug — the
  squadron briefs were written as *escaped JSON strings* inside the array (the `rawObj` fragment was
  string-escaped when routed through the list serializer). The recorder's JSON writer now renders
  them as proper nested objects (`{"id":…,"side":…,"role":…,"members":3,"order":…}`). Kept **schema
  v1**: the field was never correctly v1 and has no consumer yet (U6 is the first read).
- **Parallelism (Open-Q [U5]):** not needed — sequential cleared the budget with wide margin.
