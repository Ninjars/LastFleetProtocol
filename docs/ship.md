> **Precedence & staleness (read first).** `docs/game_design.md` is authoritative over this file
> (§7 lists what is kept / cut / parked). This document mixes **current** mechanics with **v1-era**
> material that is parked or superseded; sections that no longer describe the live design carry an
> inline banner. When in doubt, `game_design.md` wins. The **`## Phase 3 impact model`** section
> below is the current damage/armour model; where older sections (Armour, Heat Management,
> crew/captain/morale) conflict with it, they are superseded/parked, not authoritative.

# Ships

> ⚠️ **Partially superseded.** *Crew / experience points / captain / morale* are **parked
> indefinitely** (`game_design.md` §3). The *"perimeter of armour with multiple segments"* wording
> is refined by the **directional hybrid armour** model in `## Phase 3 impact model` below — armour
> is still per-perimeter-segment, but each segment now derives per-facing values from ship axes.

- A Ship consists of collection of internal systems, weapon slots with mounted weapons, a perimeter
  of armour with multiple segments, a crew with experience points distributed across the different
  internal systems (providing efficiency buffs), and a captain providing a morale attribute and
  potentially a special ability.
- The ship is modelled as a collection of connected convex hulls, facilitating 2d collision
  detection.
- Each hull is a convex polygon, made from a number of vertices.
- Each line segment of the hull polygon is classified as either armoured or unarmoured. Generally,
- lines which overlap or touch other hull polygons will be unarmoured.
- The external perimeter of the hull is generally armoured, with each segment of the perimeter able
  to be assigned a different collection of armour attributes.

# Movement

- A ship's movement is physically simulated, with mass and momentum affecting movement and rotation.
- Ships may only accelerate at their maximum rate in the direction they are facing, with much
  reduced acceleration/deceleration in other directions.
  This makes positioning important, and allows for fast ships to meaningfully out-manoeuvre larger,
  slower ones.
- The ship's engine and aux engines provide acceleration force values in each cardinal direction,
  with the main engine mostly providing acceleration forwards.
- The engines also provide angular forces, used to rotate the ship.
- The ship's hull, armour, and internal systems are used to calculate the ship's total mass.
- When moving, the ship's acceleration in the vector relative to its current facing and its total
  mass are used to find its actual acceleration.
- Ships move towards a target position. This position may be relative to an object with velocity.
  The ship calculates its relative velocity to the target position and, if appropriate, object,
  checks the distance, and calculates its rate of acceleration and deceleration in that vector,
  given its current heading. The ship should determine if it would be faster to rotate to a
  different facing to get a better rate of acceleration in the target vector, or whether it would
  take less time to maintain its current facing. This is used to determine the ship's direction of
  acceleration so that it will come to rest at the target position, or maintain its position
  relative to the target object.

# Internal Systems

Ships have a number of internal systems, modelled as collision boxes within the ship's bounds.
Internal systems include:

- Reactor (if destroyed the ship explodes. If disabled the ship loses power.)
- Damage Control (facilitates self-repair)
- Magazine (required to provide ammunition to ammunition-based weapons. Causes collateral damage
  when destroyed.)
- Engineering (required to manage ship heat)
- Ablative Armour (high-hardness system that exists purely to soak up penetrating damage)
- Heat Sink (increases the ship's heat capacity)
- Emergency Battery (provides a short period of power to the ship if the Reactor is disabled)
- Aux Reactor (increases the number of beam weapons that can be installed. Causes collateral damage
  when destroyed.)

Each system has:

- a density attribute, which affects how much of a penetrating hit's damage it absorbs when hit
- a number of hit points, to determine at what point the system is considered destroyed
- a mass attribute, used to calculate the ship's total mass
- a restart time, used when transitioning from disabled to active
- a repair priority, used to choose which system to repair first

Additionally, internal systems have a number of features:

- immune to being disabled. Eg, Emergency Battery and Ablative Armour.

## Phase 3 impact model

The Phase 3 damage overhaul makes loss *legible* — a ship dies with a story you can read.

- **Instance-keyed systems.** Systems are keyed by stable instance id (not one-per-type), so weapons
  and multi-instance auxiliaries are individually damageable and iconned. Turrets are `WEAPON`
  modules: disabling/destroying one silences that turret.
- **Per-module state machine.** Each system derives `healthy → damaged → disabled (≥⅔ HP lost) →
  destroyed` from its HP. Destroyed is permanent (damage-control-proof).
- **Directional hybrid armour.** `ArmourStats` carries base `hardness` + `density` with per-facing
  `front/side/rear` multipliers; each perimeter segment derives its armour by its outward normal's
  alignment to the ship axes (a smooth blend — no cliff at facing boundaries). So angling the bow
  toward fire is a real, legible choice. Sustained fire **weakens** the struck segment persistently
  (defence value fast, hardness slowly — the combined-arms currency); it never restores within a
  battle.
- **Damage control** is a saturable dial on the keel: `damageControlTeams` systems serviced per tick
  by repair priority, at `repairRatePerSecond` HP/team. It restores damaged/disabled systems and can
  claw a cripple back to `Active`, but destroyed systems are beyond it. Repair *rate* is the balance
  lever. DC services *before* loss evaluation each tick so a same-tick claw-back isn't pre-empted.
- **Two-texture loss.** Destroying any *hard-critical* (reactor / main-engine / keel) — or a volatile
  cascade that does — is a permanent `Destroyed(HULL)` kill. Otherwise, an offline bridge
  (uncommandable) or disabled hard-criticals exceeding DC capacity trip the ship into `Withdrawing`:
  a recoverable, drifting, uncommandable state that is still a valid *target* (finishable) and still
  counts as *contesting* for victory until its drift timer removes it or DC recovers it.
- **Volatile cook-off.** A module may carry a `volatile {radius, strength}` payload (authored on
  fleet reactors and magazines). When destroyed it detonates after a short presentation fuse, an
  intra-ship area burst that can cascade into neighbours — the "reactor cascade".
- **Evasion.** Each ship authors an `evasionModifier` (keel-scoped) feeding the to-hit check — the
  focus-fire disperser. Light/fast ships are costly to hold under concentrated fire; a slow cruiser
  is an easy target. Never makes a ship strictly un-hittable.

The hand-authored **validation fleet** (`default_ships/*.json` + `turret_guns.json`) exercises this
across contrasting roles: an evasive HE light fighter, a combined-arms frigate, and a thick-armoured
deep-critical cruiser. The fleet-authoring invariant: any force meant to beat thick armour fields HE
coverage (combined arms is a composition property, since there is no mid-combat ammo switching).

- **Engagement range is ammunition doctrine.** Shell arrival speed decays with range (drag model:
  `1 − 0.7 × d/R` of muzzle), and AP penetration scales with arrival speed — so *where a ship chooses
  to fight is a weapon decision, not just a positioning one*. HE ships **stand off** (HE is
  range-insensitive; hold the outer band and stay safe), while AP hunters **close** for the arrival
  speed their penetration needs. Each keel authors a default `combatPosture` (`"standoff"` = Orbit +
  Effective, the default; `"close"` = Chase + Close) encoding this self-knowledge. It is the *authored
  default* at the bottom of the command precedence chain **manual admiral order > (future) battleplan
  directive > authored default**: a ship fights on its own doctrine until an admiral imposes an
  explicit posture on its squadron. (Spinal-Weapons U5; the "effective" orbit band is `0.65 × R`,
  inside the 50–75% design band where same-tier AP is at least marginal.)

- **Spinal weapons are hull-aimed (the ship is the mount).** A `mountType: "spinal"` weapon has only
  a ±2.5° micro-arc, so its ship's AI must point the *hull* at the firing solution. Two behaviours,
  authored per keel via `combatBehaviour` (Spinal-Weapons U3/U4):
  - **`"line"`** (default) — the ship holds normal posture but, while committed and in range,
    steers its desired heading onto the spinal lead-aim bearing (translation still solves the range
    band; lateral thrust pays the aiming tax). Line spinals carry *sustained* guns. Gun destroyers
    (Falchion) and siege monitors (Basilisk) fight this way.
  - **`"attack_run"`** — light craft (Petrel bomber) that fight in a REPOSITION→RUN→BREAK loop timed
    to a **burst-magazine** spinal: empty the magazine on the run, break past a min-range floor, rearm
    on the way out, repeat. Evasion is their armour — they never stall to hold aim. Hard-countered by
    PDC screens; escorted by interceptors.

  Validated end-to-end in `docs/playtest-notes/2026-07-07-spinal-weapons-u7-validation.md` (raiders
  silence a heavy; screens counter bombers; spinal-aim wins a duel).

## Slot-Based Authoring

Ship design JSON format v4 uses slot assignments for runtime systems instead of free-placed modules
and turrets. Exterior item definitions (`HullAttributes` and `KeelAttributes`) declare local-space
`SlotDefinition` polygons. A ship design then records `SlotAssignment` entries that reference the
stable placed exterior part id (`PlacedKeel.id` or `PlacedHullPiece.id`) plus the slot id.

The v4 MVP categories are:

- `POWER`: accepts the ship's `REACTOR`. The mandatory reactor slot is owned by the Keel.
- `PROPULSION`: accepts `MAIN_ENGINE`.
- `COMMAND`: accepts `BRIDGE`.
- `WEAPON`: accepts turret item definitions and carries weapon mount metadata.

Mounted modules and weapons inherit the transformed slot polygon as their runtime hit geometry.
`InternalSystemSpec.bounds` stores those transformed ship-local polygons for E's penetrating line
trace work. Legacy `placedModules` and `placedTurrets` remain decodable so old files can produce a
clear unsupported-version path, but bundled defaults and v4 conversion should not rely on those
free-placement lists.

Slot ids are scoped to the exterior item definition and must be unique within that definition.
Assignments use the placed exterior part id as stable identity; they must not depend on hull list
order or display labels. Reordering, duplicating, or moving hull pieces should preserve assignments
unless the referenced placed part or slot is explicitly deleted.

`WEAPON` slots may include `WeaponMountDefinition` metadata: `mountPoint`, `defaultFacing`, and
optional `minArc` / `maxArc` limits. The slot polygon remains the damageable runtime geometry; the
mount metadata only describes where the weapon pivots and how it initially faces.

The dev ship builder is the authoring surface for this contract. Hull and Keel definitions can be
given slot polygons in part-local coordinates, and ship-edit mode assigns compatible modules or
weapons to those slots. This is a dev workflow, not a player-facing assembly screen.

## Disabling Systems

Internal systems can be disabled by:

- receiving damage equal to 2/3 of their maximum hit points
- the ship losing power (eg reactor disabled)
- the ship entering "heat excess" state
- a special weapon effect

A disabled system will begin to restart once the condition disabling it is cleared. Eg, power
restored, or hit points repaired.

## Control Systems

These are Internal Systems with special rules that affect the ship's behaviour. If there are
multiple control systems for a particular function then the ship can continue with that behaviour if
one of those systems is rendered inactive.

### Bridge

The Bridge is a multi-functional control system.

Increases the threshold for the ship to retreat.

### Command

Shared with bridge:

- Update movement targets
- Receive player commands
- Trigger special abilities

Increases the threshold for the ship to retreat.

### Fire Control

Selects targets for weapon slots. Provides accuracy improvements in calculating aiming positions.

### Signals

Provides electronic warfare capabilities. Reduces aiming position accuracy of enemy ships.
Can cause missiles to become disabled and veer off course.

## External Systems

These systems have to be placed in contact with a section of external hull. They may override the
armour value of the hull where their bounds contact the hull, modelling weak points in the armour.

- Main Engine (required to accelerate forward)
- Aux Engine (may be multiple of this system around the ship to represent manoeuvring drives;
  required to accelerate/decelerate in directions not covered by main engine)
- Radiator (increases the rate at which stored heat is vented, once deployed)

## Weapon Slots

- Weapon slots are a sub-type of system, and can be hit and disabled like a normal system.
- Weapon slots also are armoured, in the same way as the external hull is, inheriting the ship's
  base armour stats and allowing individual systems to override that. This is to allow weapons
  placed along the exterior of the hull to be treated as extensions of the hull.
- Weapon slots have a number of sub-types:
    - Small turret
    - Medium turret
    - Large turret
    - Small fixed
    - Medium fixed
    - Large fixed
    - Super-heavy fixed
- Turret slots have a range of motion (minimum and maximum rotation), a maximum rate of rotation,
  and a default facing within that range of motion. The range of motion is relative to the ship's
  facing.
- Fixed slots have a fixed facing relative to the ship that the mounted weapon is aligned to. This
  might be a "spinal" mounted weapon trading off arc of fire for carrying heavier firepower on a
  smaller ship, or could be torpedo launch tubes, or other similar situations.
- More information on the actual weapon systems that can be mounted on a weapon slot see
  `weapons.md`

# Heat Management

> ⏸️ **Parked (v1-era).** Heat as a disabling mechanic is explicitly deferred (`game_design.md`
> §4 "Deliberately deferred") until the core shooting loop validates. The data model should not
> preclude it, but no heat behaviour is implemented or in scope for the current phases. This
> section is retained as reference for the eventual heat phase, not as a current spec.

Ships have a "heat vent" attribute and a "heat capacity" attribute. A ship may have heat up to its
heat capacity with no issue, and heat is removed from the heat capacity continuously at the "heat
vent" rate.

- Some internal systems have a rate at which they generate heat whilst active,
  such as the reactor and engines.
- There may be a different heat generation rate depending on the system being "active" (ie, not
  disabled, destroyed, or deactivated) vs being "used"; for instance, the reactor generates heat
  whilst active, but engines generate heat whilst accelerating and weapon systems generate heat
  whilst firing.
- The Heat Sink internal system increases the ship's heat capacity (whilst it's not destroyed)
- The Radiator internal system increases the rate at which stored heat is vented, if deployed and
  not destroyed.
    - Deploying the radiator disables adjacent armour sections, making the ship more vulnerable.
    - The radiator is automatically triggered when the ship's heat capacity is about to be exceeded.
- Some weapons, particularly the Beam weapons, generate a lot of heat when they fire.
- Some projectiles, particularly Thermal projectiles, inflict heat on the target when they impact.
- When the ship is at full heat capacity and the incoming heat exceeds the heat vent rate, the ship
  enters an "excess heat" state
- When in excess heat state systems which generate heat become disabled, starting with weapon
  systems, then engines, then the reactor.
- If the excess heat reaches a threshold 50% above the heat capacity the ship's reactor explodes.
- Once stored heat drops below the heat capacity disabled systems begin coming back online. Weapon
  systems come back online quickly, engines more slowly, the reactor taking the longest to restart.

# Armour

> ⚠️ **Superseded by `## Phase 3 impact model` (directional hybrid armour).** The per-segment
> override model below is the v1 baseline. Phase 3 (implemented) replaced it: `ArmourStats` carries
> base `hardness` + `density` with per-facing `front/side/rear` multipliers, and each perimeter
> segment derives its armour from its outward-normal alignment to the ship axes (smooth blend, no
> facing cliff), with sustained fire persistently weakening the struck segment. Implement against the
> Phase 3 model; this section describes the intent (per-segment stats) that the Phase 3 model
> realises directionally. Open question I5 in `game_design.md` §8 (per-section-facing vs
> per-perimeter-segment) is resolved in favour of the Phase 3 directional model.

- Ship armour is modelled as a perimeter of armour sections
- A ship will have a "default armour" stat, that is applied to each external armour section as the
  baseline, then individual sections may have an optional overriding stat block on an individual
  basis.
- An armour section has a collections of stats, used primarily for resolving weapon impacts:
    - hardness: increases chance of deflecting impacts
    - density: increases the amount of damage absorbed by the armour by impacts, and also how much
      mass the armour section adds to the ship
    - thermal resistance: decreases the amount of heat received from thermal weapon strikes
