# Foundation A · Unit 6 — Gate 1 (light-raid) behaviour validation

Gate 1 scores **autonomous behaviour from the event stream**, not win rates (2026-07-29 learning:
behavioural difference ≠ outcome difference — score behaviour from events with per-seed forensics).
All metrics below derive from the schema-v6 `battles/<seed>.jsonl` logs (the logs are the API).
Scratch sweeps + analysis live under the gitignored `.context/u6/`.

Scenario config for every Gate 1 run: **player = passive, enemy = RandomAdmiral (seeded), no battle
clock** — the same autonomous configuration U1 used. The heavy is driven by its own seeded admiral
(no player input); the raiders engage through the default `Ready` order's under-fire auto-close
reflex. Fully autonomous on both sides. `--ticks` 20000 (baseline/ablation/density) — every battle
resolves well inside budget.

---

## 1. Pre-registration (R20a) — written before scoring

These operationalise the contract Success Criteria ("a repeatable but non-scripted story: evasive
approach, heavy threat-facing, rear access, and slow isolation defeat across varied initial geometry
and seeds") and AE1–AE4. **Pass conditions and unacceptable failure modes are fixed here; the
characterisation below establishes metric scale/reachability and must not redefine a visibly failed
behaviour as acceptable.**

Pass conditions (all must hold across the varied-geometry × seed corpus, no scripted trajectory):

- **PC1 — Evasive approach (AE1, R10/R12/R17).** Most raiders remain combat-capable through the
  approach while their movement stays directed at the heavy. *Metric:* raider survivors at resolution;
  raider losses during the pre-contact approach.
- **PC2 — Heavy fire is inefficient vs lights (AE2, R12/R15).** Heavy fire seldom removes raiders —
  one hit can be threatening but heavy guns are not an efficient anti-light answer. *Metric:* raider
  losses attributable to heavy fire; deviation ablation must show the difficulty is *caused* by the
  accuracy model, not incidental.
- **PC3 — Heavy threat-facing (AE3, R11/R15).** The heavy keeps its strongest (front) facet toward
  the dominant threat and denies its rear. *Metric:* fraction of samples with the heavy's front
  hemisphere toward the raider centroid; raider rear-arc occupancy; threat-facing ablation must move
  both in the expected direction.
- **PC4 — Rear access (AE3, R11/R17).** Coordinated raiders can eventually reach a rear/vulnerable
  quarter of the heavy. *Metric:* fraction of battles in which a raider reaches the rear arc.
- **PC5 — Slow rear attrition inside the reaction window (AE4, R14).** Once the heavy starts
  materially losing, it degrades **over 30–90 s** (a rescue window), not in a burst. *Metric:*
  losing-to-lost time = first penetrating hit on the heavy → heavy destroyed.
- **PC6 — Eventual light advantage (R17).** The raiders eventually defeat the isolated heavy.
- **PC7 — Non-scripted recurrence (R19).** PC1–PC6 recur across varied bearing/formation and seeds
  without prescribing one trajectory or winner.
- **PC8 — Mechanic causality (R20c) & density robustness (R20d).** Each mechanic's ablation shows it
  is causal for its behaviour; the deviation-dependent behaviour does not reverse across density.

Unacceptable failure modes (any ⇒ the named behaviour FAILS, not "rescaled"):

- **F1** — raiders wiped during the approach (evasive approach absent).
- **F2** — heavy fire routinely deletes raiders at range (over-pen/accuracy story absent).
- **F3** — heavy presents its rear/side to the dominant threat as often as its front (no threat-facing).
- **F4** — raiders never reach a rear/vulnerable quarter across the whole corpus.
- **F5** — the heavy is destroyed in a burst far **shorter than 30 s** (no rescue window) **or** never
  destroyed (no light advantage).
- **F6** — behaviour holds only for one hand-picked geometry/seed.
- **F7** — a mechanic's ablation is behaviourally inert (mechanic not shown causal), or the behaviour
  reverses between low and high density.

---

## 2. Sampled telemetry (schema v6, additive)

New per-ship `facing` event line, emitted by `GameStateManager` on the **existing `PositionSample`
cadence** (`POSITION_SAMPLE_INTERVAL_MS = 1000` ≈ every 62.5 ticks) for each **Active** ship on both
sides — read-only sampling of already-computed `body.rotation`/`position`, so it consumes no RNG:

```
{"t":..,"type":"facing","side":"enemy","squadron":"..","ship":"enemy cruiser 1","class":"cruiser",
 "x":..,"y":..,"h":<hull heading rad>,"tf":<actively threat-facing bool>}
```

`h` vs the bearing to the raider centroid gives **threat-facing adherence**; `h` + each raider's
position gives **rear-arc access**; `x/y` vs the squadron anchor (`position` line) gives **formation
offset**. Summary gains a `facingSamples` count. Schema bumped **5 → 6** (additive; the impact-only R7
digest `PASSIVE_GOLDEN_5EED = 1041e30b5c8c` is unchanged — the new line is not an `ImpactEvent`).

Determinism: `FacingTelemetryDeterminismTest` runs Gate 1 seed `0x5EED` twice and asserts the `facing`
sub-stream is byte-identical and its count matches `summary.facingSamples`. **PASS.**

---

## 3. Corpus vs reserved holdout

**Tuning corpus (looked at, scored below):** seeds **0..15** across five Gate 1 geometries —
`ref-gate1-light-raid` (baseline; heavy opens facing the raid), `ref-gate1-bearing-away` (heavy opens
facing away), `ref-gate1-bearing-perp` (heavy broadside-on), `ref-gate1-tight` (narrow raider knot),
`ref-gate1-wide` (broad depth-staggered net) = **80 battles**. Plus density diagnostics
`ref-gate1-den-low` (2 raiders) and `ref-gate1-den-high` (6 raiders), seeds 0..15 = 32 battles.
Ablations on the baseline geometry, seeds 0..15.

Note on the geometry axes: closing **separation** is fixed by the engine
(`computeTeamSpawnTransforms` derives it from weapon range + `BattleStart.SEPARATION_PADDING_M`), so
it is not an authorable corpus axis. The corpus therefore varies the two authorable axes — heavy
opening **bearing** and raider **formation offset** — crossed with the seeded RNG band.

**Reserved holdout (LOCKED — not run, not looked at, not tuned against; for Unit 15 only):** seeds
**100..131** across all seven Gate 1 presets (the five above + both density variants). No file under
`.context/u6/` touches these seeds.

---

## 4. Scored behaviours (corpus, per-seed forensics)

Aggregate over all 80 corpus battles unless noted. "front-hemi" = share of samples with the heavy's
front hemisphere (|Δ|<90°) toward the raider centroid; "rear-frac" = share of raider-samples in the
heavy's rear arc (|rel|>120°); "R14 window" = first heavy penetration → heavy destroyed.

| condition | metric | distribution | verdict |
|---|---|---|---|
| PC1 evasive approach | raider survivors / losses | survivors min 3 / p50 4 / max 4 of 4; **26 raider losses total over 80 battles** (0.31/battle); no battle lost >1 raider | **PASS** |
| PC2 heavy fire inefficient | raider losses to heavy fire | see PC1 + deviation ablation (§5): losses jump 5→16 when deviation is removed | **PASS** |
| PC3 heavy threat-facing | front-hemi / mean Δ / rear-faces-threat | front-hemi mean **0.91** (min 0.73); mean Δ **26°**; rear-faces-threat mean 0.07 | **PASS** |
| PC4 rear access | battles with a raider reaching the rear arc | **50 / 80** battles; rear-frac mean 0.07 (max 0.24) | **PASS** |
| PC5 slow rear attrition (R14) | first-pen → destroyed | **min 0.0 / p50 4.7 / max 9.4 s** — far below the 30–90 s window | **FAIL (F5)** |
| PC6 light advantage | outcome | raiders win **80 / 80** | **PASS** |
| PC7 non-scripted recurrence | per-geometry | PC1/PC3/PC4/PC6 hold in all 5 geometries (win 16/16 each; front-hemi 0.89–0.92) | **PASS** |

**Per-seed forensics (baseline geometry, seeds 0..15):**
- Raider losses in seeds **0, 2, 8, 14, 15** (one raider each) — all at the point-blank swarm, never a
  clean approach wipe; 11/16 seeds lose zero raiders.
- Rear access reached in 9/16 seeds; **zero rear access in seeds 2, 3, 4, 5, 7, 9, 14** — the raiders
  win those by frontal/flank concentration rather than a rear kill (an explainable non-scripted
  variation, not a failure of PC4 which is a corpus-level "eventually" condition, met 50/80 overall).
- R14 window per seed spans **2.1 s (seed 1) – 7.0 s (seed 2)** — uniformly far under 30 s.

**Why PC5 fails (root cause, from the attrition timeline).** The heavy takes its *first hit of any
kind* only at **55–113 s** (seeds vary), then is destroyed **~4 s later**. For the whole approach the
raiders' distant fire misses (deviation × small fast targets — PC2 working) and the heavy's front
armour shrugs off what lands (R15). The raiders then converge to point-blank and ~30–40 penetrations
land inside ~4 s. The heavy is **"untouched, then deleted"** — the opposite of AE4's slow degrade.
This is an autonomous, non-scripted, but *wrong-shaped* pacing.

---

## 5. Ablations (R20c) — mechanic causality

Baseline geometry, seeds 0..15, identical inputs; one `Phase2AblationConfig` toggle flipped per column
via the new `--ablate <mechanic>` CLI (default byte-identical). Runtime-switchable toggles were added
this unit (`EVASION_ENABLED`, `THREAT_FACING_ENABLED`, `ATTACK_GEOMETRY_ENABLED`, new
`DEVIATION_ENABLED`).

| metric | baseline (all ON) | evasion OFF | threat-facing OFF | attack-geometry OFF | deviation OFF |
|---|---|---|---|---|---|
| total raider losses (16 battles) | **5** | 5 | 5 | 5 | **16** |
| front-hemi (heavy) | 0.905 | 0.938 | **0.834** | 0.904 | 0.929 |
| mean Δ (heavy) | 27.0° | 21.2° | **37.9°** | 27.2° | 23.3° |
| rear-frac (raiders) | 0.077 | 0.050 | **0.137** | 0.077 | 0.052 |
| raiders win | 16/16 | 16/16 | 16/16 | 16/16 | 16/16 |

- **deviation — CAUSAL for approach survivability (PC2).** OFF ⇒ heavy fire connects at range, raider
  losses **5 → 16**, survivors 3.69 → 3.0. Clear necessity. ✓
- **threat-facing — CAUSAL for heavy facing / rear denial (PC3).** OFF ⇒ front-hemi **0.905 → 0.834**,
  mean Δ **27° → 38°**, raider rear-frac **0.077 → 0.137**. Correct direction; modest because the
  dedicated intent is active only ~8 % of samples (the rest of the front alignment comes from the
  heavy aiming its guns at the raiders). ✓
- **evasion — NOT shown causal here.** OFF is byte-identical on survivability (5 losses, same seeds).
  Inherent target difficulty (raider `evasionModifier 0.40` + small size + deviation) already
  saturates survivability; the heavy's two slow AP-heavy guns essentially never connect during the
  approach with or without active jink. Necessity **not demonstrated** in this scenario. ✗
- **attack-geometry — NOT shown causal here.** OFF is byte-identical (rear-frac 0.077 = 0.077). The
  member-bearing distributor only runs for a *Committed/Engaged* squadron; under the passive/`Ready`
  auto-close path used here it never triggers, so the observed rear access is natural-orbit, not the
  mechanic. Necessity **not demonstrated** in this scenario. ✗

**PC8 causality: PARTIAL** — 2 of 4 mechanics (deviation, threat-facing) are demonstrably causal; 2
(evasion, attack-geometry) are behaviourally inert in the passive/RandomAdmiral Gate 1 config and need
a Committed-squadron (active-admiral) exercise to demonstrate necessity.

---

## 6. Density variant (R20d)

Baseline mechanics; the deviation-dependent behaviour must not reverse across density.

| variant | raiders | win | raider survivors | losses/battle | rear-frac | front-hemi |
|---|---|---|---|---|---|---|
| `den-low` | 2 | 16/16 | 1.56 / 2 | 0.44 | 0.046 | 0.921 |
| baseline | 4 | 16/16 | 3.69 / 4 | 0.31 | 0.077 | 0.905 |
| `den-high` | 6 | 16/16 | 5.81 / 6 | 0.19 | 0.082 | 0.901 |

Monotonic, **no scale reversal**: raiders win at every density, survivability rises with numbers,
threat-facing holds. **PC8 density: PASS.**

---

## 7. R14 reaction-window finding + roster retune characterisation

The binding R14 check **FAILS** at the reference roster: losing-to-lost is p50 **4.7 s** (range
0.0–9.4 s), ~6–20× short of 30–90 s. Because R14 retuning is in scope, the reference-heavy durability
was probed (keel + internals scaled together), baseline geometry, measuring first-pen → destroyed:

| reference-heavy keel HP | ×baseline | losing-to-lost window (mean) | raiders win? |
|---|---|---|---|
| 500 (shipped) | 1× | **4 s** (p50 4.7) | 16/16 |
| 2000 | 4× | **11 s** (7.5–15.2) | 8/8 |
| 6000 | 12× | **15 s** (8.9–21.2) | 8/8 |

The window **saturates ~15 s well below 30 s** even at 12× durability — damage-control/repair claws
back deposited damage and the concentrated point-blank swarm's DPS dominates, so HP does not buy a
proportional window. The root cause is the **"long deviation-protected approach, then fast
concentrated-swarm kill"** shape (§4), which is a combat-model/engagement-pacing property, **not a
roster number**. Reaching AE4 would require changing *when* raiders start depositing damage (attrite
over the approach) or capping concentrated point-blank DPS — a design change beyond a reference-roster
tune, and one that risks flipping PC6 (light advantage) if pushed via HP alone.

**Decision:** the reference-heavy JSON was **reverted to shipped values** (500/150/100/80) — leaving a
12× heavy that *still fails* R14 would be worse than reverting, and the corpus/ablation/density data
above were all recorded at the shipped roster. The retune is characterised here for the integrator's
combat-model decision rather than forced into a fragile number. No roster change is committed.

---

## 8. Determinism / regression

- `:tools:sim-runner:jvmTest`, `:features:game:impl:jvmTest`, `:components:game-core:api:jvmTest` all
  green; `:composeApp:compileKotlinJvm` clean.
- **R7 golden unchanged** — `AdmiralSeamTest` (`PASSIVE_GOLDEN_5EED = 1041e30b5c8c`) passes; the new
  telemetry is not an `ImpactEvent` so the impact-only digest is inert to it.
- New `facing` telemetry replays byte-identically per seed (`FacingTelemetryDeterminismTest`).
- Ablation default (no `--ablate`) is byte-identical to the pre-change baseline (toggles default to the
  shipped values; `MasterSeedDeterminismTest`/`AdmiralSeamTest` unaffected).
- `AgencySweepHarnessTest` schema assertion updated 5 → 6; `ScenarioInputTest` corpus regenerated for
  the seven new Gate 1 presets (committed).

---

## 9. Verdict

**Gate 1: MIXED — not a clean PASS. Integrator review required.**

The headline autonomous story holds and is deterministic across varied geometry and seeds without a
scripted trajectory: **evasive approach (PC1), inefficient heavy fire (PC2), heavy threat-facing
(PC3), eventual rear access (PC4), eventual light advantage (PC6), non-scripted recurrence (PC7),
density-robust (R20d)** — all PASS. Two mechanics are proven causal (deviation, threat-facing).

Two pre-registered items **FAIL / are incomplete** and must not be papered over:

- **PC5 / R14 (FAIL, F5):** the heavy is *untouched then deleted* in a ~4 s burst; the 30–90 s rescue
  window is absent and does not open even at 12× durability. This is a combat-model/pacing decision for
  the integrator (roster HP alone cannot fix it without risking PC6).
- **PC8 causality (PARTIAL, F7):** evasion and attack-geometry ablations are behaviourally inert in
  the passive/RandomAdmiral Gate 1 config — their necessity needs a Committed-squadron (active-admiral)
  exercise to demonstrate, or a config in which they engage.

Recommend: (a) an integrator call on the R14 pacing shape before Gate 1 is declared passed, and (b) a
follow-up ablation of evasion/attack-geometry under an actively-commanded raid so all four mechanics
get a fair necessity test.
