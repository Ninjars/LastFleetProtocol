---
date: 2026-06-16
topic: command-phase2
---

# The Admiral's Hand — Phase 2: Squadrons + Command

## Problem Frame

Phase 2 of the validation path in `docs/game_design.md` (§9), opening now that Phase 1 (the
radar view) has passed with a *proceed* verdict
(`docs/playtest-notes/2026-06-15-radar-phase1-checkpoint.md`). Phase 1 rendered two AI fleets
the player could only watch. Phase 2 puts the player's hand into the battle: group ships into
squadrons, issue broad orders, and have ships execute them with autonomous intelligence.

**The phase question (design doc §9):** does issuing broad orders at the §5 cadence feel like
*being the reason your fleet wins* — agency without micro?

**The checkpoint:** if the game feels like a screensaver (too autonomous) or an RTS (too
needy), iterate on the agency line (C1) before deepening damage (Phase 3). A failed checkpoint
stops forward motion.

**The agency line we are testing (resolves C1):** the player wins through **force composition
and commitment timing — geometry over the whole battle**. Where squadrons are pointed, when to
commit vs hold/refuse a flank, when to disengage. The win-feeling is *"I read the developing
battle and committed at the right moment."* Everything the ship-AI does autonomously
(formation keeping, target selection, self-preservation) exists to make that read legible and
those orders look intelligent — never to make the decisions for the player.

Context scan (`features/game/impl/.../ai/BasicAI.kt`, `actors/Ship.kt`,
`navigation/ShipNavigator.kt`, `gamecore/scenarios/Scenario.kt`) confirms the starting point:
ships already orbit-and-engage a nearest target via `ship.moveTo()` + `ship.setTarget()`;
sides are two flat lists (`playerShips`/`enemyShips`, `teamId`); turrets auto-aim and fire in
range. **There is no squadron grouping, no order/intent/stance concept, and no command input
beyond the Phase 1 tap-to-move.** Phase 2 builds the squadron and command layers above the
existing per-ship autonomy.

## Requirements

**Squadron model**

- R1. Ships are grouped into **squadrons** — the unit of command. The player issues orders at
  squadron level, never per-ship (per-ship override is explicitly cut, design doc §5).
- R2. Squadrons are **role/class-coherent** (e.g. a gunship wing, a frigate pair, the cruiser),
  composed at setup. A class-coherent squadron sidesteps C3's hard case (wildly mismatched
  speeds within one squadron); mixed-class squadrons are not a Phase 2 goal.
- R3. Squadron composition is defined in **scenario/battle data** for Phase 2 (extending the
  existing scenario format with grouping). A player-facing skirmish-setup UI for assembling
  squadrons is Phase 4 — Phase 2 hand-authors the squadron layout to exercise the command loop.
- R4. The player commands **one side**; the opposing side is run by the RandomAdmiral (R14).
  Both sides draw squadrons from the same model — one command surface, two kinds of admiral
  (design doc §5).

**Command vocabulary v1 (resolves C2)**

The smallest verb set that produces real battles, on the **ships that exist today**. Orders are
issued **in the moment** — there are no conditional/auto-release orders (see Key Decisions). A
held squadron waits indefinitely until the player commits it; the agency *is* the live read.

- R5. *Tier 1 — Movement / geometry (MVP verb set).* Squadron movement intents: **advance**
  (toward a point or the enemy), **hold** (stay put / hold this line), **withdraw / disengage**
  (fall back, break contact), and **reposition to a point** — a single positional verb that
  covers flanking, recentring and regrouping by where the player taps. Discrete
  flank-left/right / move-to-centre / regroup verbs are **not** separate commands in Phase 2
  (flanking is just repositioning to a chosen point); they can be promoted to named verbs later
  if play shows the single primitive is too coarse. These reuse the existing per-ship `moveTo`
  primitive, lifted to squadron-level intent.
- R6. *Tier 2 — Engagement behaviour & range (two orthogonal axes, MVP each).* How a
  **committed** squadron engages its target, on two small independent toggles, both relative to
  the squadron's main-weapon range and both deliberately a minimum set with room to grow:
  - **Movement behaviour** — how ships move relative to the target: **Orbit** (circle the
    target, the current behaviour) or **Chase** (run the target down). Future axis values:
    stationary, strafe.
  - **Engagement range** — the band ships try to hold: **Effective** (50–75 % of max weapon
    range) or **Close** (30–40 %). Future axis value: Far.

  This supersedes the earlier single "long-range / orbit / break-through" knob and the design
  doc §5 two-value *stance* (aggressive/defensive) — those conflated movement and distance into
  one axis; behaviour × range separates them (recorded in the design-doc fold-back). The pair is
  the coarse knob that shapes how ships interpret a movement order; it applies only to a
  committed squadron (a held squadron holds station — see R12).
- R7. *Target concentration — candidate verb.* **Focus fire** on a designated enemy squadron or
  ship (the rest of the time, ships pick targets autonomously within the fire intent). This is
  the one verb whose value is genuinely uncertain — it overlaps with autonomous target
  selection — so it is built but **explicitly judged in play** against a *falsifiable keep/cut
  bar*: keep it only if focus-fire measurably redirects target priority in a way the autonomous
  AI would not have **and** the player reports it as a deliberate lever that doesn't merely
  duplicate or displace the geometry/timing read. Otherwise drop it.

**Ship-level execution behaviours (what makes orders look intelligent)**

- R8. **Station keeping (MVP: cluster-and-move).** Ships move together as a unit, holding a
  rough offset around a squadron anchor + heading so a reposition reads as a coherent manoeuvre
  rather than a scatter. Named formation shapes (line-abreast / wedge / column) are **deferred**
  until there is a reason for more than one — the abstraction earns its place when a second
  shape exists, not before.
- R9. **Formation cohesion (resolves C3, MVP).** Ships aim to assume their station; a single
  **hardcoded drift tolerance** governs how far the engagement is allowed to pull them off it.
  The richer per-squadron **discipline stat/dial** is **deferred to Phase 3**, where
  damage-degraded cohesion lives anyway — Phase 2 ships one constant, not an authored knob.
- R10. **Target selection within fire intent.** Ships continue to select targets autonomously
  (current nearest-target behaviour is the seed), constrained by the squadron's fire intent /
  focus-fire order when one is set.
- R11. **Self-preservation drift (resolves C4, minimal bar).** A damaged ship drifts toward the
  *disengaged* side of the squadron's formation axis — the cheap heuristic that delivers ~90%
  of the "shielded by squadmates" read. Genuine cover-geometry solving is **deferred**; full
  fidelity is not worth it in Phase 2, especially with light-ship survivability deferred.
- R12. **Held vs committed — the commit seam (the load-bearing behaviour).** A **held** squadron
  holds its station and **fires freely** at any target in range, but never closes, chases, or
  breaks formation. **Committing** a squadron releases the R6 engagement behaviour & range —
  the ships begin moving relative to the target. This is the precise seam that keeps
  *commitment* a player act: the existing `BasicAI` orbit-and-engage *movement* runs **only when
  committed**; while held, only its fire-control runs. Defining this explicitly (not as a
  planning assumption) is required because `BasicAI` currently re-issues move-and-engage every
  frame and would otherwise silently make the commit decision itself.
- R13. **Player order interruption (deliberate asymmetry).** The player may re-issue or redirect
  a squadron's order **at any time**, including mid-manoeuvre — there is no player-side
  commit-lock. This is intentionally asymmetric with the RandomAdmiral's "don't reorder once
  committed" guard (R14): re-reading the battle and re-committing *is* the player's agency,
  whereas the guard exists only to stop the dumb admiral thrashing.

**The enemy admiral**

- R14. The Phase 2 opponent is a **RandomAdmiral**: it issues its squadrons orders (from the
  same R5–R7 vocabulary) at randomised intervals, with light sanity guards — notably **"don't
  reorder a squadron once it's committed"** so manoeuvres complete rather than thrash. Its order
  distribution is **aggression-weighted**: skewed toward forward/closing behaviour (advance,
  reposition forward, Chase, Close range) over hold/withdraw, so the enemy continually generates
  contact and forward pressure. This is *not* intent modelling — there is no plan to read — but
  the forward momentum manufactures developing situations (overextensions, pressure on a flank)
  the player can actually react to and punish, which pure-random motion would not. A competent
  **Admiral AI is a large body of work and gets its own future phase** (see Scope Boundaries +
  design-doc fold-back) — it is deliberately out of Phase 2.

**Command input & presentation (two-tier fidelity, one model — design doc §5, M1)**

- R15. Desktop is the dev/test platform and gets the full expression: select a squadron, issue
  any R5–R7 order, set its engagement behaviour & range, designate focus-fire targets. The same
  coarse tap/click interface carries the full vocabulary — no desktop-only command set (so the
  two-tier fidelity never becomes two games).
- R16. **Mobile is designed-for, not prioritised** (matching Phase 1 R17): the coarse interface
  — select squadron, tap order, set behaviour & range — must remain touch-feasible, but
  first-pass testing is desktop. Depth comes from systems interacting, not a desktop-only
  command set.
- R17. The command layer renders **into the radar view** (Phase 1's presentation): squadron
  selection, the current order + behaviour/range, and movement intents must be legible in the
  tactical-plot symbology language. In particular, a squadron's state must be readable
  **without selecting it**, and the **idle / awaiting-orders** state (no order yet issued, or an
  order just completed) must be visually distinct from an explicit **hold** — otherwise the
  player can't tell which squadrons still need direction, which directly starves the decision
  cadence. Exact selection/order-issuance gestures and order-state symbology are a planning
  concern; that this state is legible is a requirement.

**Battle start & evaluation harness**

- R18. **Smoother battle starts.** Fleets start at a **dynamic separation** derived from the
  longest weapon range present + padding, with a **non-zero cruising velocity** (a significant
  fraction of the slowest ship's max speed). This gives the player room and time to issue
  opening orders before contact — directly serving the command-cadence test — and fixes the
  "starts from a dead stop at awkward range" feel noted in the Phase 1 checkpoint.
- R19. The Phase 2 checkpoint is captured as a **playtest-notes document** recording the verdict
  against the phase question, folded back into `docs/game_design.md` per its maintenance rule.
  The verdict must **attribute cause** across these confounds, kept explicitly separate because
  any of them can imitate "the command design failed":
  - **command-vocabulary / agency** — the thing actually under test;
  - **ship-AI competence** — orders looking dumb or needy;
  - **opponent illegibility** — RandomAdmiral produced no readable situations to react to (the
    aggression-weighting in R14 is the mitigation; if it still reads as noise, that is *this*
    cause, not the command design);
  - **survivability / balance** — light ships evaporating so fast that commit timing can't
    change outcomes (deferred to Phase 3 by choice). If play shows timing genuinely *cannot* be
    felt for this reason, the escape hatch is to tune existing damage/durability numbers (a
    coarse TTK floor — in-phase tuning, not the deferred evasion stat) *only then*, not
    pre-emptively;
  - **presentation** — the radar layer failing to surface squadron/order state.

## Success Criteria

- A **playable skirmish**: the player commands one side's squadrons against the RandomAdmiral,
  start to finish, through the radar view.
- **Primary gate — the agency read:** after a battle, the player can point to *specific* moments
  where their commitment timing changed the outcome — a well-timed commit/reposition/withdraw
  that worked, or a mistimed one that visibly caught a squadron in disarray. This subjective
  "the win was mine" read, not an order count, is what the checkpoint passes or fails on.
- **Secondary signal — decision cadence (the §5 contract):** a ~5-minute battle should contain
  roughly **8–15 player decisions** — an order every 20–40 s, clustered around developing
  situations. This is *necessary but not sufficient*: it is the tuning anchor for ship-AI
  competence (far more frequent → ships too dumb; far less → auto-battler), and a sanity bound,
  but identical counts can come from meaningful or meaningless orders — so it gates *only*
  alongside the agency read above, never instead of it.
- Orders **read as intelligent**: a reposition looks like a coherent squadron manoeuvre, ships
  keep together and pick sensible targets, damaged ships slip to safety — without the player
  micro-managing any single ship.

## Scope Boundaries

- **Tier 3 command vocabulary is out** — strike craft (bomber waves), defensive fighter
  screens, and coordinated missile salvos are *future horizon only*. They require new
  simulation entity classes and content (none exist; the sim has turret projectiles only) and
  belong to later phases. **No code references to Tier 3 in Phase 2.** They are recorded as a
  design-doc future-vocabulary note (fold-back below) to revisit when their phase arrives.
- **Conditional / auto-releasing orders are out** — no "hold until the frigates die, then
  advance." Timing agency lives in the live read, by design (Key Decisions).
- **Per-ship player override is cut** (design doc §5) — squadron-level command only.
- **Light-ship survivability / evasion stat is deferred to Phase 3**, where
  hit/penetration mechanics live. Phase 2 validates *command feel* even with fragile light
  ships — but the checkpoint must guard against mis-attributing a hollow commit decision to the
  command design when the real cause is survivability/balance (R19 cause-attribution).
- **Armour-facing behaviour is deferred to Phase 3.** §5 lists "present strongest armour toward
  the threat" as a ship behaviour, but ships have no directional armour until Phase 3, so the
  behaviour has no perceivable payoff to validate in Phase 2.
- **Heavy-vs-heavy stalemate's structural fix is Phase 3** (projectile penetration tuning).
  Phase 2 only contributes the *command-layer* half: both admirals gain a disengage/withdraw
  verb, so a stalemated duel can be intentionally broken or pressed.
- **Competent enemy Admiral AI is out** — RandomAdmiral only; the real thing is its own future
  phase.
- **Full skirmish-setup UI is Phase 4** — Phase 2 hand-authors squadron composition in data.
- **No Phase 3 impact-model work** — module crits, sectional/directional armour, sinking-out.
- **Tactical-pause as a player mechanic (design doc T4)** is not decided here; carried as an
  open question (it interacts with decision cadence and may be needed for a 5-min mobile
  battle).

## Key Decisions

- **Agency = geometry + commitment timing (C1).** Of the candidate agency lines (force
  composition/timing, fire concentration, posture reads, match-up counter-play), the player's
  primary win-feeling is positioning and *when* to commit/hold/disengage. The others may exist
  secondarily, but the AI's competence ceiling is set so this read is never taken away.
- **In-the-moment orders, no conditionals; the player can re-order at will (R13).** Held
  squadrons wait indefinitely; the player commits — and re-commits — on a live read. Conditional
  auto-release ("hold until X") was rejected because it shifts agency from the white-knuckle read
  into pre-planning. The acceptable failure mode is a *mistimed* reposition that gets a squadron
  caught.
- **The commit seam: held = hold-and-fire, committed = engage (R12).** "Commit" is unambiguously
  a player act because the autonomous movement-to-engage only runs once committed; a held
  squadron defends in place but never closes on its own. This is the one ship-AI change Phase 2
  must get exactly right.
- **Engagement posture is two axes, not one (R6).** Movement behaviour (orbit / chase) and
  engagement range (effective / close) are separated, each shipped as a minimum-viable set with
  room to grow. The design doc §5's single *stance* axis (aggressive/defensive) is superseded —
  it conflated "how to move" with "how close", which the two-axis model untangles (fold-back).
- **Minimum-viable command surface, expand later.** Across the board Phase 2 ships the smallest
  set that can answer the checkpoint — four movement verbs (R5), two-value behaviour & range
  (R6), cluster-and-move with a hardcoded drift tolerance (R8/R9) — keeping the feel checkpoint
  reachable (the v1 lesson was structure outrunning the feel gate) and deferring richer verbs,
  named formations, and the discipline dial until play shows they're needed. Tier 3 (strike
  craft etc.) stays a documented future horizon.
- **RandomAdmiral, aggression-weighted, not a real Admiral AI (R14).** A forward-skewed random
  order stream with "don't reorder once committed" manufactures readable pressure cheaply; a
  proper Admiral AI is a large effort that earns its own phase.
- **Cheap self-preservation heuristic for "shielded by squadmates" (C4).** Damaged ships drift
  to the disengaged formation side; full cover-geometry deferred.

## Dependencies / Assumptions

- Builds on the Phase 1 radar presentation and retuned timescale (verified merged on `main`).
- Per-ship autonomy exists and is the seed: `BasicAI` (orbit-and-engage), `ship.moveTo()`,
  `ship.setTarget()`, turret auto-aim/fire-in-range (verified in
  `features/game/impl/.../ai/BasicAI.kt`, `actors/Turret.kt`).
- **No squadron, order, intent, or stance concept exists in code today** (verified: sides are
  flat `playerShips`/`enemyShips` lists keyed by `teamId`; the only command path is the Phase 1
  tap-to-move `InputController`). Phase 2 adds these as new layers above per-ship AI — not a
  rewrite of `BasicAI`, but a command/squadron tier that drives it.
- Scenario composition (`Scenario`/`SpawnSlotConfig`) is the place squadron grouping data
  attaches (verified); extending it is a data-model change, sized in planning.
- **Assumption (verify in planning):** ship-AI can be refactored from the hardcoded
  orbit-and-engage `BasicAI` into something that *receives* a squadron order + engagement
  behaviour/range and gates its movement on the committed state (R12), without destabilising the
  validated Phase 1 movement/firing feel. Confirmed: today `BasicAI.update()` re-issues
  `moveTo`/`setTarget` every frame, so this control-inversion — not a numeric tweak — is the
  central refactor of the phase.
- Focus-fire (R7) and squadron-scoped targeting need a **target-filter seam** that does not
  exist today: `Ship.targetProvider()` returns the whole opposing team and selection picks
  globally nearest. The cost of building (and possibly cutting) R7 includes adding that seam.

## Outstanding Questions

### Resolve Before Planning

- None — the product decisions above are settled. (R7 focus-fire is built-then-judged, not a
  blocking decision.)

### Deferred to Planning

- [Affects R1, R2, R3][Technical] How squadron grouping attaches to the data model — extend
  `Scenario`/`SpawnSlotConfig` with a squadron id/grouping, plus a runtime squadron object
  owning member ships, anchor, heading, and current order + engagement behaviour/range.
- [Affects R5–R7, R10, R12][Technical] The order/intent representation: how a squadron order
  translates into per-ship `moveTo`/`setTarget` calls, and how `BasicAI` is refactored to
  consume an externally-set order + behaviour/range and gate movement on the committed state
  rather than deciding everything itself.
- [Affects R8, R9][Technical] Cluster-and-move math (anchor/heading derivation, per-ship offset
  assignment) and how the hardcoded drift tolerance perturbs station-holding.
- [Affects R14][Design] RandomAdmiral's exact order distribution, aggression weighting, and
  interval ranges, and any sanity guards beyond "don't reorder once committed" (e.g. don't
  withdraw a winning squadron) needed to keep battles readable rather than chaotic.
- [Affects R15, R17][Design] Command UI in the radar language — squadron selection affordance,
  how the current order + behaviour/range and the idle/awaiting-orders state are shown on the
  plot, the order-issuance gesture sequence (incl. point-targeted verbs), and touch-feasibility
  of the coarse path.
- [Affects R18][Technical] Computing dynamic separation from longest weapon range + padding and
  applying an initial cruising velocity at spawn. Note: `createShip` does not currently pass an
  initial velocity (it defaults to zero) and `SpawnSlotConfig` has no velocity field — so this
  is a new spawn-path + data-model seam, not a tweak.
- [Affects success criteria][Needs research] Whether a player **tactical-pause** (design doc
  T4) is needed to hit the 8–15 decisions in a 5-min real-time battle, especially on mobile —
  watch in play before committing to it.

## Next Steps

→ `/ce:plan` for structured implementation planning.

**Design-doc fold-back (per `docs/game_design.md` §10 maintenance rule — ✅ applied 2026-06-17):**
- Record the C1–C4 resolutions in §8 (agency = geometry + commitment timing; in-the-moment
  orders with free player re-ordering and the held/committed commit seam; cluster-and-move with
  a hardcoded drift tolerance, discipline-as-stat deferred to Phase 3; cheap self-preservation
  heuristic).
- **Supersede the §5 "stance" model.** §5 frames posture as a single stance axis
  (aggressive/defensive). Phase 2 replaces it with **two orthogonal axes — movement behaviour
  (orbit/chase, …) × engagement range (effective/close, …)** — and notes both as
  minimum-viable sets intended to expand. Update §5 (and the C2 working proposal in §8) to the
  two-axis vocabulary.
- Add the **Tier 3 command-vocabulary horizon** (strike craft, fighter screens, missile salvos)
  as a future-vocabulary note, to revisit in its appropriate later phase.
- Add a **future "Admiral AI" phase** to the roadmap (§9 / After Phase 4): §5 promises "two
  admirals, one surface" but §9 never schedules the competent enemy admiral — Phase 2 uses the
  aggression-weighted RandomAdmiral as a placeholder.
