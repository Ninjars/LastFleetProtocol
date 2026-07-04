# Factions & the Evolution of Keel Warfare

**Status:** Forward-looking design-space document, 2026-07-03. Guidance for future faction,
content and narrative work — nothing here is implementation scope for the current validation
phases. Subordinate to `docs/game_design.md`; mechanical vocabulary references
`docs/fleet_design.md`.

**Purpose:** treat the evolution of ship design as a *narrative process* — a world working out,
generation by generation, how to weaponise a technology it did not invent — so that faction
differences fall out of *history and circumstance* rather than a stat sheet with hats. Every
faction difference should be explainable by: what foundries they hold, what military tradition
they converted, and what they learned the hard way.

---

## 1. Setting bible — the Keelworks

- **The keels come from unearthed machine factories** — the *Keelworks* — buried,
  incomprehensible, and operational. A Keelworks produces keels of one class, at a fixed
  cadence, from raw material fed to it. Nobody can read its plans; nobody can change its mind.
- **Keelworks cannot be moved or duplicated.** Nations exist *because of* and *around* their
  foundries. Territory means little; the foundry is the crown jewel, the capital grows around
  it, and wars are fought over the rare large ones.
- **Larger works are rarer.** Light-keel works number in the dozens across the world;
  medium works are strategic assets; heavy works are named like holy places. **Superheavy
  works are known to exist in exactly two places** — and one of them changed hands three times
  in a generation (see §2). A superheavy keel is a force multiplier when armed and an economic
  powerhouse when laden — every one afloat has a name, a history, and a file in every
  admiralty.
- **Flight is otherwise unmastered.** The surrounding technology is roughly early-20th-century:
  steel, steam and oil, wireless telegraphy, optical fire control, chemical propellant guns.
  No aeroplanes worth the name — the sky belongs to the keels alone. (This is why *everything*
  airborne in the game is keel-built: there is no "air force", only fleets.)
- **Keels are alive-ish.** They hum, they glow along their spines, they resist tampering.
  Cutting one apart kills it. Salvage — recovering an intact keel from a wreck — is therefore
  an industry, a doctrine, and for one faction (§4.4) a national identity.

### What a keel dictates (and what it doesn't)

A keel fixes: dimensions, lift budget, and (per `fleet_design.md`) the coarse class of
everything built on it. A keel does *not* dictate hull form, armour philosophy, armament mix,
or doctrine — that is where nations diverge, and that divergence is the faction design space.

---

## 2. The generational narrative — how ship design evolved

Use these as tech-flavour strata: older factions carry visible habits (and hulls) from earlier
generations. A faction's roster should read like geology.

**Generation I — Freight and Terror (the conversion era).** The first armed keels were
sky-barges with naval guns lashed to them: uniform citadel armour (nobody understood facing
yet), guns wherever deck allowed, crews from wet navies who still thought in broadsides. Ugly,
slow, terrifying to people who had never been shot at from above. *Visual vocabulary: hulls
that are obviously boats, external plumbing, guns on improvised bandstands.*

**Generation II — The Gunkeel Revolution (the dreadnought moment).** Someone built the first
*purpose-designed* warkeel — centreline turrets, directional armour concentrated where the
enemy is, speed from lift-budget discipline — and obsoleted every fleet on the planet
overnight. The arms race that followed produced the modern grammar: bow-heavy armour,
superfiring main batteries, the lift-budget trade as conscious doctrine. *Visual vocabulary:
the WW1 battleship silhouette; the roster's Redoubt is a late-Gen-II design philosophy that
refuses to die.*

**Generation III — Role Doctrine (now; the playable roster).** Combined-arms thinking: screens
raised against the light swarms, hunter-killers as answer to the wall of battle, the
HE-opens/AP-exploits ammunition economy, evasion understood as armour for the small. Fleets
became *compositions*. This is `fleet_design.md`'s counter-triangle, historicised.

**Generation IV — the horizon (missiles, beams, and heresy).** Two technologies loom (both
parked in `game_design.md` §7 — this section is their narrative pre-work):

- **Missiles** are, scandalously, *rocketry plus salvaged keel fragments* — a shard of dead
  keel gives a projectile lift and a crude will of its own. Guided standoff weapons that fly
  in visible, dread-inducing salvo tracks (perfect radar language), can be dodged by the
  agile, and *shot down by screens* — which is how the screen role survives Gen IV: PDC ships
  become AA ships. Missile doctrine favours whoever has salvage streams and light foundries;
  it is *commitment at range* — you fire your magazine and then you are a freighter.
- **Beams** tap the keel's own hum — over-driven reactor output shaped into a lance of light.
  Instant hit (no flight time, no dodging: the hard counter to the evasion meta), brutal
  against light craft, shallow against density (armour keeps its meaning), and hungry: beam
  ships are reactor-heavy, run hot (the parked heat system's natural re-entry point), and
  their firing keels *visibly dim between shots*. Beam doctrine favours the superheavy-rich —
  those with lift budget to spend on reactors instead of shells.

The design intent for Gen IV: **missiles counter armour-camping, beams counter evasion,
screens counter missiles, armour counters beams** — the counter-triangle grows two new
vertices without invalidating a single Gen III hull.

---

## 3. The doctrine axes (faction design space)

Factions should differ along these axes, and *visibly* — a player should identify a faction
from silhouettes at radar zoom before reading a single stat:

| Axis | Range | Made visible by |
|---|---|---|
| **Foundry endowment** | which keel classes are abundant / scarce / absent | fleet composition itself |
| **Armour philosophy** | facing-worship (bow-tank) ↔ uniform ↔ armour-is-cowardice (speed) | hull proportions, sponsons, prow shapes |
| **Range philosophy** | standoff artillery ↔ line of battle ↔ knife-fight | weapon mix, engagement AI defaults |
| **Origin tradition** | wet navy ↔ siege artillery corps ↔ merchant marine ↔ salvage guild | naming, iconography, formation habits |
| **Relationship to the keel** | reverence ↔ instrument ↔ commodity ↔ prey | keel-glow treatment, hull symmetry, maintenance state |
| **Gen IV affinity** | missile ↔ beam ↔ refusal (gun conservatism) | future roster slots |

**Mechanical fingerprints should be small, legible knobs** — ±10–15% on existing stats, or a
unique hull/weapon variant — never new rule systems per faction. A faction is a *bias*, not a
different game: e.g. one gets +armour mass efficiency, one gets −turret mass, one gets
+evasion band, one gets +DC teams and salvage-mixed rosters. All expressible in existing JSON.

---

## 4. Four faction archetypes

Names are working placeholders; the *shapes* are the design.

### 4.1 The Concordat of the Long Keel — "the wall"

**Endowment:** one of the two superheavy works, plus heavy works. Light keels scarce.
**History:** old empire; its wet-navy aristocracy converted earliest and hardest into Gen II
and never emotionally left it. **Doctrine:** the line of battle — bow-armoured capitals
advancing in parade order; escorts exist to serve the capitals. Facing-worship: their AI
defaults angle bows to threat and their front multipliers run hot (1.4–1.5) while rears run
thin. **Visuals:** cathedral gravity — gilded ram prows, banner rigging, symmetric superfiring
batteries, keel glow *framed* in ceremonial cowling like a relic under glass. **Fingerprint:**
+armour mass efficiency, −evasion band; unique hull: a Citadel variant with a third fore
turret and no aft battery ("never show them your stern" as national policy).
**Gen IV:** beams — they alone can afford reactor-lift, and instant-hit weapons rescue their
slow fleets from the evasion meta that torments them. **Designed weakness:** few hulls, slow
replacement; loses attrition wars; pathologically escort-poor against swarms.

### 4.2 The Veresk Combine — "the line"

**Endowment:** the richest belt of medium works in the world; heavies few, superheavies none.
**History:** industrial federation; its tradition is the artillery corps and the production
line, not the quarterdeck. **Doctrine:** combined arms as religion — balanced squadrons
(Kestrel-heavy), standardised parts, replaceable ships, win by composition and logistics.
The faction that plays closest to `fleet_design.md`'s intended counter-triangle. **Visuals:**
riveted utilitarianism — slab sponsons, uniform grey geometry, stencilled hull numbers, keel
glow escaping through expansion joints like furnace light. **Fingerprint:** −turret mass
(standardisation), +reload tempo; unique hull: a Cutlass variant with a fixed spinal
`ap_heavy` (the "gun destroyer" of `fleet_design.md` Q2). **Gen IV:** missiles — cheap,
factory-made standoff mass fits the doctrine perfectly. **Designed weakness:** no true
capitals; a Concordat wall, met head-on, walks through them.

### 4.3 The Skyshoal Compacts — "the swarm"

**Endowment:** dozens of scattered light works (island chains, mountain states), a few
mediums, nothing bigger. **History:** merchant marine and privateers; keels as livelihood
before weapons. **Doctrine:** the raid — interceptor/bomber packs, screens as pack-mothers,
never hold ground, kill flanks and withdraw. Speed-is-armour taken as identity (evasion bands
+0.05 across the roster). **Visuals:** heraldic anarchy — painted hulls, asymmetric designs
(offset keels, single-sponson broadsiders), gondola bridges slung low, keel glow bared like
rigging lights. **Fingerprint:** +evasion, +speed margin conventions, cheap light hulls;
unique hull: a twin-keel light (two 50×5 keels yoked — the catamaran gunship, lift budget 200
on a light silhouette). **Gen IV:** micro-missiles and strike doctrine — their bomber
tradition graduates into the missile age first. **Designed weakness:** cannot crack a
defended capital; wins nothing standing still; magazine-limited.

### 4.4 The Ashmarket Syndicate — "the salvage"

**Endowment:** *no foundry at all.* Every keel is recovered, bought, or stolen. **History:**
the salvage guilds that grew rich raising dead keels from Gen II battlefields; part nation,
part cartel. **Doctrine:** the hunt — kill efficiently, *preserve the keel*, recover it.
Hunter-killer specialists (Shrike-heavy), boarding-and-recovery fantasies later. They shoot
to silence and withdraw, not to detonate: a reactor cascade is a financial tragedy.
**Visuals:** mismatched plate, visible keel scarring and graft-seams, hulls that are
palimpsests of three previous ships, glow interrupted where spines were spliced.
**Fingerprint:** +DC teams (crews that *know* ships), rosters that legally mix any keel
class, one-off captured/prototype hulls; unique mechanic candidate (later): withdrawal
denial / wreck capture objectives. **Gen IV:** whatever they can steal — the narrative
license for exotic one-off beam-kinetic hybrids and player-facing prize scenarios.
**Designed weakness:** irreplaceable losses; every dead ship is a keel they must recover or
mourn; no standardisation (repair/logistics penalties when that system exists).

---

## 5. What this asks of the systems (forward guidance)

Cheap hedges worth taking *now* (already true or nearly free):
- Keep all faction-relevant numbers in JSON (already the rule) — fingerprints are data.
- Hull outlines as convex-poly sets already support asymmetry, sponsons, twin-keel yokes.
- The Withdrawing/wreck lifecycle already creates the *object* Ashmarket doctrine cares about.
- Seeded RNG + scenario scripts make faction-balance regression testable per matchup.

Deliberately *not* now: faction AI personalities (needs the AI-admiral phase), boarding/
capture, missile/beam implementation, campaign economy. Each has a home in this document
when its phase arrives.

**Scenario seeds** (cheap content wins once Phase 4 lands): Concordat wall vs Combine line
(composition vs mass); Skyshoal raid on a Concordat Sovereign with thin escorts (the swarm
problem); Ashmarket wolfpack vs damaged Combine squadron limping home (the hunt); convoy
escort of an Ark superheavy through Skyshoal territory (the economic prize made playable).
