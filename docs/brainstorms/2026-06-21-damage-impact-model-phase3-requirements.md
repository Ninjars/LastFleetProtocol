---
date: 2026-06-21
topic: damage-impact-model-phase3
---

# Phase 3 — Damage Tells Stories (the impact model)

Brainstorm for `docs/game_design.md` §9 Phase 3. Anchored on §4 (Pillar 2 — detailed
impact model), open questions I1–I5 (§8), the existing `docs/weapons.md` kinetic backbone
(comprehensively overhauled here), and the Phase 2 checkpoint
(`docs/playtest-notes/2026-06-17-command-phase2-checkpoint.md`, verdict INCONCLUSIVE on
agency). Builds on merged Phase 1 + Phase 2.

## Problem Frame

The simulation now renders (Phase 1) and is commandable (Phase 2), but ships still die by
an effectively flat process — damage isn't yet a story. Phase 2's agency verdict was
**inconclusive**: passive stationary focus-fire is viable, so "the win was mine" can't be
proven. Phase 3 makes combat resolution *deep* (the project's core driver) and *legible at
radar zoom* (without which the depth never reaches the player). The phase question: **when a
ship dies, do you know why, does it feel earned and dramatic, and do battles produce
different stories run-to-run?** Punishing passivity is a desired *emergent outcome* of a
richer model — not a tuning target.

## Requirements

**Impact model — kinetic resolution (overhauls `docs/weapons.md` penetrating-hits)**

Phase 3 goes *deeper* on kinetic via two **ammunition archetypes** with distinct,
fiction-grounded resolution. Concussive is deferred (see Scope Boundaries).

- R1. **Shared front-end (both ammo types):** to-hit (projectile to-hit vs target evasion, R15).
  On hit, resolve against the **struck armour segment** (R4) using angle of incidence + the
  segment's armour value/hardness; the outcome then branches by ammo type (R2 / R2b). Seeded
  RNG supplies the small per-check random.
- R2. **AP (armour-piercing) — inconsistent, but strikes deep.** Hard-nosed, fuse-delayed.
  - *Fail cases (small fused payload → little damage):* too-shallow incidence → **deflect**
    (harmless; the existing `ImpactEvent.Ricochet`/`Deflect` outcome); armour too thick for the
    shell's AP → it fails to fuse and damages only the **struck segment** (which still chips that
    segment, R5 — so even AP-only fire slowly opens armour, just inefficiently).
  - *Pierce:* trace a line into the hull a distance ∝ (shell **damage capacity** — heavy shells
    punch farther) × (**over-penetration margin** — how far AP exceeded the armour value; weak
    armour sheds less energy). Detonate as an **area burst** (R3) at the terminus.
  - *True-overpen tail:* against very light armour the trace can exit the far side before the
    fuse detonates → little/no damage. AP is **deliberately poor vs light craft** (use HE).
- R2b. **HE (high-explosive) — reliable surface damage; devastating once inside.** Detonates on
  impact; low AP.
  - *Non-pierce (the common case):* **area damage to armour segments** — strips armour and kills
    exposed surface modules (turrets). Reliable where AP would merely deflect/fail.
  - *Pierce (only once the struck segment is sufficiently compromised, R5):* trace a **random**
    short distance in, then detonate as an **area burst** (R3) — the large payload is devastating.
- R3. **Area-burst primitive (shared).** A burst is a circle (radius ∝ payload) that damages
  every **module + armour segment** it overlaps and **weakens** those segments (R5). It is
  *placed* by each source's own logic — AP fuse terminus, HE internal detonation, and
  volatile-module destruction (R8) — so one primitive serves all sources without forcing a
  single placement rule. This replaces the `weapons.md` multi-module residual chain (and the
  earlier secondary-roll sketch): model depth (a shell reaching turrets *and* deeper engines) is
  expressed through AP penetration **depth** + the terminal burst, a conscious choice over a
  sequential per-module residual trace.

**Armour**
- R4. Ships carry a **front / side / rear armour profile** (defence value + hardness per
  facing). Each perimeter segment **derives** its armour by its outward normal's alignment to
  the ship's longitudinal/lateral axes. Authored per ship for the validation fleet; per-section
  refinement is a Phase 4 authoring concern.
- R5. Armour segments are **persistently weakened** by area bursts (R3), HE non-pierce hits, and
  AP no-fuse struck-segment hits — overlapped/struck segments lose **defence value and, more
  slowly, hardness** (so weakening eventually re-enables *both* AP fusing/deflect-gate *and*
  HE/AP penetration). **No facing is a permanent safe-zone:** *any* sustained fire opens it
  eventually; HE just does it far faster. Armour is the **combined-arms currency** — HE strips a
  zone → AP (or HE itself) then punches to the core. Passivity loses, mechanically.

**Modules, damage state & loss**
- R6. Module model is **meaningful modules only**: weapon systems, key systems
  (reactor / engine / bridge / fire-control class), and significant auxiliaries — i.e. the
  things a player swaps when customising a loadout, plus core systems. No filler "magazine" /
  "fuel-tank" modules. (**Terminology:** "module" here = the damage-tracked subset of
  `ship.md` *internal systems*. This phase expands the runtime taxonomy well beyond today's
  four-value `InternalSystemType` enum — `REACTOR` / `MAIN_ENGINE` / `BRIDGE` / `KEEL` — and
  must decide how weapons and multi-instance auxiliaries are represented; see Deferred to
  Planning.)
- R7. Per-module state machine drives both sim and narration: **healthy → damaged → disabled
  (≥⅔ max HP lost) → destroyed**. Disabled systems are non-functional but recoverable;
  destroyed is permanent.
- R8. **Volatile destruction** is an *optional* per-module stat `{area, strength}`. When such a
  module is **destroyed**, it triggers an **area burst** (R3). Reusable design surface (reactor
  today; experimental/high-risk modules later) — not hardcoded to one module type. This is the
  loud "catastrophic cascade" path (a reactor going up wrecks its neighbours).
- R9. **Loss is capability-driven, with two coupled textures over a critical set** (engine /
  reactor / bridge class):
  - **Withdrawal ("sinking on the plot"):** when the count of **offline** criticals (disabled
    *or* destroyed) exceeds what damage control can hold online, the ship sinks out — icon
    shifts to a darker treatment, all weapons cease firing, it stops responding to and can no
    longer be selected for commands (but **remains a valid weapons target**), clears its nav
    target and drifts to a halt (evasion may rise, R15); a timer then removes it as "withdrawn."
    A **distinct `Withdrawing` lifecycle state** (targetable, uncommandable; counts toward its
    owner's defeat, not an instant win). The *disabled* contribution is recoverable — DC can
    claw criticals back before the threshold trips.
  - **Permanent kill:** **destroyed** criticals are **permanent and beyond DC** — they are the
    monotonic progress to a kill. Destroying enough criticals (or a volatile cascade, R8),
    especially during the vulnerable withdrawal window — the "finish them before they limp away"
    moment — is the dramatic, irreversible loss. Finishing a withdrawing ship is **drama /
    cleanup, not a strategic necessity** (it's already out of the fight).
  No abstract hull-HP or flotation pool — loss is a live *capability* state, not accumulated
  damage. **Destroyed-vs-disabled is load-bearing**: a wreck vs a crippled survivor.
- R10. **Damage control is a clean, saturable dial — no hidden erosion track.** Ship-level
  `damageControlTeams` int (default 1) = how many impaired systems are serviced at once; modules
  carry a **repair priority** ordering the queue, ranked so loss-critical systems recover first.
  Repair restores HP to *damaged/disabled* systems (re-enabling them); **destroyed is beyond DC
  and permanent**. The monotonic path to a kill is **destruction itself** (DC-proof) — *not* a
  hidden max-HP ratchet — so DC genuinely saves ships and lets cripples fight on without ever
  conferring immortality: concentrated fire out-damages a team's repair of a system and pushes it
  past disabled → destroyed; dispersed/light fire is recoverable (and *shouldn't* sink a capital
  ship). **Repair rate is the balance lever** (tuned via R16); revisit DC if it proves unclear or
  stalls battles.

**Concussive family**
- R11. **Deferred.** Concussive (flak / proximity-detonation, anti-light / anti-missile) is
  parked until fighters / missiles make it relevant. Phase 3 instead goes *deeper* on kinetic
  via the AP/HE split (R2/R2b). Not in scope.

**Narration (legibility — the co-equal heart, §8/I1)**
- R12. **Module-status icon strip** beneath each ship blip is the primary, always-on
  legibility channel. One symbol per module type, **shown only when impaired**, colour-coded
  **yellow → red → dark-red** for damaged / disabled / destroyed (no icon when healthy → keeps
  the radar uncluttered). The player must read *which capabilities* a ship has lost, not just
  "how hurt" — this is the checkpoint gate.
- R13. **Combat-event seam (extend the existing one; add a stub sink):** a combat-event seam
  **already ships** — `BattleEvents` (scene-scoped subscribe/emit/reset) and the `ImpactEvent`
  sealed interface (`Ricochet` / `Deflect` / `Penetrate` / `ShipLost`) feeding the radar
  overlay and `BattleSoundEvents`. Phase 3 **extends/reconciles with this seam** (do *not*
  build a parallel system) so events carry `{ship, squadron, event-nature}` (e.g.
  system-disabled, system-destroyed, area burst / volatile cascade, ship sinking out), and adds a
  **console-logger sink** as a debug instrument and the foundation the future audio-messaging
  layer, sinking-out "moment", and FX plug into later. (Whether to extend `ImpactEvent`
  in place or introduce a sibling type is a planning question; reusing `BattleEvents` plumbing
  is not.)

**Roster & balance (in-scope Phase 2 carry-ins)**
- R14. **Two kinetic ammunition archetypes** exercise the model's contrast: **HE** (reliable
  surface damage; strips armour + kills exposed turrets; devastating once armour is compromised)
  and **AP** (inconsistent, deflect/fail-prone, but punches deep to criticals through weakened
  armour; poor vs light craft). Distributed across a small hand-authored fleet of contrasting
  ship roles (light/evasive vs heavy/deep-module). **Fleet-authoring invariant:** since there's
  no mid-combat ammo switching, any force expected to defeat thick-armour roles must field HE
  coverage (combined-arms is a composition property) — though AP-only fire still opens armour
  eventually via R5, just slowly. Breadth (concussive, beam, thermal, more roles) is later.
- R15. **Light-ship evasion stat** feeds the existing to-hit-vs-evasion check (R1),
  differentiating light vs heavy ship roles.
- R16. **Survivability / balance retune:** a TTK floor so battles last long enough for the new
  damage stories to be read and the icon strip / event stream to land.

**Sequencing (the legibility gate)**
- R17. **The §9 legibility checkpoint is a hard gate, not a retrospective check.** Land the
  **minimum narratable model first** — the per-module state machine (R7), the icon strip (R12),
  and the event seam (R13) over a *simplified* hit path — and clear the legibility checkpoint
  there. Only then layer the full AP/HE resolution (R1–R3), armour weakening (R4/R5), damage
  control (R10), and the two-texture loss model (R9). "Fix legibility before adding simulation"
  is thereby structural.

## Success Criteria
- A watching player can answer **"why did that ship die?"** from the radar view alone (icon
  strip + event stream), and the answer feels **earned and dramatic** — not "its HP hit zero".
- **Module-level damage is perceptibly different from an HP pool at the command layer** (the
  §9 checkpoint). If it isn't, narration or model depth is wrong — fix legibility before adding
  simulation.
- **Battles produce different stories run-to-run** (seeded RNG makes a given seed reproducible
  while seeds differ across runs).
- Secondary signal: *passivity / standing off* is *noticeably* less viable than in Phase 2 —
  killing now demands committing and sustaining pressure (strip armour R5, out-pace DC R10, push
  criticals to destroyed). Note this rewards **concentration**, not disperses it; the disperser
  against trivial focus-fire is **evasion** (R15) — mobile light ships are costly to hold under
  concentrated fire. (A full agency re-test still benefits from the deferred AI-competence fix;
  see Scope Boundaries.)

**Checkpoint scope (avoid declaring victory on the wrong question).** Phase 3's checkpoint is the
§9 *legibility + drama* gate: can you read why a ship died, does it feel earned, do stories vary.
It is **not** the Phase 2 agency re-test. Re-validating "the win was mine" is a distinct
post-Phase-3 step that also needs the deferred ship-AI-competence fix; Phase 3 only makes that
re-test *possible* (passivity now structurally costly), it does not resolve it.

## Scope Boundaries
- **Kinetic only, two ammo types (AP + HE).** Concussive deferred (more relevant alongside
  fighters / missiles); beam and thermal families deferred (§4); thermal stays `TODO` in
  `weapons.md`.
- **No ammunition mode-switching.** AP/HE as toggleable mid-combat ammo modes on heavier ships
  (time cost to swap) is a recorded *future* idea, not Phase 3 — archetypes are per-weapon now.
- **Heat system stays parked** (§4) — no heat/engineering-heat work. Data model must not
  preclude it but no heat code ships.
- **No magazine/fuel filler modules** (R6).
- **No hardcoded instant-kill rule** — permanent kills come from *destroying* criticals and
  volatile cascades (R8/R9), not a single magic-bullet rule.
- **No damage-report panel** in v1 (icons + event seam carry legibility); panel is a later
  add.
- **Sinking-out is a mechanical state transition**, not yet a "moment" — FX / loud callouts
  for it are deferred polish (they hook the R13 event seam).
- **Deferred command/AI carry-ins:** ship-AI competence fix (whole-fleet aggro on first
  contact) and cohesion formation shapes + per-squadron discipline stat (Phase 2 C3) stay
  command-layer work — out of Phase 3.
- **Validation fleet is hand-authored** in scenario data (full skirmish-setup UI = Phase 4).
- **No player-facing ship designer / module roster expansion** (Phase 4).

## Key Decisions
- **Depth + legibility are co-equal.** Depth is the project's core driver; legibility is what
  delivers the experience. Both are protected; neither is sacrificed for the other.
- **Fiction-grounded AP/HE split, not one mechanic with a dial.** Two ammo types with distinct
  resolution (AP: fuse-delayed, deep, fail-prone; HE: impact-detonate, surface, reliable) give
  real archetype identity, settle the geometry/reachability tension, and keep authoring
  stat-driven rather than a pure physics sim.
- **Hybrid armour (front/side/rear → geometry-derived per segment).** Balances "angle armour
  toward fire" legibility (Pillar 3) with real geometry-driven differences, and drops the
  illegible, authoring-heavy per-segment model originally imagined. Armour weakening (R5) is the
  combined-arms currency.
- **Capability-driven loss, two coupled textures (withdrawal vs permanent kill).** Disabled
  criticals → recoverable withdrawal (a DC-saturation tug-of-war); destroyed criticals + volatile
  cascades → permanent dramatic kill. Makes destroyed-vs-disabled load-bearing; honours "combat
  state is module state"; avoids a flotation/HP pool wearing a hat (§8/I2).
- **DC is the survival dial, saturable by concentration** — guarantees passivity-punishment
  structurally rather than hoping it emerges.
- **One area-burst primitive, source-placed** (AP fuse terminus / HE internal detonation /
  volatile-module destruction) — replaces the multi-module residual chain (and the earlier
  secondary-roll sketch); depth lives in AP penetration distance + the terminal burst.
- **Per-projectile seeded RNG** (§8/I3 lean) — cheap now, enables replay/balance tooling, free
  multiplayer hedge (§8/M2).
- **Extend the existing `BattleEvents`/`ImpactEvent` seam, console-logger sink** — defines the
  integration point for later audio/FX cheaply and serves as an interim debug tool.
- **Passivity-punishment is structural, not engineered-as-a-target** — falls out of armour
  stripping (R5), DC saturation (R10), evasion-differentiated roles (R15), and the AP/HE
  combined-arms contrast (R14).

## Visual Aid — kinetic hit resolution

```
shell hits ship ── to-hit (to-hit + rand vs evasion) ── miss ─▶ continue past, may hit others
   │ HIT → resolve vs struck armour segment (incidence + armour value/hardness), branch by ammo:
   │
   ├─ AP (fuse-delayed, deep) ───────────────────────────────────────────────
   │     ├─ incidence too shallow ─▶ DEFLECT (harmless)
   │     ├─ armour too thick for AP ─▶ no fuse, damage STRUCK SEGMENT only (little)
   │     └─ PIERCE ─▶ trace depth ∝ (shell damage) × (over-pen margin)
   │            ├─ terminus inside hull ─▶ AREA BURST (R3)
   │            └─ exits far side (very light armour) ─▶ TRUE OVERPEN (little/no dmg)
   │
   └─ HE (impact-detonate, surface) ─────────────────────────────────────────
         ├─ non-pierce (common) ─▶ AREA DAMAGE to armour segs (strip + kill turrets)
         └─ pierce (only if segment already compromised, R5)
                ─▶ trace random short depth ─▶ AREA BURST (R3), big payload

AREA BURST (R3): circle (r ∝ payload) → damage modules + WEAKEN armour segs in radius
   (placed by source: AP fuse terminus / HE detonation / volatile-module destruction R8)

module destroyed? ── volatile-destruction {area,strength}? ─▶ AREA BURST (cascade, R8)

LOSS (R9):  offline criticals (disabled+destroyed) > DC can hold ─▶ WITHDRAWAL
              ("sinking": dark icon, guns cease, uncommandable but STILL TARGETABLE, drifts off,
               timer → removed; counts toward owner's defeat, not instant win; disabled part recoverable)
            destroy criticals (DC-proof; esp. mid-withdrawal) / volatile cascade ─▶ PERMANENT KILL

DC (R10): damageControlTeams services damaged/disabled by repair-priority; saturable, NO hidden erosion;
          destruction is the monotonic ratchet (DC-proof); repair RATE is the balance lever (R16)
```

## Dependencies / Assumptions
- **This is a brownfield overhaul, not greenfield.** Phase 1/2 shipped substantial combat code
  the rewrite must reconcile with (verified against the codebase during review):
  - `KineticImpactResolver` **already implements** R1's to-hit / ricochet / penetration
    sequence (and velocity-decayed penetration, `currentPenetration = AP × currentSpeed/muzzleSpeed`).
  - Penetrating damage is currently routed by `ArcDamageRouter` (forward/rear/side **arc** →
    a fixed system type, with shuffled overflow), **not** a ray-cast against
    `InternalSystemSpec.bounds`. `bounds` exists on the spec but is **unused by combat** — R2/R3
    replace the arc router, and must not strand `Bullet.routeDamage` callers.
  - `InternalSystemType` has **only four values** (`REACTOR` / `MAIN_ENGINE` / `BRIDGE` /
    `KEEL`); `ShipSystems` keys systems by type (one-per-type). Weapons become `TurretConfig`,
    **not** damageable `InternalSystemSpec`s — so R6/R12/R14 weapon-as-module + weapon icons
    have no model backing yet.
  - `InternalSystem` has **no state machine, no repair, no recovery** (only computed
    `isDisabled`/`isDestroyed` booleans; "No recovery is possible") — R7 and R10 are net-new.
  - `ArmourStats` is **uniform** (hardness + density only); no facing profile, no defence
    value, no per-segment object, no weakening — R4/R5 are net-new.
  - **No concussive code exists** — R11 is a new family; `ProjectileStats` has no
    secondary-explosion / blast / concussive fields (R2/R8).
  - Loss is currently `isReactorDestroyed` **or** keel lift-failure — a single-system instakill,
    the pattern R9 replaces.
  - A combat-event seam already exists (`BattleEvents` + `ImpactEvent`) — see R13.
- Builds on merged Phase 1 (`project-radar-phase1-status`) and Phase 2 (squadron/command/AI
  foundation). JVM/desktop is the validated path; Android assemble needs compileSdk 37
  cmdline-tools.

## Outstanding Questions

### Resolve Before Planning
- (none — product decisions are resolved)

### Deferred to Planning
- [Affects R9][Technical/Tuning] Critical-system set; how disabled vs destroyed criticals
  combine into the offline-count withdrawal threshold; withdrawal timer length.
- [Affects R9][Technical] The new **`Withdrawing` lifecycle state** must decouple targetability
  from `Active` (today `isValidTarget()` is `lifecycle is Active`, and a non-`Active` ship both
  can't be shot *and* instantly triggers victory via `GameStateManager`). Withdrawing must be
  targetable + uncommandable, count toward the owner's defeat without an instant-win, and allow
  a DC claw-back to flip a not-yet-withdrawn ship back to `Active`.
- [Affects R2][Tuning] AP penetration-depth formula — the exact shape of depth ∝ damage ×
  over-pen margin, and the light-armour overpen tail cutoff. Playtest-tuned.
- [Affects R2b,R5][Tuning] HE pierce threshold — how compromised a segment must be before HE
  penetrates; HE random-depth distribution.
- [Affects R4][Technical] Robust front-vs-rear segment classification from geometry (normal
  alignment) — the flagged correctness risk for the hybrid armour model; behaviour at oblique /
  chord approach angles (avoid an exploitable hardness discontinuity at facing boundaries).
- [Affects R3,R8][Technical] Area-burst primitive: how the circle overlaps module bounds
  polygons + perimeter segments and composes with the v4 slot geometry; one primitive,
  three source-placements (AP / HE / volatile).
- [Affects R1,R3,R4][Technical/Blocking] **Coordinate-space reconciliation.** Bullets collide
  against the simple class rectangle (`hullBoundsForClass`), but slot/keel polygons (`bounds`)
  were authored for the old ~100×100 close-in view — burst placement (from a class-rectangle hit
  point) and slot/segment-overlap tests must share one frame (re-author or scale bounds), else
  bursts overlap the wrong geometry. The current contact point is a crude bullet-to-centre
  approximation, not a true surface point.
- [Affects R6,R12][Technical/Blocking] Turret-as-target substrate: turrets (`TurretConfig`) have
  no bounds polygon and no HP/state, so bursts can't overlap them and icons/events can't track
  them. The weapons-as-system decision must supply both, or turret coverage is scoped out of v1.
- [Affects R7,R10][Technical] Where the per-tick state-machine + DC/repair servicing runs in the
  Kubriko update loop, the repair-per-ms rate, and its **ordering vs the existing
  reactor/keel instakill** in `updateLifecycle` (so a DC claw-back isn't pre-empted same-frame).
- [Affects R12][Design/Technical] Icon-strip layout — max simultaneous icons + overflow rule,
  screen-anchored vs heading-rotated placement, repair-complete and sink-out transition
  feedback, and legibility at mobile icon scale (§8/M1 — decide what gets touch-tested).
- [Affects R5,R12][Design] Whether weakened armour is represented on the blip at all, or stays
  invisible until a facing fails.
- [Affects R13][Design] Event-burst ordering/throttle/priority — a single salvo can resolve many
  state-change events per tick; the seam's contract should not assume a flat stream.
- [Affects R16][Tuning] TTK-floor target, and the DC repair-rate vs incoming-DPS balance that
  keeps DC a *dial* (saturable) rather than an off-switch (immortality) — the explicit risk to
  tune against.
- [Affects R6][Technical] Module roster v1 — which key + auxiliary systems earn a slot in the
  validation build (overlaps §8/S4; only the minimum to exercise the model).
- [Affects R3][Verify] Confirm against current code that abandoning the multi-module residual
  chain doesn't strand existing callers (`ArcDamageRouter`, `Bullet.routeDamage`); scope the
  `weapons.md` rewrite.
- [Affects R6,R12,R14][Technical] Will weapons become damageable `InternalSystemSpec` instances
  (with `bounds`) or stay `TurretConfig` with a parallel damage/status model? And how are
  multiple modules of the same type represented, given `ShipSystems` keys by type today?
- [Affects R13][Technical] Does the event seam extend `ImpactEvent` in place or add a sibling
  type? (Reusing `BattleEvents` plumbing is settled; the type shape is not.)
- [Affects R1,R2,R2b][Technical] Per-projectile seeded RNG scheme — which draws (to-hit,
  deflect/incidence, AP depth variance, HE random depth, burst placement) consume the
  deterministic stream so a seed is reproducible? (Today's resolver defaults to `Random.Default`.)
- [Affects R3,R8][Perf] Area-burst overlap tests against every module bounds polygon + armour
  segment run in the Kubriko update hot path; needs a perf budget for dense battles.

## Next Steps
-> `/ce:plan` for structured implementation planning.

**Sequencing is a requirement, not advice — see R17:** plan the minimum narratable model and
clear the legibility checkpoint *before* the full AP/HE / armour / DC / loss simulation.
