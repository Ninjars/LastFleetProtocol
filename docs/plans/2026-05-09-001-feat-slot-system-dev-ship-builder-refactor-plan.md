---
title: "feat: Slot system + dev ship-builder refactor"
type: feat
status: completed
date: 2026-05-09
origin: docs/brainstorms/2026-04-24-core-gameplay-roadmap-requirements.md
---

# Slot system + dev ship-builder refactor

## Overview

Land roadmap item D by moving ship composition from free module/turret placement to slot-based
composition, while keeping the current polygon editor as the developer authoring tool. Hull and
Keel item definitions will declare deterministic slot polygons in local part coordinates; ship
designs will assign systems and weapons to those slots instead of carrying arbitrary module/turret
positions. The small bundled default-ship set is rewritten directly to format v4.

This is not a player-facing assembly screen. The builder remains a Desktop/dev tool behind the
existing dev-tool gate/export affordances. The main output is the data model E needs: stable
slot/internal-system geometry for line tracing, plus a builder UI that can author and inspect it.

## Problem Frame

Roadmap items A, B, and C are complete: ships are exported to bundled assets, scenarios can launch
custom battles, and battle scale now has a cruiser-class baseline. The remaining blocker before
combat-depth item E is that runtime ships still originate from polygon-authored items with
free-placed modules/turrets. E needs deterministic internal geometry so a penetrating projectile can
trace through ordered systems. Free placement is also the wrong long-term authoring surface for
reactor/engine/command/weapon capacity because it lets designers create invalid layouts that only
fail at conversion time.

Roadmap D resolves that by making slots part of the hull/Keel authoring model, rewriting current
bundled assets, and refactoring the builder toward "dev part authoring + slot assignment" rather than
"place polygons anywhere." (see origin: `docs/brainstorms/2026-04-24-core-gameplay-roadmap-requirements.md`)

## Requirements Trace

- **D1. Slot-based authoring.** Hull parts declare slot positions and categories; module bounds are
  standard per slot and defined by the slot, not by the mounted module. (see origin CCD-1 and Item D)
- **D2. Reactor/Power slot tied to the Keel.** The Keel remains mandatory and owns the mandatory
  `POWER` slot that accepts the ship's `REACTOR`. D does not implement reactor-class or power-capacity
  compatibility; those richer constraints are deferred until reactor classes, power budgets, or
  heat/energy systems ship. (see origin CCD-1)
- **D3. Slot geometry suitable for E.** Slot geometry must be deterministic and intersectable by a
  line trace. (see origin Item D and Item E dependency)
- **D4. MVP slot categories only.** D ships only the categories needed for E and current combat:
  `POWER`, `PROPULSION`, `COMMAND`, `WEAPON`. Heat, magazine, damage control, radiator, ablative,
  beam/thermal-specific categories stay deferred. (see origin Item D)
- **D5. Dev authoring screen.** Keep the polygon tool and property customization, add slot authoring
  and per-part base stats, and route output through the existing export path. (see origin Item D)
- **D6. Asset rewrite and legacy rejection.** Rewrite bundled `default_ships/*.json` to the slot
  schema. Do not build a live migration path for app-data or exported v3 designs; those are
  unsupported after the v4 schema bump and should fail with clear "re-author/export again" errors if
  loaded. (see origin Item D)
- **D7. Player assembly screen out of scope.** No edge-snap, mirror, parts browser, or player-facing
  ship assembly flow ships in D. (see origin Non-Goals)
- **D8. Preserve module boundaries.** Shared schema and conversion logic live in
  `components/game-core/api`; builder-only UI logic stays in `features/ship-builder/impl`.

## Scope Boundaries

- No player-facing assembly screen.
- No E combat-depth behaviours: no ricochet taxonomy, penetrating line damage, hit-event VFX, or
  per-system marker observability beyond the geometry/state fields D must expose.
- No new deferred system categories: Heat Sink, Magazine, Damage Control, Radiator, Ablative Armour,
  Beam, Thermal, and ammo mechanics stay out.
- No terrain/structure authoring. F may reuse the slot model later.
- No broad navigation redesign. Use existing dev gating/export paths unless a small entry-label
  update is needed.
- No Android-specific UX requirement for the builder. Runtime data must still deserialize on all
  active targets.

## Context & Research

### Relevant Code and Patterns

- `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesign.kt`
  currently has `ShipDesign.CURRENT_VERSION = 3`, `placedKeel`, `placedHulls`,
  `placedModules`, and `placedTurrets`.
- `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ItemDefinition.kt`
  has `ItemAttributes.HullAttributes`, `ModuleAttributes`, `TurretAttributes`, and
  `KeelAttributes`. `ExternalPartAttributes` already cuts across hull + Keel, which is the right
  hook for adding slots to exterior parts without duplicating logic.
- `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignConverter.kt`
  is the permanent `ShipDesign -> ShipConfig` bridge. It currently emits the Keel as a hull, emits
  regular hull pieces, converts free-placed modules into `InternalSystemSpec`, and derives turrets
  from `PlacedTurret.position`.
- `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/data/InternalSystemSpec.kt`
  is the runtime system record. It currently carries system stats but not slot geometry.
- `components/game-core/api/src/commonMain/composeResources/files/default_ships/*.json` are format
  v3 bundled ships. `enemy_heavy.json` is the cruiser-class asset retuned by C. The current set is
  small enough to rewrite directly rather than carrying a production v3 migrator.
- `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVM.kt`
  owns builder state mutations, creation mode, Keel picking, custom library persistence, and export.
- `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderInputReducer.kt`
  owns canvas interaction and currently handles item movement/rotation plus polygon vertex editing.
- `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/entities/ShipBuilderState.kt`
  has `EditorMode.EditingShip`, `CreatingItem`, and `PickingKeel`. Slot editing should be another
  builder mode or a nested `CreatingItem` sub-state, not a separate screen.
- `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/composables/ItemAttributesPanel.kt`
  already renders type-specific part attributes. It is the natural place to add "slots on this part"
  controls.
- `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/canvas/ItemRenderer.kt`
  and `DesignCanvas.kt` draw item polygons and creation-mode vertices. Slot polygons should reuse
  these primitives.
- Existing tests:
  - `components/game-core/api/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignSerializationTest.kt`
  - `components/game-core/api/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignConverterTest.kt`
  - `components/game-core/api/src/jvmTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/BundledAssetVersionTest.kt`
  - `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVMKeelPickerTest.kt`
  - `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVMExportTest.kt`
  - `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/geometry/*Test.kt`

### Institutional Learnings

- `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md` Pattern C applies directly:
  keep shared exterior-part behaviour behind an interface across the sealed `ItemAttributes`
  hierarchy. Slots should live behind a shared exterior-part contract, not a cast chain that can
  drop Keel data.
- The same doc's Pattern B applies to asset loading: process bundled designs in a per-item `Result`
  loop and report every invalid asset rather than aborting on the first `.getOrThrow()`.
- `docs/ai_kubriko_constraints.md` matters for E-facing geometry: keep deterministic simulation data
  in `game-core/api`, avoid per-frame UI-only coupling, and do not add hot-path allocations in D.

## Key Technical Decisions

1. **Slot geometry is polygonal, not centre+size.** Each slot stores local-space polygon vertices.
   This is slightly more authoring work than centre+size, but it gives E exact line-intersection
   geometry and lets future structure/terrain reuse the same shape. Rectangular slots are still the
   default UI primitive; they are serialized as four vertices.
2. **Slots belong to exterior item definitions.** `HullAttributes` and `KeelAttributes` gain a
   `slots: List<SlotDefinition>` field, or an equivalent shared interface property on
   `ExternalPartAttributes`. Module/turret definitions do not define their own bounds for runtime
   hit geometry; mounted slot bounds are authoritative.
3. **Ship designs carry slot assignments, not free placement, in v4.** A `SlotAssignment` records:
   parent placed part id, slot id, mounted item definition id, mounted kind/category, and any
   weapon/gun id needed by the runtime. Position/rotation for assigned modules/turrets are derived
   from the transformed slot polygon.
   - `SlotAssignment.parentPlacedItemId` references the persisted `id` field on `PlacedKeel` or
     `PlacedHullPiece`. It must never reference a list index, display name, or transient UI label.
     Deleting, duplicating, or reordering hull pieces must not remount assignments to a different
     exterior part.
4. **No live v3 migration path.** The project only has a small number of default ships, so D rewrites
   those definitions directly to v4. App-data and exported v3 designs are not migrated in code; the
   repository should reject them with a clear unsupported-version error before the builder can
   auto-save or export them as if they were valid v4 designs. Avoid scattering
   `if (formatVersion < 4)` checks through `ShipDesignConverter`.
5. **MVP slot categories are `POWER`, `PROPULSION`, `COMMAND`, and `WEAPON`.** Mapping for current
   systems:
   - `POWER` accepts `REACTOR`
   - `PROPULSION` accepts `MAIN_ENGINE`
   - `COMMAND` accepts `BRIDGE`
   - `WEAPON` accepts turret definitions / turret gun ids
   - `KEEL` remains a runtime internal system emitted from `PlacedKeel`, not an assignable slot
6. **The Keel must contain the `POWER` slot in every v4 runtime-valid ship.** This preserves CCD-1's
   "reactor slot tied to the Keel" decision at the structural level. Regular hulls may define
   propulsion, command, and weapon slots, but not the mandatory reactor slot in v1 unless a future
   brainstorm reopens reactor distribution. Reactor-class and power-capacity checks are explicitly
   deferred.
7. **Module/turret item definitions remain as catalog mountables.** Their stats and labels still
   come from `ItemAttributes.ModuleAttributes` / `TurretAttributes`; their serialized polygon
   vertices become editor-preview geometry only. Runtime hit geometry comes from the assigned slot.
   `WEAPON` slots also carry mount metadata: `mountPoint`, `defaultFacing`, and optional
   `minArc`/`maxArc` values for limited turret arcs. The slot polygon remains hit geometry; mount
   metadata defines where the weapon sits and how it initially faces/fires.
8. **Runtime system geometry lives on `InternalSystemSpec`.** Add optional slot metadata and bounds
   directly to `InternalSystemSpec`: `slotId: String? = null`,
   `parentPlacedItemId: String? = null`, and
   `bounds: List<SceneOffset> = emptyList()` in ship-local coordinates. Existing stat-only consumers
   can ignore the defaults; E consumes the transformed bounds for line tracing without joining a
   sibling geometry list back to systems.
9. **Asset rewrite is deterministic and test-pinned.** Default ships are small enough to hand-author
   or script. Use deterministic generated slot ids such as `keel_power`, `hull_0_weapon_0`, not
   random ids, and test the committed v4 assets directly.
10. **Builder UI edits slots on part definitions, then assigns mountables in ship-edit mode.** Slot
    polygons are authored while creating/editing a Hull or Keel item. Assignment happens in
    `EditingShip` by selecting an empty slot and choosing a compatible module/weapon. This keeps D
    from becoming a player assembly screen while still making the dev tool usable.
11. **No schema bump for non-breaking defaults after v4 lands.** This unit bumps to v4 because it is
    a breaking structural change. Later additions of optional slot metadata should use defaults and
    avoid churn unless they break committed assets.

## Open Questions

### Resolved During Planning

- **Slot geometry shape:** polygon vertices.
- **MVP categories:** `POWER`, `PROPULSION`, `COMMAND`, `WEAPON`.
- **Asset update approach:** directly rewrite the small default-ship set to committed v4 bundled
  assets. Hand-tuning slot positions is allowed; the committed v4 assets are converter-tested.
- **Radiator handling:** deferred until Heat/Radiator systems ship. No radiator category in D.
- **Dev gate:** keep the existing runtime dev/export gate pattern. Do not introduce compile-time
  Android exclusion.

### Deferred to Implementation

- Exact slot colors/icons in the builder canvas.
- Whether slot rectangle creation uses drag-to-size first or click-to-add default rectangle plus
  vertex editing. Use the simpler interaction that reuses current polygon vertex tooling.
- Exact default slot layouts for non-cruiser bundled ships. They only need to preserve current
  gameplay and pass converter/flightworthiness gates; fighter/frigate scale tuning is deferred.
- Exact filename/path for any temporary one-off rewrite helper. It should not survive as production
  code.

## High-Level Technical Design

> Directional guidance, not implementation specification.

```
ItemDefinition (Hull/Keel)
  attributes: HullAttributes / KeelAttributes
    slots: List<SlotDefinition>
      id: "keel_power"
      category: POWER
      vertices: List<SceneOffset>   // local to item definition

ShipDesign v4
  placedKeel: PlacedKeel
  placedHulls: List<PlacedHullPiece>
  slotAssignments: List<SlotAssignment>
    parentPlacedItemId: "keel_0" / "hull_2"
    slotId: "keel_power"
    mountedItemDefinitionId: "system_reactor"
    mountedKind: MODULE / WEAPON
    systemType: "REACTOR"       // for module assignments
    turretConfigId: "turret_heavy" // for weapon assignments

Converter
  v4 ShipDesign
    -> transform exterior part polygons into HullDefinition list
    -> transform each assigned slot polygon into ship-local internal geometry
    -> emit InternalSystemSpec with slotId/parentPlacedItemId/bounds + turret configs
    -> fail clearly on missing mandatory slots, incompatible categories, unknown ids
```

## Implementation Units

### Unit 1: Slot schema and serialization

**Goal.** Add the v4 slot data model in `game-core/api`, bump `ShipDesign.CURRENT_VERSION`, and
keep serialization round-trips deterministic.

**Requirements.** D1, D3, D4, D8.

**Dependencies.** None.

**Files:**
- Modify: `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesign.kt`
- Modify: `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ItemDefinition.kt`
- Create: `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/SlotDefinition.kt`
- Test: `components/game-core/api/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignSerializationTest.kt`
- Test: `components/game-core/api/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/SlotDefinitionTest.kt`

**Approach:**
- Add `@Serializable enum class SlotCategory { POWER, PROPULSION, COMMAND, WEAPON }`.
- Add `@Serializable data class SlotDefinition(id, name, category, vertices, weaponMount)` where
  `weaponMount` is nullable metadata used only for `WEAPON` slots. It stores a local-space
  `mountPoint`, `defaultFacing`, and optional `minArc`/`maxArc` values for limited turret arcs.
- Add `@Serializable data class SlotAssignment(...)` in the shared shipdesign package.
- Define `SlotAssignment.parentPlacedItemId` as a stable reference to `PlacedKeel.id` or
  `PlacedHullPiece.id`; document that ids are persisted identity, not ordering.
- Add `slots: List<SlotDefinition> = emptyList()` to `HullAttributes` and `KeelAttributes`, or a
  shared exterior-part field shape that keeps Pattern C intact.
- Add `slotAssignments: List<SlotAssignment> = emptyList()` to `ShipDesign`.
- Bump `ShipDesign.CURRENT_VERSION` from 3 to 4.
- Keep legacy free-placement fields only if needed for decode-time rejection and error messages;
  document which fields are ignored by v4 runtime conversion.

**Test scenarios:**
- SlotDefinition with a rectangular polygon round-trips through JSON.
- WEAPON SlotDefinition mount metadata round-trips through JSON, including optional limited arc.
- HullAttributes and KeelAttributes preserve slot lists through JSON.
- ShipDesign v4 with module and weapon assignments round-trips.
- ShipDesign defaults produce `formatVersion == 4` and empty assignments.
- Serialization output uses stable enum names for categories.
- Reordering `placedHulls` does not change the parent id stored on a SlotAssignment.

**Verification.**
- `./gradlew :components:game-core:api:allTests`

### Unit 2: Slot compatibility rules and converter support

**Goal.** Teach the runtime converter to consume slot assignments, derive internal geometry from
slot polygons, and reject invalid slot/category layouts clearly.

**Requirements.** D2, D3, D4, D8.

**Dependencies.** Unit 1.

**Files:**
- Modify: `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignConverter.kt`
- Modify: `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/data/InternalSystemSpec.kt`
- Test: `components/game-core/api/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignConverterTest.kt`

**Approach:**
- Build a resolver for exterior placed parts: `placedKeel + placedHulls`, each with transformed
  part geometry and transformed slot polygons.
- Validate:
  - every assignment references an existing placed exterior part and slot id;
  - `parentPlacedItemId` resolves against `PlacedKeel.id` or `PlacedHullPiece.id`, never list
    position;
  - mounted item definition exists;
  - mounted module category matches its slot category;
  - each v4 ship has exactly one Keel and the Keel has one assigned `POWER`/`REACTOR`;
  - current v1 one-module-per-system-type rule still holds unless deliberately changed.
- Derive module positions/geometry from the transformed slot polygon, not from legacy
  `PlacedModule.position`.
- Populate each assigned module's `InternalSystemSpec.slotId`, `parentPlacedItemId`, and ship-local
  `bounds` from the resolved slot. The Keel's built-in `KEEL` system may use the transformed Keel
  exterior polygon as its bounds.
- Derive turret offset/pivot/facing from the transformed `WEAPON` slot's mount metadata. Use the
  transformed slot centroid only as the default mount point when the metadata is absent. Limited
  arc metadata is carried into the turret config path when the current runtime type can represent it,
  or documented as v4-authored metadata for the follow-up turret-runtime change if the type cannot
  yet represent it.
- Return `Result.failure` with messages that name the design, assignment id, slot id, and mounted
  item id.

**Test scenarios:**
- Happy path: v4 design with Keel power slot, propulsion slot, command slot, and weapon slot
  converts to a ShipConfig with expected systems/turrets.
- Happy path: converted `InternalSystemSpec` entries include `slotId`, `parentPlacedItemId`, and
  ship-local `bounds` matching the transformed assigned slots.
- Happy path: transformed slot polygon follows parent hull position, rotation, and mirror flags.
- Edge case: missing Keel power assignment fails with a message containing `POWER` and `REACTOR`.
- Edge case: module assigned to incompatible slot category fails.
- Edge case: assignment references missing parent part, missing slot, or missing item definition
  fails with actionable ids.
- Edge case: reordering placed hulls preserves assignment resolution by stable parent id.
- Edge case: weapon assignment without a turret gun id fails rather than producing a silent turret.
- Edge case: weapon slots with explicit mount point/facing derive turret offset/pivot/facing from
  metadata rather than centroid.
- Edge case: limited turret arc metadata round-trips and is either represented in runtime
  `TurretConfig` or explicitly preserved for the follow-up runtime-support change.
- Regression: one-module-per-system-type rejection still fires for duplicate current systems.

**Verification.**
- `./gradlew :components:game-core:api:allTests`

### Unit 3: Default asset rewrite and legacy rejection

**Goal.** Rewrite the small bundled default-ship set as slot-assigned v4 designs and reject legacy
v3 app-data/exported designs clearly. No production v3 migrator ships.

**Requirements.** D6.

**Dependencies.** Units 1-2.

**Files:**
- Create or modify: `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignVersionGuard.kt`
- Modify: `components/game-core/api/src/commonMain/composeResources/files/default_ships/enemy_heavy.json`
- Modify: `components/game-core/api/src/commonMain/composeResources/files/default_ships/enemy_light.json`
- Modify: `components/game-core/api/src/commonMain/composeResources/files/default_ships/enemy_medium.json`
- Modify: `components/game-core/api/src/commonMain/composeResources/files/default_ships/player_ship.json`
- Modify: `components/game-core/api/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/DefaultShipDesignLoader.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/data/FileShipDesignRepository.kt`
- Test: `components/game-core/api/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/ShipDesignVersionGuardTest.kt`
- Test: `components/game-core/api/src/jvmTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/shipdesign/BundledAssetVersionTest.kt`
- Test: `components/game-core/api/src/jvmTest/kotlin/jez/lastfleetprotocol/prototype/components/gamecore/scenarios/DemoScenarioPresetParityTest.kt`

**Approach:**
- Rewrite each bundled default ship directly:
  - Add slot definitions to the Keel/hull item definitions.
  - Generate deterministic slot ids based on parent part + system/weapon type.
  - Add matching `SlotAssignment` entries.
  - Remove reliance on legacy free-placed module/turret positions for runtime conversion.
- Ensure every default Keel receives the reactor/power slot.
- Preserve ship names, movement-producing stats, turret gun ids, and C's cruiser retune values.
- Update bundled JSON to `formatVersion: 4`.
- Make bundled asset tests assert every default ship has the mandatory category assignments.
- Add a shared version guard used by bundled loading and builder file loading. `formatVersion < 4`
  returns a clear unsupported-version error instructing the dev to re-author or re-export the design;
  it must not auto-save a decoded v3 design as v4.

**Test scenarios:**
- Each rewritten default ship has `formatVersion == 4`.
- Each rewritten default ship has a Keel `POWER` slot assigned to `REACTOR`.
- Rewritten propulsion/command/weapon assignments preserve current system and turret ids.
- Rewritten default ships convert successfully through `convertShipDesign`.
- Bundled default ships are all v4 and converter-valid.
- Demo scenario still resolves every referenced design name after the asset rewrite.
- Loading a v3 app-data/exported design fails with an actionable unsupported-version error.
- Loading then saving a v3 design cannot silently stamp legacy `placedModules` / `placedTurrets` as
  format v4.

**Verification.**
- `./gradlew :components:game-core:api:allTests`
- `./gradlew :components:game-core:api:jvmTest`

### Unit 4: Builder slot authoring for Hull and Keel definitions

**Goal.** Let the dev author slot polygons on Hull and Keel item definitions using existing canvas
and attribute-panel patterns while preserving existing Hull/Keel property customization.

**Requirements.** D1, D2, D3, D4, D5.

**Dependencies.** Units 1-3.

**Implementation progress.**
- Done: attribute-panel slot add/remove controls for Hull/Keel definitions.
- Done: editable slot id, name, category, and weapon mount metadata fields.
- Done: creation-canvas slot overlays, draft slot selection, and selected slot vertex dragging.
- Done: save/finish validation for required Keel `POWER` slot, duplicate slot ids, malformed weapon
  slots, convex slot polygons, and slot vertices outside the parent polygon.
- Done: selected weapon-slot mount marker, facing line, and limited-arc visualization.
- Done: keyboard shortcuts for cycling selected slots (`Tab` / `Shift+Tab`) and deleting the
  selected slot (`Backspace` / `Delete`) while the creation canvas is focused.
- Done: the same keyboard pattern cycles and deletes selected parent/slot polygon vertices while
  editing creation geometry.

**Files:**
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/entities/ShipBuilderState.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/entities/ShipBuilderIntent.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVM.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderInputReducer.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/composables/ItemAttributesPanel.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/canvas/DesignCanvas.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/canvas/ItemRenderer.kt`
- Test: `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVMSlotAuthoringTest.kt`
- Test: `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/geometry/ConvexityCheckTest.kt` if slot polygon constraints reuse this utility.

**Approach:**
- In `CreatingItem` for Hull/Keel, slots replace the current module-authoring section. They use the
  same instancing, positioning, selection, and instance-deletion pattern the ship designer already
  uses for placed modules.
- Creating a new slot immediately creates a slot instance with simple 10m square polygon bounds and
  enters slot edit mode so the dev can define category/name/attributes before finishing the item.
- Existing slot instances can be selected and edited like ship parts. Changes to a slot instance
  update the base `SlotDefinition`, matching the current custom-item editing model where placed
  instances resolve through their shared item definition.
- Preserve and regression-test existing Hull/Keel base-stat editing in the attributes panel:
  armour hardness/density, mass, drag modifiers, Keel max HP, lift, and ship class. Slot authoring
  adds to this panel; it does not replace the current property-customization fields.
- For `WEAPON` slots, expose mount metadata in the slot editor: mount point, default facing, and
  optional limited-arc min/max angles. When a weapon slot is selected, draw a marker at the mount
  point, a colored indicator line for default facing, and, when min/max angles are set, a
  semi-transparent arc from the mount point showing the firing limits.
- Add a vertex editor mode for slot bounds. Reuse existing vertex placement/drag/convexity flow for
  slot polygons, constrained to sit inside the parent Hull/Keel polygon.
- Render slots as translucent overlays on the part being authored; distinguish categories by color
  plus simple labels/icons so category is not color-only.
- Keep slot authoring keyboard-operable: selected slots can be cycled from the keyboard, deleted via
  keyboard command, and edited through focused side-panel fields. Slot overlays expose semantic
  labels with slot name, category, and validity state.
- Validate:
  - slot polygons have at least three vertices and are convex;
  - slot polygons are inside the parent polygon;
  - Keel items intended for runtime ships have at least one `POWER` slot;
  - slot ids are unique within a part.
- Persist slot definitions into the item library and export JSON through the existing export path.

**Test scenarios:**
- Creating a new slot starts with 10m square bounds, enters slot edit mode, and persists after finish.
- Editing an existing slot instance updates the base `SlotDefinition` and all visible instances.
- Deleting a slot instance removes the slot definition before save/export.
- Cancelling a draft slot leaves the parent Hull/Keel definition unchanged.
- Adding a valid slot to a Hull item persists it in the saved ItemDefinition.
- Editing a WEAPON slot mount point/default facing/limited arc persists and renders the mount
  marker, facing line, and optional arc when selected.
- Slot category and validation state are understandable without color, and slot controls have a
  keyboard/focus path through the attributes panel.
- Adding a valid `POWER` slot to a Keel item persists and remains visible after library reload.
- Invalid concave slot cannot be finished.
- Slot outside parent polygon cannot be finished.
- Duplicate slot ids are normalized or rejected deterministically.
- Existing Hull/Keel authoring still works when no slot is being edited.
- Editing Hull/Keel base stats still saves, reloads, exports, and contributes to stats calculation
  after slot authoring is added.

**Verification.**
- `./gradlew :features:ship-builder:impl:allTests`

### Unit 5: Builder slot assignment in ship-edit mode

**Goal.** Replace free module/turret placement in ship-edit mode with slot assignment while keeping
the dev workflow fast enough for asset iteration.

**Requirements.** D1, D5, D7.

**Dependencies.** Unit 4.

**Implementation progress.**
- Done: slot overlays render in ship-edit mode with occupied/empty state.
- Done: selecting a slot exposes compatible modules/weapons and supports assign, replace, and clear.
- Done: slot assignments feed live stats and exported v4 `slotAssignments`.
- Done: design export is blocked before calling `RepoExporter` when the mandatory Keel
  `POWER`/`REACTOR` assignment is missing.
- Done: keyboard shortcuts for cycling selected ship slots (`Tab` / `Shift+Tab`) and clearing the
  selected slot assignment (`Backspace` / `Delete`) while the ship-edit canvas is focused.
- Done: load failures now propagate as sealed `ShipDesignLoadError` values and display through a
  localizable Ship Builder error dialog; duplicate slot ids are rejected before slot maps collapse.

**Files:**
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/entities/ShipBuilderState.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/entities/ShipBuilderIntent.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVM.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/composables/PartsPanel.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/composables/StatsPanel.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/canvas/DesignCanvas.kt`
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/canvas/ItemRenderer.kt`
- Test: `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVMSlotAssignmentTest.kt`
- Test: `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/stats/ShipStatsCalculatorTest.kt`

**Approach:**
- In `EditingShip`, render all slots for placed Keel/hulls. Empty slots and occupied slots should be
  visually distinct using labels/icons as well as color.
- Selecting a slot exposes compatible mountables from the existing catalog/custom library:
  - `POWER` -> reactor modules
  - `PROPULSION` -> main engine modules
  - `COMMAND` -> bridge modules
  - `WEAPON` -> turret definitions / turret gun choices
- Add intents such as `SelectSlot`, `AssignModuleToSlot`, `AssignWeaponToSlot`, and `ClearSlot`.
- Stop adding new modules/turrets as free-floating placed items from the parts panel. Legacy placed
  item paths are not part of normal v4 editing.
- Define the assignment states explicitly:
  - empty compatible slot: show compatible mountables and allow assignment;
  - occupied slot: show mounted item summary plus clear/replace controls;
  - incompatible item selected: reject with inline validation, no state mutation;
  - no compatible mountables: show an empty state instead of a dead picker;
  - missing mandatory Keel `POWER` / `REACTOR`: block export/conversion with a visible validation
    error;
  - catalog/custom-library load failure: keep existing assignments visible and show a recoverable
    error for new assignments;
  - assignment success and clear success: update the slot overlay and stats immediately;
  - export-blocked validation errors: surface before calling `RepoExporter`.
- Preserve a keyboard/focus path for assignment: focus can move from the canvas slot selection to
  compatible mountable controls, selected slots can be cleared without pointer-only interaction, and
  semantic labels include slot name/category/occupancy.
- Update stats calculation to derive mass/thrust from assigned mountables and exterior parts.
- Keep transforms for exterior parts only. Slot assignments inherit exterior part transforms.

**Test scenarios:**
- Selecting an empty `POWER` slot and assigning Reactor creates a SlotAssignment.
- Occupied slots expose clear and replace behavior without creating duplicate assignments.
- Assigning an incompatible item to a slot is rejected.
- No-compatible-mountables state is represented without mutating the design.
- Missing mandatory Keel `POWER` / `REACTOR` blocks export and produces a user-visible validation
  state.
- Catalog/custom-library load failure preserves existing assignments and reports a recoverable error.
- Slot assignment and clearing are keyboard-operable, and semantic labels expose slot
  name/category/occupancy plus validation errors.
- Clearing a slot removes only that assignment.
- Moving/rotating a parent hull does not mutate assignments but changes derived converter geometry.
- Stats update when propulsion/power/command/weapon assignments change.
- Exporting current design emits v4 slot assignments and no stale free-placement dependency.

**Verification.**
- `./gradlew :features:ship-builder:impl:allTests`

### Unit 6: Catalog/default part slot templates

**Goal.** Seed the built-in catalog with slot-bearing Keel/Hull templates so a fresh dev session can
author and export v4-valid ships without hand-editing JSON.

**Requirements.** D2, D4, D5, D6.

**Dependencies.** Units 4-5.

**Implementation progress.**
- Done: every built-in Keel template has one deterministic `POWER` slot and unique slot ids.
- Done: every built-in Hull template has deterministic `PROPULSION`, `COMMAND`, and `WEAPON`
  slots with unique ids and no `POWER` slot.
- Done: catalogue slot coverage is pinned by ship-builder tests.

**Files:**
- Modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/data/PartsCatalog.kt`
- Modify: `features/ship-builder/impl/src/commonTest/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/ShipBuilderVMKeelPickerTest.kt`
- Possibly modify: `features/ship-builder/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/shipbuilder/ui/composables/KeelPickerPanel.kt`

**Approach:**
- Add deterministic slots to every built-in Keel template, including at least one `POWER` slot.
- Add useful hull slots for propulsion/command/weapon where appropriate, keeping counts small.
- Keep category pruning strict. Do not pre-create Heat/Radiator/Magazine-style slots.
- Update Keel picker UI if it needs to show slot capacity summaries.

**Test scenarios:**
- Every catalog Keel has at least one `POWER` slot.
- Every catalog slot id is unique within its item definition.
- Fresh design flow: pick Keel, assign Reactor, add a hull, assign Engine/Bridge/Turret, save, reload,
  convert.
- Existing Keel picker tests still pass after slot-bearing catalog changes.

**Verification.**
- `./gradlew :features:ship-builder:impl:allTests`
- `./gradlew :components:game-core:api:allTests`

### Unit 7: Documentation and asset contract update

**Goal.** Document the v4 slot contract and update design docs so item E can start without
re-discovering D's decisions.

**Requirements.** D3, D4, D6, D8.

**Dependencies.** Units 1-6.

**Implementation progress.**
- Done: `docs/ship.md` documents the v4 slot contract, stable assignment identity, mandatory Keel
  `POWER`/`REACTOR` rule, and dev-builder authoring flow.
- Done: `docs/weapons.md` documents the E handoff for `InternalSystemSpec.bounds` and weapon mount
  metadata.
- Done: the roadmap brainstorm reflects D's resolved decisions instead of listing slot geometry,
  MVP categories, and migration strategy as open.
- Done: reusable slot authoring lessons are captured in
  `docs/solutions/best-practices/slot-system-authoring-patterns-2026-05-09.md`.

**Files:**
- Modify: `docs/ship.md`
- Modify: `docs/weapons.md` if the E-facing line-trace prerequisites need a note.
- Modify: `docs/brainstorms/2026-04-24-core-gameplay-roadmap-requirements.md` to mark D planned
  or reflect any scoped decision changes discovered during planning/implementation.
- Create or modify: `docs/solutions/best-practices/slot-system-authoring-patterns-2026-05-09.md`
  if implementation surfaces reusable lessons.

**Approach:**
- Add a "Slot-based authoring" section to `docs/ship.md` explaining:
  - exterior parts declare local slot polygons;
  - slot categories shipped in v4;
  - mounted modules/weapons inherit slot geometry;
  - Keel owns the mandatory power/reactor slot in v1.
- Add a short E handoff note: penetrating line trace should consume transformed slot polygons from
  runtime system geometry.
- Keep deferred systems clearly deferred so docs do not imply Heat/Magazine/Radiator are implemented.

**Test scenarios:**
- Documentation references only repo-relative paths.
- Docs align with actual enum names and schema fields.

**Verification.**
- Manual doc review.

## Sequencing

1. Ship schema + converter support first so the runtime contract is clear before UI work.
2. Migrate bundled assets early and keep them converter-valid throughout the UI refactor.
3. Add slot authoring, then slot assignment. This avoids a UI that can assign slots before any parts
   can define them.
4. Seed catalog templates after the UI path exists, so the default slots are informed by real
   authoring ergonomics.
5. Update docs last, reflecting what actually landed.

## Risks

- **Default slot geometry could be poor.** Directly rewritten slots may be valid but ugly.
  Mitigation: manual tuning of bundled defaults is allowed; tests pin validity, not aesthetics.
- **Schema churn could leak into runtime.** Mitigation: centralize v3 rejection in the version guard;
  converter consumes v4 only.
- **Slot UI could grow into the descoped player assembly screen.** Mitigation: keep assignment
  utilitarian, no edge-snap/mirror/player browsing workflow, and only expose dev-tool paths.
- **E may need richer geometry metadata.** Mitigation: polygon slots are the strongest reasonable
  v1 contract. If E needs armour segment ids or material overrides, add optional metadata later.
- **Keel power rule may make rewritten defaults awkward.** Mitigation: D is the explicit checkpoint
  for reopening CCD-1 if slot-based re-authoring proves too costly.

## Exit Criteria

- `ShipDesign.CURRENT_VERSION == 4`.
- All bundled default ships are v4, converter-valid, and include mandatory slot assignments.
- A dev can create/edit a Hull or Keel with slots in the builder.
- A dev can assign Reactor, Engine, Bridge, and Turret mountables to compatible slots and export the
  design.
- Runtime converter derives internal-system/turret geometry from slots, not arbitrary placed
  module/turret positions.
- E can consume deterministic transformed slot polygons for line tracing without another data-model
  rewrite.
