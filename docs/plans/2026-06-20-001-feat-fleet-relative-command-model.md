---
title: "feat: Fleet-relative command model — orders × combat states"
type: feat
status: completed
date: 2026-06-20
origin: in-session design (issue-3 deep dive) + sketch PXL_20260620_213421972
supersedes_decisions:
  - "C1 explicit-commit (docs/game_design.md §8) — commit is now contact-driven, not a separate act"
---

# Fleet-relative command model — orders × combat states

## Overview

Phase 2 shipped a working squadron command loop but the command *vocabulary* read as micro: tap-a-point
movement (Advance/Reposition), an explicit Engage commit, and stacked buttons with inconsistent
affordances. Play and a design pass concluded that **point-precise movement invites the wrong game**
(hand-dodging fire as the optimal play). This reframe raises the interaction altitude to **broad,
fleet-relative tactical intents** and makes engagement an automatic consequence of contact — so the
agency is *force geometry over the battle* (where do I send squadrons, when do I pull back), never
per-ship positioning.

Two orthogonal axes replace the current `SquadronOrder`/`SquadronState` tangle:

- **Standing order** (persistent, player-set): **Ready · Hold · Assault · Attack Flank · Withdraw**.
- **Combat state** (reactive, sim-derived): **Unengaged · Engaged**.

The order × combat-state grid: orders split by *has a movement target?* and *auto-engages on contact?*
— **Ready** (no move, engages) is the default; **Hold** (no move, never engages) is the passive/safe
stance; **Assault/Attack Flank** (move + engage); **Withdraw** (move to rear, never engages).

Orders are **immediate** (no tapped point); their movement targets are **computed from fleet
geometry** (centres + the inter-fleet axis), so commands are coarse and orientation-independent.

> **Naming:** the player-facing order is **Ready**; the combat-state values are named **Unengaged /
> Engaged** to avoid colliding with the order name (a squadron can be order=Ready, state=Engaged).

## Key decisions (locked in design)

- **Engagement is contact-driven, then locks on.** An auto-engaging squadron (Ready / Assault /
  Attack Flank) flips Unengaged → Engaged when an enemy enters its firing range, **locking onto that
  specific enemy squadron**. It stays Engaged with that squadron until the squadron is **destroyed** or
  an **overriding order** is issued — no per-frame range re-evaluation, so **no Unengaged↔Engaged
  flicker**. On target-squadron destruction it returns to Unengaged and **resumes its standing order**,
  re-locking on the next contact. (Manual re-targeting / target-priority is a later addition.)
  **This reverses the original C1 "commit is an explicit act" decision** — commitment is now a property
  of the order. Folded back into `docs/game_design.md`.
- **Hold and Withdraw never engage.** They force/stay **Unengaged**: turrets fire at in-range targets,
  but the squadron never locks on or moves-to-engage. Ready / Assault / Attack Flank auto-engage.
- **Order × combat-state semantics:**
  - *Unengaged* — turrets fire at any valid in-range target; the cluster moves toward the order's
    computed target position (Assault/Attack-Flank/Withdraw) or holds (Ready/Hold).
  - *Engaged* — the squadron orbits/closes its **locked** target enemy squadron per the engagement
    posture; the standing order persists underneath and resumes on target loss.
  - Combat state is `Engaged(targetSquadronId, orbitDirection)` (a sealed value carrying the locked
    target + latched direction) vs `Unengaged`.
- **Orbit direction** is set by which side of the inter-fleet axis the squadron centre is on: left →
  clockwise, right → counter-clockwise, on-axis ties to CCW. **Latched when the squadron first
  engages**; recomputed only on a new order (so crossing the axis mid-fight doesn't flip-flop it). A
  left-flanking squadron thus keeps sweeping in its flanking direction.
- **On target death → resume the standing order** (advance/flank toward the enemy formation again),
  not hold — the squadron keeps pressing until the next contact.
- **Geometry is computed once per frame and shared** (fleet centres, axis, derived anchor points,
  each squadron's side-of-axis), keyed off **squadron anchors** (centroids), not individual ships.
- **Verbs are immediate** — no awaiting-point/tap-to-move. Selection = tap a squadron; orders = bar
  buttons. This removes the awaiting-point mode and the selection-vs-destination conflict entirely.

## The verbs

| Order | Target (computed) | Combat states | Notes |
|---|---|---|---|
| **Ready** *(default)* | current position (halt) | Unengaged → Engaged on contact | default stance — hold position but lock on & fight if an enemy reaches range |
| **Assault** | enemy fleet **centre** | Unengaged → Engaged on contact | press into the middle |
| **Attack Flank** | enemy flank on the squadron's **current side** | Unengaged → Engaged on contact | flank distance = heavy-gun range overlap + padding; on reaching the flank unengaged, auto-advance to nearest enemy |
| **Hold** | current position (halt) | **Unengaged only** | hold station, fire at in-range, never lock on / pursue (passive/safe) |
| **Withdraw** | away from **nearest enemy squadron** (per-squadron) | **Unengaged only** | disengage; weapons stay live; may get pinned between squadrons (acceptable for now) |

**Ready vs Hold:** both halt in place; Ready auto-engages on contact, Hold never does.
**Attack Flank side** is automatic (the side the squadron centre is on, same logic as orbit
direction) — no left/right button.

## Geometry (the per-frame fleet service)

Computed once per frame, before the squadron tick, and read by all squadrons + the radar:

- **Fleet centre** (per side) = centroid of that side's live squadron anchors.
- **Axis** = unit vector from own-fleet centre to enemy-fleet centre (the "forward" direction).
  Left/right are perpendicular to it; "left/right" are **relative to the axis**, not the screen, so
  desktop (left-to-right) and mobile (bottom-to-top) orientations both work.
- **Side-of-axis** per squadron = sign of the cross product of the axis and (squadron centre − own
  centre). Drives orbit direction and flank side.
- **Assault target** = enemy fleet centre.
- **Flank target** = a point off the enemy fleet's flank (squadron's side), at the edge of the
  enemy's heavy-gun range overlap + a padding constant (tunable).
- **Withdraw target** = own squadron anchor pushed directly away from its nearest enemy *squadron*.

Degenerate cases (coincident centres → axis undefined; no live enemy → offensive targets undefined)
resolve to: tie-break CCW for side, and orders with no valid target hold Ready in place.

## Implementation Units

Sequenced; each reuses the existing cluster-and-move + commit-seam machinery — this is a re-trigger
and re-target, not a rewrite.

- [x] **U1 — Order/combat-state model.** *(Done — see below; the type change forced migrating all consumers to green, so it also delivered U3/U5/U6 and partial U2/U7.)* Replace `SquadronOrder` with `StandingOrder { Ready, Hold,
  Assault, AttackFlank, Withdraw }` (default **Ready**); add sealed `CombatState { Unengaged,
  Engaged(targetSquadronId, orbitDirection) }`. Rework `Squadron` so its state is the
  `(order, combatState)` pair (+ `Eliminated` derived from membership). Drop the explicit `Engage`
  order and `Advance`/`Reposition`. Keep `EngagementPosture`. Update the canonical state record. Tests:
  order→combat-state transition table, Hold/Withdraw never Engaged, lock held until target gone / new
  order, resume-order-on-target-loss, orbit-direction latch.
- [x] **U2 — Per-frame fleet geometry service.** *(Done — `FleetGeometry` (centres/axis/side + enemy heavy-gun reach) computed once/frame; flank stand-off = enemy heavy-gun range + padding (fallback when unarmed), with advance-to-contact once within the stand-off radius.)* A `FleetGeometry` computed once per frame in
  `GameStateManager` (centres, axis, per-squadron side, derived assault/flank/withdraw targets),
  shared into the squadron tick. Pure + unit-testable. Tests: axis/side math, flank-from-gun-overlap,
  withdraw-away-from-nearest, degenerate (coincident/empty) cases.
- [x] **U3 — Contact-driven engage seam (lock-on).** *(Done in U1.)* For Ready/Assault/Attack-Flank, the squadron tick
  flips Unengaged → `Engaged(enemySquadronId, latchedDirection)` on first contact (enemy in a member's
  firing range), locking that enemy squadron; Hold/Withdraw stay Unengaged. The lock persists until the
  target squadron is Eliminated or a new order arrives — no per-frame re-evaluation. `BasicAI`'s
  move-to-engage gate is driven by `Engaged` (replacing explicit-commit), targeting the locked squadron
  and consuming the latched orbit direction. Tests: contact locks & flips; lock survives target leaving
  range; Hold in range stays Unengaged+firing; target-squadron death → Unengaged + order resumes &
  re-locks on next contact; new order breaks the lock; orbit direction honoured.
- [x] **U4 — Orbit direction in the engagement movement.** *(Done — CW/CCW applied to the Orbit perpendicular offset; posture range + Orbit/Chase already applied. Note: if a flanking squadron visually sweeps the wrong way, the CW↔CCW perpendicular mapping is a one-line flip.)* Extend the committed orbit (`BasicAI`
  `calculateEngagementPosition`) to orbit CW/CCW per the latched direction; Chase unchanged. Preserve
  the characterization invariant for the default/equivalent case where feasible. Tests: CW vs CCW
  orbit geometry.
- [x] **U5 — Command surface rework.** *(Done in U1 — 5 immediate order buttons + posture toggles; awaiting-point removed.)* Replace the bar's awaiting-point verbs with four immediate
  order buttons (Assault, Attack Flank, Hold, Withdraw) + the posture toggles (live only when
  Engaged). Remove awaiting-point mode + tap-to-point from `SquadronCommandManager`/`InputController`
  (selection = tap squadron; cycling preserved). Strings updated. Tests: each order issues immediately;
  selection unaffected.
- [x] **U6 — RandomAdmiral on the new verbs.** *(Done in U1.)* Re-point the admiral's weighted picker at
  {Assault, Attack Flank, Hold, Withdraw}; aggression skews toward Assault/Attack-Flank. The
  committed-guard becomes "don't re-order while Engaged" (or keep the bounded window). Tests updated.
- [x] **U7 — Radar command layer.** *(Done — symbology per `(order, combatState)`; the order intent
  vector now points at the sim's exact computed target (Assault/Flank/Withdraw), read from the tick's
  cache; per-state rings, posture glyph (Orbit/Chase), and focus/lock-line. The CW/CCW orbit-direction
  hint is **deferred as low-value** — the Orbit/Chase glyph already conveys the engagement style.)* Draw the computed order anchors (assault/flank/withdraw targets)
  and the Engaged orbit direction; reflect the order × combat-state in symbology. Reuse
  `CommandSymbology`. Idle≠Hold legibility re-expressed as order + Ready/Engaged.
- [x] **U9 — Engage the closest squadron (not a first-contact lock).** *(Done — added after play.)* The
  engaged target is re-evaluated each tick to the **closest enemy squadron in firing range** (switch if
  a nearer one appears; disengage when none in range), rather than hard-locking on the first contact —
  avoids the degenerate orbit around a distant first-contact while a nearer squadron is ignored. Orbit
  direction stays latched across switches (only a new order re-latches). *(Possible future polish: a
  small switch-hysteresis if near-equidistant squadrons cause target thrash.)*

- [x] **U8 — Design-doc fold-back.** *(Done — `docs/game_design.md` §5 (command model), §8 C1/C2 (the
  commit-seam reversal), and §9 Phase 2 updated to the fleet-relative orders × contact-driven combat
  state.)* Record the contact-driven-commit reversal of C1, the order ×
  combat-state model, and the fleet-relative verb set in `docs/game_design.md`.

## Scope boundaries

- **Order-UI redesign deferred — revisit later (Phase 2 checkpoint follow-up, 2026-06-21).** The
  current bottom command bar works but costs eyes-off-plot focus. A gaze-preserving, **squadron-anchored
  radial order menu** (buttons radiating from the selected squadron) that **hides once an order is
  issued** is the intended direction — its own focused UX pass, not bolted on here. The on-plot intent
  lines (engaged target, movement order) read well and stay.
- **Switch Flank deferred** (the defensive cross-to-own-opposite-side reposition) — revisit later.
- **Focus-fire (R7):** Engaged targets the nearest enemy squadron automatically. Manual focus-fire
  designation is **deferred / pending the R7 keep-cut judgement** — not wired into the new bar now;
  the target-filter seam stays in the code for later.
- **No tapped-point movement** of any kind in this model.
- **Multiple/!2-fleet topologies** out of scope — geometry assumes two opposing fleets.

## Open / deferred (resolve in implementation)

- **Default standing order = Ready** (locked) — squadrons spawn holding position but will lock on and
  fight if an enemy reaches range.
- Tuning constants: flank padding, orbit radii per posture. (No contact deadband needed — lock-on
  removes the flicker risk.)
- Issuing **Hold/Withdraw to an Engaged squadron** is an overriding order → breaks the lock → Unengaged
  (stops the orbit). This is just the general "new order breaks the lock" rule; no special case.
- **Engaged target selection on contact:** lock the nearest enemy *squadron* with a member in range at
  the moment of contact. (Simple; manual re-target / priority is a later addition.)
