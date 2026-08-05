# Foundation A · Unit 15 — LOCKED holdout manifest (frozen before the run)

This manifest fixes the exact acceptance-holdout set **before** it is run against the frozen build,
so the freeze is auditable (R20b / AE13). The seeds and geometry below were reserved during U6 and
U14 and never run, looked at, or tuned against. This is their first and only use. A holdout **failure
does not authorise post-hoc threshold revision** — it begins a NEW recorded validation round with a
freshly drawn, previously unused manifest.

## Frozen build under test
- Branch `autonomous-combat-foundation`; Units 1–14 committed (frozen combat/roster/gun/armour values).
- `AdmiralSeamTest.PASSIVE_GOLDEN_5EED = 459f572b3988` — unchanged and asserted green.
- The **only** code change in U15 is a validation-scenario addition: `ref-gate2-holdout-y1200`
  (a Gate 2 preset at flank `yBase 1200`, reusing the frozen reference designs — no roster/gun/armour
  value change, inert to every existing golden). It exists solely to run the reserved holdout geometry
  U14 §2d deliberately left unregistered.

## Gate 1 holdout (light-raid) — seeds 100..131 (32 seeds)
Presets (all seven Gate 1 geometries, per U6 §3):
- `ref-gate1-light-raid` (baseline; heavy faces the raid)
- `ref-gate1-bearing-away` (heavy faces away)
- `ref-gate1-bearing-perp` (heavy broadside-on)
- `ref-gate1-tight` (narrow raider knot)
- `ref-gate1-wide` (broad depth-staggered net)
- `ref-gate1-den-low` (2 raiders — density variant)
- `ref-gate1-den-high` (6 raiders — density variant)

Config: `--player-admiral passive` (autonomous), enemy `passive`, no clock, `--ticks 20000`.
Total = 7 × 32 = **224 battles.**

## Gate 2 holdout (condition-change) — seeds 800..819 (20 seeds)
Presets:
- `ref-gate2-condition-change` (MAIN: player flanks, enemy defends)
- `ref-gate2-mirror` (enemy flanks, player defends)
- `ref-gate2-holdout-y1200` (reserved flank geometry, yBase 1200)

Config: `--opening-orders` (both sides driven by their compiled opening battleplan), `--ticks 16000`,
real reference combat model (`--damage-scale 1.0`). Total = 3 × 20 = **60 battles.**

## Scored behaviours (recur / fail) — the SAME bars the tuning corpora passed
Gate 1 (from U6 pre-registration PC1–PC8): evasive approach, heavy fire inefficient vs lights, heavy
threat-facing, rear access, slow rear attrition inside the reaction window (accepted ~17 s Phase-1
baseline per U6 §11), eventual light advantage, non-scripted recurrence, density non-reversal.

Gate 2 (from U14 pre-registration PC-A…PC-E): recognisable line engagement, flank arrival by goal
execution with geometry-scaled timing (not a timer), defender threat-recognition + screening at a
visible front-pressure cost, real-damage integration, opening-order-contrast divergence; integrated
R14 losing-to-lost window (accepted fast-tail min ~20–23 s, medians in 30–90 s band).

## Ablations (R20c), density variants (R20d), masked legibility (AE14), AE15
Run only after the holdout, against the same frozen build. `--ablate` exposes exactly five
runtime-switchable mechanics: `deviation`, `evasion`, `threat-facing`, `attack-geometry`,
`reservations`. **Intent-persistence (U9) has NO ablation toggle** — it is a single code path with no
legacy fork (by U9 design), so its necessity cannot be isolated by a runtime flag on the frozen build
without a code change the freeze forbids; recorded as a known limitation.
