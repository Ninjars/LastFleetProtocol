# Tech Debt

Running record of deliberate shortcuts, baked-in assumptions, and known-rough edges. This file
exists so those decisions are *recorded* rather than rediscovered later as surprises.

## How to use this file

Per `docs/game_engine_principles.md`, whenever an implementation bakes in an assumption (a
hardcoded value, a simplifying model choice, a "good enough for now" shortcut), add an entry to
the **Assumptions** section below explaining the trade-off, so a future agent understands *why*
the code is the way it is and what would need revisiting to change it.

Entry format (newest first within each section):

```
### <short title> — <YYYY-MM-DD>, <module/area>
What was assumed/shortcut, and the trade-off. What would trigger revisiting it.
```

## Assumptions

### Attack-run / spinal-aim timing constants — 2026-07-07, features/game/impl AI
The C2 loop's geometry/timing constants (`AttackRunGeometry`) are provisional, fitted to the U7
sweeps rather than derived: run-start `1.25×` (Effective) / `1.1×` (Close) spinal range,
min-range floor `0.3×`, turn-in buffer `0.15`, break-clear `0.6×`, rear quarter `45°`. The
spinal-aim hysteresis pair (`enter 1.2×`, `exit 1.35×` effective range, `BasicAI`) is likewise
provisional. Revisit if attack-run behaviour reads wrong on the radar or after the fleet-catalog
data pass changes ship speeds/ranges. See `docs/plans/2026-07-03-001-feat-spinal-weapons-combat-ai-plan.md`.

### Burst-magazine spinal numbers fitted to loop geometry — 2026-07-07, turret_guns.json
`spinal_lance` (6 rounds @ 250 ms burst, 9 000 ms rearm, AP 14, dmg 90) was authored to make the
attack-run loop arithmetically honest against the *current* validation fleet, **not** the
`fleet_design.md` §4.1 design scale (the shipped `turret_guns.json` is still the pre-rebalance
Phase-3 scale). §4.1's `lance_light` is a single-shot 5 s weapon — superseded by the burst-magazine
model (plan decision 2026-07-06). Re-fit these numbers in the fleet-catalog data pass.

### U7 spinal fixtures are test ships, not the production roster — 2026-07-07, default_ships
`petrel.json` / `falchion.json` (+ their `DefaultShipDesignLoader.SHIP_FILENAMES` entries and the
`tools/sim-runner/scenarios/*.json`) are hand-authored to exercise the attack-run / spinal-aim
behaviours end-to-end. They are balanced against the current validation fleet, not `fleet_design.md`
§4/§7. The real Petrel/Redoubt/Harrier/Falchion/Bastion roster on the §4.1 weapon scale is a
separate fleet-catalog data pass.

### Attack-run gates (a)/(b)/(c) not instrumented — 2026-07-07, tools/sim-runner recorder
U4 gates **(a) ≥80% magazine/pass, (b) ≥70% rear/side hits, (c) speed at fire ≥70% max** are not
measured: the schema-v2 `BattleRecorder` captures resolved impacts only — no impact facet, shooter
speed, or rounds-fired. Measuring them needs a recorder **schema-v3 telemetry pass** (facet +
shooter-speed-at-impact ride the digested `ImpactEvent` → expect a deliberate `PASSIVE_GOLDEN_5EED`
re-pin; rounds-fired needs a spawned-projectile counter, deferred with Main.kt's Phase-B note).
Deferred, not weakened: the run is currently validated by loop-trajectory oscillation + the
geometry/state-machine unit tests + outcome sweeps. See the 2026-07-07 U7 validation note.

### Squadron loose tether for attack-run ships — 2026-07-06/07, features/game/impl AI
Attack-run ships satisfy squadron station-keeping only in REPOSITION (C2). A tight anchor would
kill the run geometry; the loose tether is accepted. Revisit if attack-run squadrons scatter
incoherently in mixed fleets.

## Known rough edges

### petrel-vs-screen is a soft counter under scripted play — 2026-07-07
Unescorted Petrels lose to a 3× `enemy_light` PDC screen on balance (82% screen win under the
random admiral) but only softly under the aggressive scripted admiral (56% screen win / 44% bomber
win). `fleet_design.md` §8 wants screens to *hard*-counter unescorted bombers. Knob: raise the
attack-run **min-range floor** vs the PDC envelope so bombers can't press inside PDC range with
impunity. Tune in the fleet-catalog pass.

### Ship-builder arc sliders now enforced on persisted designs — 2026-07-07 (U1 fold-back)
U1 made `minArc/maxArc` live at runtime. User-persisted ship-builder designs that authored arcs
silently gain enforcement. No shipped default ship authors arcs, so the default fleet is
behaviour-neutral; noted here because a saved custom design may now hold fire where it previously
free-traversed.
