# Foundation A · Unit 1 — Reference roster, gate presets, and pacing baseline

**Date:** 2026-08-03
**Scope:** Foundation A (Autonomous Combat Foundation) Unit 1. Author the curated reference
light/medium/heavy roster, register the Gate 1 / Gate 2 / reference-mirror presets, and characterize
reference peer TTK against the recorded default-roster baseline.
**Requirements:** R16; R14 *substrate only* (coarse pacing bound — the binding 30–90 s losing-to-lost
verification lives in Units 6 and 14, after the combat-model changes in Units 3/4/12 that move realized
TTK).
**Execution posture:** Characterization-first (baseline sweep before any value changes).

---

## 1. Qualitative pacing targets (fixed before characterization, per R20a)

For Unit 1 the target is a **coarse pacing bound**, not the binding reaction window:

- **PASS:** No near-instant peer annihilations. Peer (reference-heavy mirror) losing-to-lost is well
  clear of the recorded ~5 s failure. No volatile-detonation one-shots on reference heavies under peer
  fire.
- **FAIL (unacceptable):** Reference heavies still die within a couple of seconds of first effective
  contact; a single volatile detonation deletes a peer heavy from full health.
- **Deliberately NOT gated here:** the binding 30–90 s losing-to-lost band, and light survivability
  against heavy fire (that depends on the class-differential over-penetration matrix, Unit 3). Chasing
  the binding band now would be re-done once deviation (U3), evasion (U4), and fire reservations (U12)
  move realized TTK — so it is gate-unit scope (U6/U14), not U1 rework.

## 2. Baseline — default roster (pre-change)

Recorded from `heavy-mirror` (default `enemy_heavy` ×4 v4), passive admirals, 50 seeds × 40 000 ticks
(tick = 16 ms → 62.5 ticks/s).

| metric | value |
|---|---|
| battle duration | **13.7 s** (all 50 seeds byte-identical at 856 ticks) |
| first contact | 6.1 s |
| **contact → first death** | **0.72 s** |
| annihilation after contact | 7.6 s |
| volatile detonations | 0 |

The passive default heavy-mirror is fully symmetric and RNG-independent (every seed identical). The
losing-to-lost window is **sub-second** — ~40–100× short of the 30–90 s reaction-time contract. This is
the pacing gap Foundation A must close. Note: the ~5 s failure here is **raw peer TTK**, not volatile
one-shots (zero detonations).

## 3. Reference roster (authored this unit)

Three curated designs, isolated from the default roster (`default_ships/reference-*.json`), on one
consistent mass/thrust scale, plus three additive reference guns in `turret_guns.json`
(`ref_pd_light`, `ref_ap_medium`, `ref_ap_heavy`). Existing designs, guns, and presets are untouched,
so their R7 digests are unchanged (verified — see §6).

| | reference-light | reference-medium | reference-heavy |
|---|---|---|---|
| shipClass / posture | fighter / standoff | frigate / standoff | cruiser / close |
| keel maxHp | 120 | 260 | 500 |
| armour hardness / density | 3 / 1.5 | 6 / 3 | 10 / 6 |
| front/side/rear mult | 1.2 / 1.0 / 0.8 | 1.3 / 1.0 / 0.8 | 1.35 / 1.0 / 0.8 |
| evasionModifier | 0.40 | 0.15 | 0.0 |
| terminal fwd speed (√) | ~76 | ~47 | ~43 |
| forward accel | ~20.7 | ~7.3 | ~4.8 |
| gun | ref_pd_light ×2 (HE 10, AP 3) | ref_ap_medium ×2 (AP 45, pen 8) | ref_ap_heavy ×2 (AP 90, pen 20) |

Armour follows the `fleet_design.md` §3 ladder; speed ordering (light > medium > heavy in both top
speed and accel) is intentional and will be validated in Gate 1 (U6). Numbers are a coherent starting
point, tunable during characterization without a contract change.

## 4. Post — reference roster (this unit)

`ref-heavy-mirror` (reference-heavy ×4 v4) and `ref-gate1-light-raid` (4 reference-light vs 1
reference-heavy), passive admirals, 50 seeds × 40 000 ticks.

### 4a. Reference heavy mirror (peer — the U1 pacing probe)

| metric | min | p50 | max |
|---|---|---|---|
| battle duration | 61.6 s | 86.1 s | 170.7 s |
| **contact → first death** | **11.2 s** | **19.6 s** | 36.7 s |
| death span (first → last) | 16.4 s | 41.7 s | 122.6 s |

- **0 / 50** battles with contact→death < 2 s (was effectively 50/50 at 0.72 s on the default roster).
- Volatile detonations now occur (p50 4/battle, 49/50 battles) but always **late** — with contact→first
  death ≥ 11 s and 0/50 near-instant, none are one-shots. They are endgame cascade, not the TTK cause.
- Seeds now **diverge** (61–171 s), unlike the byte-identical default mirror: the longer engagement
  gives the to-hit RNG room to matter.

**Verdict: coarse pacing bound PASS.** Peer losing-to-lost improved ~21× (0.72 s → ~20 s p50), no
near-instant annihilations, no volatile one-shots. p50 ~20 s sits deliberately below the binding
30–90 s band, leaving headroom for the TTK-extending mechanics (evasion reduces hits; reservations
reduce overkill) to push it into band at the gate units — over-tightening now would be undone.

### 4b. Gate 1 light raid (direction check only)

| metric | min | p50 | max |
|---|---|---|---|
| outcome | lights win **50 / 50** (VICTORY) | | |
| battle duration | 60.1 s | 70.3 s | 123.6 s |
| contact → first death | 0.4 s | 2.6 s | 49.6 s |

Lights defeat the isolated heavy in every seed — the R17 *eventual light advantage* direction holds.
The fast light deaths (18/50 < 2 s) are **heavy fire over-penetrating lights for full damage** — the
pre-Unit-3 behaviour. The class-differential over-penetration matrix (U3) makes heavy fire over-pen
lights for *limited* deposited damage; light survivability and the evasive-approach story are validated
at Gate 1 (U6), not here. Gate 1 launches, resolves, and is non-degenerate — the U1 bar.

## 5. Scope handed forward

- **U3 (deviation + over-pen matrix):** heavy-vs-light over-penetration so lights are not one-shot;
  range-dependent deviation. Owns Gate 1 light survivability.
- **U4 (evasion) / U12 (reservations):** both move realized TTK; roster re-tuning to reach the binding
  30–90 s band is Gate-unit scope (U6/U14), explicitly not U1 rework.
- **Gate 2 preset:** authored as spawn composition + squadron grouping only. The division goals that
  make the flank *arrive through goal execution* are Phase 2 (U7+) / U14.
- **Reference-heavy volatile tuning:** present but not causing one-shots; revisit only if a later unit
  shows it shortening peer TTK below band.

## 6. Determinism / regression

- `:components:game-core:api:jvmTest` green (incl. `BundledAssetVersionTest`, `ScenarioPresetsTest`
  round-trip, `ValidationFleetTest`).
- `:tools:sim-runner:jvmTest` green (incl. `MasterSeedDeterminismTest`) — **existing preset digests
  unchanged**; the three new canonical corpus files were generated and committed.
- `:features:game:impl:jvmTest` green; `:composeApp` compiles.
- Reference designs coexist with the default roster without altering any existing preset (additive
  guns, new filenames, new presets only).

Sweep artifacts (scratch, gitignored `.context/`): `u1-baseline` (default), `u1-reference` (reference).
