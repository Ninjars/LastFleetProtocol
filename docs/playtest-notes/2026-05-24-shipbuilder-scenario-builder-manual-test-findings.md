---
title: "Ship Builder and Scenario Builder manual test findings"
type: playtest-notes
date: 2026-05-24
source: manual Ship Builder testing after slot-system refactor
---

# Ship Builder and Scenario Builder manual test findings

These are loose findings from manual testing after the v4 slot-system refactor. They are not
blockers for the slot-system data-model merge, but they should feed the next Ship Builder /
Scenario Builder UX work-stream before more combat-depth work depends on authored content.

## Ship Builder saved-design lifecycle

- Renaming a design currently creates a new save for each text input. Ship identity should be
  separate from the display name so renames update one saved design instead of creating duplicate
  files.
- Saved designs need collision handling that does not depend on the current display name. A stable
  design id or save id would avoid accidental overwrite/duplicate behaviour when names collide.
- Saved designs need a delete action in the builder.

## Ship Builder opening flow

- The first screen currently forces Keel picking in a single column. Add a second column for opening
  existing saved designs so the starting choice is clearly "new ship from Keel" or "open existing
  design".

## Ship Builder slot authoring and equipment UX

- The intended model is not obvious enough: Hull/Keel definitions author slots, while Module/Turret
  definitions are mountable equipment. The UI should make this distinction explicit.
- Add a clearer builder mode split, likely:
  - part authoring: create/edit Hulls and Keels, including slot geometry/categories;
  - ship assembly: place exterior parts, select a slot, then equip compatible modules/turrets;
  - equipment authoring: create/edit Module and Turret definitions, without slots.
- When selecting a slot in ship assembly, move the selected-slot readout and compatible equipment
  list to the right column. The current left-column placement makes the list feel like general
  library browsing rather than "equip this selected slot".
- It is not clear how to add turret modules to the ship. Selecting a `WEAPON` slot should present
  turret choices in the same place and language as module choices for system slots.
- Built-in Keels currently carry many slots, which makes all module slots feel attached to the Keel.
  Revisit the default part templates and assembly flow so adding Hull parts with slots is obvious.
- Balance dev tooling for authoring Keels/Hulls/modules/turrets with a more player-centric assembly
  and equipping UI. This may still live in the existing Ship Builder, but likely needs distinct modes
  instead of one mixed surface.

## Scenario Builder ship library

- Saved Ship Builder designs do not appear in the Scenario Builder; only hard-coded/bundled designs
  are available.
- Longer ship lists will need a more visual picker than the current compact selector.

## Scenario Builder layout and map interaction

- The Scenario Builder should render the ships that are placed.
- Ships should be repositionable by clicking and dragging on the map.
- Ships should be rotatable. Add an angle/rotation field alongside the existing position fields.
- Player ships should be listed in a left column and enemy ships in a right column. Currently both
  player and enemy ships are managed in one left-side column.

