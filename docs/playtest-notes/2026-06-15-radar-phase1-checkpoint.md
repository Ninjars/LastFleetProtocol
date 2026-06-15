# Radar View — Phase 1 Checkpoint

- **Date opened:** 2026-06-15
- **Branch:** `feat/radar-view-phase1`
- **Plan:** `docs/plans/2026-06-12-001-feat-radar-view-phase1-plan.md` (Unit 8)
- **Question (game_design.md §9 Phase 1):** *Does watching two fleets maneuver
  and trade salvos in this presentation, at this tempo, feel tense and legible —
  something you'd lean toward?*
- **Status:** ⏳ **AWAITING HUMAN VERDICT** — the deterministic first-pass retune
  and scaffolding are committed; the feel-capture below is the hard exit
  criterion and is intentionally blank until played.

> The previous battle-feel pass (`docs/plans/2026-05-01-001-feat-battle-feel-pass-plan.md`)
> left its feel-capture TODO unfilled. Per the U8 execution note, **this unit is
> not done until the verdict and cause attribution below are written from actual
> play.** Do not mark Unit 8 complete on the strength of the retune alone.

---

## 1. First-pass retune (committed)

Tuned the clearly out-of-band dial: **projectile salvo flight time**. The §6
anchor is 2–6 s at typical engagement range. Heavy's low muzzle speed put its
salvo at ~10.5 s; raising its muzzle speed lets it keep the longest range *and*
hit the band.

Closed forms (`ProjectileStats`):
- `effectiveRange = (v0 / dragK) · (1 − expFrac)`
- flight time to typical range (0.8 × effRange, `ORBIT_RANGE_FRACTION`):
  `t = −ln(1 − 0.8·(1 − expFrac)) / dragK = 0.821 / dragK` at `expFrac = 0.3`
  (independent of muzzle speed).

`components/game-core/api/.../files/turret_guns.json`:

| turret | speed | dragK | effRange | orbit (0.8×) | salvo @ typical | change |
|---|---|---|---|---|---|---|
| light | 700 | 0.196 | 2500 m | 2000 m | 4.2 s | unchanged (already in band) |
| standard | 600 | 0.16 | 2625 m | 2100 m | 5.1 s | dragK 0.12 → 0.16 |
| heavy | 650 | 0.137 | 3321 m | 2657 m | 6.0 s | speed 500 → 650, dragK 0.078 → 0.137 |

Properties preserved: class archetype ordering (range light < standard < heavy;
light has the fastest salvo, heavy the slowest), all three salvos inside 2–6 s.
(Numbers are the U8 first pass; the live values in `turret_guns.json` are being
iterated during the playtest loop — these are the starting point, not the final
committed anchors.)

**Ship motion: left unchanged this pass.** Motion is acceleration-limited, not
terminal-velocity-limited (enemy_heavy forwardAccel ≈ 60000/70000 ≈ 0.86 m/s²),
so the closing time to engagement is already inside the §6 "cross half the field
in 30–60 s" anchor — see §3. Per the physics-tuning learnings
(`docs/solutions/best-practices/physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md`),
don't retune a dial that's already in band. If play shows movement is too
sleepy/frantic, the single boundary dial is `RHO` in `ShipStatsCore.kt` (global)
or per-ship `forwardDragModifier` / `forwardThrust` in `default_ships/*.json`.

## 2. Scenario

Representative scenario = the canonical demo (`DemoScenarioPreset`), rebuilt for
this checkpoint into a **symmetric mixed-class 9v9** so all three weapon classes
are on screen and their behaviour can be compared directly:

Per side (identical on both — the enemy is the X-mirror — so the fight is fair):
- 1 **cruiser** — `enemy_heavy`, `turret_heavy` (heavy weapons, longest range, slow)
- 2 **frigates** — `enemy_medium`, `turret_standard` (standard weapons, mid range)
- 6 **light gunships** — `enemy_light`, `turret_light` (light weapons, short range,
  fast), in two forward-pointing triangular wings (3 per flank) screening the
  cruiser + frigate core

Spawned in two columns 5 km apart (centres at x = ±2500 m): the frigate/cruiser/
frigate core down the column centre, a triangular gunship wing at each Y flank
(y ≈ ±1000, apex pushed toward the enemy). Both teams AI-driven (spectator-only,
U6); no-decision detector (U6) guards against stalemates.

**What to compare on the radar:** the three weapon classes' salvo speeds
(light 4.2 s, standard 5.1 s, heavy 6.0 s), range rings (light 2500 / standard
2625 / heavy 3321 m), and blip/impact reads. **Expect staggered arrival** — the
ship tiers sit on very different mass scales (cruiser ≈0.86 m/s² vs gunships
≈12 m/s²), so the fast gunships reach the enemy well before the cruisers, and a
cruiser will heavily out-trade a gunship in a 1:1. That asymmetry between classes
is the point (judge whether it *reads* clearly); the symmetric sides keep the
overall battle fair. If the class scale gap makes the fight feel one-note rather
than legible, that is a **tuning**-attributed finding (ship-tier balance is a
Phase 4 content concern, but note it here).

## 3. Invariant verification (deterministic — done)

- ✅ **Salvo flight times in 2–6 s** — closed-form, pinned by test (§1).
- ✅ **AI orbit < effective range** — structural: orbit = 0.8 × effRange by
  construction (`ORBIT_RANGE_FRACTION = 0.8 < 1`), so any dragK change keeps the
  AI inside its own firing range. No retune can break this.
- ✅ **Spawn gate (`mass ≤ lift`)** — unaffected: the retune touches only
  projectile stats, no ship masses/lift. `SpawnGateTest` unchanged and green.
- ✅ **Scenario shape intact** — `DemoScenarioPresetParityTest` rewritten for the
  4v4 mixed fleet and green; 5 km separation still exceeds the largest (cruiser)
  ~2.66 km orbit, so all classes approach-and-engage rather than spawning in orbit.
- 📐 **Movement tempo (estimate, confirm in play):** cruisers close from 5 km to
  the ~2.66 km orbit (≈1.17 km each) from rest at ≈0.86 m/s² → ≈52 s approach
  (top of the 30–60 s "meaningful repositioning" anchor). Light gunships are
  ~14× more nimble (≈12 m/s²) and reach their ~2 km orbit far sooner (~20 s) —
  expect them to engage well ahead of the cruisers.
- ⏳ **Battles terminate decisively within ~3–8 min at 1× across seeds** —
  requires play (see §4). The U6 no-decision detector
  (`MAX_BATTLE_DURATION_MS`) will declare a stalemate if not.

## 4. Feel-capture — VERDICT (fill from play)

Watch the demo battle at 1× (and try 0.5×/4× and pause via the U6 time controls)
across a few restarts. Then record:

### Per-run log

| Run | Seed/notes | Duration @1× | Outcome | Notes |
|---|---|---|---|---|
| 1 | | | | |
| 2 | | | | |
| 3 | | | | |

### Legibility (R2 / the "narrate it" bar)
Can you narrate the battle from symbols alone — *"that glanced, that hit, that
one is gone"*? Are headings, velocity vectors, range rings, trails, blips, and
impact markers each pulling their weight or adding noise?

- _…_

### Tempo (R12–R13 anchors)
Do salvos read as *visible, dodge-relevant, dread-inducing* (2–6 s)? Does the
~52 s approach feel dynamic or sleepy? Is the battle ~5 min?

- _…_

### Tension / "lean toward it"
Does watching feel tense — something you'd want to keep building on?

- _…_

### Mobile (R17 — designed-for, not prioritised)
Optional Android sanity pass: is the plot legible on a phone? (Not a gate.)

- _…_

### VERDICT: ☐ pass  ☐ iterate  ☐ fail-and-reframe

**Cause attribution (R16)** — if not a clean pass, attribute to:
**presentation** (symbology/legibility) vs **tuning** (speeds/ranges/tempo) vs
**AI watchability** (orbit/lead-aim/behaviour). These were built in separable
layers (U3–U5 presentation, U8 tuning) precisely so the failure mode is
attributable.

- _…_

### If "iterate": the loop
Time controls compress *watching* only — they can't explore relative-speed
ratios. The real retune loop is **edit `turret_guns.json` / `default_ships` →
relaunch → watch**. Re-run the §3 invariants after each speed edit.

## 5. Pending on verdict (do NOT do before play)

- [ ] Fold final committed anchor numbers into `docs/game_design.md` §6 per its
      maintenance rule (deferred until numbers are verdict-confirmed; the §6
      *targets* themselves — 5 min / 2–6 s / 30–60 s — are unchanged).
- [ ] Mark Unit 8 `[x]` in the plan and close Phase 1.
