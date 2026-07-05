## AI Workflows

Standard operating workflows for agents working in this codebase.

## Workflow 1: New Feature (Non-Game-Loop)

Use for splash/landing/settings/common UI and standard app logic.

1. Confirm affected modules and ownership.
2. Decide whether contract changes are needed (`api`) or implementation-only (`impl`).
3. Implement using existing MVI conventions.
4. Update navigation/composition in `:composeApp` only when required.
5. For feature plans with multiple implementation units, commit regularly after coherent units or
   validated milestones instead of leaving the whole plan uncommitted until the end.
6. Capture loose manual-test findings in `docs/playtest-notes/` when they are useful but outside the
   active unit's scope. Before closing the work-stream, review those notes and either fold accepted
   findings into the current plan, create a follow-up plan, or explicitly defer them.
7. Validate compile paths and summarize impact.

## Workflow 2: Bug Fix

1. Reproduce or locate fault path.
2. Find smallest safe fix in owning module.
3. Avoid opportunistic refactors during fix.
4. Add/update tests if present for touched area.
5. Validate and document behavior change.

## Workflow 3: Game Logic / Simulation Change

1. Read domain context first:
    - `docs/game_engine_principles.md`
    - `docs/game_design.md`
    - `docs/ship.md`
    - `docs/weapons.md`
2. Confirm whether change affects deterministic simulation, rendering, loading, or audio.
3. Keep simulation rules separate from UI concerns.
4. Make minimal Kubriko-aligned edits.
5. Validate for regressions in update/render behavior and side effects.
6. Document new features in appropriate `docs/` .md files, either updating existing documents or
   creating new .md files specific to that feature, system or functionality. This documentation will
   be to help AI agents in the future have appropriate context for continuing developing that
   feature, or for understanding how to interact with it.

## Workflow 4: Balance/Data Tuning

1. Identify tuning surface (ship stats, weapon behavior, AI parameters).
2. Prefer data-level/config-level updates over logic rewrites.
3. Keep changes traceable (clear commit-ready summary and rationale).
4. Re-check consistency with design docs.
5. **Validate the retune with a sweep, not a single playtest** (Workflow 6): run `:tools:sim-runner`
   before and after the change over a fixed seed range and compare the aggregates (TTK, win/draw
   rates, duration) against the design's target bands (e.g. `docs/fleet_design.md` §8). A tuning
   change without a before/after sweep is a guess.

## Workflow 5: Architecture Refactor

Only execute when explicitly requested.

1. Capture current module/dependency state.
2. Define target dependency direction.
3. Move one boundary at a time.
4. Verify each step builds before next move.
5. Update architecture docs and AGENTS instructions.

## Workflow 6: Statistical Validation — run a sweep

When a design question is statistical rather than perceptual ("is this snowbally / stalematey /
side-biased? does commanding actually help?"), a single live playtest cannot answer it. Use the
headless AI-vs-AI harness (`:tools:sim-runner`) to run many seeded battles and read the aggregate.

1. Pick a scenario (a built-in preset name, or a scenario JSON in the game's own format) and a seed
   range. A scenario file is byte-identical to what the game loads, so a harness battle is a real
   battle (R3).
2. Run one command, e.g. `./gradlew :tools:sim-runner:run --args="--scenario demo-9v9 --seeds 0..99
   --ticks 40000 --out sweep-out"`. Use `--ticks 40000` (≥ the 37 500-tick / 10-min stalemate cap)
   when you need every battle to terminate. `--player-admiral passive|random|scripted` selects who
   commands the player side — the **agency-delta** lever (passive = the shipped no-command baseline).
3. Analyze `sweep-out/summary.jsonl` (one row per battle: result, duration, survivors, damage,
   order counts) for aggregates; open `sweep-out/battles/<seed>.jsonl` (tick-stamped events incl.
   `shipLost`) for per-battle detail like TTK. **The logs are the API** — process them with code,
   don't eyeball them.
4. Same `(scenario, seed)` replays byte-identically, so a sweep is reproducible and diffable.
5. **Agency-delta methodology (the reusable gate):** compare player win rate across
   `--player-admiral passive` vs `random` vs `scripted` on the *same* scenario/seeds against a fixed
   enemy. The passive→commanded win-rate lift is the number the Phase 2 agency re-test and the
   battleplan matchup phase build on. See `docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md`.

Harness numbers are **admissible evidence at phase checkpoints**, alongside the subjective feel reads —
they distinguish "badly tuned" from "wrongly designed" in a way one playthrough cannot.

## Multi-Unit Feature Plans

When executing a plan that is split into implementation units, treat each coherent unit as a commit
boundary once its targeted checks pass. If a unit is too large, commit smaller validated milestones
inside that unit. Keep commits scoped to related files and behavior so later agents can diff,
review, or resume work without sorting through one large uncommitted change set.

Before marking the plan complete, review related manual-test notes under `docs/playtest-notes/`.
Document which findings were addressed by the plan and which remain as follow-up work so the
work-stream does not close over known UX or workflow gaps.

## Validation Checklist by Change Type

### All Changes

- Builds remain logically valid.
- Boundaries are respected or intentionally updated.
- Summary explains affected modules and why.

### UI Changes

- State and side-effects still route through ViewModel contract.
- No business logic drifted into Composables.

### Data/Domain Changes

- Rules align with `docs/game_design.md`, `docs/ship.md`, `docs/weapons.md`.
- Serialization/state model impact is considered.

### Kubriko Changes

- Engine/plugin lifecycle impact reviewed.
- Loading/audio/render loop behavior remains coherent.

## Safe Defaults for Ambiguous Tasks

If requirements are unclear:

- Prefer implementation-only changes over API changes.
- Prefer additive changes over destructive rewrites.
- Preserve existing module graph unless refactor is requested.
- Ask for clarification when multiple architecture-impacting options exist.
