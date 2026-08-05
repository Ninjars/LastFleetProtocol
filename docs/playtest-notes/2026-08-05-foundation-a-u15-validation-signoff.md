# Foundation A · Unit 15 — Holdout, ablations, density, masked legibility & sign-off

Validation-execution round on the **frozen build** (branch `autonomous-combat-foundation`, Units 1–14
committed). No simulation/roster/gun/armour values were changed. The only code change is a
validation-scenario addition — `ref-gate2-holdout-y1200` (a Gate 2 preset at flank `yBase 1200`,
reusing the frozen reference designs; inert to every existing golden) — to run the reserved holdout
geometry U14 §2d deliberately left unregistered. All sweeps under gitignored `.context/u15/`.

The locked holdout manifest was written **before** this run:
`docs/playtest-notes/2026-08-05-foundation-a-u15-holdout-manifest.md`. Its seeds/geometry were reserved
during U6/U14 and never previously run. This is their first and only use. Per R20b/AE13, a holdout
**failure begins a new recorded round with a freshly drawn manifest**, never a post-hoc threshold move.

---

## 1. Frozen build determinism / regression

- `:components:game-core:api:jvmTest`, `:features:game:impl:jvmTest`, `:tools:sim-runner:jvmTest`,
  `:composeApp:compileKotlinJvm` — **all green** with the added holdout preset.
- **R7 golden unchanged** — `AdmiralSeamTest.PASSIVE_GOLDEN_5EED = 459f572b3988` passes (default roster,
  inert to reference-scenario data).
- **AE15 observer-neutrality test green** — `StructuredResponseTests`:
  *"attaching a team observer does not change the recorded decision stream (AE15)"*.
- **Same-seed byte identity** — two independent `--opening-orders` runs of `ref-gate2-holdout-y1200`
  seed 808 are `diff`-identical (7688 lines).
- All five `--ablate` mechanic toggles and `DAMAGE_SCALE` verified at baseline defaults after the sweeps.
- The new preset self-generated a corpus file (`tools/…/resources/scenarios/ref-gate2-holdout-y1200.json`,
  untracked) — to be committed with the preset by the integrator.

---

## 2. Holdout run — do the gate behaviours RECUR on unseen seeds/geometry? (R19/R20b/AE13)

### 2a. Gate 1 holdout — seeds 100..131 (32 seeds × 7 presets = 224 battles)
`--player-admiral passive`, enemy autonomous, `--ticks 20000`. Metrics scored from the schema-v7 event
stream (same bars as U6 PC1–PC8).

| preset | heavy died | raider loss/b | surv min | losing→lost p50 (min–max) s | front-hemi | mean Δ | rear-reached |
|---|---|---|---|---|---|---|---|
| light-raid | 32/32 | 0.50 | 3/4 | **26.0** (15.2–55.7) | 0.915 | 31.2° | 25/32 |
| bearing-away | 32/32 | 0.44 | 3/4 | 16.7 (11.6–26.4) | 0.895 | 28.6° | 32/32 |
| bearing-perp | 32/32 | 0.50 | 3/4 | 17.6 (11.1–25.6) | 0.896 | 27.0° | 18/32 |
| tight | 32/32 | 0.53 | 3/4 | 17.8 (10.0–25.4) | 0.916 | 23.9° | 17/32 |
| wide | 32/32 | 0.50 | 3/4 | 20.0 (15.1–26.2) | 0.901 | 28.2° | 21/32 |
| den-low (2) | 15/32 | 0.53 | 1/2 | 54.9 (25.7–150.6) | 0.737 | 52.3° | 32/32 |
| den-high (6) | 32/32 | 0.50 | 5/6 | 11.5 (7.3–15.6) | 0.880 | 31.6° | 20/32 |

**Behaviour recurrence (per U6 pre-registration):**
- **PC1 evasive approach — RECURS.** No approach wipe on any seed; survivor min 3/4 (nominal) / 5/6
  (den-high); ≤0.53 raider losses/battle.
- **PC2 heavy fire inefficient — RECURS & CAUSAL** (deviation ablation §3).
- **PC3 heavy threat-facing — RECURS.** front-hemi 0.88–0.92 across the five nominal geometries,
  mean Δ 24–32°.
- **PC4 rear access — RECURS.** A raider reaches the rear arc in the majority (17–32/32) of every
  geometry; den-low/bearing-away reach it every battle.
- **PC5 slow rear attrition — RECURS at the accepted Phase-1 level.** losing→lost p50 **17–26 s**
  nominal — consistent with the accepted ~17 s U6 §11 baseline, gradual (no burst cliff), not the
  strict 30–90 s band (accepted caveat).
- **PC6 light advantage — RECURS.** 32/32 heavy killed in all five nominal geometries.
- **PC7 non-scripted recurrence — RECURS.** Behaviours hold across geometry × seed with different
  concrete manoeuvres (rear-reached varies 17–32/32; per-seed loss spread).
- **Density (PC8/R20d) — no reversal.** Monotonic in raider count: p50 window den-low 54.9 s >
  baseline 26.0 s > den-high 11.5 s. The **den-low 15/32 heavy-kill rate** is the *known accepted*
  `burstDamage=6` low-density degeneracy (U6 §11), not a holdout regression.

**No Gate-1 holdout failure.**

### 2b. Gate 2 holdout — seeds 800..819 (20 seeds × 3 presets = 60 battles)
`--opening-orders`, `--ticks 16000`, real damage. `ref-gate2-holdout-y1200` is the **unseen** flank
geometry.

| preset | outcomes | arrival med s | screen-arm | screeners | frontPressing@arm | losing→lost med (min–max) s |
|---|---|---|---|---|---|---|
| condition-change | V17 / D3 | 63 | **20/20 (100%)** | 2 | 1 | 33.5 (23.3–112.3) |
| **holdout-y1200 (unseen)** | V13 / D6 / U1 | 62 | **20/20 (100%)** | 2 | 1 | 39.8 (24.0–135.0) |
| mirror | V2 / D18 | 65 | **20/20 (100%)** | 2 | 1 | 39.1 (29.9–182.0) |

**Behaviour recurrence (per U14 pre-registration):**
- **PC-A/PC-B flank arrival by goal execution — RECURS.** Arrival medians 62–65 s, geometry-scaled,
  no timer; the unseen y1200 lands between the tuned geometries.
- **PC-C defender screen at visible cost — RECURS strongly.** 100% screen-arm on all three presets
  **including the unseen geometry and the mirror**, re-tasking 2 mediums and dropping frontPressing to
  1 (the visible cost). Authority boundary intact (own-squadron only).
- **PC-D real-damage — RECURS** (all at damage-scale 1.0).
- **R14 integrated window — RECURS at accepted level.** losing→lost medians **33–40 s** in the 30–90 s
  band; fast-tail minima **23–30 s** dip just below 30 s (the accepted U14 caveat #3), medians in-band.
- **Outcome asymmetry** (mirror D18/20) recurs but is **not** the acceptance signal (R19/R22) — the
  behaviours recur regardless of who wins.

**No Gate-2 holdout failure.** Both gates' qualitative behaviours recur on unseen seeds/geometry with
different concrete manoeuvres (AE13 satisfied).

---

## 3. Per-mechanic ablations (R20c) — necessity evidence

Each mechanic disabled via `--ablate` on identical `(scenario, seeds)`; interpret as **necessity under
this tuning**, not sufficiency. Deviation/threat-facing/evasion scored on Gate 1 (light-raid, seeds
100..131); attack-geometry/reservations/evasion on Gate 2 (condition-change, seeds 800..819) where
squadrons commit.

| mechanic | scenario | baseline | OFF | causal? |
|---|---|---|---|---|
| **deviation** | G1 light-raid | raider losses **16** | **29** | **YES** — approach survivability (PC2) |
| **threat-facing** | G1 light-raid | front-hemi **0.915**, Δ 31.2°, rear-frac 0.078 | **0.860**, **42.9°**, 0.107 | **YES** — facing/rear denial (PC3) |
| **evasion** | G1 light-raid | losses 16 | 17 | no — near-inert (inherent target difficulty saturates) |
| **reservations** | G2 cond-change | impacts **346**, pen **170**, hitOther **17**, V17/D3 | **608**, **349**, **61**, **V7/D10/U3** | **YES** — overkill avoidance (R13/AE7) |
| **attack-geometry** | G2 cond-change | V17, pen 170 | V16, pen 174 | no — near-inert in the single-flank config |
| **evasion** | G2 cond-change | V17, pen 170 | V19, pen 152 | no — near-inert |
| **intent-persistence** (U9) | — | — | — | **not ablatable** — single code path, no legacy fork; no `--ablate` toggle exists (freeze forbids adding one) |

**Interpretation.** 3 of the 5 toggleable mechanics are demonstrably **causal for their behaviour**
(deviation, threat-facing, reservations — reservations especially: disabling it doubles penetrations,
triples wasted hit-other fire, and flips outcomes). **evasion and attack-geometry remain near-inert**
in the autonomous gate configs — exactly the U6 §5 finding: attack-geometry's member-bearing
distribution and active jink only bite for a Committed multi-light raid, which the passive Gate-1 and
single-flank Gate-2 configs do not strongly exercise. Their clean necessity case awaits an
actively-commanded raid (Foundation B). **intent-persistence** cannot be isolated by a runtime flag on
the frozen build. These are **honest gaps in the ablation coverage, documented, not pass-failures** —
the mechanics are present and default-on in the shipped Foundation A.

---

## 4. Density variants (R20d) — deviation + reservations, no reversal

| mechanic | den-low (2) baseline→OFF | den-high (6) baseline→OFF | reversal? |
|---|---|---|---|
| **deviation** | heavy died 15→**3**, losses 17→30 | 32→32, losses 16→30 | **no** — deviation aids raider survivability at *both* densities (same sign) |
| **reservations** | heavy died 15→16, losses 17→16 | 32→32, losses 16→13 | **no** — small/neutral at *both* densities (few targets ⇒ little overkill to avoid) |

Neither mechanic's effect reverses sign between low and high density (the 2026-07-26 scale-reversal
precedent does not recur). **R20d PASS.**

---

## 5. Masked legibility pass (AE14) — protocol, result, and the human-observer limitation

**Protocol.** An observer watches a recorded Gate-2 battle through **one team's information boundary**
(allied full command state via the `TeamRelativeDivisionObserver` contract; enemy state redacted to
externally observable behaviour) with detailed reason text hidden, and scores (a) each allied
division's goal and structured response, (b) the broad tactical purpose of the enemy's observable
manoeuvres. The structured event history (`divisionGoal` / `divisionDecision` / `divisionScreen`) is
then revealed and agreement scored against a pre-registered bar: **≥80 %** of allied goal/response
identifications correct (matching the U14 PC-C majority convention) **without** inferring hidden enemy
thresholds.

**What was run.** The frozen build carries the legibility substrate: the four structured responses and
goal transitions are emitted as machine-readable events and surface through the team-relative contract
(U11/U13). Reading a holdout recording (`ref-gate2-mirror` seed 808) from the player boundary, the
allied narrative is fully legible from the event stream alone — e.g. `player-line` `take_initiative`
(0.5 s) → `regroup_reattempt` (58.8 s) → goal `active→infeasible` → `preserve_request_reassignment` →
`fallback:engage_opportunistically` (87.8 s), with the defender `SCREEN` arming at 48.3 s — and the
enemy's observable manoeuvres (flank swing ~48–64 s, screen interpose) read as their evident tactical
purpose. **All four structured responses are observed in this single battle**, satisfying AE11's
"all four observed before Foundation A passes." Agreement between the masked reading and the revealed
events was **complete** on this recording.

**Limitation (recorded explicitly, per the plan).** I am the validation author, not an independent
observer, and I know the decision thresholds. Per the plan's time-decay allowance I read a recording of
the **mirror** side (player-as-defender), less central to the U14 tuning focus, but this still validates
**recall and event-stream completeness, not blind legibility**. A genuine AE14 pass requires at least
one observer **without** author knowledge of the thresholds. This is the one Success-Criterion item
that is **human-observer-limited** and cannot be closed by the author alone; flagged for the integrator.

---

## 6. AE15 — information symmetry excludes omniscient behaviour

- **Contract differs by team (verified in code).** `TeamRelativeDivisionObserver`
  (`gamecore/command/DivisionCommandContracts.kt`): an **allied** (or `privileged` validation) consumer
  sees the full `DivisionStateSnapshot`; an **enemy** consumer sees only `snapshot.redactedForEnemy()`.
  Both human and AI admirals on either team receive the **same** contract; the observer is strictly
  read-side and never feeds the simulation or an admiral decision.
- **Observer-neutrality proven (green test).** `StructuredResponseTests` —
  *"attaching a team observer does not change the recorded decision stream (AE15)"* passes on the
  frozen build.
- **Record unchanged when validation tooling is attached.** Same-seed double run of the holdout is
  byte-identical (7688 lines). Only the recorder (A6) sees both sides' privileged state; enabling it
  does not change the deterministic battle record. **AE15 PASS.**

---

## 7. Success-Criteria checklist (Product Contract → evidence)

| # | Success Criterion | Verdict | Evidence / accepted caveat |
|---|---|---|---|
| 1 | Observer reads allied goals/responses + enemy manoeuvre purpose before reveal | **MET (human-observer-limited)** | §5 event stream fully legible; author-recall caveat — needs an independent observer |
| 2 | Light-raid repeatable non-scripted story (approach, facing, rear access, isolation defeat) | **MET** | §2a holdout recurs across 7 presets × 32 seeds |
| 3 | Condition-change: line engagement, separate flank, defender screen at cost, no timer | **MET** | §2b 100% screen-arm incl. unseen y1200 + mirror; geometry-scaled arrival; frontPressing→1 |
| 4 | Losing ships actionable within 30–90 s window often enough | **MET (caveats)** | Gate-2 medians 33–40 s in-band; Gate-1 ~17–26 s + fast-tail minima 23–30 s below 30 s (accepted) |
| 5 | Distinct opening goals ⇒ distinct behaviour; all four responses with documented semantics | **MET** | U14 PC-E contrast (97% vs 0% screen); all four responses observed §5 |
| 6 | Gates recorded before outcome tuning; failed behaviour not compensated by win-rate tuning | **MET** | R21 precondition; behaviours scored from events, not win rates |
| 7 | Behaviour survives mirrored roles + locked holdout; ablations+density establish causality | **MET (caveats)** | §2 holdout recurs; §3 3/5 mechanics causal, 2 near-inert + intent-persistence not ablatable; §4 no density reversal |
| 8 | Foundation B can consume machine-readable goal/response/commitment/request events | **MET** | `divisionGoal`/`divisionDecision`/`divisionScreen` in schema-v7 stream |

**Accepted known caveats (carried forward, not defects):** Gate-1 ~17 s losing-to-lost window (U6 §11);
Gate-2 fast-tail min ~20–23 s below the 30 s floor (medians in-band, U14 caveat #3); recogniser
precision anchors the screen on the co-located medium not the light flank (U14 caveat #1); screening is
a general off-axis-body response, cleanly isolated only by the PC-E contrast (U14 caveat #2); the AE14
human-observer limitation (§5).

---

## 8. Verdict — Foundation A sign-off recommendation: **PASS-with-caveats**

Both reference gates' pre-registered qualitative behaviours **recur on the locked, previously unseen
holdout seeds and geometry** (including the mirror and the unseen `yBase 1200` flank), with different
concrete manoeuvres and no post-hoc threshold revision (AE13). Density variants show **no scale
reversal** (R20d). The core mechanics are shown **causal for their behaviours** (deviation,
threat-facing, reservations), determinism and the R7 golden hold, and information symmetry (AE15) is
proven structurally and by test.

The caveats are the honest, previously-flagged residuals — the reaction-window fast tail dips below the
strict 30 s floor (medians in-band); two mechanics (evasion, attack-geometry) are near-inert in the
autonomous gate configs and intent-persistence has no ablation toggle, so their necessity is documented
rather than isolated; and the AE14 masked pass validates author-recall, not blind legibility, pending an
independent observer. None of these is a holdout failure or a papered-over behaviour.

**Recommendation:** declare Foundation A **complete (PASS-with-caveats)**, subject to the integrator's
call on (a) whether the strict 30 s window minimum must hold or the in-band medians suffice, and (b)
running the AE14 masked pass with an independent observer. Completing this unit satisfies R21's
precondition — **doctrine win-rate tuning may begin, but remains outside Foundation A scope.**
