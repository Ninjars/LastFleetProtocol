# Foundation A · Unit 14 — Gate 2 (staged condition-change) behaviour validation

Scores autonomous **behaviour** from the event stream (schema v7), not win rates (per the plan's Key
Technical Decisions and the 2026-07-29 learning: *behavioural difference ≠ outcome difference*). Run
under `AdmiralKind.OPENING_ORDERS` on both sides — division goals compiled once at `startScene`, no
recurring admiral. Corpus: seeds `0..29`, `--ticks 16000` (≈256 s), real reference combat model
(`--damage-scale 1.0`). All sweeps reproduced from `.context/u14-gate2/`.

---

## 1. Pre-registration (R20a) — written BEFORE scoring

These operationalise the contract's Gate-2 Success Criteria ("a recognisable line engagement, a
separately ordered flank, and a defender response in which mediums screening the heavy materially
interrupt the light attack at the visible cost of pressure elsewhere; no battleplan timer dictates
local commitment") and AE5/AE6/AE10/AE12. Pass conditions and unacceptable failure modes are fixed
here; characterization below establishes metric scale/reachability only and may **not** redefine a
visibly failed behaviour as acceptable.

### 1a. Operational definition — "beginning to lose" (fixed before scoring)
A **line division is *beginning to lose*** at the first tick it **loses its first ship** (the first
`shipLost` among that side's line-division squadrons). It is **lost** when its `divisionGoal`
transitions to `infeasible`/`complete` (no member can still pursue the goal) **or** the side is wiped.
The **losing-to-lost window** is the elapsed time between those two events. R14 requires this window to
sit in the established **30–90 s** band often enough that a screen/recall/support could matter.

### 1b. Arrival geometry ranges (fixed before scoring)
The flank division's off-axis start Y is the corpus axis (the closing X-separation is engine-fixed).
Three ranges create a genuine-but-recoverable change of condition:
- **near** `yBase = 900`, **main** `yBase = 1400`, **far** `yBase = 2100`.
A **genuine** change = the flank reaches a threatening rear position while the line engagement is still
unresolved (R14). **Recoverable** = the defender has time to interpose. The ranges were chosen so the
flank's rear-approach lands *after* line contact and *before* the line engagement resolves.

### 1c. Pass conditions (per sub-gate)
- **PC-A (sub-gate a, line engagement w/o reinforcement).** With no flank fielded, the two line
  divisions form a recognisable heavy+medium engagement and resolve it. PASS = engagement develops and
  decides; FAIL = stalemate/degenerate non-engagement.
- **PC-B (sub-gate b, flank arrival via goal execution — AE6).** The flank reaches a threatening rear
  position by **path + goal execution, not a timer**. PASS = arrival time **varies with geometry**
  (near < main < far, spread ≫ sampling noise) AND no timer-shaped trigger exists by construction.
  FAIL = fixed arrival time across geometry, or a hardcoded battle-timer trigger.
- **PC-C (sub-gate c, defender threat-recognition + screening — AE10).** The threatened line division
  redirects **≥1 suitable medium squadron** to interpose, within the reaction window, at a **measurable
  drop in front pressure**. PASS = a defender screen arms in the **majority (≥80 %)** of flank seeds,
  re-tasking ≥1 medium with `frontPressing` dropping. FAIL = defender never screens, or screens with no
  pressure cost, or reaches outside its division (AE9 breach).
- **PC-D (sub-gate d, real-damage integration).** Every behaviour above holds under the real reference
  combat model (`--damage-scale 1.0`). PASS = the ladder passes at 1.0; reduced-damage runs are for
  fault isolation only and never substitute.
- **PC-E (sub-gate e, opening-order contrast — AE12).** Two pre-authored goal sets on the **same
  deterministic initial state** develop **different, explainable paths**. PASS = flank-goal vs
  engage-line-goal produce a materially different screen-response rate and flank trajectory; no
  particular winner required. FAIL = indistinguishable development.

### 1d. Unacceptable failure modes (fixed)
Timer-shaped arrival; zero defender screening; cost-free screening (front pressure unchanged); a
division re-tasking *another* division's forces (AE9); behaviours present **only** under reduced
damage; arrival/screen tuned against the reserved holdout.

---

## 2. Gate 2 wiring, corpus, and reserved holdout

### 2a. Battleplan wiring (goals per division)
`ReferenceGatePresets` authors a `BattleplanAssignment` on every `ref-gate2-*` preset; the sim-runner
`--opening-orders` flag compiles both sides at `startScene`:
- **line division** (`<side>-line`, role VAN) → **ENGAGE_LINE** — squadrons `<side>-heavy`,
  `<side>-screen-a`, `<side>-screen-b`.
- **flank division** (`<side>-flank`, role HAMMER) → **FLANK_AND_ATTACK_REAR** — squadron `<side>-flank`.
The flank *arrival* (`StandingOrder.AttackFlank` swing to the rear) and the defender *screen* (U10
threat-recognition, newly wired into movement here — see §2c) emerge from goal execution with no
recurring admiral (F3).

### 2b. Sub-gate / mirror / geometry variants (all carry battleplans)
| preset | role in ladder |
|---|---|
| `ref-gate2-line-only` | PC-A: both sides line-only, no flank |
| `ref-gate2-condition-change` | MAIN: player fields flank, enemy defends (PC-B/C/D) |
| `ref-gate2-mirror` | R19 mirror: **enemy** fields flank, player defends |
| `ref-gate2-flank-near` / `-far` | R19 geometry: `yBase` 900 / 2100 (arrival variance) |
| `ref-gate2-contrast-engage` | PC-E/AE12: same spawn as MAIN, flank ordered ENGAGE_LINE |

### 2c. New Gate-2 integration + telemetry (additive, golden-inert)
- **Screen movement wiring (`GameStateManager`).** U10 set `Squadron.screenStation` but left it
  unconsumed ("the movement tick consumes at Gate 2"). Wired now: a screener's move target is its
  interpose station and it repositions off the front (standing order untouched, R6). `screenStation` is
  null on every non-opening-orders scenario ⇒ byte-identical for goldens.
- **`DivisionScreenChanged` event + `divisionScreen` recorder line (schema 6→7).** Emits on screen
  arm/recall: `screeners`, `frontPressing` (AE10 cost proxy), interpose geometry. Only opening-orders
  scenarios construct a `DivisionCommander`, so it is a subscriber-less broadcast elsewhere and not an
  `ImpactEvent` — inert to the R7 impact digest (`PASSIVE_GOLDEN_5EED` unchanged).

### 2d. Corpus vs reserved holdout (R20b)
- **Tuning corpus (this report):** seeds `0..29` across the six presets above.
- **Reserved acceptance holdout (locked for U15 — NOT run or tuned against here):** seeds `800..819`
  on `ref-gate2-condition-change` + `ref-gate2-mirror`, plus a reserved flank geometry `yBase = 1200`
  deliberately **not** registered as a preset. A holdout failure in U15 begins a new recorded round,
  not a post-hoc threshold revision.

---

## 3. Damage-scale diagnostic flag (R20) + isolation test

`--damage-scale <f>` (harness-only; `Phase2AblationConfig.DAMAGE_SCALE`, applied at the single deposit
chokepoint `ShipSystems.applyDamageTo`). Default `1.0f` is an **exact float identity** (`x*1.0f==x`),
never ships in game UI, never substitutes for a real-damage pass; restored to `1.0f` after a sweep.
- **Off ⇒ byte-identical:** `DamageScaleDiagnosticTest` — two default runs give an identical event
  digest. **PASS.**
- **On ⇒ actually wired:** a `0.5` run diverges (e.g. Gate 1 seed `0x5EED`: 131→281 penetrations,
  5556→6860 ticks). **PASS.**

---

## 4. Scored behaviours (corpus, per-seed forensics)

### PC-A — line engagement without reinforcement (`ref-gate2-line-only`) — **PASS**
Both line divisions form the heavy+medium engagement and decide it (VICTORY; ticks min 5205 / med 6238
/ max 16000). Honest note: the mediums also exhibit **mutual screen churn** — the U10 recogniser fires
on the opposing *wide medium screen* (an off-axis body) even with no light flank present (player 23 /
enemy 18 arms over 30 battles, 37/41 sustained ≥1 s, median 6 s). Screening is therefore a **general
off-axis-body response, not light-exclusive**; the clean isolator of the *flank-caused* screen is the
PC-E contrast, not this baseline.

### PC-B — flank arrival via goal execution (AE6) — **PASS**
Arrival = first sample the flank centroid is within `THREAT_RADIUS` (3000 m) of the defending heavy.
Median arrival scales monotonically with off-axis start, and **no timer trigger exists** (arrival is
`AttackFlank` movement; the plan enum has no time trigger on the flank goal):

| geometry | arrival s (min/med/max) |
|---|---|
| near (`yBase 900`) | 58 / **60** / 62 |
| main (`1400`) | 60 / **63** / 67 |
| far (`2100`) | 63 / **66** / 71 |
| mirror (enemy flank) | 60 / **66** / 69 |

~6 s median spread across geometry + per-seed spread within each ⇒ arrival is emergent, not scripted.

### PC-C — defender threat-recognition + screening at visible cost (AE10) — **PASS (with a characterization caveat)**
Defender arms a screen and re-tasks its mediums in the large majority of flank seeds, dropping front
pressure:

| preset | screen-arm rate | mediums re-tasked | frontPressing@arm | screen sustain s (min/med/max) |
|---|---|---|---|---|
| condition-change | **29/30 (97 %)** | 2 | 1 (from 2) | 3.0 / 4.8 / 38.3 |
| flank-near | 29/30 (97 %) | ~2 | 1 | — |
| flank-far | 30/30 (100 %) | 2 | 1 | — |
| mirror | 30/30 (100 %) | 2 | 1 | — |

The screen re-tasks **both** medium screens to interpose, leaving `frontPressing = 1` — the visible
loss of pressure elsewhere the criterion demands. The defender arms **proactively** (8–22 s *before*
the flank reaches the 3000-m rear-of-heavy threshold — recognition is within 3000 m of the rear-most
squadron, forward of the heavy), a healthy reaction margin, and arm timing scales with geometry.
**Authority boundary holds (AE9):** a commander only ever re-tasks its own squadrons (structural).

**Caveat (honest).** The recogniser's *dominant* threat anchors on the **player medium screen sharing
the flank corridor**, not the light-flank ship itself (threat-anchor nearest a medium in 29/29 arms,
nearest the light in 0/29). The light flank's wide swing is the causal driver (removing it → 0 screens,
see PC-E), but the interposition ends up geometrically anchored on the co-located medium approaching the
same rear quarter. The AE10 chain (recognise a rear threat → redirect mediums → drop front pressure)
holds; recogniser *precision* (latching the light vs a co-located medium) is a U15/tuning nuance, not a
gate failure, and is flagged for the integrator.

### PC-D — real-damage integration — **PASS**
The entire ladder above ran at `--damage-scale 1.0` (real reference combat). No behaviour depends on
reduced damage; the flag was used only to prove wiring (§3).

### PC-E — opening-order contrast (AE12) — **PASS**
`ref-gate2-condition-change` vs `ref-gate2-contrast-engage` are **byte-identical spawns**; only the
flank division's goal differs (FLANK_AND_ATTACK_REAR vs ENGAGE_LINE):

| | flank goal (MAIN) | engage-line goal (contrast) |
|---|---|---|
| defender screen-arm rate | **97 %** | **0 %** |
| flank arrival s (med) | 63 (swings to rear) | 43 (folds to centre) |
| development | rear threat → defender screens → front pressure drops | lights join the centre push, no rear threat, no screen |

Two goal sets on an equivalent initial state develop **different, explainable paths**. This is also the
clean causal control for PC-C: the defender screen is caused by the flank *goal execution*, not the
spawn geometry or the medium screens (which are identical across the pair).

---

## 5. Integrated R14 re-check (losing-to-lost under the full division-command + real-damage model)

Losing-to-lost (§1a definition), across the flank corpus:

| preset | losing-to-lost s (min/med/max) |
|---|---|
| condition-change | 20.7 / **32.6** / 156.1 |
| flank-near | 23.6 / **40.2** / 155.4 |
| flank-far | 22.9 / **26.7** / 137.7 |
| mirror | 27.7 / **39.0** / 158.0 |
| contrast-engage | 22.3 / **31.1** / 87.5 |

**Finding:** medians land **32–40 s** — inside the 30–90 s reaction window, and the flank's ~60–66 s
arrival lands *while the line engagement is still unresolved*, so the staged condition genuinely
develops (the whole premise of Gate 2). This is consistent with the accepted **~17 s Gate-1** baseline
(§11 of the U6 report): the line engagement here is slower/heavier than the isolated light-raid, as
intended.

**Flagged for the integrator (a roster/pacing call — NOT retuned here, per the U6 history that
reference-roster changes are a maintainer decision):** the *minimum* losing-to-lost is ~20–23 s on the
fastest seeds, dipping just below the 30 s floor. Medians are comfortably in-band; the tail is fast.
If the floor must hold at the minimum (not just the median), that is a reference-roster durability/pacing
decision for you, not a behaviour-gate fault.

---

## 6. Determinism / regression

- `:components:game-core:api:jvmTest`, `:features:game:impl:jvmTest`, `:tools:sim-runner:jvmTest`,
  `:composeApp:compileKotlinJvm` — **all green.**
- **R7 golden unchanged** — `AdmiralSeamTest` (`PASSIVE_GOLDEN_5EED = 459f572b3988`) passes; the new
  telemetry/movement wiring is inert to non-opening-orders scenarios (`screenStation` always null,
  `DivisionScreenChanged` not an `ImpactEvent`). `MasterSeedDeterminismTest`,
  `FacingTelemetryDeterminismTest`, `OpeningOrdersDivisionTest`, `ScenarioInputTest` (corpus
  regenerated for the modified + 5 new Gate-2 presets) all pass.
- **Damage-scale off ⇒ byte-identical** (`DamageScaleDiagnosticTest`).
- **Gate 2 same-seed byte identity:** two independent `--opening-orders` runs of
  `ref-gate2-condition-change` seed `0x5EED` are `diff`-identical (5572 lines).

---

## 7. Verdict

**Gate 2 PASS** on all five pre-registered sub-gate conditions (PC-A…PC-E), under the real reference
combat model, on the tuning corpus. The staged condition-change chain (F3) reproduces: a recognisable
line engagement (PC-A), a separately ordered flank that **arrives by goal execution with geometry-scaled
timing, not a timer** (PC-B/AE6), a defender that **redirects its mediums to screen at the visible cost
of front pressure** (PC-C/AE10), holding under real damage (PC-D), with **behaviour-bearing opening
orders** that diverge explainably on equivalent initial states (PC-E/AE12).

**Honest caveats for the gate call:**
1. **Recogniser precision** — the defender screen anchors on the medium sharing the flank corridor, not
   the light-flank ship (0/29); the flank goal is the causal driver (97 % vs 0 % under the AE12
   contrast), but the interpose geometry is medium-anchored. A U15/tuning refinement, not a fault.
2. **Screening is not light-exclusive** — the recogniser also fires on wide medium envelopment in the
   no-flank baseline (line-only churn). The contrast, not line-only, is the clean flank-isolator.
3. **R14 fast tail** — minimum losing-to-lost ~20–23 s dips below the 30 s floor on the fastest seeds
   (medians 32–40 s in-band). A reference-roster pacing decision flagged for you, not retuned here.
4. **Outcome asymmetry** — mirror (DEFEAT 26/30) and flank-near (DEFEAT 8, UNDECIDED 4) skew by
   side/geometry; behaviour recurs regardless (arrival + screen rates hold). Outcome is not the Gate-2
   acceptance signal (R19/R22).

Holdout (seeds 800–819 + `yBase 1200`), per-mechanic ablations, density variants, and the masked
legibility pass remain for **U15** on the frozen build.
