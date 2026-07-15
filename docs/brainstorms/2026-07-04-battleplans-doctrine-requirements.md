---
date: 2026-07-04
updated: 2026-07-12
topic: battleplans-doctrine
status: draft — D1–D4 resolved + validation strategy set + 6-persona document review folded in (2026-07-12 session); ready for /ce:plan once the §9 Phase-3 checkpoint note is written. Not yet adopted into game_design.md §9.
---

# The Clash of Doctrines — Battleplans (proposed new phase)

## Problem Frame

Phase 2 closed **INCONCLUSIVE on agency**
(`docs/playtest-notes/2026-06-17-command-phase2-checkpoint.md`): the command layer is sound,
but **passive play (stationary focus-fire) is a viable winning strategy**, so issuing orders is
not demonstrably *being the reason you win*. The checkpoint deferred the sufficiency re-test
until the fleet has tools to punish static play.

**Agency re-test (2026-07-12, `docs/playtest-notes/2026-07-12-agency-retest-post-spinal.md`) —
the re-test the Phase-2 checkpoint asked for, now run.** On the mirror 9v9 sweep the spinal plan
*did* punish passivity (passive-player win 16% → **7%**; agency delta of crude orders over none
rose to **+48 pts**). But the later under-fire Ready-auto-close reflex raised the passive floor
back to **28%** and collapsed the crude-order delta to **+15**; the scripted geometry probe (26%)
now sits *below* passive. Two conclusions frame this phase:

1. **Crude orders can't carry agency.** Random/scripted order-spamming cannot beat a competent
   passive fleet at small symmetric scale — so the agency value *has* to come from doctrine-level
   reads and timed intervention, not from issuing more orders. This is exactly the reframe below.
2. **Agency is hypothesised to be scale-dependent (Jez, accepted).** At small symmetric scale the
   gap between an attack order and a defensive-engage reflex is inherently small — both sides brawl.
   The payoff should come from **asymmetric concentration at scale**: an active admiral masses on
   part of a locally-reacting passive fleet and **destroys it in detail**, a lever the per-squadron
   reflex cannot replicate. The mirror-9v9 +15 is the *floor* of that curve; this phase must show
   the curve *rise* with scale (see R19).

This brainstorm proposes the vehicle for that re-test: **battleplans** — a doctrine layer above
squadron command. The fleet executes a chosen battleplan by default; the player (or AI admiral)
intervenes to exploit what the plan cannot see. This *reframes the agency thesis*:

> Phase 2 tested "issuing orders = winning" and couldn't prove it. Battleplans test
> **"reading the enemy's doctrine, and intervening at the right moment, = winning."**
> Default execution is not a passivity risk — it is the baseline that makes intervention
> *measurable*: agency = the win-rate delta of an adapting admiral over a plan that never
> deviates, **measured as a curve across engagement scale**.

One design, three Phase 2 blockers addressed:

1. **Agency re-test** — passivity becomes a measurable baseline, and *Skirmish* (R7) turns
   damage-minimising standoff play into a designed doctrine with counters — adjudicable under
   the battle clock (R20) — rather than a degenerate default.
2. **Enemy admiral competence** — the RandomAdmiral placeholder becomes a plan-executing
   admiral for free: pick a plan, execute its triggers. Legible pressure without full
   adaptive intelligence (which remains the future "AI admiral" phase).
3. **Ship-AI movement intent** — the Phase 2 finding "whole-fleet aggro on first contact"
   becomes structurally impossible: engagement release is a division-level policy, not a
   global contact reaction. Squadrons move *with intent* derived from their role in the plan.

**Premise (new, explicit):** battles are consensual. A fleet that flat-out refuses engagement
resolves that refusal at a wider game layer (strategic/pre-battle — out of skirmish scope);
by the time the simulation starts, both fleets have accepted battle. Doctrines may *delay,
stretch, and frustrate* an engagement (R7), but never decline it. (R20's proportional-attrition
adjudication makes **hit-and-run** — engage, kill high value, withdraw to bank a points lead — a
*sanctioned* win path within a consensual battle, distinct from flat refusal.)

**Dependency status (updated 2026-07-12):** battleplans mechanically depend on Phase 3's
impact model — Encircle and Flank pay off through **rear/flank arcs against directional
armour**, and "punishing static play" requires damage that makes geometry consequential.
Phase 3 is **merged to `main`** (all 11 units; numeric-feel playtest passed pre-merge). The
spinal-weapons/combat-AI plan (`docs/plans/2026-07-03-001`) that was queued ahead of this phase
is now **also merged** (`446b11c`, all U1–U7), as is the under-fire signal + Ready-auto-close
reflex (`b29455a`, 2026-07-08). So every mechanical dependency is satisfied. The one remaining
gate before planning is the formal §9 checkpoint note ("do deaths tell stories?") — write it
first, since its verdict is this phase's foundation. This phase sequences after that, before the
current Phase 4 (sectional design), which is bumped to Phase 5 on adoption (see fold-back).

**Instrumentation:** the phase checkpoint gains a quantitative gate via the headless
simulation harness (`docs/plans/2026-07-04-001-feat-headless-sim-harness-plan.md`): the
plan-vs-plan matchup matrix and the agency-delta *curve* are measured, not vibes-read (R19).

## The Command Stack (core structural decision)

Battleplans add two layers to the existing stack. Authority flows down, information flows up,
and **no layer reaches down two levels**:

| Layer | Owns | Decision cadence | Exists today? |
|---|---|---|---|
| L4 Admiral (player / AI) | plan choice, phase timing, overrides | 20–40 s | player yes; AI = RandomAdmiral |
| L3 **Battleplan** (new) | division roster, plan phases, macro-event triggers | 10–30 s | no |
| L2 **Division** (new) | role → lane/station, movement directive, engagement policy, risk posture | 10–30 s | no |
| L1 Squadron | standing order execution, cohesion, posture | 1–5 s | Phase 2 |
| L0 Ship | piloting, targeting, facing, self-preservation | per-frame | Phase 1–2 |

**"Division" is the settled diegetic term** (D3) for the L2 grouping — naval-authentic for a
sub-group of a fleet that contains squadrons.

Three principles keep the layers from fighting each other (this answers "how do battleplan
orders balance against squadron/ship behaviour"):

- **P1. Plans speak the existing vocabulary.** A division commands its squadrons *only*
  through the Phase 2 surface: standing orders (Ready/Hold/Assault/Attack-Flank/Withdraw),
  movement anchors, and engagement posture. A battleplan is, precisely, *an admiral that
  issues Phase 2 orders by doctrine*. Nothing shipped in Phase 2 is bypassed or rewritten.
- **P2. Upper layers parameterize reflexes; they never suppress them.** A division's **risk
  posture** scales lower-layer thresholds (self-preservation damage threshold, cohesion
  radius, engagement-range band) rather than disabling behaviours. An Assault van still
  self-preserves — at a higher pain threshold.
- **P3. Information flows up as discrete macro events**, not continuous state: *contact*,
  *division engaged*, *lane empty*, *horn intercepted*, *casualty threshold*, *plan phase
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
  (once per transition, not per frame) — the discrete "division coming under fire / flank being
  engaged" signal the future AI admiral consumes to re-task around pressure. Already recorded by the
  headless harness (`underFire` JSONL line + `underFireTransitions` summary metric, schema v3) so a
  sweep can correlate fire pressure with outcomes.

**Reflex-strength note (parked, do NOT tune this phase).** The 2026-07-12 re-test showed this
reflex is *so* effective it single-handedly raised the passive-fleet win rate 7% → 28% on the
mirror 9v9 — it is the dominant reason crude orders no longer beat passive. That makes it a
latent **tuning knob** (e.g. reposition-only vs full close; posture-gated) available to re-open
the agency gap if the R19 curve reads thin. This phase treats it as fixed and measures around it;
reflex tuning is explicitly out of scope for now.

Deferred for the admiral layer to build on top: fire *intensity* (hit rate, to tell a graze from a
heavy hammering) and shooter-*class* identification (to pick "flank wider vs pull the screen back"
per the ship engaging) — the bearing + side are the v1 seed for that reasoning.

## Requirements

**Battleplan model**

- R1. A **battleplan** defines: a set of 2–4 **divisions** (each assigned a **role**, R2b), a
  default squadron→division assignment policy (by class/speed suitability), per-division directives
  (via role, R2), and a **plan state machine** — phases (nominally *Approach → Commit →
  Exploit | Recover*) with transition triggers (range thresholds, macro events, casualty
  thresholds, timers, and explicit admiral command).
- R2. A **division** owns: a **lane/station** (position computed from the inter-fleet
  axis/geometry — directly reusing the Phase 2 fleet-relative machinery), a **movement
  directive** (a function of enemy fleet geometry: advance-on-centre, orbit-to-rear-arc,
  hold-at-range, refuse), an **engagement policy** (when its squadrons release to Engaged:
  at-range / on-contact / on-trigger / never), and a **risk posture** (P2 parameter pack).
- R2b. **Role-based bundle (D2 resolved).** A division does not author those knobs individually;
  it is assigned a **role** from a reusable **role library** (e.g. Van / Screen / Main Body /
  Hammer / Horn), and the role *bundles* movement directive + engagement policy + risk posture +
  default squadron posture. The role resolves down to concrete Phase-2 orders (P1). This is the
  authoring abstraction (plan authors pick roles, not micro-knobs), the legibility seam (a "Van"
  reads like a van, R12), and the seam where faction doctrine flavour later attaches (R11). Posture
  precedence per the settled chain: *manual order > role default (this middle layer) > authored
  ship default* (bottom landed in spinal-plan U5 — `Committed.posture` optional).
- R3. Divisions react to **macro events** per plan-authored rules — e.g. *"no enemy division in
  my lane → per plan: continue to envelop / hold until an adjacent lane engages / merge into
  the adjacent lane."* This is where the user-visible intent of "lanes" lives.
- R4. Battleplans are **data-authored** (serialized definitions, not hardcoded behaviour
  trees), so the harness can sweep them and later phases (factions) can add doctrine variants
  without code. A plan = role-assigned divisions + assignment policy + phase state machine.

**The plan roster v1 (five plans)**

- R5. **Battle Line** — concentrated, measured: single formed front advances at the speed of
  the slowest ship toward the enemy centre; squadrons release to Engaged only at effective
  range; maximum mutual support (screen division ahead, main body behind).
- R6. **Assault** — concentrated, tempo: fast van engages first to disrupt and soften; heavy
  hammer division follows to punch through the centre; intended end-state sandwiches the enemy
  between surviving van and arriving hammer.
- R7. **Skirmish** — defensive, dispersed, on the clock: the fleet fights at **maximum
  range** and draws the enemy in, whittling charging formations as they close; divisions
  **disperse into small mutually-supporting groups** that deny the enemy a solid battle while
  keeping local fire support; the doctrine's goal is to **stretch the fight and minimise
  received damage**, winning the adjudication when the battle clock (R20) expires. Its
  designed weakness: dispersal has no mass to repel **fast flanking formations**, which run
  the small groups down piecemeal. Mechanically this plan needs a **Far** engagement-range band
  (kite at maximum range, neutral-to-negative closure). **Correction (review — feasibility, verified
  against code):** this is *not* a reserved placeholder being switched on — `EngagementRange` in
  `features/game/impl/.../squadron/Posture.kt` has only `{Effective, Close}`, consumed as an
  exhaustive binary toggle in `SquadronCommandManager` and two-branch `when`s in `AttackRunBehaviour`
  / `BasicAI` / `ShipSpec`. So Far is a **genuinely new L0/L1 engagement behaviour** threaded through
  every range-consuming site, in tension with the "No new squadron/ship behaviours" scope boundary.
  Resolve deliberately at planning: Far is the *one sanctioned new behaviour* this phase adds (enum +
  toggle + range→fraction `when`s are its edit surface), not a free axis flip. Dispersal itself is
  still expressed at L2 (more divisions, wider lanes), not as new squadron behaviour. *This plan is
  why passivity stops being degenerate: damage-minimising standoff play becomes a doctrine
  with explicit counters — while flat refusal stays out of scope per the consensual-battle
  premise.*
- R8. **Encircle** — distributed geometry: light horn divisions loop to the enemy rear arc
  while the compact centre pins, counter-rotating to keep its face toward the enemy.
- R9. **Flank (Pincer)** — two even, self-sufficient divisions advance on both enemy flanks,
  refusing the centre; if the enemy commits to one side, the other takes their rear.

**Matchup structure (hypothesized — the harness validates)**

- R10. Intended edges form a closed 2-win/2-loss pentagram; every edge has a mechanical
  narrative, and **edges are soft** (target ≈ 60–65 % win rate between equal fleets) so that
  composition asymmetry and admiral intervention can overturn them:

  | | beats | because |
  |---|---|---|
  | **Line** | Assault, Flank | formed mutual-support fire blunts the punch; concentrated mass defeats pincer arms in detail as they arrive separated |
  | **Assault** | Encircle, Flank | the thinned centre / a lone flank division is defeated in detail by the concentrated punch |
  | **Encircle** | Line, Skirmish | slow compact formations can't refuse their rear; fast horns run down dispersed small groups piecemeal |
  | **Flank** | Skirmish, Encircle | two self-sufficient sweeps herd and corner dispersed groups; each even division outmasses a horn and the thinned pinning centre |
  | **Skirmish** | Assault, Line | the charge is kited and whittled, the punch lands on dispersing groups; the slow wall can never force engagement and loses on the clock |

- R11. **Asymmetry exploitation (now the load-bearing pillar — 2026-07-12 re-test).** The
  re-test showed agency at small symmetric scale is thin by construction; the phase's value
  rests on plan effectiveness interacting with composition and geometry so an active admiral can
  **concentrate and defeat in detail**. Affinities: fast fleet → Encircle/Flank; heavy fleet →
  Line/Assault; long-ranged or outgunned-but-faster → Skirmish. The harness composition × plan
  sweep quantifies this; if composition never overturns an edge, the asymmetry pillar has failed.
  These affinities are also the seam where `docs/factions.md` §3's doctrine axes attach (line of
  battle → Line; combined arms → Assault/Flank; the raid → Encircle/Skirmish) — reconcile at
  planning. R20's proportional-attrition scoring is what lets an *inferior* composition win by
  trading up (kill high value, withdraw).

**Legibility (the tells — this is a first-class requirement, not polish)**

- R12. Each plan must be **readable from the radar picture within its counter-window**:
  distinguishable formation silhouette + motion signature. Working tells — Line: single broad
  front, uniform slow closure; Assault: deep column, van closing at ~2× fleet speed;
  Encircle: widening horns + counter-rotating centre (crescent); Flank: two separating
  groups, empty centre; Skirmish: many small dispersed clusters holding maximum range,
  neutral-to-negative closure. Timescale anchor: tells
  readable within **~30–45 s of formation resolving**, leaving ≥1 repositioning window
  (30–60 s) to respond.
- R13. **Intel assessment as a UI callout and as code symmetry.** A geometry classifier
  (cluster count, spread, closure rate, bearing drift) drives a CIC-style callout — *"ENEMY
  POSTURE: ENVELOPMENT (est.)"* — whose confidence firms over time. The **same classifier** is
  what a future adaptive AI admiral reads: one classifier, two consumers, mirroring "one
  command surface, two admirals." Assessment latency is the counter-window tuning knob (and a
  difficulty knob later).
- R14. **Own-plan legibility:** lanes rendered as corridors/arrows in the radar language,
  division brackets with role labels, plan-phase state announced ("MAIN BODY COMMITTING").
  Extends Phase 2's intent-line symbology. **Available-verb legibility (from D4):** because the
  manual verb set is plan-gated (R16), the UI must show *which* interventions the current plan
  affords right now — the player should never guess whether a verb exists.

**Player interaction (the agency verbs)**

- R15. Pre-battle: choose battleplan; review/adjust squadron→division assignment. (This is the
  natural seam where the Skirmish Setup surface grows; it also becomes the hook where Pillar 1
  loadout choices meet doctrine.)
- R16. **Plan-gated, plan-relative verbs (D4 resolved).** In battle the plan executes by
  default; the player's manual verbs are **framed by the squadron's division and the wider
  battleplan**, never by the squadron's individual circumstances alone — this is deliberate, to
  kill the degenerate "order-spam for a tactical edge" case (see R21). Structure:
  - **A small universal set**, available across plans but still expressed in division/plan
    context: a **retreat/disengage**, and **reassign a squadron to another division**.
  - **Plan-specific tempo verbs** exposed by the current plan's phase machine (R1): e.g.
    *advance/delay a plan-phase transition* (commitment timing — the preserved C1 agency line),
    *call the flanking divisions in early against the centre*, *abort the push / pull back to
    max range* (which is also the **hit-and-run withdrawal** verb, R20).
  - **Detach/release** a squadron to raw Phase-2 manual control remains the L4 escape hatch
    (Command Stack) — the one path that steps *outside* plan framing, and explicit in the UI.
  - Re-plan (switch battleplan mid-battle) is a verb whose cost is **physical**: divisions must
    actually re-form — geometry is the commitment cost, no abstract lockout meter.
- R17. Decision cadence contract unchanged (8–15 decisions / 5 min), but decisions now cluster
  on *reads*: "enemy is encircling → advance the commit early / detach the reserve to
  intercept the near horn." R21 enforces this contract mechanically.
- R21. **Anti-micromanagement command cadence (new, D4).** The player must not gain a tactical
  edge from command *rate*. Concretely: issuing a movement order to a squadron **locks further
  movement orders on that squadron for a few seconds** (duration → planning/harness tuning),
  so command is occasional and deliberate rather than constant micro. This closes the degenerate
  case (spamming move orders to keep ships changing heading and dodging incoming fire) and
  operationalizes R17's read-not-APM cadence. It applies to **manual** movement orders only —
  the automatic under-fire reflex is untouched (a squadron always auto-reacts to fire; the
  player just can't hand-drive it every frame).
  - **Measurement fairness (review — adversarial):** the R19 scripted agency admiral must operate
    under the **same** cooldown a human faces, and the achievable `plan-active − plan-static` delta
    must be shown to survive the throttle *before* the cooldown duration is locked — otherwise the
    certified delta is either measured on an unthrottled admiral (unachievable by a real player) or
    suppressed below the pass threshold by the throttle itself.
  - **UI feedback (review — design-lens):** the lockout needs a **visible per-squadron cooldown
    indicator** (e.g. a countdown ring on the marker), distinct from the under-fire-reflex state —
    otherwise an ignored order reads as an input bug ("my click didn't register") rather than a rule.

**The enemy admiral v1**

- R18. The opponent is a **plan-executing admiral**: picks a plan (weighted by its fleet
  composition, R11 affinities), executes its triggers faithfully, and does **not** adapt
  mid-battle. Static-plan v1 is deliberate: it is a massive legibility upgrade over
  RandomAdmiral, and a readable opponent is what the agency test needs. The **adaptive**
  admiral (re-plans off its own R13 intel assessment) remains the future "AI admiral" phase —
  battleplans give that future phase its vocabulary.
- R18b. **Tension to resolve: a *fully pre-battle-readable* static enemy may make in-battle
  intervention unnecessary (review — adversarial).** If the enemy's plan is legible at t=0, the
  optimal response is picking the counter-plan pre-battle (R15, the R10 edge) with *zero* mid-battle
  reads — precisely the agency (R17) the phase exists to prove. A static enemy is the worst case for
  showing in-battle intervention is load-bearing. Planning must choose one: (a) **withhold full plan
  legibility until after commit** (the enemy's plan resolves only as it executes, so adaptation is
  forced), or (b) **accept that v1 measures pre-battle doctrine-reading** and rename the thesis
  accordingly, deferring true *intervention* agency to the adaptive-admiral phase. This interacts
  directly with R19b(b)'s `plan-active − plan-static` control — if pre-battle plan-select already
  wins, that delta will read flat.

**Validation instrumentation**

- R19. **Phase checkpoint gates (validation strategy set 2026-07-12; methodology hardened
  2026-07-12 after document review).** Alongside the subjective agency read, the harness provides
  quantitative gates:
  - **(a) Scenario ladder — symmetric mirrors at 9v9 → 18v18 → 36v36.** Simplest to author
    (replicate the mirror), no composition confound. Tests whether room-to-maneuver alone lets an
    active admiral concentrate and defeat a locally-reacting passive fleet in detail.
  - **(b) Three control rungs on every sweep, not two — the agency metric must isolate
    *intervention*, not plan-quality (review fix).** The naïve `commanded − passive` delta
    conflates two effects: "a coherent plan beats standing still" and "in-battle intervention beats
    faithful plan execution." The doc's own agency definition is the *latter*. So each scenario runs
    **three** player policies:
    1. **passive** (standing focus-fire) — the balance-drift baseline / floor;
    2. **plan-static** (a battleplan executed faithfully, *zero* interventions) — the "plans beat
       passive" control;
    3. **plan-active** (the same plan + the scripted adapting admiral issuing interventions).
    - **`plan-static − passive`** answers "do coherent plans beat passivity?" (sanity control).
    - **`plan-active − plan-static` is the agency delta** — the number the phase actually stands on.
      A rising `commanded − passive` curve with a *flat* `plan-active − plan-static` curve means the
      win came from the plan, not the player, and the phase has **failed** its thesis even if the
      headline number looks good.
  - **(c) Agency delta as a curve, plotted across the three scale rungs** (`plan-active −
    plan-static`, per (b)). Hypothesis (R11): the delta **rises monotonically** with scale as
    concentration gets room to pay off.
  - **(c′) Pre-registered pass/fail — commit these numbers BEFORE running the sweep (review fix).**
    The 2026-07-12 re-test already reframed a 3× collapse (+48→+15) as "expected" *post-hoc*; a
    qualitative "clearly rising curve" gate can be re-narrated to pass anything. Pre-register:
    (i) a **minimum top-rung agency delta** (working target **≥ +25 pts** `plan-active − plan-static`
    at 36v36 — tune the number, but fix it in writing first); (ii) **required monotonicity** (each
    rung ≥ the previous within noise); (iii) an explicit **FAIL definition** that triggers the
    failure branch below. A result that clears (i)–(iii) is a pass; anything else is a fail, not a
    reinterpretation.
  - **(c″) Hold the clock length FIXED across the three agency rungs (review fix).** If the fleet
    clock scales with size (R20) *and* varies across the ladder, a rising delta can't be attributed
    to scale vs longer-clock — the two axes co-vary and the causal claim is unidentifiable. Run the
    agency curve at a single fixed cap (accept more timer-ends at 36v36 as a recorded caveat), or run
    two clock lengths per rung to separate the effects. Clock-scaling tuning is a *separate* R20
    question, not part of the agency measurement.
  - **(d) Passive stays a permanent control rung** (methodology decision, Jez) — beyond the agency
    isolation in (b), it is the constant baseline that flags unexpected balance drift as other
    systems change.
  - **(e) A player-facing (felt) agency signal, distinct from the harness delta (review fix).** The
    harness proves a *scripted* admiral out-scores faithful execution; it does not prove a *human*
    feels their reads decided the fight. Add a lightweight human gate at the checkpoint — e.g. a
    short post-battle self-report of which read/intervention the player believes won, or an A/B of
    attended vs doctrine-only autoplay — so "legible + sim-positive but not felt" is caught.
  - **(f) Plan-vs-plan pentagram at ONE representative rung (18v18)** — the 5×5 matrix reproduces
    the R10 edge structure within tolerance (soft edges ≈ 60–65%). Not swept across all scales, to
    control compute.
  - **(g) Tell-legibility probe run at ≥2 rungs — at minimum 9v9 AND 36v36 (review fix).** A human
    shown the first 60 s identifies the enemy plan with high accuracy (target ≈ 80 %, R12/R13).
    Running it only at small scale would miss silhouette collapse under 36v36 clutter — the exact
    scale the success criterion depends on.

- R19b. **Phase-level failure branch — what happens if the agency curve does NOT rise (review fix,
  fills the biggest gap).** The phase currently bets everything on an unproven rising curve with no
  Plan B, and its one named reserve lever (reflex tuning) is scoped out. Pre-commit the branch: if
  the pre-registered gate (c′) fails, in priority order — (1) **bring reflex-posture-gating in
  scope** as the sanctioned recovery lever (accept that agency then depends partly on a tuned
  reflex, and say so); if that still won't lift it, (2) **accept that in-battle agency is a small
  fixed edge** and re-rest the phase's value on its *other* delivered goods (enemy legibility,
  admiral competence, stalemate-free battles) — a real outcome, not a null result. Also flag the
  specific mechanism risk this branch guards against: **the passive fleet's own under-fire reflex
  re-concentrates it at every point of contact**, so "defeat in detail" may not survive at 36v36 —
  model this explicitly in the sweep rather than assuming it away.

**Battle resolution (new structural requirement)**

- R20. **The battle clock + proportional-attrition adjudication (D1 resolved).** Battles gain a
  **hard time cap** (working figure ~7–8 min ≈ 1.5× the 5-min experiential target; **length may
  scale with fleet size** — test for it, add scaling only if larger battles increasingly end on
  the timer). At the cap the battle is **adjudicated on points**, and the points metric is a
  **relative attrition ratio, not raw tonnage**: each side is scored on the *fraction of the
  enemy's starting tonnage it destroyed* versus the *fraction of its own it lost*. Consequences:
  - **Skirmish gets a real win path** — minimising received damage while whittling wins on points.
  - **Inferior forces can win by trading up** — an optimised light/strike fleet that destroys a
    high-value enemy ship (a large fraction of the enemy's starting tonnage) and then **withdraws**
    banks a proportional lead and wins on the clock. This is the sanctioned **hit-and-run** doctrine
    (ties R7 Skirmish + R16's abort/pull-back verb) and the mechanical basis for heavily asymmetric
    battleplans.
  - **Draw band retained** — a narrow margin around 50/50 is an explicit DRAW, not a forced winner.
  - **On the R19 symmetric ladder, proportional collapses to raw tonnage** (equal starting tonnage
    both sides), so this scoring adds asymmetric-doctrine richness *without* perturbing the clean
    symmetric agency-curve sweep. It only bites in asymmetric matchups.
  - It also kills endless stalemates structurally (the Phase 1 heavy-vs-heavy finding) and puts
    every doctrine on a clock: a Line that can't force engagement before the cap *loses* to the
    fleet that out-whittled it. The harness measures cap-hit frequency per matchup as a tuning signal.
  - **UI:** a **top-edge balance bar** (blue/red, starts 50/50, updates on each kill by proportional
    value) directly above a **battle-time progress bar** — the running adjudication state made legible.
    The bar must **shade the draw band** so the player can read at a glance whether the current score
    sits inside or outside a forced draw as the clock runs down.
  - **Degeneracy risk to design against (review — adversarial).** "Withdraw to bank a lead" +
    proportional scoring can make **kite-to-clock a dominant strategy** — and Skirmish-vs-Skirmish (or
    both-hit-and-run) on the *symmetric* sweep has no flanker counter present, so the equilibrium may
    be mutual kiting decided by tiny early exchanges: "two clumps NOT converging," the exact anti-goal,
    on the very sweep used to certify the phase. Analyse the Skirmish-vs-Skirmish and mutual-hit-and-run
    equilibria explicitly at planning, and design a **non-engagement penalty that does not depend on an
    enemy counter** (candidate: proportional score decays toward the aggressor past a range-hold
    threshold, or a shrinking arena / contact quota — see the consensual-premise note in Scope), so
    passivity can't return in a new costume.
  - **Scope/implementation reality (review — scope-guardian + feasibility).** R20 changes the win
    condition for **every mode**, not just this phase, and it is **not additive**: it rewrites
    `GameStateManager`'s elimination-based victory/`RESULT_SETTLE` path, and the per-side starting
    tonnage + fractional-attrition accumulator + draw band + timer must live in the **shared sim**
    (so the live game's balance bar and the harness `BattleOutcome` read the same adjudication), not
    in the harness alone. Treat R20 as its **own change behind an isolating rollout/rollback gate**
    (feature-flag or harness-scenarios-first) so a failed §9 checkpoint doesn't strand a
    win-condition rewrite across all modes. The "pull R20 forward if stalemates block the §9
    checkpoint" call (Dependencies) needs an explicit trigger + owner, not a standing maybe.

## Success Criteria

- The battle reads as **two doctrines colliding**, not two clumps converging: an observer can
  name both plans from the radar picture inside the counter-window.
- **The agency read, now falsifiable:** the player can point to the *read* ("I saw the horns
  split") and the *intervention* ("I detached the reserve / advanced the commit") that won the
  battle — and the harness shows the **intervention-over-faithful-execution** delta
  (`plan-active − plan-static`, R19b) **rising with scale** and clearing its pre-registered
  threshold (R19c′) at 36v36. (The intervention delta, *not* `commanded − passive` — beating
  passivity proves the plan is coherent, not that the player mattered.) A player-facing felt-agency
  signal (R19e) corroborates the sim number.
- Passive play is no longer degenerate: an unattended plan loses to an attended one at scale, and
  Skirmish-as-doctrine has real counters and a real (clock-adjudicated) win condition.
- Phase 2's command surface is untouched underneath — detaching a squadron drops the player
  into exactly the game that shipped in Phase 2.

## Scope Boundaries

- **Adaptive enemy admiral is out** (R18) — static-plan execution only; adaptation is the
  future AI-admiral phase.
- **Under-fire reflex tuning is out (the reflex itself stays — only its *tuning* is deferred)** —
  the reflex is treated as fixed and measured around; it is a knob held in reserve (Command Stack
  note), not touched this phase.
- **No new squadron/ship behaviours** beyond P2 parameterization — if a plan seems to need a
  new L0/L1 behaviour, that is a design smell to challenge first. **One sanctioned exception (review):**
  the Skirmish **Far** engagement-range band (R7) *is* a new L0/L1 behaviour, not a placeholder flip
  (`EngagementRange` currently `{Effective, Close}` only). It is admitted explicitly, and is the bar
  any *other* proposed new behaviour must clear.
- **R20 win-condition change is isolated behind its own gate (review)** — it is not folded into the
  battleplan feature as an inseparable part; it ships flag-gated / harness-first so a failed §9
  checkpoint doesn't strand a rewrite of every mode's win condition.
- **No plan-authoring UI** — plans are dev-authored data (R4); five plans total. **MVP-first option
  to weigh at planning (review — scope-guardian):** the agency thesis (R19b) only needs 1–2 plans vs
  the controls; the full 5-plan roster + R10 pentagram is a *second* hypothesis (matchup balance).
  Consider proving the agency curve with 2 plans (a concentrated plan + Skirmish) *first*, then
  authoring the remaining 3 + the pentagram — so a negative §9 result doesn't strand a five-plan build.
- **Named formation shapes within squadrons remain deferred** (Phase 2 decision stands);
  divisions arrange *squadrons*, not ships.
- **Faction doctrine flavour is out** — but R4's data-authored plans + R2b's role library are the
  seam where `docs/factions.md` §3's doctrine axes later attach (affinity mapping sketched in R11).
- **Terrain stays parked** — lanes are geometry relative to the inter-fleet axis, not map
  features.

## Key Decisions

- **Agency thesis reframed measurably, now curve-based** (Problem Frame): default execution is the
  baseline; agency = intervention delta *plotted across scale*. The 2026-07-12 re-test confirms the
  reframe is necessary (crude orders can't beat competent passive) and sets the +15 mirror floor.
- **Plans compile to the Phase 2 vocabulary (P1)** — the doctrine layer is additive; no rewrite of
  shipped command work.
- **Parameterize, never suppress (P2)** — resolves the battleplan-vs-ship-autonomy tension.
- **Five plans, soft edges, pentagram structure (R10)** — small enough to author and balance, rich
  enough that reading matters; hard counters rejected.
- **Battles are consensual; Skirmish replaces Refuse; hit-and-run is sanctioned** — flat refusal is
  a strategic-layer decision, out of skirmish scope. The battle clock + **proportional-attrition
  adjudication (R20, D1)** makes Skirmish, hit-and-run, and the passivity fix resolvable in-battle.
- **Static-plan enemy first (R18)** — legibility before intelligence.
- **Physical re-form as the only re-plan cost (R16)** — no abstract meters.
- **D1 — proportional-attrition adjudication** (relative fraction of enemy starting tonnage
  destroyed vs own lost) + draw band + top-edge balance bar / battle-time bar UI; clock length may
  scale with fleet size.
- **D2 — role-based division directives**: divisions carry a role from a reusable role library that
  bundles movement/engagement/posture/risk and resolves to Phase-2 orders.
- **D3 — "Division"** is the L2 term.
- **D4 — plan-gated, plan-relative verbs** + a small universal set (retreat, reassign-to-division) +
  the **anti-micromanagement command cooldown (R21)**.

## Dependencies / Assumptions

- **Phase 3 impact model**: merged to `main`. Outstanding: the formal §9 checkpoint note and
  plan-status closure.
- **Spinal-weapons/combat-AI plan** (`docs/plans/2026-07-03-001`): **merged** (`446b11c`, all
  U1–U7) — changed weapon arcs + combat AI; landed before this phase as required.
- **Under-fire signal + Ready-auto-close reflex**: merged (`b29455a`, 2026-07-08). Provides the P2/P3
  seam this phase latches onto; its strength is a parked tuning knob (see Command Stack note).
- **Headless harness available** (companion plan doc) for R19 gates. Needs to **record per-side
  starting tonnage + fractional attrition** for R20 proportional scoring, and author the 18v18 /
  36v36 mirror scenarios for the R19 ladder (verify authoring cost at planning).
- Phase 2 squadron/order/posture surface as shipped on `main` (standing orders × combat state ×
  two-axis posture, fleet-geometry-derived targets). R7 adds a **new Far range-band behaviour** on top
  (not a reserved value — see R7 correction).
- Assumes the inter-fleet axis/geometry computation from the fleet-relative command model can serve
  as the lane coordinate system (verify at planning).
- `docs/fleet_design.md` and `docs/factions.md` on `main`: plan affinities (R11) and the
  faction-doctrine seam (R2b/R4) reconcile against the keel/ship/weapon catalog and §3 doctrine axes
  at planning.
- **R20 (battle clock) has reach beyond this phase** — it alters the win condition for every mode and
  interacts with the ~5-min anchor; it may be worth pulling forward if stalemates block the §9
  checkpoint.

## Outstanding Questions

### Resolved this session (2026-07-12)

- **D1 — battle-clock adjudication. RESOLVED:** proportional-attrition ratio (fraction of enemy
  starting tonnage destroyed vs own lost) + draw band; hit-and-run becomes a real win path; balance
  bar + battle-time bar UI; clock length may scale with fleet size (test, don't fix now). Exact
  ratio formula, draw-band width, and cap length → planning/harness tuning.
- **D2 — division directive altitude. RESOLVED:** role-based bundle (R2b). Remaining schema shape
  (role library contents, how roles resolve to Phase-2 orders) → planning.
- **D3 — L2 term. RESOLVED:** "Division".
- **D4 — verb roster. RESOLVED:** plan-gated + plan-relative, small universal set, + R21 command
  cooldown. Exact per-plan verb tables and cooldown duration → planning.
- **Validation strategy. RESOLVED:** R19 — symmetric-mirror scale ladder (9/18/36), passive control
  rung, agency-delta curve, pentagram at 18v18.

### Deferred to Planning

- [R1–R4, R2b][Technical] Battleplan/division/role data schema; the role library; where it attaches
  relative to `Scenario`/squadron grouping; runtime plan-interpreter placement in the layered-AI code.
- [R12–R13][Technical] The geometry classifier's features and its shared seam (UI callout + future
  AI admiral consumer).
- [R14, R16, R20][Design] Exact UI for plan-phase advance/delay, detach/release chips, re-plan, the
  plan-gated verb affordances, and the R20 balance bar / battle-time bar — in the radar symbology
  language, touch-feasible per M1.
- [R18][Design] Plan-selection weighting by composition; per-plan trigger tuning for the v1 admiral.
- [R19][Technical] Harness scenario definitions for the 9/18/36 mirror ladder and the 18v18 5×5
  matrix; the scripted adapting admiral used for the agency-delta gate; per-side starting-tonnage +
  fractional-attrition recording for R20.
- [R21][Design/Tuning] Command-cooldown duration and exactly which order types it gates; whether the
  R19 agency admiral runs under the same cooldown (measurement fairness).
- [Phase 2 carry-over] Is focus-fire (deferred from Phase 2) now a division engagement-policy rather
  than a player verb?

**Added from the 2026-07-12 document review (planning inputs):**
- [R10][Design] Pentagram fallback if soft 60–65% edges won't tune — committed response (reduced
  roster? one allowed hard counter? tuning-budget cap?), not just an aspiration.
- [R20/R7][Design] Kite-to-clock / mutual-hit-and-run equilibrium: a non-engagement penalty that
  does **not** depend on an enemy counter (score decay past a range-hold threshold, shrinking arena,
  or contact quota) — resolves the consensual-battle premise's missing mechanical enforcement (terrain
  parked leaves infinite-kiting vs wall-forced as two undesigned games).
- [R2b][Scope] Scope the role library to exactly the v1 roles; treat the faction seam as a note, not
  a design driver, until the faction phase is actually planned.
- [R13/R14][Design] Radar legibility budget + decluttering/priority rule for stacked overlays (lanes,
  brackets, phase toasts, enemy tells, CIC callout, 2 HUD bars) at 36v36; CIC callout low-confidence
  / "no read yet" states; plan-phase announcement placement + coalesce rule; re-forming-own-fleet vs
  broken-fleet visual distinction (shared with the R13 classifier).
- [R16/R14][Design] Plan-gated verb affordance mechanism — recommend **disable (don't hide) +
  one-line reason on hover/tap** so the full vocabulary stays discoverable across plans.
- [R15][Design] Pre-battle division-assignment flow (drag/list/auto-fill) and the roster-vs-plan
  mismatch case (too few ships for a role; a role with no eligible squadron class).
- [Process] The design-doc fold-back is a **required, owned pre-planning gate** — assign it (and the
  §9 checkpoint note) an owner + a "before /ce:plan review" deadline, don't leave it a standing maybe.

## Next Steps

1. Write the §9 Phase-3 checkpoint note ("do deaths tell stories?") — the last gate before planning.
2. Apply the design-doc fold-back below (on adoption).
3. `/ce:plan` — sequence the battleplan/division/role schema, the R20 clock+adjudication (consider
   pulling forward if it unblocks the §9 checkpoint), the R19 harness ladder, and the v1 static-plan
   admiral.

**Design-doc fold-back (on adoption, per `game_design.md` §10 — NOT yet applied):**
- §9: insert **Phase 4 — The clash of doctrines (battleplans)** after Phase 3; renumber sectional
  design to Phase 5; update the "Future — the AI admiral" note (v1 static-plan admiral ships here;
  the future phase becomes the *adaptive* admiral, reading R13 intel).
- §8: add the **D-group** decisions above under a new "Doctrine & battleplans" heading.
- §5: note that the fleet-level orchestrator promised there acquires a concrete default
  implementation — the battleplan — for *both* admirals.
- §9 Phase 2 outcome note: point the agency re-test at this phase, and record the 2026-07-12 result
  (crude orders can't beat competent passive; agency is scale-dependent).
- Record the **consensual-battle premise**, the **battle clock + proportional-attrition adjudication
  (R20)**, and the **anti-micromanagement cadence (R21)** as battle-structure decisions (§1 scope
  note / §6 timescale anchors — the cap is a new anchor row).
