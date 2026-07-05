## AI Docs Index

Start here for AI-assisted development in this repository.

## Primary Entry

- `AGENTS.md` (repository root): canonical instructions and guardrails for agents.

## AI Guidance Docs

- `docs/ai_architecture.md`
  - Module topology
  - Dependency direction rules
  - `api`/`impl` ownership guidance
  - `composeApp` integration role

- `docs/ai_workflows.md`
  - Standard workflows (feature, bugfix, game logic, tuning, refactor)
  - **Workflow 6 — statistical validation ("run a sweep")**: the headless AI-vs-AI batch
    harness `:tools:sim-runner` for balance/agency/TTK questions
  - Validation checklists by change type
  - Safe defaults for ambiguous tasks

- `docs/ai_kubriko_constraints.md`
  - Kubriko runtime constraints
  - Rendering/simulation/loading/audio cautions
  - Plugin usage expectations

- `docs/game_engine_principles.md`
  - System/presenter pattern for modular game systems
  - Data-driven values rule (no hardcoded game-affecting numbers; record baked-in
    assumptions in `docs/tech-debt.md`)
  - Coordinate system and orientation convention (+X forward, atan2)
  - **Required reading before any game-logic/simulation change** (see Workflow 3).

## Domain Design Docs

- `docs/game_design.md` — the core design document (skirmish reframe, v2): vision, pillars,
  design tensions, and the phased validation path. Authoritative over the docs below.
- `docs/ship.md` for ship mechanics and behavior details (contains some v1-era material;
  see `docs/game_design.md` §7 for what is kept/parked).
- `docs/weapons.md` for weapon systems and balancing context.
- `docs/fleet_design.md` — the keel/hull/ship/weapon catalog: armour and weapon tier
  progression, hull outlines, ship roster with budgets, TTK targets, and required resolver
  changes. The reference for any balance retune or roster authoring.
- `docs/factions.md` — setting bible (the Keelworks), ship-design generational narrative,
  and faction archetypes. Guidance for future faction/content/narrative work; not current
  implementation scope.

## Suggested Agent Read Order

1. `AGENTS.md`
2. `docs/ai_architecture.md`
3. `docs/ai_workflows.md`
4. `docs/ai_kubriko_constraints.md`
5. `docs/game_engine_principles.md` (before any game-logic/simulation change)
6. Domain docs relevant to task (`game_design`, `ship`, `weapons`)

## Quick Routing by Task Type

- Module/dependency question → `docs/ai_architecture.md`
- “How should I implement this task?” → `docs/ai_workflows.md`
- Game runtime/render/audio/loading change → `docs/ai_kubriko_constraints.md`
- Game system design / coordinates / data-driven values → `docs/game_engine_principles.md`
- Balance/mechanics behavior question → `docs/ship.md` and `docs/weapons.md`
- Ship/weapon roster numbers, TTK targets, armour/weapon tiers → `docs/fleet_design.md`
- Measure a balance/statistical question (TTK, side symmetry, snowballing, admiral agency, matchup matrix) → run a headless sweep with `:tools:sim-runner` (`docs/ai_workflows.md` Workflow 6)
- Faction, setting, or narrative direction → `docs/factions.md`
