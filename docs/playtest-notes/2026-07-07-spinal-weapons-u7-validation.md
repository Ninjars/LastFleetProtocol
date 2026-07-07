# Spinal Weapons U7 — Validation Sweeps & Fold-Back (2026-07-07)

Closes plan `docs/plans/2026-07-03-001-feat-spinal-weapons-combat-ai-plan.md` (U7, R7).
All sweeps: `:tools:sim-runner`, `--seeds 0..99 --ticks 40000`, schema-v2 outcomes
(`docs/ai_workflows.md` Workflow 6). Deterministic per `(scenario, seed)`.

## 1. Mixed-line regression — baselines re-established (post-U5/U6)

The U6-era baselines (`docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md`)
were measured *before* the U5 range retune and U6 suitability landed, and the plan flagged them
invalidated. Re-run on current `main` + this branch (demo-9v9, 100 seeds each admiral):

| Admiral | U6-baseline WIN% | **U7 (post-retune) WIN%** | median duration |
|---|---|---|---|
| passive | 16% | **7%** (77% → 91% defeat) | 150 s |
| random | 62% | **55%** | 95 s |
| scripted | 29% | **23%** | 76 s |

- **Agency delta (random − passive) = +48 pts** (was +46). Preserved and slightly widened.
- Passivity is punished *harder* (16% → 7%): the U5 retune (`ORBIT_RANGE_FRACTION 0.8 → 0.65`,
  authored `close` cruiser) + U6 suitability make an un-commanded fleet lose more decisively vs
  an active opponent — the intended U5 direction.
- **heavy-mirror** (4v4 `enemy_heavy`, random): **100/100 decisive VICTORY, 13.7 s, zero-variance**
  — no longer the ~5 s mutual-annihilation DRAW of the U6 baseline. Confirms the U5 note's
  prediction (the retune + `close` posture makes the heavy mirror a decisive result, pinned by
  `BattleOutcomeTest`).

**R7 digest:** `PASSIVE_GOLDEN_5EED` = `3ffeb1d0e480` **unchanged**. U7 adds only test fixtures
(new ships + one weapon + a filename registry entry); it changes no behaviour code and no existing
ship/weapon, so demo-9v9's digested impact stream is byte-identical. No re-pin.

## 2. Spinal behaviours — first end-to-end validation

U1–U6 built the spinal machinery but no ship used it. U7 hand-authored **minimal test fixtures**
(not the production roster — see §11 fleet-catalog note): the **Petrel** bomber
(`combatBehaviour: attack_run`, light, evasion 0.75, one `spinal_lance` burst-magazine mount,
±2.5° micro-arc) and the **Falchion** gun destroyer (`line`, medium, one sustained heavy spinal +
a PDC). Foils are the existing validation fleet. Scenarios are Kotlin `ScenarioPresets`
(`petrel-vs-heavy`, `petrel-vs-screen`, `falchion-duel`) — run headless by name
(`--scenario petrel-vs-heavy`) or launched live from the in-game Test Scenarios menu.

| Scenario (100 seeds) | scripted | random | Verdict |
|---|---|---|---|
| **petrel-vs-heavy** (3 Petrel vs 1 `enemy_heavy`) | 98W / 2L | 96W / 4L | ✓ Raiders reliably silence a heavy (§8 "flank silenced in 3–4 runs"; here ~2 concentrated passes) |
| **petrel-vs-screen** (3 Petrel vs 3 `enemy_light` PDC) | 56L / 44W | 82L / 18W | ~ Screens counter bombers on balance; **soft** counter under aggressive scripted play (see tech-debt knob) |
| **falchion-duel** (1 Falchion vs 1 `enemy_medium`) | 77W / 23L | 90W / 10L | ✓ Spinal-aim lands a heavy gun; Falchion takes 0 penetrating damage — the frigate can't crack h6/d3 |

**Attack-run loop executes (not park-and-brawl).** Reconstructed from the `position` event stream
(`petrel-vs-heavy-scripted` seed 0): the flight closes 4067 → **trough 1289** (≈0.64× the ~2019 m
spinal range — the magazine emptied and the ship broke, well above the 0.3× min-range floor) →
**breaks out to 2267** → begins a second run-in during which the heavy dies. One-and-a-bit
REPOSITION→RUN→BREAK cycles per kill. The burst-magazine model (6 rounds @ 250 ms, 9 s rearm) is
doing exactly what C2 designed: empty on the pass, break, rearm on the way out.

**Falchion fix (recorded so it isn't repeated):** the Falchion first mounted the *bomber's*
6-round/9 s burst `spinal_lance` and lost 100/100 — catastrophic sustained DPS for a line ship
holding station. Per `fleet_design.md` §7.5 the Falchion carries a *sustained* spinal `ap_heavy`;
switching its spinal to a sustained heavy gun flipped it to 77–90% wins. Burst magazines are an
attack-run weapon; line spinals want sustained guns.

## 3. Acceptance gates (a)–(c): telemetry deferred (not weakened)

U4's per-pass gates — **(a) ≥80% magazine expended/pass, (b) ≥70% rear/side hits, (c) speed at
fire ≥70% max** — were deferred to "U7 harness sweeps." The schema-v2 recorder captures resolved
impacts only: **no impact facet, no shooter speed, no rounds-fired**. Measuring (a)–(c) properly
requires either digest-changing `ImpactEvent` fields (shooter-speed, facet) or new spawn-counter
sim infrastructure (rounds-fired) — a scoped recorder **schema-v3 telemetry pass** that expands the
R7 digest and is out of U7's "validation & fold-back" scope. Deferred deliberately (tech-debt),
**not silently weakened**. In the interim the run is validated by convergent evidence:
- loop-execution trajectory oscillation (§2, measurable today),
- state machine + transitions (d),(e) and geometry / turn-in / min-range-floor (unit-tested:
  `AttackRunBehaviourTests`, `AttackRunGeometryTests`),
- outcome stories (§2 sweeps).

## 4. Carry-forward

- **Recorder schema-v3 telemetry** for gates (a)/(b)/(c) — impact facet + shooter-speed-at-impact
  + a spawned-round counter; expect a deliberate `PASSIVE_GOLDEN_5EED` re-pin if facet/speed ride
  the digested event. (tech-debt)
- **petrel-vs-screen soft-counter** under scripted (44% bomber win): tune the run **min-range
  floor** vs the PDC envelope so unescorted bombers hard-lose to a dedicated screen (§8 intent).
  (tech-debt)
- **Fleet-catalog data pass** (the real Petrel/Redoubt/Harrier/Falchion/Bastion roster on the
  §4.1 weapon scale) remains a separate effort — the current `turret_guns.json` is the
  pre-rebalance Phase-3 scale, so these fixtures are balanced against *that*, not §4.1.
