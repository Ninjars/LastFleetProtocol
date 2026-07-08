---
date: 2026-07-04
topic: battleplans-doctrine
status: draft — for discussion; not yet adopted into game_design.md §9
---

# The Clash of Doctrines — Battleplans (proposed new phase)

## Problem Frame

Phase 2 closed **INCONCLUSIVE on agency**
(`docs/playtest-notes/2026-06-17-command-phase2-checkpoint.md`): the command layer is sound,
but **passive play (stationary focus-fire) is a viable winning strategy**, so issuing orders is
not demonstrably *being the reason you win*. The checkpoint deferred the sufficiency re-test
until the fleet has tools to punish static play.

This brainstorm proposes the vehicle for that re-test: **battleplans** — a doctrine layer above
squadron command. The fleet executes a chosen battleplan by default; the player (or AI admiral)
intervenes to exploit what the plan cannot see. This *reframes the agency thesis*:

> Phase 2 tested "issuing orders = winning" and couldn't prove it. Battleplans test
> **"reading the enemy's doctrine, and intervening at the right moment, = winning."**
> Default execution is not a passivity risk — it is the baseline that makes intervention
> *measurable*: agency = the win-rate delta of an adapting admiral over a plan that never
> deviates.

One design, three Phase 2 blockers addressed:

1. **Agency re-test** — passivity becomes a measurable baseline, and *Skirmish* (R7) turns
   damage-minimising standoff play into a designed doctrine with counters — adjudicable under
   the battle clock (R20) — rather than a degenerate default.
2. **Enemy admiral competence** — the RandomAdmiral placeholder becomes a plan-executing
   admiral for free: pick a plan, execute its triggers. Legible pressure without full
   adaptive intelligence (which remains the future "AI admiral" phase).
3. **Ship-AI movement intent** — the Phase 2 finding "whole-fleet aggro on first contact"
   becomes structurally impossible: engagement release is an element-level policy, not a
   global contact reaction. Squadrons move *with intent* derived from their role in the plan.

**Premise (new, explicit):** battles are consensual. A fleet that flat-out refuses engagement
resolves that refusal at a wider game layer (strategic/pre-battle — out of skirmish scope);
by the time the simulation starts, both fleets have accepted battle. Doctrines may *delay,
stretch, and frustrate* an engagement (R7), but never decline it.

**Dependency status (updated 2026-07-04):** battleplans mechanically depend on Phase 3's
impact model — Encircle and Flank pay off through **rear/flank arcs against directional
armour**, and "punishing static play" requires damage that makes geometry consequential.
Phase 3's implementation is **merged to `main`** (all 11 units; numeric-feel playtest passed
pre-merge), so the mechanical dependency is satisfied. The formal §9 checkpoint note ("do
deaths tell stories?") is not yet recorded — write it before this phase opens, since its
verdict is this phase's foundation. This phase sequences **after that, before the current
Phase 4** (sectional design), which is bumped to Phase 5 on adoption (see fold-back). The
spinal-weapons/combat-AI plan (`docs/plans/2026-07-03-001`) is queued ahead of it and
changes weapon arcs + combat AI — land it first.

**Instrumentation:** the phase checkpoint gains a quantitative gate via the headless
simulation harness (`docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md`): the
plan-vs-plan matchup matrix and the agency delta are measured, not vibes-read.

## The Command Stack (core structural decision)

Battleplans add two layers to the existing stack. Authority flows down, information flows up,
and **no layer reaches down two levels**:

| Layer | Owns | Decision cadence | Exists today? |
|---|---|---|---|
| L4 Admiral (player / AI) | plan choice, phase timing, overrides | 20–40 s | player yes; AI = RandomAdmiral |
| L3 **Battleplan** (new) | element roster, plan phases, macro-event triggers | 10–30 s | no |
| L2 **Element** (new) | lane/station, movement directive, engagement policy, risk posture | 10–30 s | no |
| L1 Squadron | standing order execution, cohesion, posture | 1–5 s | Phase 2 |
| L0 Ship | piloting, targeting, facing, self-preservation | per-frame | Phase 1–2 |

Three principles keep the layers from fighting each other (this answers "how do battleplan
orders balance against squadron/ship behaviour"):

- **P1. Plans speak the existing vocabulary.** An element commands its squadrons *only*
  through the Phase 2 surface: standing orders (Ready/Hold/Assault/Attack-Flank/Withdraw),
  movement anchors, and engagement posture. A battleplan is, precisely, *an admiral that
  issues Phase 2 orders by doctrine*. Nothing shipped in Phase 2 is bypassed or rewritten.
- **P2. Upper layers parameterize reflexes; they never suppress them.** An element's **risk
  posture** scales lower-layer thresholds (self-preservation damage threshold, cohesion
  radius, engagement-range band) rather than disabling behaviours. An Assault van still
  self-preserves — at a higher pain threshold.
- **P3. Information flows up as discrete macro events**, not continuous state: *contact*,
  *element engaged*, *lane empty*, *horn intercepted*, *casualty threshold*, *plan phase
  advanced*. The cadence separation in the table is load-bearing: it prevents thrash and
  preserves §5's layered-AI symmetry (the player *is* L4 for their side).

Player override is L4 and beats everything: **detach** a squadron (manual Phase 2 control;
the plan flows around the gap) / **release** it back. Detached state is explicit in the UI.

**Implemented ahead of this phase (2026-07-08) — the under-fire seam.** The first concrete piece
of blocker #3 + P2 + P3 now exists on `main`'s squadron/ship layer, built as a foundation the
admiral/battleplan layer latches onto rather than as battleplan scope:

- **L1 signal.** `Squadron.underFire: UnderFire` (None / Taking with a mean threat bearing +
  shooter side), derived from rounds actually arriving at member ships
  (`Ship.markIncomingFire`/`drainIncomingFire`), aggregated per tick and decayed over
  `UNDER_FIRE_WINDOW_MS`. It is *orthogonal to lock-on*: a squadron can read Taking while still
  `Unengaged`, which is exactly the case that used to go unseen — being hit from **beyond own
  weapon range** (`findContactSquadron` only ever saw in-range threats).
- **L0/L1 reflex.** A `Ready` squadron under fire advances to contact instead of halting
  (`movementTargetFor`) — the P2 model in miniature: it is the *default no-intent reaction*, and
  any explicit order overrides it (AttackFlank to swing wide off the ship engaging you; Hold/Withdraw
  to preserve a screen out of a heavy's reach). `Hold` stays a hard halt, so "hold regardless" is
  still expressible. When the admiral layer arrives it parameterizes this reflex (P2), it does not
  replace it.
- **P3 macro event.** `UnderFireChanged` rides the `BattleEvents` bus on the taking↔clear flip
  (once per transition, not per frame) — the discrete "element coming under fire / flank being
  engaged" signal the future AI admiral consumes to re-task around pressure. Already recorded by the
  headless harness (`underFire` JSONL line + `underFireTransitions` summary metric, schema v3) so a
  sweep can correlate fire pressure with outcomes.

Deferred for the admiral layer to build on top: fire *intensity* (hit rate, to tell a graze from a
heavy hammering) and shooter-*class* identification (to pick "flank wider vs pull the screen back"
per the ship engaging) — the bearing + side are the v1 seed for that reasoning.

## Requirements

**Battleplan model**

- R1. A **battleplan** defines: a set of 2–4 **elements** (named roles, e.g. Van / Main Body /
  Left Horn), a default squadron→element assignment policy (by class/speed suitability),
  per-element directives (R3), and a **plan state machine** — phases (nominally *Approach →
  Commit → Exploit | Recover*) with transition triggers (range thresholds, macro events,
  casualty thresholds, timers, and explicit admiral command).
- R2. An **element** owns: a **lane/station** (position computed from the inter-fleet
  axis/geometry — directly reusing the Phase 2 fleet-relative machinery), a **movement
  directive** (a function of enemy fleet geometry: advance-on-centre, orbit-to-rear-arc,
  hold-at-range, refuse), an **engagement policy** (when its squadrons release to Engaged:
  at-range / on-contact / on-trigger / never), and a **risk posture** (P2 parameter pack).
- R3. Elements react to **macro events** per plan-authored rules — e.g. *"no enemy element in
  my lane → per plan: continue to envelop / hold until an adjacent lane engages / merge into
  the adjacent lane."* This is where the user-visible intent of "lanes" lives.
- R4. Battleplans are **data-authored** (serialized definitions, not hardcoded behaviour
  trees), so the harness can sweep them and later phases (factions) can add doctrine variants
  without code.

**The plan roster v1 (five plans)**

- R5. **Battle Line** — concentrated, measured: single formed front advances at the speed of
  the slowest ship toward the enemy centre; squadrons release to Engaged only at effective
  range; maximum mutual support (screen element ahead, main body behind).
- R6. **Assault** — concentrated, tempo: fast van engages first to disrupt and soften; heavy
  hammer element follows to punch through the centre; intended end-state sandwiches the enemy
  between surviving van and arriving hammer.
- R7. **Skirmish** — defensive, dispersed, on the clock: the fleet fights at **maximum
  range** and draws the enemy in, whittling charging formations as they close; elements
  **disperse into small mutually-supporting groups** that deny the enemy a solid battle while
  keeping local fire support; the doctrine's goal is to **stretch the fight and minimise
  received damage**, winning the adjudication when the battle clock (R20) expires. Its
  designed weakness: dispersal has no mass to repel **fast flanking formations**, which run
  the small groups down piecemeal. Mechanically this is the plan that promotes the **Far**
  engagement-range band (noted as a future axis value in the Phase 2 posture model) from
  future to real — a sanctioned axis extension, not a new behaviour; dispersal itself is
  expressed at L2 (more elements, wider lanes), not as new squadron behaviour. *This plan is
  why passivity stops being degenerate: damage-minimising standoff play becomes a doctrine
  with explicit counters — while flat refusal stays out of scope per the consensual-battle
  premise.*
- R8. **Encircle** — distributed geometry: light horn elements loop to the enemy rear arc
  while the compact centre pins, counter-rotating to keep its face toward the enemy.
- R9. **Flank (Pincer)** — two even, self-sufficient elements advance on both enemy flanks,
  refusing the centre; if the enemy commits to one side, the other takes their rear.

**Matchup structure (hypothesized — the harness validates)**

- R10. Intended edges form a closed 2-win/2-loss pentagram; every edge has a mechanical
  narrative, and **edges are soft** (target ≈ 60–65 % win rate between equal fleets) so that
  composition asymmetry and admiral intervention can overturn them:

  | | beats | because |
  |---|---|---|
  | **Line** | Assault, Flank | formed mutual-support fire blunts the punch; concentrated mass defeats pincer arms in detail as they arrive separated |
  | **Assault** | Encircle, Flank | the thinned centre / a lone flank element is defeated in detail by the concentrated punch |
  | **Encircle** | Line, Skirmish | slow compact formations can't refuse their rear; fast horns run down dispersed small groups piecemeal |
  | **Flank** | Skirmish, Encircle | two self-sufficient sweeps herd and corner dispersed groups; each even element outmasses a horn and the thinned pinning centre |
  | **Skirmish** | Assault, Line | the charge is kited and whittled, the punch lands on dispersing groups; the slow wall can never force engagement and loses on the clock |

- R11. **Asymmetry exploitation:** plan effectiveness must interact with fleet composition
  (fast fleet → Encircle/Flank affinity; heavy fleet → Line/Assault; long-ranged or
  outgunned-but-faster → Skirmish). The harness composition × plan sweep quantifies this; if
  composition never overturns an edge, the asymmetry pillar of the design has failed. These
  affinities are also the seam where `docs/factions.md` §3's doctrine axes attach (line of
  battle → Line; combined arms → Assault/Flank; the raid → Encircle/Skirmish) — reconcile at
  planning.

**Legibility (the tells — this is a first-class requirement, not polish)**

- R12. Each plan must be **readable from the radar picture within its counter-window**:
  distinguishable formation silhouette + motion signature. Working tells — Line: single broad
  front, uniform slow closure; Assault: deep column, van closing at ~2× fleet speed;
  Encircle: widening horns + counter-rotating centre (crescent); Flank: two separating
  groups, empty centre; Skirmish: many small dispersed clusters holding maximum range,
  neutral-to-negative closure. Timescale anchor: tells
  readable within **~30–45 s of formation resolving**, leaving ≥1 repositioning window
  (30–60 s) to respond.
- R13. **Intel assessment as a UI element and as code symmetry.** A geometry classifier
  (cluster count, spread, closure rate, bearing drift) drives a CIC-style callout — *"ENEMY
  POSTURE: ENVELOPMENT (est.)"* — whose confidence firms over time. The **same classifier** is
  what a future adaptive AI admiral reads: one classifier, two consumers, mirroring "one
  command surface, two admirals." Assessment latency is the counter-window tuning knob (and a
  difficulty knob later).
- R14. **Own-plan legibility:** lanes rendered as corridors/arrows in the radar language,
  element brackets with role labels, plan-phase state announced ("MAIN BODY COMMITTING").
  Extends Phase 2's intent-line symbology.

**Player interaction (the agency verbs)**

- R15. Pre-battle: choose battleplan; review/adjust squadron→element assignment. (This is the
  natural seam where the Skirmish Setup surface grows; it also becomes the hook where Pillar 1
  loadout choices meet doctrine.)
- R16. In battle, the plan executes by default. The player's verbs, in expected order of use:
  **advance/delay a plan-phase transition** (commitment timing — this *is* the preserved C1
  agency line), **detach/release** a squadron (R-stack above), and **re-plan** (switch
  battleplan mid-battle). Re-plan's cost is **physical**: elements must actually re-form —
  geometry is the commitment cost, no abstract lockout meter.
- R17. Decision cadence contract unchanged (8–15 decisions / 5 min), but decisions now cluster
  on *reads*: "enemy is encircling → advance the commit early / detach the reserve to
  intercept the near horn."

**The enemy admiral v1**

- R18. The opponent is a **plan-executing admiral**: picks a plan (weighted by its fleet
  composition, R11 affinities), executes its triggers faithfully, and does **not** adapt
  mid-battle. Static-plan v1 is deliberate: it is a massive legibility upgrade over
  RandomAdmiral, and a readable opponent is what the agency test needs. The **adaptive**
  admiral (re-plans off its own R13 intel assessment) remains the future "AI admiral" phase —
  battleplans give that future phase its vocabulary.

**Validation instrumentation**

- R19. Phase checkpoint gains quantitative gates from the harness alongside the subjective
  agency read: (a) the 5×5 plan matrix reproduces the R10 edge structure within tolerance;
  (b) **agency delta** — a scripted adapting admiral (and the player) beats static-plan
  execution by a measurable margin; (c) tell-legibility probe — a human shown the first 60 s
  identifies the enemy plan with high accuracy (target ≈ 80 %).

**Battle resolution (new structural requirement)**

- R20. **The battle clock.** Battles gain a **hard time cap** (working figure: ~1.5× the
  5-minute experiential target, i.e. ~7–8 min; tune with the harness). At the cap, the battle
  is **adjudicated on points** — a damage/tonnage differential (exact formula at planning) —
  rather than declared a draw. This does three jobs: it kills endless stalemates (the Phase 1
  heavy-vs-heavy finding) structurally; it makes Skirmish's "minimise received damage"
  strategy a *real victory path* rather than a non-result; and it puts every doctrine on a
  clock — a Line that cannot force engagement before the cap *loses* to the fleet that
  out-whittled it. The harness measures cap-hit frequency per matchup; a matchup that
  routinely times out is a tuning signal, not a rules problem.

## Success Criteria

- The battle reads as **two doctrines colliding**, not two clumps converging: an observer can
  name both plans from the radar picture inside the counter-window.
- **The agency read, now falsifiable:** the player can point to the *read* ("I saw the horns
  split") and the *intervention* ("I detached the reserve / advanced the commit") that won the
  battle — and the harness shows intervention beats non-intervention (R19b).
- Passive play is no longer degenerate: an unattended plan loses to an attended one, and
  Skirmish-as-doctrine has real counters and a real (clock-adjudicated) win condition.
- Phase 2's command surface is untouched underneath — detaching a squadron drops the player
  into exactly the game that shipped in Phase 2.

## Scope Boundaries

- **Adaptive enemy admiral is out** (R18) — static-plan execution only; adaptation is the
  future AI-admiral phase.
- **No new squadron/ship behaviours** beyond P2 parameterization — if a plan seems to need a
  new L0/L1 behaviour, that is a design smell to challenge first.
- **No plan-authoring UI** — plans are dev-authored data (R4); five plans total.
- **Named formation shapes within squadrons remain deferred** (Phase 2 decision stands);
  elements arrange *squadrons*, not ships.
- **Faction doctrine flavour is out** — but R4's data-authored plans are the seam where
  `docs/factions.md` §3's doctrine axes later attach (affinity mapping sketched in R11).
- **Terrain stays parked** — lanes are geometry relative to the inter-fleet axis, not map
  features.

## Key Decisions (proposed)

- **Agency thesis reframed measurably** (Problem Frame): default execution is the baseline;
  agency = intervention delta. This subsumes rather than replaces C1 — commitment timing
  survives as the plan-phase verb (R16).
- **Plans compile to the Phase 2 vocabulary (P1)** — the doctrine layer is additive; no
  rewrite of shipped command work.
- **Parameterize, never suppress (P2)** — resolves the battleplan-vs-ship-autonomy tension
  by construction.
- **Five plans, soft edges, pentagram structure (R10)** — small enough to author and balance,
  rich enough that reading matters; hard counters rejected (blind pick at t=0 must not decide
  the battle).
- **Battles are consensual; Skirmish replaces Refuse** — flat refusal of engagement is a
  strategic-layer decision, out of skirmish scope. The defensive doctrine in the roster is
  Skirmish (kite, disperse, whittle, win the clock), and the **battle clock + points
  adjudication (R20)** is what makes it — and the passivity fix generally — resolvable inside
  a battle simulation.
- **Static-plan enemy first (R18)** — legibility before intelligence.
- **Physical re-form as the only re-plan cost (R16)** — no abstract meters.

## Dependencies / Assumptions

- **Phase 3 impact model**: **merged to `main`** (directional armour, AP/HE split,
  two-texture loss; numeric-feel playtest passed pre-merge). Outstanding: the formal §9
  checkpoint note and plan-status closure. Without directional armour and geometry-punishing
  damage, Encircle/Flank/Assault have no mechanical teeth — that dependency is now met.
- **Headless harness available** (companion plan doc) for R19 gates.
- Phase 2 squadron/order/posture surface as shipped on `main` (verified: standing orders ×
  combat state × two-axis posture, fleet-geometry-derived targets). R7 additionally promotes
  the posture model's reserved **Far** range-band value.
- Assumes the inter-fleet axis/geometry computation from the fleet-relative command model can
  serve as the lane coordinate system (verify at planning).
- `docs/fleet_design.md` and `docs/factions.md` are now on `main` (2026-07-03): plan
  affinities (R11) and the faction-doctrine seam (R4) reconcile against the keel/ship/weapon
  catalog and §3 doctrine axes at planning. The queued spinal-weapons/combat-AI plan
  (`docs/plans/2026-07-03-001`) changes weapon arcs/AI and should land first.
- **R20 (battle clock) is a battle-resolution change with reach beyond this phase** — it
  alters the win condition for every mode and interacts with the ~5-min anchor; it may be
  worth pulling forward into Phase 3's tuning if stalemates block that checkpoint.

## Outstanding Questions

### Resolve Before Planning

- **D1. Battle-clock parameters (R20).** Cap length (working: ~1.5× the 5-min target) and
  the points-adjudication formula (damage differential? surviving tonnage? weight recent
  damage?). Also whether a narrow differential band still counts as a draw. The former
  "double-refuse stalemate" question is resolved by construction: Skirmish vs Skirmish goes
  to points at the cap.
- **D2. Posture ownership.** Does engagement posture (orbit/chase × range) become plan/element-
  owned under P1, or stay a player-adjustable per-squadron knob alongside plan control? (Leans:
  element sets defaults, player adjustment = a lightweight override that doesn't detach.)
  **Direction set 2026-07-06** (spinal-plan U5 discussion): the precedence chain is
  *manual admiral order > battleplan/element directive > authored ship self-knowledge*.
  The bottom of the chain lands in `docs/plans/2026-07-03-001` U5 — `Committed.posture`
  becomes optional; unspecified falls back to the ship's authored default (weapon
  ranges/facings). Manual commands trend toward rare critical-moment interventions, not
  ongoing management. Remaining D2 work here: the element-directive middle layer.
- **D3. Element vocabulary.** "Element" vs "flotilla" vs "division" — pick the diegetic term
  once; it will be all over the UI and the docs.
- **D4. Command-verb roster for the battleplan era (added 2026-07-06).** With the plan as
  the base instruction, manual verbs should carry more value *inside* plan structures — and
  may be **limited by the chosen battleplan**. Candidates from the spinal-plan discussion:
  call flanking elements in early against the fleet centre; abort a push and pull back to
  max range; shift a squadron to a neighbouring lane to reinforce or redeploy. Reconcile
  with R16's verb list (advance/delay, detach/release, re-plan) at planning — some of these
  may be plan-phase triggers (R1) rather than free verbs.

### Deferred to Planning

- [R1–R4][Technical] Battleplan/element data schema; where it attaches relative to
  `Scenario`/squadron grouping; runtime plan-interpreter placement in the layered-AI code.
- [R12–R13][Technical] The geometry classifier's features and its shared seam (UI callout +
  future AI admiral consumer).
- [R16][Design] Exact UI for plan-phase advance/delay, detach/release chips, and re-plan —
  in the radar symbology language, touch-feasible per M1.
- [R18][Design] Plan-selection weighting by composition; per-plan trigger tuning for the
  v1 admiral.
- [R19][Technical] Harness scenario definitions for the 5×5 matrix and the scripted adapting
  admiral used for the agency-delta gate.
- [Phase 2 carry-over] Is focus-fire (deferred from Phase 2) now an element engagement-policy
  rather than a player verb?

## Next Steps

1. Discuss/adopt this direction; resolve D1–D3.
2. On adoption, apply the design-doc fold-back below.
3. `/ce:plan` once the Phase 3 checkpoint closes (implementation already merged) and the
   harness plan is underway; sequence relative to the queued spinal-weapons/combat-AI plan.

**Design-doc fold-back (on adoption, per `game_design.md` §10 — NOT yet applied):**
- §9: insert **Phase 4 — The clash of doctrines (battleplans)** after Phase 3; renumber
  sectional design to Phase 5; update the "Future — the AI admiral" note (v1 static-plan
  admiral ships here; the future phase becomes the *adaptive* admiral, reading R13 intel).
- §8: add the **D-group** open questions above under a new "Doctrine & battleplans" heading.
- §5: note that the fleet-level orchestrator promised there ("the player *is* the fleet-level
  layer") acquires a concrete default implementation — the battleplan — for *both* admirals.
- §9 Phase 2 outcome note: point the agency re-test at the new phase explicitly.
- Record the **consensual-battle premise** and the **battle clock + points adjudication
  (R20)** as battle-structure decisions (§1 scope note / §6 timescale anchors — the cap is a
  new anchor row).
