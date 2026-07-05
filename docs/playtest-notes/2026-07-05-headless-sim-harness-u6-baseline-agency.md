# Headless Sim Harness — U6 Baseline Sweep + Agency Delta v0

**Date:** 2026-07-05 · **Status:** DONE · **Plan:** `docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md` (U6)

The harness's first customer. U1–U5 built the instrument; U6 is the first *measurement*: run many
seeded battles, read the aggregate, and turn three questions that were previously only *felt* in solo
playtests into numbers —

- **(a) Mirror sanity:** are mirrored fleets ~50/50, or is there a systemic side bias?
- **(b) Anchors:** does time-to-kill sit in the 30–90 s band; do battles run ~5 min; how stalematey?
- **(c) Agency delta v0:** does *issuing orders* beat *issuing none*? By how much? — the number the
  Phase 2 agency re-test (verdict INCONCLUSIVE — passive play viable) and the battleplan matchup phase
  build on.

Exit criteria: a report with numbers + a written-down, reusable agency-delta methodology. Both below.

## What shipped (the instrument change)

A **player-side admiral seam**, additive and R7-safe. The shipped game gives only the *enemy* side an
admiral ([`RandomAdmiral`](../../features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/squadron/RandomAdmiral.kt));
the player side runs on human input and holds its spawn order otherwise. To measure agency the harness
needs to drive the player side too, so:

- **[`Admiral`](../../features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/squadron/Admiral.kt)**
  interface (`command(ownSquadrons, opposingSquadrons, deltaMs)`), with three policies:
  - **[`PassiveAdmiral`](../../features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/squadron/Admiral.kt)** — no-op; the "no orders after spawn" floor.
  - **`RandomAdmiral`** — now implements `Admiral` (the interface method adapts opposing squadrons →
    anchors and delegates to its existing anchors-based `tick`; the enemy call is untouched).
  - **[`ScriptedAdmiral`](../../features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/squadron/ScriptedAdmiral.kt)** —
    a deterministic *concentrate-force-on-the-weakest-enemy-wing* heuristic (Assault + Chase/Close +
    focus-fire the fewest-member enemy squadron, on a 3 s cadence). Explicitly **not** the future AI
    admiral; a geometry-reading v0 probe.
- `GameStateManager.startScene(slots, masterSeed, playerAdmiral: AdmiralKind = PASSIVE)` — the seam.
  The default is `PASSIVE`, a no-op, so the shipped game is byte-for-byte unchanged. A `RANDOM` player
  admiral draws from a new decorrelated `BattleSeeds.Consumer.PLAYER_ADMIRAL` sub-seed.
- CLI flag `--player-admiral passive|random|scripted` (`:tools:sim-runner`).

**R7 verified empirically:** the seed-`0x5EED` impact digest with the default (passive) admiral is
`55fbca6294f0…` — *byte-identical* to the value the same harness produces on the pre-seam tree (checked
by stashing the seam and re-running `MasterSeedDeterminismTest`). Adding a per-frame
`playerAdmiral.command()` call changed nothing. Pinned as a regression tripwire in `AdmiralSeamTest`.

## Sweep

`demo-9v9` — a **compositionally and geometrically mirrored** 9v9 (6 light + 2 medium + 1 heavy per
side, four squadrons each; enemy slots are the exact point-mirror of the player slots, `enemy = −player`,
facing inward). Enemy = the shipped `RandomAdmiral`. Seeds `0..99` (100 battles/policy). Tick budget
`40000` (≥ the 37 500-tick / 10-min stalemate cap, so **every** battle terminates).

```
./gradlew :tools:sim-runner:run --args="--scenario demo-9v9 --seeds 0..99 --ticks 40000 --player-admiral passive  --out sweep/passive"
./gradlew :tools:sim-runner:run --args="--scenario demo-9v9 --seeds 0..99 --ticks 40000 --player-admiral random   --out sweep/random"
./gradlew :tools:sim-runner:run --args="--scenario demo-9v9 --seeds 0..99 --ticks 40000 --player-admiral scripted --out sweep/scripted"
```

| player admiral | n | WIN% | LOSS% | STALE% | med dur (s) | med orders (player) | med dmg P/E |
|---|---:|---:|---:|---:|---:|---:|---:|
| passive  | 100 | **16%** | 77% | 7% | 167 |  0 |  968 / 4002 |
| random   | 100 | **62%** | 38% | 0% | 106 | 40 | 1876 / 1879 |
| scripted | 100 | **29%** | 71% | 0% |  82 | 51 | 1706 / 2307 |

(WIN = player eliminates the enemy fleet; LOSS = the reverse; STALE = no decision by the 10-min cap.)

### (c) Agency delta v0 — the headline

On a **mirrored fleet**, the only difference between the sides is who commands. That difference is
enormous:

- **Passive player: 16% win rate.** An uncommanded fleet, holding its spawn order while the enemy
  admiral maneuvers, gets crushed (77% losses, out-damaged ~4:1: 968 vs 4002 median). *Command
  asymmetry alone decides the battle.*
- **Random player: 62% win rate — a +46-point lift over passive.** Simply issuing aggression-weighted
  random orders flips a 16% loser into a 62% winner, and equalizes damage (1876 vs 1879).
- **Scripted player: 29% win rate — +13 over passive, but −33 vs random.**

**This is the defensible agency number the Phase 2 re-test asked for:** on identical fleets and seeds,
*issuing orders is worth roughly +38 to +46 win-rate points over issuing none.* (The random player used
the `0x03` order stream, which the mirror control below shows is ~8 pts "luckier" than the enemy's `0x02`
across these seeds — so the neutral estimate is ~+38 pts, the raw number +46. Either way decisive.)
Passive play is not viable when the opponent is active — which directly informs the Phase 2 INCONCLUSIVE
verdict (that verdict was reached against a *passive-friendly* setup; here, against an active opponent,
agency is decisive).

### An honest v0 finding: the scripted heuristic is *worse* than random

My geometry-reading "concentrate all force on the weakest enemy wing" admiral (29%) underperforms plain
random aggression (62%) by 33 points. Concentrating every squadron on one wing via Assault + focus-fire
evidently over-commits the fleet and lets the rest of the enemy roll it up (note scripted battles are
the *shortest* — med 82 s — and it out-damages passive yet still loses 71%: it deals damage but dies
faster). The lesson is exactly why the harness exists: a smart-*looking* heuristic must be **measured**,
not assumed. `ScriptedAdmiral` is a v0 probe, not a template for the real AI admiral; a better scripted
admiral (spread pressure, don't clump; commit reserves, don't all-in) is future work the harness can now
score.

### (a) Mirror sanity — the engine is fair; the apparent skew was an order-stream artifact

Player = `RandomAdmiral` vs enemy = `RandomAdmiral` on the point-mirror fleet *looks* skewed at first:
**62 player-win / 38 enemy-win** (0 stalemates, n=100). But the two admirals are seeded from *different*
decorrelated sub-seeds (`PLAYER_ADMIRAL 0x03` vs `ENEMY_ADMIRAL 0x02`), so **the two fleets are executing
different order streams** — this measures "does stream A beat stream B", not "is the engine symmetric".
`RandomAdmiral`'s order/posture selection is a pure function of its seed + cadence timers (it does not
read board state — `opposingCentroid` is an unused parameter; only the engaged-squadron guard couples to
the battle), so the clean control is to give **both** fleets the *same* order stream:

- **Same order stream to both fleets (seed both admirals identically): 54 / 46** — within noise of 50/50
  at n=100 (95% CI ≈ ±10 pts, includes 50%). **The mirror engine is fair.**
- The 62/38 was therefore mostly an **order-stream sampling artifact**: across seeds 0–99 the `0x03`
  stream simply out-performed the `0x02` stream by ~8 points. Not a systemic engine/geometry bias.

Why the earlier ordering swaps didn't move it: ticking the player admiral before the enemy, or enemy
squadrons before player squadrons, both left 62/38 *unchanged* — because neither changes **which seed each
fleet gets**, and the seed (not tick order) was the real source of the asymmetry. Fleet geometry is also
clean (`demo-9v9` is a verified perfect point-mirror). **Methodology lesson (now in the reusable gate): a
mirror control must equalize the order stream, or it measures stream luck, not engine symmetry.**

### (b) Anchors — TTK, duration, stalemate

| policy | time-to-first-kill (med) | inter-kill gap (med) | battle duration (med, [min,max]) |
|---|---:|---:|---:|
| passive  | 31 s | 7.0 s | 167 s [117, 600] |
| random   | 43 s | 2.8 s | 106 s [ 69, 183] |
| scripted | 35 s | 2.5 s |  82 s [ 62, 162] |

- **Time-to-first-blood (31–43 s) lands inside the 30–90 s TTK band.** (Caveat: the design anchor is
  *single-ship "losing→lost"* degradation time; the recorder logs a ship's *death* tick but not when it
  *started* losing, so single-duel TTK is not directly measured here — a per-ship damage-onset→destruction
  metric is a small recorder follow-up. Inter-kill gap is a fleet-wide proxy.)
- **Once contact is made the fleet melts fast** — inter-kill gap 2.5–7 s means a 9v9 collapses in ~1–2 min
  of active combat, well under the ~5-min battle anchor. Decided battles run **82–167 s**, *shorter* than
  the 300 s anchor; the 5-min figure describes the intended *felt* pace, not the headless uncapped pace.
- **Command dissolves stalemates.** Only the *passive* sweep stalemates (7% hit the 600 s cap; its
  duration max is 600 s). Both commanded sweeps have **0% stalemates**. The Phase-1 heavy-vs-heavy
  stalemate tendency shows up here only mildly (mixed 9v9, passive) and is *eliminated* by active command
  — quantifying a dedicated heavy-mirror scenario is the natural next sweep (the corpus has no heavy-only
  preset yet).

## Agency-delta methodology (the reusable gate)

This is the exit-criterion deliverable — the recipe the Phase 2 re-test and battleplan phase reuse:

1. Fix a scenario + seed range + a fixed reference opponent (here: enemy = shipped `RandomAdmiral`).
2. Run the sweep once per player policy under test — at minimum `--player-admiral passive` (the floor)
   and the policy of interest — over the **same** seeds, `--ticks 40000` so nothing hangs.
3. Agency delta = `winRate(policy) − winRate(passive)`, both against the same opponent on the same seeds.
   Report the delta with a CI (100 battles → ±~10 pts; use 200+ to resolve differences under ~10 pts).
4. A policy "has agency" if its delta clears the CI. Here: random **+46 pts** (decisive), scripted
   **+13 pts** (real but modest, and *negative* vs random).
5. Always run the **mirror sanity** control first — and equalize the order stream (seed both admirals
   identically) so it measures *engine* symmetry, not stream luck. A same-stream mirror that is non-50/50
   means a systemic engine bias contaminating every number; a *different*-stream mirror that skews (as here,
   62/38 → 54/46 once equalized) instead calibrates how much win-rate variance a finite seed set carries
   (~±8 pts at n=100), which becomes the error bar on every delta.

## The agent-analysis workflow — "the logs are the API"

No log was opened by hand. `summary.jsonl` (one row/battle: `result`, `durationMs`, survivors,
`damageDealtBy{Player,Enemy}`, `ordersBy{Player,Enemy}`, …) drives all the aggregate tables; per-battle
`battles/<seed>.jsonl` (tick-stamped events incl. `shipLost`) drives the TTK metrics. The whole analysis
is a ~70-line script (`.context/u6/analyze.py`, gitignored scratch) — write code that reduces the logs,
don't read them into context. Byte-identical replay means any number here is reproducible from the two
commands + the script. This workflow is now written into `docs/ai_workflows.md` (Workflow 6).

## Threats to validity / caveats

- **Order-stream luck adds ~±8 pts at n=100.** The player and enemy admirals run *different* seeded
  streams, and over a finite seed set one stream out-performs the other by chance (measured: 62/38 vs the
  same-stream 54/46). The passive→commanded *jump* dwarfs this (it survives the correction: ~+38 pts), but
  read absolute win rates (62% / 29%) with an ~8-pt stream-luck band, and use 200–400 seeds to shrink it.
- **One scenario.** All numbers are `demo-9v9`. Other fleet mixes (esp. heavy-mirror for the stalemate
  question, and the asymmetric `command-phase-2`) are unrun — cheap follow-up sweeps.
- **TTK is a proxy** (see anchors caveat). Single-ship degradation time needs a recorder field.
- **n=100** resolves large deltas cleanly; sub-10-pt effects (e.g. tuning tweaks) want 200–400 seeds.

## Follow-ups filed

- ~~Bias hunt~~ **RESOLVED in-note:** the apparent mirror skew was order-stream luck, not an engine bias
  (same-stream mirror is 54/46, fair). No shipped-sim change needed.
- **Heavy-mirror sweep** to quantify the Phase-1 heavy-vs-heavy stalemate tendency specifically.
- **Recorder:** per-ship `damage-onset → destroyed` timing for a true single-duel TTK metric.
- **A better scripted admiral** (the current one is a cautionary v0); the harness can now score candidates.

## Fold-backs done

- `docs/ai_workflows.md`: added **Workflow 6 — Statistical Validation (run a sweep)** + the agency-delta
  gate; harness numbers declared admissible evidence at phase checkpoints.
- `docs/game_design.md` §8 I3 (RNG model) was already resolved at U2 (seeded, per-consumer);
  `docs/ai_architecture.md` already records `:tools:sim-runner` as a second composition root (U5).

---

## U6 follow-up (2026-07-05): heavy-mirror probe — heavies *don't* stalemate, they annihilate

Chasing the Phase-1 "heavy-vs-heavy stalemate tendency," I added a `heavy-mirror` preset (all-`enemy_heavy`
cruiser 4v4, symmetric point-mirror, two squadrons/side; `ScenarioPresets.HEAVY_MIRROR`) and swept it
(passive + random player, seeds 0..99, 40 000 ticks). The result **inverts the hypothesis** and doubles as
a cautionary tale about degenerate scenarios:

| sweep | n | double-KO | med dur | volatile dets | penetrations | ricochet/deflect | orders (max) | seed variance |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| heavy_passive | 100 | 100% | 7.2 s | 8/8 | 16 | **0 / 0** | 0 | **none — all 100 byte-identical** |
| heavy_random  | 100 | 100% | 7.2 s | 8/8 | 16 | 0 / 0 | 0 | none — identical to passive |

**What actually happens:** the two cruiser lines open fire at ~4.7 km (t≈106), close, and **every one of the
8 ships is dead by 7.2 s** — ~5 s of sustained heavy fire from first contact to total annihilation, with
damage *exactly* even (720/720) in all 100 battles. Findings:

1. **Not a stalemate — the opposite.** Post-Phase-3, cruiser-vs-cruiser at brawl range is a *lethally fast
   mutual annihilation*, TTK far **below** the 30–90 s anchor (~5 s). The Phase-1 stalemate worry appears
   **superseded** by the Phase-3 damage model (AP + volatile detonations).
2. **Heavy armour gives ~zero protection vs heavy AP at brawl range:** **0 ricochets, 0 deflects across all
   1 600 penetrating hits.** Every heavy AP shot penetrates → the to-hit/penetration RNG can't change the
   binary outcome → combat is effectively deterministic. That's why all 100 seeds are *byte-identical*
   (720/720, 8/8 dead, 7.2 s). Every ship dies with a **volatile detonation** in play (8/8) — magazine/reactor
   cook-offs are doing the killing. **Balance signal for `fleet_design` (heavy TTK & AP-vs-heavy-armour /
   volatile tuning).**
3. **The naive symmetric mirror is a degenerate probe.** A *perfect* geometric mirror + passive command →
   both fleets do exact mirror-image things → they die on the same tick → guaranteed tie, every seed, zero
   variance. And the admirals **never issue an order** (combat ends at 7.2 s, before the ≥4 s first-order
   interval), so `heavy_random` ≡ `heavy_passive`. A scenario like this cannot produce a stalemate
   *distribution*; to actually probe stalemate you need a non-degenerate setup (asymmetric spawn, kiting
   postures, or a longer-range stand-off the AI won't immediately collapse).
4. **Instrumentation finding — score double-KO as DRAW, not DEFEAT — FIXED.** `GameStateManager` resolves
   *both-sides-empty* → `GameResult.DEFEAT` (`:1328`). For symmetric AI-vs-AI analysis that mislabels a
   mutual wipe as a player loss (hence the misleading "0% win rate" above — it's 100% *draw*). **Fixed at
   the instrument layer** (not the sim — a double-KO being a player loss is a shipped game-design question):
   `classifyBattleOutcome(result, playerSurvivors, enemySurvivors)` reclassifies a both-empty `DEFEAT` as
   `BattleOutcome.DRAW`; the recorder summary now carries a canonical `outcome` field (schema **v2**) and the
   batch report prints an outcome breakdown (`outcomes: defeat=… draw=…`). The sim's `GameResult` and all
   shipped behaviour are untouched. Verified: `heavy-mirror` now records `result=DEFEAT` but `outcome=DRAW`.

**Follow-ups filed:** ~~(a) treat double-KO as DRAW~~ **DONE** (schema v2 `outcome` field + report breakdown);
(b) a *non-degenerate* heavy scenario if the stalemate question still matters (though under the current AI +
Phase-3 model, heavies close and annihilate rather than stall); (c) surface heavy TTK ~5 s and the
0-deflect AP-vs-heavy-armour result to `fleet_design` as a balance red flag. The `heavy-mirror` preset is
kept as a corpus scenario (byte-pinned in `tools/sim-runner/.../resources/scenarios/heavy-mirror.json`).
