# Weapon Systems

> **Precedence & scope (read first).** `docs/game_design.md` is authoritative over this file.
> The current implemented scope is **kinetic-only** (Phase 3, AP vs HE — see below). **Concussive,
> Beam, and Thermal families are parked** (`game_design.md` §7); the sections describing them are
> forward-reference, not current spec. Where an older description conflicts with a "Phase 3"
> section, the Phase 3 section wins.

Weapons come in a number of base types, corresponding to the type of attack they can perform.

- Kinetic: machine guns, autocannons, railguns, penetrator missiles. These weapons track
  ammunition, may need to reload, and fire unguided kinetic projectiles. Kinetic weapons tend to
  have some measure of inaccuracy, meaning the projectile may deviate from the direction the
  weapon is facing.
- Concussive: flack cannons, explosive missiles. Similar to Kinetic weapons, but use proximity
  detonation to deal damage across an area, improving their chance of hitting a target whilst
  having lower armour penetration.
- Beam: lasers, ion cannons. A type of energy weapon. These weapons generate a lot of heat on
  the firing ship to draw a line of damage directly, accurately and immediately to their target.
  Energy weapons interact differently to armour than other weapon types.
- Thermal: plasma cannons, flame throwers, incendiary missiles. These weapons tend to be shorter
  range due to the nature of their projectiles. Rather than trying to defeat enemy armour they
  focus on delivering thermal energy to the target to overload internal systems.

#### Kinetic projectiles (Phase 3 — AP vs HE)

Fired from cannons, machine guns and similar weapons, or at point blank range by a penetrating
missile, kinetic projectiles inherit the velocity of the ship firing them and travel in simple
trajectories, with inaccuracy from the weapon's aim tolerance.

Phase 3 splits kinetic ammunition into two **archetypes** (`ProjectileStats.ammoType`), resolved by
`KineticImpactResolver` against the *struck armour segment* (directional, currently-weakened — see
`docs/ship.md`). There is no mid-combat ammo switching; archetype is per weapon.

- **AP (armour-piercing)** — deep, fail-prone, poor against light craft. On a hit that doesn't
  ricochet: if penetration < the facing's hardness it **no-fuses** (a surface chip that also
  *weakens* the facing — the combined-arms currency, so sustained AP eventually opens thick armour);
  if it pierces, it fuses to a depth ∝ `damage × overpen-margin × apDepthCoefficient` and deposits an
  **area burst**; against thin armour with a large margin (> `apOverpenCutoff`) it **over-penetrates**
  and exits, depositing almost nothing (AP is wasteful on light ships).
- **HE (high-explosive)** — reliable surface damage, strips armour, kills exposed turrets, and turns
  devastating once a facing is opened. HE never fails by hardness: while the struck facing's density
  is above `hePierceCompromiseThreshold` it detonates on the **surface** (partial payload + heavy
  armour weakening); once weakened past the threshold it **pierces** to a random short depth
  (≤ `heMaxPierceDepth`) for the full `burstDamage` payload.

Common flow: **to-hit** (`random < evasion − toHit`, floored so a target is never strictly
un-hittable) → **ricochet** (shallow incidence off hard armour) → **ammo-typed resolution** above.
Every stochastic draw comes from a seeded per-projectile `Random` (`CombatRandom`), so a fixed battle
seed replays identically on JVM and Android.

The four bundled archetypes in `turret_guns.json`: `turret_light` (rapid HE PDC), `turret_he_medium`
(HE main — the combined-arms opener), `turret_standard` (AP main), `turret_heavy` (deep-critical AP,
over-penetrates light craft). See "Area bursts" below for how a burst applies.

> **Concussive, beam, and thermal families remain deferred** (Phase 3 is kinetic-only). The sections
> below describe the intended future model, not shipped behaviour.

#### Concussive projectiles

Fired from flack cannons, point defence guns, or detonated at short range by explosive missiles,
concussive projectiles largely behave similarly to Kinetic projectiles, with the important
distinction that they detonate when close to a target, improving their chance to hit by trading
against having less armour piercing.

Concussive projectiles and missiles have a cone-shaped trigger zone they project in their direction
of travel. When this collides with a valid target (which might vary depending on the weapon type,
with some projectiles detonating on missiles in addition to ships).

When a concussive projectile is triggered, it creates an explosion visual effect that follows the
impact zone, modelled as a rapidly expanding circle that inherits the projectile velocity. The
trigger cone dimensions roughly match the velocity and explosion expansion rate.

The explosion circle then tests for hits against valid targets, similarly to the kinetic projectile.
A key difference is there's no check for ricochet, only penetration, and if the blast penetrates it
affects systems based on the explosion's radius.

- Check if the explosion hits: random variable + projectile "to hit" modifier vs target's "evasion"
  modifier.
    - If miss, the check sequence terminates and explosion continues on and may impact other ships.
- If the explosion hits, check to see if the blast penetrates, by comparing the explosion's
  armour piercing attribute to the armour's hardness attribute, and a small random variable.
    - If the explosion fails to penetrate the armour terminate the
      check sequence. The explosion may continue on to affect other ships.
- If the explosion penetrates a "penetrating blast" is resolved, using the explosion's damage
  attribute, to find the damage inflicted on the target's internal systems.
- See "Penetrating blasts" section.

#### Thermal projectiles

TODO

#### Beam attacks

Beam weapons check their angle of incidence with the surface of the armour and the armour's
slope to see how much of their beam or projectile's energy is transferred to the target, then
compare that to the armour's thermal resistance to see how much damage is dealt to that armour
section.

#### Area bursts (Phase 3 — supersedes the single-line "penetrating hit" trace)

Phase 3 replaces the old penetrating-line trace (and the `ArcDamageRouter`) with **one shared
area-burst primitive** (`AreaBurst`), placed by its source: an AP fuse terminus, an HE detonation, or
a volatile module's cook-off (see `docs/ship.md`). A burst is a circle (`center`, `radius ∝ payload`)
in the ship's canonical frame that:

- damages every internal-system whose `bounds` polygon overlaps the circle — each takes the burst
  `payload`, moderated by its density vs the burst's armour-piercing (`density ≥ AP ⇒ full payload`);
- weakens every external armour segment the circle reaches (defence value fast, hardness slowly).

Module bounds come from the ship-design v4 transformed slot polygons on `InternalSystemSpec.bounds`
(`POWER`/`PROPULSION`/`COMMAND`/`WEAPON` slots via `SlotAssignment`; the Keel uses its transformed
exterior polygon), all reconciled into the canonical ship-local frame. A projectile that clears the
broad-phase class rectangle but misses the faithful hull polygon flies through unaffected (no phantom
hits). Weapon-mount metadata (`WeaponMountDefinition.mountPoint`, `defaultFacing`) still describes
turret pivot/facing; the slot polygon is the damageable geometry, and a disabled/destroyed WEAPON
module silences its turret.

#### Penetrating blasts

- inflicted by concussive explosions that defeat the armour of a target.
- check for internal systems that overlap with the explosion's circle, and inflict the explosion's
  damage to each of the colliding systems.

## Projectile drag (item C — battle-feel pass)

Kinetic projectiles slow down in flight under exponential drag and expire when their velocity drops below a configurable fraction of the muzzle speed. Drag is configured per weapon in `turret_guns.json` via two new optional fields on `ProjectileStats`:

| Field | Type | Default | Meaning |
|---|---|---|---|
| `dragK` | Float | `0f` | Drag coefficient. Per-frame: `velocity *= exp(-dragK * dt_seconds)`. `0f` disables drag (legacy behaviour — projectile range governed by `lifetimeMs` only). |
| `expirationVelocityFraction` | Float | `0f` | Fraction of muzzle speed at which the projectile expires. `0.3f` = expire when current speed drops to 30 % of muzzle. `0f` disables velocity-based expiration. |

Both fields must be > 0 for drag-aware expiration to kick in; otherwise the projectile falls back to the legacy `lifetimeMs` countdown. `lifetimeMs` is retained as a safety cap regardless of drag — the projectile expires on whichever fires first.

### Effective range — closed form

Integrated distance from `v(t) = v0·exp(-k·t)`, between `t = 0` and `t = -ln(expirationFraction) / k`:

```
effectiveRangeM = (muzzleSpeed / dragK) * (1 - expirationVelocityFraction)
```

Inverse — picking `dragK` for a target effective range:

```
dragK = muzzleSpeed * (1 - expirationVelocityFraction) / desiredRange
```

Worked example: `muzzleSpeed = 600 m/s`, `expirationVelocityFraction = 0.3`, `desiredRange = 3500 m` → `dragK = 600 * 0.7 / 3500 ≈ 0.120`. The bullet reaches its target at ~30 % muzzle speed, then expires shortly after if it overshoots.

The same calculation drives `ProjectileStats.effectiveRangeM()`, used by AI to decide when to fire (per-turret range gate) and to set orbit-engagement distance (`Ship.maxTurretEffectiveRangeM()` × `BasicAI.ORBIT_RANGE_FRACTION`).

### Velocity-aware penetration

`Bullet` computes `currentPenetration = armourPiercing * (currentSpeed / muzzleSpeed)` each frame and threads it into `KineticImpactResolver.resolve(...)`. At the muzzle, penetration equals the weapon's stated `armourPiercing`; at long range, it has decayed proportionally to current velocity. The penetration formula is linear; item E may revise the curve as a coordinated C+E change.

## Mount type — turret vs spinal (Spinal-Weapons U1/U4a)

A `WeaponMountDefinition.mountType` discriminates `"turret"` (default, free 360° traverse unless the mount authors `minArc/maxArc`) from `"spinal"` (a hull-aimed fixed mount with a ±2.5° micro-arc about `defaultFacing`, all in radians). Arc enforcement is real at runtime: a turret slews only within its arc and its fire gate suppresses shots whose lead-aim solution falls outside the arc — widened by the target's angular half-extent (the **hull-tolerant gate**, so a shot that would still clip the hull is taken at the clamped arc edge). The ship-builder arc/facing sliders are therefore live; a persisted custom design with authored arcs will hold fire where it once free-traversed.

### Burst magazines

A `Gun`'s cycle is `magazineCapacity` rounds fired in bursts of `shotsPerBurst` (`burstCycleMilliseconds` between rounds in a burst, `cycleMilliseconds` between bursts within a magazine), auto-reloading over `reloadMilliseconds` when empty. Setting `shotsPerBurst = magazineCapacity` gives the **attack-run** profile: the whole magazine empties as one continuous burst, then a long rearm. The AI can command a **premature rearm** with a partial magazine (duration proportional to rounds spent; unspent rounds are kept and never block the refill) — this is what lets the bomber rearm on the outbound BREAK. A weapon with an effectively-infinite `magazineCapacity` behaves as a normal sustained gun. The U7 fixture `spinal_lance` (AP, 6 rounds @ 250 ms, 9 s rearm, ~2 000 m) is the reference burst-magazine spinal; `fleet_design.md` §4.1's single-shot `lance_light` row is superseded by this model. Sustained line spinals (Falchion, Basilisk) mount a normal sustained gun as their spinal, not a burst magazine.
