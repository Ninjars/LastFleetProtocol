# Fleet Design — Keels, Hulls, Ships & Weapons (v1 proposal)

**Status:** Design proposal, updated 2026-08-02. Grounded in the Phase 3 impact model as implemented
(`KineticImpactResolver`, directional hybrid armour, area bursts, seeded RNG, evasion to-hit).
**Supersedes** the ad-hoc numbers in `default_ships/*.json` + `turret_guns.json` (the Phase 3
validation fleet) only as its relationships are validated. Subordinate to `docs/game_design.md`.
Foundation A takes a curated light/medium/heavy subset from this proposal and may revise it to pass
named interaction gates; authoring the complete roster belongs to the later mechanics/content expansion.

**What this document is:** a coherent top-down derivation of keel classes → armour tiers →
weapon tiers → hull outlines → ship roster, tuned so class roles are *expressible on the
battlefield* — with the maths shown, so retuning is a matter of moving named knobs, not
rediscovering relationships.

---

## 1. Design principles

1. **Roles are expressed through the penetration matrix, not HP pools.** Who can hurt whom,
   on which facing, at what range — that matrix *is* the class system. Evasion and rate of
   fire express it against small targets; armour hardness/density express it against big guns.
2. **The counter relationships.** Screens kill exposed lights. Lights harass mediums and punish an
   isolated heavy by reaching and slowly degrading its rear, but are not a guaranteed counter when a
   mixed formation can respond.
   Hunter-killers and bombers crack heavies. Heavies delete mediums and shrug off lights.
   Superheavies are siege pieces that need escorts. No class is safe from everything;
   no class kills everything.
3. **Combined arms is a fleet-composition property.** There is no mid-combat ammo switching:
   HE opens armour (density weakening), AP exploits openings (depth bursts). A pure-AP force
   stalls against thick armour by design — the all-heavy battleship *depends on escorts*.
4. **TTK bands** (from `game_design.md` §6 anchors — "losing → lost" in 30–90 s, ~5 min battle):
   - Hard counter (screen vs interceptor): mission-kill in **15–30 s** of sustained fire.
   - Favourable (heavy vs medium): **30–60 s**, taking only superficial return damage.
   - Peer (like vs like, HK-pack vs heavy): **60–120 s**, mutual attrition.
   - Mismatch (single light vs heavy front/side): effectively **never** inside one battle. A coordinated
     light squadron with sustained rear access can win slowly enough for supporting ships to respond;
     heavy main-gun hits threaten lights but tend to over-penetrate and deposit limited damage.
5. **The lift budget is mass.** A keel levitates a fixed total mass. Armour, turrets and
   modules spend it; the remainder is thrust-to-weight (speed/agility). This makes the
   armour-vs-guns-vs-speed trade physical and legible — it is Pillar 1's trade-off structure.
6. **Every number here is a starting point** for play-tuning, but the *relationships*
   (which margins are positive, which thresholds gate what) are the design.

---

## 2. Keel classes

The keel is the unearthed artifact: a levitating spine of fixed dimensions and lift capacity.
Hulls are built *around* keels — hull beam typically runs 2.5–4× keel width depending on role
(broader = more internal volume and slot area, at the cost of a bigger target silhouette).

| | **Light** | **Medium** | **Heavy** | **Superheavy** |
|---|---|---|---|---|
| Keel dimensions (m) | 50 × 5 | 100 × 10 | 250 × 30 | 400 × 50 |
| Lift budget (mass units) | 120 | 320 | 1,200 | 2,600 |
| Keel own mass | 30 | 80 | 300 | 650 |
| Keel module HP | 80 | 160 | 400 | 700 |
| Damage control (teams / HP·s⁻¹ each) | 1 / 4 | 2 / 5 | 3 / 6 | 4 / 8 |
| Target speed band (m/s) | 90–110 | 55–70 | 35–45 | 25–30 |
| Evasion band | 0.75–0.90 | 0.30–0.40 | 0.10–0.15 | 0.05 |
| Armour tier (base h / d) | 3 / 1.5 | 6 / 3 | 10 / 6 | 14 / 9 |
| Turret classes carried | L (fixed: M-bore) | L, M | L, M, H | L, M, H, SH |

Notes:
- **Speed bands** are targets; derive thrust values at implementation from final ship mass and
  drag coefficients (`terminalV = sqrt(thrust / dragCoeff)` per axis). Unspent lift budget is
  the speed lever: a ship at 75% budget should sit at the top of its band.
- **Module HP scale per keel** (same relationships as the current fleet, scaled):

| Module | Light | Medium | Heavy | Superheavy |
|---|---|---|---|---|
| Reactor (volatile) | 60 | 120 | 300 | 500 |
| Main engine | 50 | 90 | 220 | 350 (×2) |
| Bridge | 35 | 60 | 120 | 180 |
| Turret module (by turret class) | L 30 | M 50 | H 120 | SH 220 |
| Magazine (volatile — see §10 note) | 40 | 80 | 180 | 300 |

- **Module masses:** reactor 15/25/60/110, engine 10/20/50/90, bridge 8/12/25/40 by keel class.

---

## 3. Armour progression

`ArmourStats` base values per tier, with per-ship facing multipliers as the role knob:

| Tier | hardness | density | Typical facing multipliers (front/side/rear) |
|---|---|---|---|
| Light | 3 | 1.5 | 1.2 / 1.0 / 0.8 (bomber: 2.0 / 0.9 / 0.7) |
| Medium | 6 | 3 | 1.3 / 1.0 / 0.8 (screen: 1.0 / 1.0 / 0.9; HK: 1.1 / 1.4 / 0.7) |
| Heavy | 10 | 6 | 1.3–1.4 / 1.0 / 0.8 |
| Superheavy | 14 | 9 | 1.3 / 1.0 / 0.8 |

**Why these values:** hardness gates AP fusing (`effAP < hardness → no-fuse`) and density gates
HE piercing (`density > threshold → surface strip`). The tiers are spaced so each AP weapon
class penetrates its own tier's *side* comfortably, its own tier's *front* only up close, and
the tier above only on weakened or rear facings (see the matrix in §6).

**Armour mass** (line item in the budget): `density × perimeter(m) × 0.05`, scaled by the
average facing multiplier. Front-loading armour (bomber) is cheap; all-round thickness
(screen) is expensive per point.

**Weakening rates must be retuned** with this density scale — see mechanics change **R-B** in
§9. At current rates (`DENSITY_WEAKEN_RATE = 0.04`) one medium HE hit strips 1.8 density and
armour is paper; the design target is: *a dedicated HE ship opens a same-tier facing segment in
~15–25 s of sustained fire; one tier up in ~40–60 s; two tiers up effectively never solo.*

---

## 4. Weapon roster

Four turret classes (L/M/H/SH) × two ammo archetypes, plus one fixed mount. Fixed (spinal)
mounts carry one bore class heavier than the hull's turret class at ~0.7× the mass — that is
their entire reason to exist (the bomber's lance; medium/heavy spinal variants in §7.5).
"Fixed" is not literal: every spinal mount has a **micro-traverse arc of ±2°–2.5°** (4–5°
total, authored via `WeaponMountDefinition.minArc/maxArc`) so a well-flown approach holds a
firing solution without frame-perfect alignment. The hull is still the mount — ships with a
spinal primary need the spinal-aim / attack-run AI behaviours (see
`docs/plans/2026-07-03-001-feat-spinal-weapons-combat-ai-plan.md`).

### 4.1 Stat table (JSON-ready for `turret_guns.json`)

| id | class/mount | ammo | damage | burstDamage | AP | speed m/s | range m | dragK | toHit | cycle / burst / reload |
|---|---|---|---|---|---|---|---|---|---|---|
| `pd_light` "Skirmisher" | L turret | HE | 8 | 12 | 2 | 500 | 1,200 | 0.292 | **+0.55** | 2000 ms / 5 @ 80 ms / 800 ms |
| `lance_light` "Keelbreaker" | fixed (M-bore) | AP | 60 | 70 | 12 | 750 | 2,000 | 0.263 | +0.30 | 5000 ms / 1 / — |
| `he_medium` "Hammer" | M turret | HE | 30 | 45 | 4 | 550 | 2,200 | 0.175 | +0.25 | 3000 ms / 2 @ 150 ms / 1500 ms |
| `ap_medium` "Pike" | M turret | AP | 70 | 80 | 14 | 650 | 2,600 | 0.175 | +0.20 | 3500 ms / 2 @ 200 ms / 2000 ms |
| `he_heavy` "Maul" | H turret | HE | 60 | 90 | 6 | 600 | 3,000 | 0.140 | +0.15 | 4500 ms / 2 @ 300 ms / 2500 ms |
| `ap_heavy` "Ram" | H turret | AP | 150 | 160 | 20 | 800 | 3,500 | 0.160 | **0.00** | 7000 ms / 2 @ 400 ms / 3000 ms |
| `ap_superheavy` "Sunderer" | SH turret | AP | 300 | 300 | 28 | 900 | 4,500 | 0.140 | **−0.10** | 12000 ms / 2 @ 600 ms / 4000 ms |

All use `expirationVelocityFraction = 0.3`; `dragK = speed × 0.7 / range`. Flight time at
typical firing distance (~60% of range) lands in the 2–6 s experiential band for M/H/SH
weapons; `pd_light` is a close-in weapon and reads as tracer streams.

Ammo-archetype parameters:

| id | burstRadius | AP params | HE params |
|---|---|---|---|
| `pd_light` | 6 | — | threshold 1.6, maxPierceDepth 6 |
| `lance_light` | 7 | depthCoeff 0.10, overpenCutoff 9 | — |
| `he_medium` | 9 | — | threshold 2.2, maxPierceDepth 10 |
| `ap_medium` | 8 | depthCoeff 0.10, overpenCutoff **7** | — |
| `he_heavy` | 12 | — | threshold 3.5, maxPierceDepth 14 |
| `ap_heavy` | 10 | depthCoeff 0.03, overpenCutoff 12 | — |
| `ap_superheavy` | 16 | depthCoeff 0.02, overpenCutoff 14 | — |

Turret masses: L 8, M 25, H 90, SH 200; `lance_light` fixed mount 15. Spinal mounts author
`minArc/maxArc = ∓2.5°` about `defaultFacing` (the §4 micro-traverse), `mountType: "spinal"`.

> **Attack-run spinals are burst-magazine weapons (decision 2026-07-06, validated U7).** The
> `lance_light` row above is a single-shot 5 s cycle — geometrically unusable for the attack-run
> loop (the ≥80%-utilisation gate is unreachable at a 5 s cadence vs a ~35 s loop). Superseded by
> the **burst-magazine** model: a magazine of N rounds emptied across the RUN at a short intra-burst
> interval, then a long rearm begun on BREAK (unspent rounds never block the next pass). The U7
> validation fixture `spinal_lance` (6 rounds @ 250 ms, 9 s rearm) is authored against the *current*
> pre-rebalance `turret_guns.json` scale, not this §4.1 design scale; re-fit both when the
> fleet-catalog data pass puts the roster on the §4.1 numbers. **Line** spinal ships (Falchion,
> Basilisk — §7.5) keep a *sustained* spinal gun (e.g. `ap_heavy`), not a burst magazine: U7 found
> a burst lance on a station-holding line ship is catastrophic sustained DPS. See
> `docs/playtest-notes/2026-07-07-spinal-weapons-u7-validation.md`.

### 4.2 The toHit ladder is the anti-light axis

Hit chance = `1 − clamp(evasion − toHit, 0, 0.95)`. The **spread** between weapon toHit values
is what makes "anti-light" a real specialisation — note `ap_heavy` at 0.00 and `ap_superheavy`
*negative* (big guns can't track): 

| shooter ↓ vs target evasion → | Interceptor 0.90 | Bomber 0.75 | Screen 0.40 | Heavy 0.10 |
|---|---|---|---|---|
| `pd_light` (+0.55) | **65%** | **80%** | 100% | 100% |
| `he_medium`/`ap_medium` (+0.25/+0.20) | 35%/30% | 50%/45% | 85%/80% | 100% |
| `ap_heavy` (0.00) | **10%** | 25% | 60% | 90% |
| `ap_superheavy` (−0.10) | **5%** | 15% | 50% | 80% |

Negative toHit is legal under the current clamp — verify no lower clamp exists on the field.

### 4.3 The AP ladder and overpenetration

`effAP = statedAP × (currentSpeed / muzzleSpeed)` — at typical firing distance shells arrive
at ~70–85% muzzle speed, so *closing range is how you gain penetration margin*. Overpen
cutoffs are chosen so each AP gun **over-penetrates hulls two classes below it** (deposits
~10% damage): `ap_medium` overpens lights, `ap_heavy` overpens lights and (at point-blank)
mediums, `ap_superheavy` overpens mediums — a dreadnought *wastes* its main battery on a
screen, which is why it carries an escort or secondary battery.

### 4.4 Turret firing arcs & traverse (shipped 2026-07-26)

Turrets are **arc-limited, rate-limited mounts**, not free-360° swivels — a core ship-design axis. Both
reuse the Spinal-Weapons U1 firing-arc system (`WeaponMountDefinition.defaultFacing/minArc/maxArc` +
`mountType`, `TurretArc` clamp + hull-tolerant fire gate); nothing new was added to the engine, only
authored values.

- **Firing arc** (`minArc`/`maxArc` about `defaultFacing`, per hull weapon-slot). Null = free 360°
  (legacy/point-defense). The bundled fleet's **primary guns author a ±135° forward arc** (rear-blind
  90°): a fleeing ship faces its travel direction, so its rear-blind guns can't bear on a pursuer, while
  a head-on brawler's forward guns do — kiting is taxed by geometry (station/orbit combat is unaffected;
  broadside ≤135° still bears). Point-defense/spinal mounts keep their own (360° / micro-arc) coverage.
- **Traverse speed** (`GunData.traverseDegPerSec`, default 10°/s = byte-identical to the old hardcode).
  Heavy weapons author a slow traverse, light weapons fast — a slow gun can't keep a fast crosser inside
  its arc even when in range.
- **Target scoring** folds **relative crossing velocity** into hit-chance (`TargetSuitability.leadFactor`):
  a target crossing the line of sight fast (relative to the shooter) is rated harder to hit; faster shells
  lead less, so they are penalised less.
- **Debug overlay:** a toggleable radar layer (like range rings) draws each turret's arc wedge + live
  facing — dev aid for authoring/tuning arcs.

**Foundation-A role.** Forward arcs make threat-facing and rear access mechanically readable. The July
Skirmish-vs-Assault softening result remains evidence that facing can affect outcomes, not a balance
target. Foundation A retunes class-specific arcs and traverse against the isolated-heavy and staged
condition-change behaviour gates; full doctrine matchup tuning waits until those behaviours pass.

---

## 5. Hull outlines

Convex polygons in ship-local metres, +X forward (see `game_engine_principles.md`), CCW
winding. Multi-polygon hulls share full edges (the "connected convex hulls" model) — which
maps 1:1 onto the future section/socket grammar (bow / midship / stern sections). **Verify
convexity and shared edges in the dev ship builder on import.**

### Light keel (50 × 5)

**"Dart"** — interceptor. Slender, minimal silhouette (evasion is its armour):
```
(34,0) (10,6) (-14,7) (-26,4) (-26,-4) (-14,-7) (10,-6)
```

**"Cleaver"** — bomber. Broad armoured prow, tapering tail; reads as a flying axe-head:
```
(30,0) (26,6) (2,10) (-28,7) (-28,-7) (2,-10) (26,-6)
```

### Medium keel (100 × 10)

**"Manta"** — screen. Wide, rounded planform for all-round turret coverage:
```
fore: (55,0) (30,14) (0,17) (0,-17) (30,-14)
aft:  (0,17) (-35,15) (-52,8) (-52,-8) (-35,-15) (0,-17)
```

**"Cutlass"** — multirole. Classic destroyer lines:
```
fore: (58,0) (30,12) (-2,15) (-2,-15) (30,-12)
aft:  (-2,15) (-38,12) (-55,6) (-55,-6) (-38,-12) (-2,-15)
```

**"Sabre"** — hunter-killer. Lean and long; broadside-biased turret line:
```
fore: (62,0) (34,9) (0,12) (0,-12) (34,-9)
aft:  (0,12) (-40,10) (-58,5) (-58,-5) (-40,-10) (0,-12)
```

### Heavy keel (250 × 30)

**"Courser"** — battlecruiser. Fine bow, tapered citadel:
```
bow:   (132,0) (96,20) (58,26) (58,-26) (96,-20)
mid:   (58,26) (-42,28) (-42,-28) (58,-26)
stern: (-42,28) (-96,22) (-128,10) (-128,-10) (-96,-22) (-42,-28)
```

**"Citadel"** — battleship. Full beam plus turret sponsons (extra convex polys hung off the
citadel flanks — sponsons are damageable armour that shields the core, and mount wing turrets):
```
bow:      (128,0) (92,24) (52,32) (52,-32) (92,-24)
mid:      (52,32) (-48,32) (-48,-32) (52,-32)
stern:    (-48,32) (-98,24) (-124,12) (-124,-12) (-98,-24) (-48,-32)
sponson P: (28,32) (16,42) (-12,42) (-24,32)     [starboard mirrored in -y]
```

### Superheavy keel (400 × 50)

**"Leviathan"** — dreadnought:
```
bow:   (205,0) (150,30) (95,42) (95,-42) (150,-30)
fore:  (95,42) (-20,42) (-20,-42) (95,-42)
aft:   (-20,42) (-120,40) (-120,-40) (-20,-42)
stern: (-120,40) (-165,28) (-200,12) (-200,-12) (-165,-28) (-120,-40)
```

**"Ark"** — cargo superheavy (outline reserved for the economic/escort scenario space; blunt
bow, slab sides, beam ~110). Not a combat roster ship; exists because the fiction says the
biggest keels are prizes as freight platforms, and escort scenarios want a target worth dying for.

### Fantasy visual elements (beyond WW1/WW2 silhouettes)

The keel levitates; hulls owe nothing to hydrodynamics or aerodynamics. Elements that earn
their place — split by whether they change the *collision outline* or are close-view dressing:

**Outline-relevant** (extra convex polys / silhouette): turret **sponsons and outrigger
pylons** (guns held away from the citadel — big arc coverage, exposed volatile mounts);
**ram prows** (armoured wedge bows — the bomber's Cleaver); **asymmetric hulls** (a broadside
HK with its keel offset from centreline); **ventral stabiliser vanes** protruding past the
stern.

**Close-view / decoration** (no outline change yet): the **exposed keel glow** — older, rawer
keels shine through the hull plating in a running centreline seam (damage states can widen it);
**gondola bridges** slung beneath; **signal masts and sensor spires**; deck **banner rigging**
(no wind resistance matters — flags everywhere); **tiered open decks** (no waves to ship —
superstructure can be terraced like a wedding cake). These become faction vocabulary
(`docs/factions.md`).

---

## 6. The penetration matrix

Who fuses on whom (`effAP` at ~80% muzzle speed vs effective facing hardness). **NF** =
no-fuse (chip + weaken only), **PEN** = fused burst at depth, **OVER** = over-penetration
(~10% damage), **(c)** = only at close range (>90% speed):

| shooter ↓ vs facing → | Light (3–3.6) | Medium side (6) | Medium front (7.8) | Heavy side (10) | Heavy front (13) | SH side (14) | SH front (18.2) |
|---|---|---|---|---|---|---|---|
| `lance_light` (12) | PEN | PEN | PEN(c) | PEN(c, shallow) | NF | NF | NF |
| `ap_medium` (14) | **OVER** | PEN | PEN | PEN(shallow→deep as weakened) | NF / PEN(c) | NF | NF |
| `ap_heavy` (20) | **OVER** | PEN / OVER(c) | PEN | PEN(deep) | PEN | PEN(c, shallow) | NF / PEN(c) |
| `ap_superheavy` (28) | OVER | **OVER** | OVER | PEN | PEN(deep) | PEN | PEN |

HE never no-fuses: it surface-strips (weakening density) until the facing drops below the
weapon's threshold, then pierces for full payload. `pd_light` (threshold 1.6) pierces **light
armour immediately** — lights have no protection against screens, only evasion — but cannot
open medium+ armour alone at sane weaken rates; `he_medium` (2.2) opens mediums and, slowly,
heavies; `he_heavy` (3.5) opens heavies and dreadnought flanks.

Readings worth calling out:
- **Heavy front armour (13) walls out `ap_medium` (14)** except point-blank: hunter-killers
  must flank or close through fire — angling the bow at an HK squadron is a real defensive verb.
- **Superheavy front (18.2) walls out even `ap_heavy`** — only a dreadnought duels a
  dreadnought head-on. Battleships must get to its flanks; HE must open it first.
- **AP no-fuse chips still weaken** (hardness slowly): ~10–15 no-fuse `ap_heavy` hits crack a
  dreadnought's face open — a battleship line *can* eventually breach the wall, on a timescale
  (60–90 s) that reads as a siege.

---

## 7. Ship roster

Budget sheets: `spend = keel + modules + turrets + armour`; remainder is speed margin.

### Light keel (budget 120)

**Sparrowhawk — interceptor** (Dart hull). Evasion 0.90, top of speed band (~105 m/s).
- 2 × `pd_light`: bow dorsal (18,0) arc ±150°; mid dorsal (−6,0) arc ±160°.
- Armour h3/d1.5, 1.2/1.0/0.8. Modules: reactor (−8,0), engine (−20,0), bridge (10,0).
- Spend: 30+33+16+11 = 90 → **30 spare (25%)** — the fastest thing in the sky.
- Role: hunt bombers, screen for heavies against other lights, harass opened medium facings.
  Dies fast to screens (§8); can't scratch heavy armour (pd threshold 1.6 vs d6+).

**Petrel — bomber** (Cleaver hull). Evasion 0.75, ~95 m/s.
- 1 × `lance_light` fixed spinal, mount (24,0), facing 0°. Nothing else — the run is the ship.
- Armour h3/d2, **2.0/0.9/0.7** (front face h6/d4 shrugs PDC fire frontally until stripped).
- Spend: 30+33+15+15 = 93 → 27 spare.
- Role: attack runs on heavy/superheavy *flanks* (12 AP pens heavy side only up close — the
  run must be pressed). A flight of 3–4 silences a battleship flank in a few passes. Hard-
  countered by screens; escorted by Sparrowhawks.

### Medium keel (budget 320)

**Harrier — screen** (Manta hull). Evasion 0.40, ~62 m/s.
- 4 × `pd_light` at the quarters (32,±14 / −30,±13), overlapping 360° coverage; 1 × `he_medium`
  centreline (0,0) wide arc.
- Armour h6/d3, uniform 1.0/1.0/0.9 (no weak facing to exploit — swarms can't get behind it).
- Spend: 80+57+57+45 = 239 → 81 spare (agile for a medium).
- Role: delete lights (65–80% hit, immediate HE pierce); its `he_medium` contributes to opening
  bigger targets. Helpless against heavy armour; must not be the last ship standing.

**Kestrel — multirole** (Cutlass hull). Evasion 0.35, ~60 m/s.
- 2 × `he_medium` (fore superfiring: 34,0 / 14,0) + 1 × `ap_medium` (aft centreline −30,0).
- Armour h6/d3, 1.3/1.0/0.8.
- Spend: 80+57+75+47 = 259 → 61 spare.
- Role: the line ship. HE opens, own AP (and squadmates') exploits. The default squadron filler
  and the combined-arms invariant made hull.

**Shrike — hunter-killer** (Sabre hull). Evasion 0.30, ~58 m/s.
- 3 × `ap_medium` centreline (36,0 / 0,0 / −36,0), arcs biased to broadsides (±30°–150°).
- Armour h6/d3, **1.1/1.4/0.7** — side hardness 8.4: it *wants* to be beam-on, presenting its
  thickest face while its whole battery bears. Rear 4.2 is its death zone.
- Spend: 80+57+75+55 = 267 → 53 spare.
- Role: kill heavies at squadron scale (2–3 Shrikes per battleship); pen margin grows as
  facings weaken. Loses a 1v1 against a healthy battlecruiser — packs and picked moments.

### Heavy keel (budget 1,200)

**Bastion — battlecruiser** (Courser hull). Evasion 0.15, ~42 m/s.
- 2 × `ap_heavy` centreline (95,0 / −70,0) + 4 × `he_medium` wings (30,±22 / −20,±22) +
  2 × `pd_light` (55,0 / −95,0).
- Armour h10/d6, 1.3/1.0/0.8.
- Spend: 300+135+296+180 = 911 → 289 spare (fast for a heavy — it picks its fights).
- Role: self-contained combined arms: its own HE opens what its AP exploits. Comfortably
  whittles mediums (§8); overpens lights and relies on its PDCs + escorts against swarms.

**Redoubt — battleship** (Citadel hull). Evasion 0.10, ~38 m/s.
- 4 × `ap_heavy`: superfiring fore pair (95,0 / 60,0), aft pair (−60,0 / −95,0); wing arcs via
  sponson `pd_light` pair (0,±38).
- Armour h10/d6, **1.4/1.0/0.8** (front 14 — a heavy that faces its enemy walls out `ap_heavy`
  at range).
- Spend: 300+135+376+190 = 1,001 → 199 spare.
- Role: pure AP throw-weight — the wall of battle. **Deliberately violates combined-arms on
  its own hull:** against thick armour it no-fuses until *someone else's* HE opens the target.
  Escort dependency is the class's designed weakness, not a bug.

### Superheavy keel (budget 2,600)

**Sovereign — dreadnought** (Leviathan hull). Evasion 0.05, ~28 m/s.
- 2 × `ap_superheavy` superfiring fore (150,0 / 95,0) + 4 × `he_heavy` wings (20,±36 / −80,±34)
  + 4 × `pd_light` corners.
- Armour h14/d9, 1.3/1.0/0.8. Twin engines, twin-volatile reactor pair (−60,0 / −90,0).
- Spend: 650+420+992+405 = 2,467 → 133 spare (it does not dodge; it arrives).
- Role: siege piece and fleet anchor. Sunderers duel other capitals and crack heavy fronts;
  its own `he_heavy` battery opens targets for itself and everyone else. Overpens mediums with
  the main battery — screens and interceptors are its escorts' problem, and an unescorted
  Sovereign vs a Shrike pack is a slow, losing siege in reverse.

### 7.5 Spinal-mount variants (deferred — not in the validation eight)

The fixed-mount rule (§4: one bore class heavier, ~0.7× mass, ±2°–2.5° micro-arc) scales up
the keel classes. These are the designed extension points once the spinal-aim AI lands:

- **Falchion — gun destroyer** (Sabre hull, medium keel). 1 × spinal `ap_heavy` (mass ~63)
  + 1 × `pd_light`. Heavy-class alpha on a medium silhouette: it duels above its weight but
  must *point at* its work — chase posture with spinal-aim, dead rear arc, and a long reload
  it spends exposed. Spend ≈ 80+57+71+50 = 258 ≤ 320.
- **Basilisk — siege monitor** (Courser hull, heavy keel). 1 × spinal `ap_superheavy`
  (mass ~140) + 2 × `he_medium` wings + 2 × `pd_light`. A dreadnought's gun without a
  dreadnought's cost — the foundry-poor nation's answer to the Sovereign (see
  `docs/factions.md`: a natural Veresk Combine hull). Spend ≈ 300+135+206+180 = 821 ≤ 1,200.

Both work under the existing "close" engagement posture *only if* the ship preferentially
aims its hull at the spinal firing solution; that behaviour plus the bomber attack-run logic
are specced in `docs/plans/2026-07-03-001-feat-spinal-weapons-combat-ai-plan.md`.

**Slot-position doctrine** (narrative and mechanics agree): magazines adjacent to their
turrets (cook-off risk where the guns are — flank hits silence batteries loudly); reactors
deep amidships on the keel line (only deep pens or cascades reach them — reactor kills feel
earned); bridges in forward superstructure (raking fire can decapitate — a story, not a
statistic); engines aft behind the thin rear facing (crossing the T has a payoff). The keel
spine itself runs the centreline: the deepest thing on the ship, killed only by the biggest
margins — "sinking out" via keel damage is rare and dramatic.

---

## 8. TTK analysis — anchor matchups

Method: `delivered DPS ≈ salvo payload × shots/s × hit% × pen-efficiency`, vs the module-HP
pool that constitutes a mission-kill (not every point — bursts that land on empty hull do
nothing, so practical TTK runs ~1.5–2× the naive number; DC repair extends further).

| Matchup | Maths sketch | Expected TTK | Target band |
|---|---|---|---|
| Harrier vs Sparrowhawk | 3 PDCs bearing × 21 raw dps × 65% hit, immediate HE pierce vs ~120 HP pool | **15–30 s** | hard counter ✓ |
| Harrier vs Petrel (frontal) | 80% hit but front face d4 > 1.6 → strip phase first | **~2 passes** | bombers need escorts ✓ |
| Redoubt vs Harrier | 2 turrets bearing, 60% hit, full-payload bursts (margin 9 < cutoff 12) vs ~430 pool | **30–60 s** | favourable ✓ |
| Harrier squadron vs Redoubt (front/side) | light fire largely glances or strips armour slowly | **>4 min** | superficial ✓ |
| Harrier squadron vs Redoubt (sustained rear) | coordinated rear access slowly opens thin armour and disables aft systems | **90–180 s total pressure; 30–90 s from clear failure to loss** | isolation threat; rescue window ✓ |
| Sparrowhawk vs Redoubt | 10% hit × overpen (16 dmg) each way ≈ nothing | **≫ 5 min** both ways | mutual futility ✓ |
| 2× Shrike vs Bastion (flank) | 6 Pikes, ~100% hit, 13 m pens deepening as segments weaken | **60–120 s** | peer/pack ✓ |
| Bastion vs Shrike (return) | Rams 70% hit + Hammer wings vs ev 0.30 | kills one Shrike in **~45–60 s** | packs required ✓ |
| Petrel flight (×3) vs Redoubt flank | close-range 8 m pens clip wing turrets/engines | flank silenced in **3–4 runs** | raiders ✓ |
| Sovereign vs Redoubt (frontal) | Sunderer pens front (margin ~4) for 25 m bursts; return no-fuses until face cracks | Sovereign wins in **~90 s**; alone it still takes ~2 min of chipping to crack | siege ✓ |

Run these as scripted scenario pairs at implementation (see §11) and tune toward the bands:
the first knobs to reach for are **toHit spread** (anti-light axis), **weaken rates** (opening
tempo), and **fire cycles** (raw DPS) — in that order, because they're the most isolated.

> **Spinal-behaviour matchups validated (U7, 2026-07-07)** — proxy fixtures on the current
> validation-fleet scale (not §4.1), 100-seed sweeps:
> - **Petrel flight (×3) vs heavy** — raiders win 96–98%, silencing the heavy in ~2 concentrated
>   passes (the RUN→BREAK→REPOSITION loop is confirmed executing from the trajectory stream). ✓
> - **Petrel flight vs PDC screen** — screens counter on balance (82% under random) but only
>   *softly* under aggressive scripted play (56%). The "bombers need escorts / hard-countered by
>   screens" intent holds directionally; min-range-floor tuning tracked in `docs/tech-debt.md`.
> - **Falchion (spinal-aim line ship) vs frigate** — wins 77–90% taking zero penetrating damage,
>   once its spinal is a *sustained* heavy gun (not the bomber's burst lance). Spinal-aim viable. ✓
>
> Full report: `docs/playtest-notes/2026-07-07-spinal-weapons-u7-validation.md`.

---

## 9. Mechanics changes required / recommended

The tier spread exposes real limits in the current resolver. In priority order:

- **R-A (required): pen-relative ricochet.** Today `glance if cos(incidence) < hardness ×
  0.05`. At superheavy front hardness 18.2 the threshold is 0.91 — *everything* glances outside
  ±24° of square-on, including Sunderer shells that would pen. Replace with
  `cos(incidence) < RICOCHET_FACTOR × max(0, hardness − 0.5 × effAP)`: big guns bite into armour
  they can defeat; small guns skip off everything (a PDC shell vs a dreadnought face glances at
  almost any angle — correct and evocative). Without this change, hardness above ~16 is
  unusable and the superheavy tier doesn't work.
- **R-B (required): weaken-rate retune.** `DENSITY_WEAKEN_RATE 0.04 → 0.01`,
  `HARDNESS_WEAKEN_RATE 0.01 → 0.0025` as starting points for the new density scale (§3
  target tempos). At current rates one Hammer hit strips 1.8 density — armour tiers would be
  cosmetic.
- **R-C (recommended): geometric overpen and depth clamp.** Clamp AP fuse depth to the hull
  chord along the shot line, and over-penetrate when computed depth exceeds ~0.9× chord —
  making calibre-vs-hull-size emergent rather than encoded per-weapon (`apOverpenCutoff`
  becomes a fallback). Removes the current oddity of 40 m fuse depths inside 30 m hulls.
- **R-D (required by Foundation A): speed-scaled evasion plus bounded active evasion.**
  `effEvasion = authored × (0.35 + 0.65 × currentSpeed / maxSpeed)`. A parked interceptor is
  a target; evasion becomes something ships *do*, not something they *have*. Add small, threat-aware
  speed and heading changes against distant incoming fire while preserving formation intent. Exact
  bounds are characterized through Foundation A's isolated-heavy approach gate.
- **R-E (verify): negative `toHitModifier`.** The Sunderer uses −0.10; confirm the resolver
  doesn't clamp toHit at 0 before the miss computation.

---

## 10. Module roster note (S4)

This catalog needs one addition to the current type set (`REACTOR / MAIN_ENGINE / BRIDGE /
KEEL / WEAPON`): **MAGAZINE** — volatile (radius ~0.4× the served turret's burst radius × count,
strength ~2× its turret's burstDamage), placed adjacent to turret groups, and *required* by
its turrets (destroyed magazine silences the battery even if turrets survive). It is the
premier "damage tells stories" module: flank pen → magazine cook-off → battery gone + hull
breach is exactly the dramatic-event currency Phase 3 exists for. If MAGAZINE slips, the
roster above still works (volatiles stay on reactors only) — but sponsons and wing batteries
lose their best story.

Fire-control / signals / aux modules remain deferred per `game_design.md` S4.

---

## 11. Validation checklist

1. Select and author the minimum real light/medium/heavy reference subset needed by Foundation A;
   recompute actual masses and verify convexity/shared edges. Do not author the full roster yet.
2. Implement only the mechanics required by the named gates, including the armour relationships,
   bounded active evasion, and weapon-authored deviation. Characterize each before tuning.
3. Scripted scenario per applicable §8 row (seeded RNG makes these reproducible regression baselines —
   the I3 payoff). Record TTK; tune to bands with the knob order given in §8. **Run these as
   `:tools:sim-runner` sweeps** (`docs/ai_workflows.md` Workflow 6): each §8 matchup is a scenario
   preset, `--seeds 0..N` gives the distribution, and `summary.jsonl` yields TTK/outcome directly.
   Add each matchup to `ScenarioPresets` (as `heavy-mirror` already is) so it stays a regression
   baseline. (Note: the current `default_ships`/`turret_guns` are the pre-rebalance validation fleet
   — a `heavy-mirror` sweep on them shows ~5 s mutual annihilation, exactly the gap this retune closes;
   see `docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md`.)
4. Run Foundation A's isolated-heavy gate, then its staged condition-change gate: even primary line
   divisions of one heavy and two medium squadrons engage before a separate light division arrives on
   one flank, threatens the heavies' rear arcs, and prompts defending mediums to screen. Mirror flank
   ownership and vary range, bearing, offset, arrival geometry, and tuning/holdout seed; verify role
   behaviour, opening-order contrast, reaction windows, and radar readability before any doctrine
   matchup matrix.
5. Fold results back: update this doc's numbers, revise `docs/ship.md` / `docs/weapons.md`
   per the docs-never-rot rule, and record baked-in assumptions in `docs/tech-debt.md`.

## 12. Open questions

- **Q1.** Should `pd_light` get a concussive (proximity) variant when the concussive family
  unparks, making screens also the missile/AA answer? (Leans yes — see `docs/factions.md` on
  how missiles reshape the screen role.)
- **Q2.** ~~Fixed mounts for mediums~~ — resolved into §7.5 (Falchion gun destroyer, Basilisk
  siege monitor), gated on the spinal-aim AI plan; kept out of the validation eight.
- **Q3.** Does the Ark (cargo superheavy) justify an escort/convoy scenario type in skirmish
  scope, or is it faction/campaign material only?
- **Q4.** Evasion currently encodes both agility *and* silhouette size. If light hulls get big
  visual variants, split a `signature` term out of evasion (interacts with R-D).
