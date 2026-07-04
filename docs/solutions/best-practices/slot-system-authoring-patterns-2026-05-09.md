---
title: Slot system authoring patterns
date: 2026-05-09
last_updated: 2026-05-10
category: docs/solutions/best-practices/
module: components/game-core/api, features/ship-builder/impl
problem_type: best_practice
component: documentation
severity: medium
applies_when:
  - adding or changing ship slot categories
  - extending ship-builder authoring for exterior parts
  - implementing penetrating line-trace or per-system hit geometry
  - migrating authored ship assets across schema versions
tags: [ship-design, slots, schema, kotlin, compose, game-core, ship-builder]
---

# Slot system authoring patterns

## Context

Roadmap item D moved ships from free-placed modules and turrets to `ShipDesign` format v4:
exterior parts declare local `SlotDefinition` polygons, and complete ships mount modules or weapons
through `SlotAssignment` records. The runtime converter emits transformed slot geometry on
`InternalSystemSpec.bounds`, giving item E a deterministic line-trace surface without joining UI-only
authoring state back into combat.

Plan: the slot-system dev-ship-builder refactor plan (2026-05-09; removed 2026-07-04 — git history).

## Guidance

### Keep slot identity stable

`SlotAssignment.parentPlacedItemId` references `PlacedKeel.id` or `PlacedHullPiece.id`. Never resolve
assignments through hull list indices, display names, or transient canvas labels. Reordering hulls
must not remount a module onto a different part.

Slot ids are scoped to their exterior item definition. They should be deterministic, unique within
that definition, and preserved across save/export so committed assets remain reviewable.

### Treat slot polygons as runtime geometry

Slot polygons are authored in exterior-part local coordinates and transformed by the converter into
ship-local `InternalSystemSpec.bounds`. Do not duplicate separate "combat bounds" for mounted modules
or weapons unless a future feature deliberately introduces an override. The mounted item contributes
stats and identity; the slot contributes hit geometry.

`WEAPON` slots split geometry from mount metadata:

- `SlotDefinition.vertices` is the damageable polygon.
- `WeaponMountDefinition.mountPoint` is the turret pivot.
- `defaultFacing`, `minArc`, and `maxArc` describe facing constraints.

That split lets E trace damage through the weapon slot while turret runtime code aims from the pivot.

### Keep categories deliberately small

Format v4 ships only `POWER`, `PROPULSION`, `COMMAND`, and `WEAPON`. Deferred systems such as Heat
Sink, Magazine, Damage Control, Radiator, and Ablative Armour should not get placeholder categories
until their runtime behaviour exists. Dead categories invite invalid authored content and force
schema churn before gameplay needs it.

### Preserve the Keel power invariant

Every runtime-valid v4 ship must assign exactly one Keel-owned `POWER` slot to a `REACTOR`. Regular
hulls may define propulsion, command, and weapon slots, but the mandatory reactor slot belongs to the
Keel in this version. This keeps power placement structural without implementing reactor class or
power-budget compatibility early.

### Reject legacy formats at load boundaries

Do not silently stamp decoded v3 data as v4. Legacy `placedModules` and `placedTurrets` remain
decodable only so load paths can produce clear unsupported-version errors. Bundled defaults should be
committed as v4 and converter-valid.

### Keep the builder as a dev authoring tool

The ship builder authors exterior part definitions and assigns mountables for development assets. It
should stay utilitarian: no player assembly features such as edge-snap, mirroring workflows, or
campaign-style browsing unless a future roadmap item reopens that scope.

## Verification Checklist

- New exterior catalog items have unique slot ids.
- Keel templates include exactly the mandatory power capacity expected by the converter.
- Hull templates do not introduce deferred categories.
- Tests cover save/export round trips for slot definitions and assignments.
- Converter tests prove transformed bounds follow parent position, rotation, and mirroring.
- Documentation and committed default assets use the actual enum names: `POWER`, `PROPULSION`,
  `COMMAND`, and `WEAPON`.
