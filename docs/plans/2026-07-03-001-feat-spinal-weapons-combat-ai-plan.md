---
title: "feat: Spinal Weapons & Combat-Behaviour Alignment"
type: feat
status: draft
date: 2026-07-03
origin: docs/fleet_design.md
---

# feat: Spinal Weapons & Combat-Behaviour Alignment

## Overview

`docs/fleet_design.md` introduces fixed spinal mounts (a bore class heavier than the hull's
turret class, ±2°–2.5° micro-traverse) and ships built around them: the **Petrel** bomber
(light keel, attack runs) and the deferred §7.5 variants (**Falchion** gun destroyer,
**Basilisk** siege monitor). None of these are flyable by the current AI. This plan makes
spinal weapons real at runtime and — since we're opening the combat-behaviour layer anyway —
audits and retunes the existing engagement behaviour so it matches the intended weapon
capabilities (range fractions vs penetration decay, posture per role, fire discipline).

Three bodies of work, smallest-first: **arc enforcement** (mechanical), **spinal aim**
(a desired-heading channel through the navigator), **attack runs** (a per-ship behaviour
state machine timed to the weapon's reload). Plus the **behaviour audit** that keeps the
rest of the fleet honest.

## Current-code grounding (verified 2026-07-03)

- `Turret.kt`: turrets track 360° at `rotationSpeed = 10°/s`; fire gate is range-only
  (aim-point distance ≤ `effectiveRangeM`). **`WeaponMountDefinition.minArc/maxArc` exist,
  are builder-editable, and are ignored at runtime.**
- `ShipNavigator.kt`: heading is always derived — from the movement destination, else the
  combat target, else the velocity vector. **No caller can request a heading independently
  of position.** Turn rate = `angularThrust / mass × TURN_RATE_SCALE`, clamped per frame.
- `BasicAI.kt`: `SquadronCommand` (HoldAndFire / Repositioning / Committed(posture,
  orbitDirection)) drives an exhaustive `when`. Movement behaviours are Orbit and Chase only.
  Constants: `ORBIT_RANGE_FRACTION = 0.8`, `CLOSE_RANGE_FRACTION = 0.4`,
  `ORBIT_SIDE_OFFSET_FRACTION = 0.3`.
- Target selection is nearest-valid, retarget every 500 ms; no weapon-vs-target suitability
  anywhere. Per-ship evasive movement does not exist (squadron drift only).
- Tests: `BasicAICharacterizationTests` (golden Phase-1 behaviour),
  `BasicAIControlInversionTests`, `FocusFireTargetingTests` — mock ships, float-tolerance
  position assertions.

## Design contracts

### C1 — Spinal mounts are hull-aimed weapons with a micro-arc

A spinal mount authors `minArc/maxArc = ∓2.5°` about `defaultFacing` (per `fleet_design.md`
§4). The arc exists to *forgive* small alignment error, not to replace aiming: the hull is
the mount, so the ship's AI must produce the alignment. Arc enforcement applies to all
mounts (turrets with authored arcs get them too — sponson/wing arcs become real).

### C2 — The attack run (light spinal craft, e.g. Petrel)

Light craft must stay fast (evasion is their armour — doubly so once `fleet_design.md` R-D
speed-scaled evasion lands). The bomber therefore fights in a loop, timed to its weapon:

```
          ┌─────────────► REPOSITION ────────────┐
          │        (full speed, out to run-start  │
          │         point off target's rear/flank │
          │         quarter, ~1.1–1.3 × weapon    │
          │         range; gun reloading)         │
          ▼                                       │
        BREAK ◄──── RUN ◄─────────────────────────┘
   (hard turn away,   (turn in; desired heading =
    keep speed, past   firing solution; FIRE when
    min-range floor    arc + range gates open)
    ~0.3 × range)
```

- **Timing contract:** begin the turn-in when `timeToAlign + timeToClose ≈ remainingReload`,
  so the gun comes ready as the solution opens. Loop period ≥ weapon cycle time; the tuning
  target is **fire-rate utilisation ≥ 80%** of the weapon's theoretical maximum.
  `timeToAlign = headingError / turnRate` (turn rate from `angularThrust/mass`), both already
  available to the AI.
- **Facet selection:** bias the run-start point toward the target's **rear hemisphere**
  (rear armour multiplier 0.7–0.8 is the design's reward for this); accept a side aspect
  when the rear is unreachable within the timing budget (e.g. target turning with you).
- **Never stall:** if the run overshoots inside the min-range floor, break immediately —
  fly *through* the pass rather than braking to hold alignment. Speed at the moment of fire
  should be ≥ ~70% of max (test invariant).

### C3 — Spinal aim (medium/heavy spinal ships, e.g. Falchion, Basilisk)

These are line ships, not strafers: existing **Chase posture + close range** is the right
movement, with one change — while `Committed` and within ~1.2× weapon range, the ship's
desired heading is the **lead-aim solution bearing** for its primary spinal weapon, not the
travel direction. Translation still solves the range band (lateral thrust pays the cost of
holding aim while manoeuvring — that inefficiency is the class's designed tax).

### C4 — Behaviour is authored data, not class-sniffed

Per `game_engine_principles.md` (data-driven values): ship JSON gains a
`combatBehaviour: "line" | "attack_run"` field (default `"line"`), and the "primary spinal
weapon" is detected as the largest fixed-mount weapon. No behaviour keyed off ship class
names.

## Requirements

- **R1.** `minArc/maxArc` enforced at runtime: turret rotation clamped to arc; fire
  suppressed when the aim solution falls outside the arc. Null arcs = unrestricted (current
  behaviour; characterization tests stay green).
- **R2.** `ShipNavigator.navigate()` accepts an optional independent `desiredHeading`;
  when present it overrides derived heading while thrust continues to solve position.
- **R3.** Spinal-aim: ships with a primary spinal weapon supply the firing-solution bearing
  as `desiredHeading` while engaged in range (C3).
- **R4.** Attack-run behaviour state machine (C2), selected by `combatBehaviour: "attack_run"`,
  with reload-synchronised run timing and rear-facet bias.
- **R5.** Engagement-range audit & retune: posture fractions matched to design bands and to
  penetration decay (see U5 table); per-ship default posture authored in fleet JSON.
- **R6.** Turret target suitability (minimal): turrets prefer the candidate with the best
  `hitChance × penetration-efficiency` rather than blind nearest — the PDC shoots the
  interceptor, the Ram shoots the cruiser. Squadron focus-fire lock still constrains as today.
- **R7.** Scripted validation scenarios (seeded) for each new behaviour; results folded back
  into `fleet_design.md` §8 and mechanics docs per the docs-never-rot rule.

Out of scope: squadron-level formation changes, enemy-admiral logic, missile/beam anything,
per-ship jink/evasive micro beyond the attack-run loop, predictive fire-holding (see U6 note).

## Implementation units

### U1 — Arc enforcement in `Turret` (R1)

Clamp `currentRotation` to `[minArc, maxArc]` about `defaultFacing`; suppress
`gun.angleToTarget` when the lead-aim solution lies outside the arc (small tolerance,
~0.5°, so the gate and the clamp agree). Author `∓2.5°` arcs on spinal mounts in the
data pass. Null arcs preserve today's free-traverse behaviour exactly.
*Tests:* arc-limited turret fires only within arc; clamp holds under a crossing target;
characterization suite untouched and green.
*Risk:* none structural — additive gate at an existing seam.

### U2 — Desired-heading channel in `ShipNavigator` (R2)

Add optional `desiredHeading: Float?` to `navigate()`; when non-null, `rotateToward()`
targets it and thrust projection continues against the actual heading (already how
`applyUsefulThrust()` works). No caller passes it yet → behaviour-neutral refactor.
*Tests:* navigator holds a fixed heading while translating to a lateral destination;
heading-null path byte-identical to current goldens.
*Risk:* thrust efficiency drops when heading is forced off the velocity vector — intended
(C3 tax), but assert the motion model still converges (no orbit-stall around the
destination).

### U3 — Spinal-aim behaviour (R3, needs U1+U2)

`BasicAI`: when the ship has a primary spinal weapon and is `Committed` with the target
inside ~1.2× that weapon's effective range, pass the spinal lead-aim bearing as
`desiredHeading`. Outside that envelope, normal navigation (you still have to *get* there
nose-out). Works under existing Chase/close posture — no new command surface.
*Tests:* spinal ship converges heading onto a moving target's firing solution and fires
through the micro-arc; disengaged/out-of-range ship navigates normally.

### U4 — Attack-run state machine (R4, needs U1+U2)

New behaviour module selected by `combatBehaviour: "attack_run"` (C4), implemented as the
C2 loop: REPOSITION → RUN → BREAK with the reload-timing contract and rear-facet bias.
Reuses `Committed` posture input: `orbitDirection` seeds break/reposition side;
`range=Close` shrinks the run-start distance (aggressive passes), `Effective` widens it.
Squadron cohesion: attack-run ships satisfy station-keeping only in REPOSITION (loose
tether — accepted and documented; a tight anchor would kill the run geometry).
*Tests:* (a) fire-rate utilisation ≥ 80% of weapon cycle vs a straight-line target;
(b) ≥ 70% of hits on rear/side facings vs a slow turner; (c) speed at fire ≥ 70% max;
(d) no stall inside min-range floor (position never dwells < 0.3× range for > 2 s).
*Risk:* the timing contract vs a manoeuvring target can degenerate (endless reposition).
Mitigation: cap reposition time at 1.5× weapon cycle, then run at whatever aspect is
available — a suboptimal pass beats no pass.

### U5 — Engagement-range audit & retune (R5, independent)

The audit table that motivates the retune — shell arrival speed is
`1 − 0.7 × (d/R)` of muzzle (drag model), and AP effectiveness scales with it:

| Range fraction d/R | Arrival speed | AP verdict | Current user |
|---|---|---|---|
| 0.8 (`ORBIT_RANGE_FRACTION`) | 44% | AP effectively dead; HE fine | every engaged orbiter |
| 0.65 (design "effective" band) | 55% | marginal AP vs same tier | — |
| 0.4 (`CLOSE_RANGE_FRACTION`) | 72% | AP earns its margins | close posture |

Changes: `ORBIT_RANGE_FRACTION 0.8 → 0.65` (into the §5 design band of 50–75%); keep
`CLOSE_RANGE_FRACTION 0.4`; author per-ship default posture in fleet JSON (screens/HE ships
→ Effective+Orbit; AP hunters → Close+Chase; per `fleet_design.md` roster roles). Document
in `docs/ship.md` that *range choice is ammunition doctrine*: HE ships stand off, AP ships
close for margin.
*Tests:* characterization goldens are pinned to 0.8 — update them **deliberately in this
unit** (that's what characterization tests are for), noting the design-band rationale.

### U6 — Turret target suitability, minimal (R6, after U5)

Replace nearest-valid with best-of: `score = hitChance(evasion − toHit) ×
penEfficiency(effAP vs expected facing hardness; HE scores by strip/pierce state)`,
evaluated at the 500 ms retarget cadence, only among targets already permitted by the
squadron lock/filter. Deliberately **not** doing: holding fire on predicted no-fuse
(passivity risk — a no-fuse chip still weakens, which is the combined-arms currency;
revisit only if playtests show wasted-salvo feel-bad).
*Tests:* mixed target set — PDC picks the interceptor over a nearer cruiser; Ram picks the
cruiser over a nearer interceptor; focus-fire lock still overrides.

### U7 — Validation scenarios & fold-back (R7, last)

Seeded scenario scripts: Petrel flight (×3) vs Redoubt (flank-silencing story,
`fleet_design.md` §8 row); Harrier vs Petrels (screens must still hard-counter attack
runners — if runs defeat PDC screens, retune run min-range vs PDC envelope); Falchion vs
Bastion duel (spinal-aim viability); mixed-line regression (the §11 fleet battles still
land in TTK bands after the U5 retune). Fold outcomes into `fleet_design.md` §7.5/§8,
`docs/ship.md`, `docs/weapons.md`; record baked-in assumptions (timing constants, loose
tether) in `docs/tech-debt.md`.

## Sequencing & dependencies

```
U1 (arcs) ──┬──► U3 (spinal aim) ──► U7
U2 (heading)┘└──► U4 (attack run) ──► U7
U5 (range retune) ──► U6 (suitability) ──► U7
```

U1+U2 are small and behaviour-neutral — land first. U5 can proceed in parallel.
**Cross-dependency:** `fleet_design.md` R-D (speed-scaled evasion) should ideally land
before U4 *tuning* (the break/reposition speeds are what R-D rewards); U4 *structure*
doesn't depend on it. The fleet-catalog data pass (new ships/weapons JSON) is a separate
effort; U1–U6 are testable against the current validation fleet plus one hand-authored
spinal test ship.

## Risks

- **Characterization-test churn** (U5): pinned goldens encode the old 0.8 fraction; update
  them in the same unit with rationale, never incidentally.
- **Forced heading vs motion model** (U2/U3): watch for oscillation when the heading target
  and velocity plan disagree; the heading-candidate scorer in `ShipNavigator` may need the
  override injected *as* the sole candidate rather than post-hoc.
- **Attack-run legibility at radar zoom**: runs must read as runs (fast blip, lunge, break).
  If the loop looks like noise, that's an I1-class narration problem — consider a
  run-in/breakaway event decoration before adding more behaviour complexity.
- **Screen counter preserved**: the bomber's counter must survive its new competence (U7
  scenario is the gate, min-range floor is the knob).
