# Battleplans B3 — Agency Re-Gate vs a Plan-Executing Enemy (Pre-Registration + Pilot)

**Date:** 2026-07-29 · **Status:** IN PROGRESS (pre-registered; full sweep running) · **Plan:**
`docs/plans/2026-07-12-001-feat-battleplans-doctrine-plan.md` Unit B3 · **Supersedes the opponent of:**
`docs/playtest-notes/2026-07-15-battleplans-phaseA-agency-gate.md` (A6 FAIL vs a *passive* enemy).

## Why this re-gate exists

A6 measured `agency = win%(plan-active) − win%(plan-static)` vs a **passive** enemy and got −14/−1/−1
(flat, never positive). The honest diagnosis: **against a passive enemy there is nothing to intervene
on** — its weak wing never shifts, so faithful concentration already captures all the advantage. The
2026-07-17 re-run confirmed it harder: plan-active and plan-static produced **byte-identical** battles.
The load-bearing R11 doctrine-*reading* claim was never actually tested. Per the origin R19b failure
branch (option 1), B3 pulls the plan-executing enemy forward and **re-runs the three rungs against an
enemy that executes a battleplan**, so its structure evolves and there is something to read.

## What this gate tests (honestly)

The **doctrine-reading** half of the thesis: vs an enemy executing a plan (its concentration/weak-wing
shifts as it manoeuvres), does an *actively-intervening* admiral (`plan-active`) beat *faithful* plan
execution (`plan-static`), and does that edge **rise with engagement scale**? Metric unchanged:

> **agency = win%(plan-active) − win%(plan-static)**   — NOT `− passive`.

`passive` is carried only as a balance/punishment baseline (vs a plan-executing enemy it should now
*lose*, not draw). The enemy runs `plan-static` (faithful) so the **player's** active/static contrast is
the only moving part. No composition-weighted enemy *selector* here (deferred) — the enemy plan is fixed
per matchup cell so it doesn't add noise to the numerator.

**Balance stance (maintainer, 2026-07-29):** current matchups sit on an *unfinished* combat model —
formations aren't intelligently positioned, and evasive movement, shot-deviation × ship-size, and ship
resilience/TTK are all unlanded and will move interactions substantially (tracked in the plan's
*Design-space backlog*). So this gate reads the signal **directionally** and is willing to call go/no-go
**not 100% pinned by the win-rate outcome**. It is a *directional* re-gate, not a certification against a
hard threshold like A6's committed +25.

## Matchup collection (basic, variety over rigor)

- **Primary numerator — Assault-v-Assault** (symmetric, engine-fair ~50/50 baseline; concentration
  weak-wing genuinely shifts), full **9v9 / 18v18 / 36v36** ladder × 3 player rungs.
- **Second symmetric read — Skirmish-v-Skirmish** (kite equilibrium; here intervention = *when to
  close*), at the **9v9 and 36v36** extremes × 3 rungs.
- **Cross-doctrine colour — Assault-v-Skirmish** at **18v18** × 3 rungs (NOT a pass/fail rung; expected
  imbalanced per the 2026-07-18 h2h — does active intervention narrow a losing matchup at all?).

100 seeds/rung, `--ticks 40000`, R20 clock ON (gate mode), fixed cap across scales (R19c). Determinism
(byte-identical JSONL per `(scenario, seed, policy, enemy-plan)`) is asserted by `AgencySweepHarnessTest`.
Sweep: `.context/b3-regate.sh` (resumable, background).

## Pilot anchor (run BEFORE pre-registering — anti-theatre)

`mirror-9v9`, seeds `0..5` (6 battles/rung), `--ticks 9000`, **enemy = Assault (plan-static)**, player
doctrine = Assault. `.context/b3-pilot/`.

| rung | win% (of 6) | outcome breakdown |
|---|---:|---|
| passive | **0%** | 6× DEFEAT |
| plan-static | **50%** | 3 victory · 3 defeat |
| plan-active | **50%** | 3 victory · 3 defeat |

**Anchor reading:**
- **`active − static` ≈ 0 pts at 9v9** — same as A6's pilot, and *exactly what the "agency rises with
  scale" thesis predicts* at the smallest scale. A flat 9v9 delta is not a fail; a flat **36v36** delta is.
- **The mechanism is now live (the A6-vs-passive defect is gone):** plan-active and plan-static event
  streams **differ on every one of the 6 seeds** (vs A6's *byte-identical* streams against a passive
  enemy). Active intervention is making genuinely different targeting/timing decisions — there is now
  something to read. The decisions just don't yet flip *outcomes* at 9v9 (they should at scale).
- **Passivity is now punished:** the passive rung goes 0% (6 defeat) vs A6's 100%-draw against a passive
  enemy — confirming the plan-executing enemy is a genuinely more demanding opponent.
- 6 seeds ⇒ ±~20 pts noise; the anchor fixes *magnitude*, the full sweep sets the verdict.

## Pre-registered expectations (committed BEFORE the full sweep; directional, not a hard bar)

Written now, against the anchor, not to be moved after seeing results:

1. **Direction + scale (primary, Assault-v-Assault):** `active − static > 0` and **non-decreasing**
   9v9 → 18v18 → 36v36. Working watch-line ≈ **+10 pts at 36v36** — treated as a *signal of a real
   intervention edge*, not a certification threshold (contrast A6's +25 vs a passive enemy). The 9v9
   delta may be ≈0 (per the anchor); the **rise** is the load-bearing signal.
2. **Kite-equilibrium disqualifier:** record cap-hit% and win-by-timer% per rung; a delta driven
   primarily by clock-exploitation (Skirmish kite-to-clock) does **not** count toward the signal.
3. **36v36 cost gate:** decision-tick cost at 36v36 must stay ≥ the R1 50× budget (thesis rests on 36v36
   being playable).
4. **Baseline sanity:** `plan-static`-v-`plan-static` at symmetric matchups ≈ 50/50 (engine fairness);
   `passive` vs a plan-executing enemy clearly < 50 (punished).

**Directional verdict rule (maintainer stance):**
- **PROCEED (doctrine-reading half of Phase B authorized):** a *correctly-signed, scale-rising*
  `active − static` on the primary rung — even if weak (≈+10 at 36v36) — is grounds to proceed, given the
  admittedly unfinished base and the now-live mechanism.
- **DO NOT PROCEED → remaining R19b options:** a *flat or wrong-signed* delta even vs a plan-executing
  enemy → reflex-posture-gating (reserved knob), else re-rest the phase on legibility/competence.

## Full-sweep results

_(pending — `.context/b3-regate.sh` running; fill the table + cap-hit/timer + 36v36 cost on completion)_

| matchup | scale | passive win% | plan-static win% | plan-active win% | **agency = active − static** | cap-hit% (active) | win-by-timer% (active) |
|---|---|---:|---:|---:|---:|---:|---:|
| Assault-v-Assault | 9v9 | | | | | | |
| Assault-v-Assault | 18v18 | | | | | | |
| Assault-v-Assault | 36v36 | | | | | | |
| Skirmish-v-Skirmish | 9v9 | | | | | | |
| Skirmish-v-Skirmish | 36v36 | | | | | | |
| Assault-v-Skirmish (colour) | 18v18 | | | | | | |

## Verdict

_(pending full sweep)_
