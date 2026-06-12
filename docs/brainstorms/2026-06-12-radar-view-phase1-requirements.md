---
date: 2026-06-12
topic: radar-view-phase1
---

# Radar View — Phase 1: The Plot Comes Alive

## Problem Frame

Phase 1 of the validation path in `docs/game_design.md` (§9). The v1 prototype's literal
top-down rendering never resolved the tension between realistic engagement ranges and a
readable battlefield. The radar presentation bet (§6 of the design doc) attacks the
representation instead of the numbers: render the *existing* battle simulation as a naval
tactical plot — vector symbology, tracks, and trails — and retune speeds to experiential
anchors. Two AI fleets fight; the player only watches.

**The phase question:** does watching two fleets maneuver and trade salvos in this
presentation, at this tempo, feel tense and legible — something you'd lean toward?

**The checkpoint:** if no amount of symbol-language iteration makes it compelling, the radar
bet fails and presentation is reframed before anything is built on top. A failed checkpoint
stops forward motion; it does not proceed to Phase 2.

**Checkpoint guard:** symbology iteration is a *bounded process*, not open-ended polish —
identify the symbol taxonomy needed (classifications and unique items within each), choose
an appropriate asset per case, and gate each pass through human design review. Symbology is
subordinate to core ship functionality; if iteration starts tar-pitting, that gets flagged
rather than ground through.

Context scan confirmed the codebase is well-positioned: ships are already vector-drawn
polygon paths, `DebugVisualiser` already draws range rings and velocity vectors, and
Kubriko's actor pattern separates `update()` from `draw()` — this phase is a new
presentation layer, not a simulation refactor.

## Requirements

**Presentation layer**

- R1. The radar view **replaces** the literal ship rendering as the game view. Literal
  rendering is parked, not deleted — it returns later as the close-in squadron view
  (design doc §6). The existing debug visualiser remains available as a dev overlay.
  In the interim the literal renderer is treated as **effectively dead code** (a worked
  prototype for the future close-in view); planning may move it to a separate module so
  active vs parked code stays unambiguous.
- R2. Visual voice: **modern tactical display** baseline (dark field, crisp symbology),
  with latitude for anachronistic WW-era stylisation to match the setting's hybrid tech
  level. Clarity of symbology is the overriding criterion; styling never trades against
  legibility.
- R3. All radar colours come from a **centralised, tokenised theme** (field, friendly,
  hostile, trails, events, etc.). Swapping the entire palette must be a data change, so
  visual experiments are cheap. Player-facing theme customisation is a noted future
  possibility, not built now. Acceptance check: a full palette swap is demonstrated by
  editing theme tokens only. (This is new, small infrastructure — no colour-token
  structure exists in the game layer today.) Module shape: `:components:design` declares
  the battle-theme colour *interface*; theme implementations/values can live elsewhere —
  keeping the door open to in-app tuning via a settings screen, with the game loading the
  active battle theme.
- R4. Camera: **pan + zoom over one continuous plot** (current viewport freedom retained).
  Symbology renders at constant screen size while positions, ranges, and distances scale
  with zoom — map-app behaviour, not sprite scaling. (The implementation mechanism is a
  genuine open decision, not solved scope — see Deferred Questions.)

**Symbology v1**

- R5. Ship class icons: distinct icon shape per ship class, team-coloured, rotated to the
  ship's heading. A ship class with no assigned icon renders a generic default shape
  (never a crash or a blank).
- R6. Velocity vectors: a line from each ship icon showing course and speed at a glance.
- R7. Ship movement trails: fading historical track behind each ship. Trail duration,
  sample interval, and fade curve are tuning parameters; history retention gets an upper
  bound set in planning with mobile memory in view.
- R8. Weapon range arcs/rings: engagement envelopes, shown via a **global toggle
  affecting all ships**. The toggle lives in a display-layers icon group in the
  bottom-right corner, designed to be extensible to other render layers later; the icon
  group is a self-contained component so repositioning it in later iterations is cheap.
  Per-ship selection is Phase 2 territory.
- R9. Projectiles render as **individual blips with gradient line trails** indicating
  course and velocity. (Simulation keeps individual projectiles; no salvo aggregation.)
- R10. Impact event markers: visually distinct symbols/flashes for at least ricochet/
  deflection vs damaging hit vs ship loss. Driven by the existing impact *outcomes*
  (`ImpactOutcome` ricochet/deflect/penetrate), which today are resolved and consumed
  inline in the projectile impact path with **no observable event** — Phase 1 adds a thin
  emission hook at the resolution site (display plumbing only; no change to resolution
  logic). Ship loss can use the existing ship lifecycle callback. Markers are
  **world-space**, attached at or near the impacted actor. (A screen-space player
  notification system — for off-screen events and non-actor-specific status — is a noted
  future idea space, not Phase 1 scope.)
- R11. Ship status decoration: minimal damaged/disabled indication on the icon, mapped
  from whatever damage states the current model exposes (e.g. the lift-failed drift
  state). No new damage simulation.

**Timescale retune**

- R12. Ship motion and projectile flight are retuned **independently** as fictional speeds
  against the experiential anchors from `docs/game_design.md` §6:

  | Experiential target | Anchor |
  |---|---|
  | Battle duration | ~5 minutes |
  | Salvo flight time at typical range | 2–6 s (visible, dread-inducing) |
  | Meaningful squadron repositioning | 30–60 s |
  | "Losing the fight" → "lost" window | 30–90 s |

- R13. Anchors are tuning targets, not hard requirements. Final numbers and the feel
  rationale are recorded (playtest notes + updates to the anchors in the design doc if
  they move). Phase 1 owns the **first locked pass** of these numbers; later phases may
  revise them, updating the design-doc table whichever way they move.

**Evaluation harness**

- R14. AI-vs-AI battles are watchable end-to-end with zero player input, launched through
  the existing scenario-builder path. First pass: **a single representative mixed-fleet
  engagement** — the focus is ship interactions and combat feel; authoring additional
  scenarios is later work. Note: the existing launch path
  unconditionally installs an `InputController` for player-team ships — spectator battles
  must disable/bypass ship selection and destination input so pointer interaction is
  pan/zoom only. Battle resolution uses the existing game-result overlay and the existing
  return-to-scenario-builder flow (no new end-of-battle UI), with a brief settle window —
  animations resolve and the plot settles — before the overlay appears.
- R15. Time controls as a dev affordance: pause plus speed multipliers (0.5× / 1× / 4×)
  to make timescale tuning efficient. Time controls scale the **simulation rate only** —
  the experienced speed of entities relative to each other is unchanged; fictional speeds
  (R12) are tuned independently of the engine-level timescale. UI: an icon set in the
  top-right corner next to a pause-menu icon, grouped as a self-contained component so it
  can be repositioned cheaply later.
- R16. Checkpoint evaluation is captured as a playtest-notes document
  (`docs/playtest-notes/`) recording the verdict against the phase question, and the
  outcome is folded back into `docs/game_design.md` per its maintenance rule. The verdict
  must **attribute cause**: a disappointing watch could be the presentation, the timescale
  tuning, or BasicAI being dull to watch — the retune and the AI are confounding variables
  alongside the presentation bet, and the reframe decision depends on which premise
  actually failed.
- R17. Mobile is **designed for, not prioritised**: avoid choices that would be hard to
  realise on mobile (symbology sizing, touch-feasible controls), but first-pass testing is
  desktop. An Android sanity pass before the checkpoint is desirable, not a gate
  (design doc M1).

**Sound events**

- R18. A thin **sound-event framework**: presentation call sites fire named sound events
  (e.g. salvo fired, penetration, ricochet, ship loss); the framework **no-ops when no
  asset is assigned** to an event and makes unassigned events easy to inventory. Playback
  goes through Kubriko's audio manager. Selecting actual sound assets is optional polish
  within Phase 1 — the framework exists so "too cold" can't be silently caused by unbuilt
  audio, and so adding sounds later is data work, not plumbing work.

**Architecture pre-work**

- R19. A **bounded cleanup of the game module's api/impl separation** precedes (or is the
  first unit of) implementation. The current boundaries are muddied, particularly in the
  game feature, and building the radar layer on top would double down on that. Scope the
  cleanup by this document's keep/park/replace decisions — sim core: keep; literal
  renderer: park as dead code (possibly its own module, per R1); radar layer: new. A
  tidy-up with an eye to what's kept vs replaced, not a rewrite.

## Success Criteria

- The dev, viewing without the debug overlay, can read the battle from the plot alone:
  which side is which, who is closing, who is firing, who is winning. (Dev-judged proxy —
  a genuinely fresh viewer is a bonus, not a gate.)
- Salvos are visibly in flight long enough to create anticipation (the experiential
  outcome the R12 salvo-flight anchor targets; final numbers per R13).
- Hits, deflections, and ship losses each register as distinct, noticeable moments.
- The checkpoint verdict (pass / iterate / fail-and-reframe) is recorded with playtest
  notes, not left implicit.

## Scope Boundaries

- **No player commands or ship selection** — Phase 2 owns the command layer.
- **No structural damage-model changes** — Phase 3 owns impact depth; R10/R11 only
  *display* existing outcomes and states (plus R10's thin emission hook). Numeric balance
  tuning (damage values, durability, accuracy/spread) **is** in scope where needed to hit
  the battle-duration and losing-window anchors — what Phase 3 owns is structural change
  (sectional armour, penetration flow, module crits), not number tweaks.
- **No field dressing** — grid lines, battle-space boundary, and scale reference are
  deliberately deferred (re-evaluate after watching real battles; minimal field dressing
  is the first fallback option if legibility problems appear).
- **No close-in squadron view** — deferred mitigation per design doc §6.
- **No terrain, no music, no salvo display aggregation, no player-facing theme picker.**
  Sound *assets* are optional (the sound-event framework itself is in scope per R18).
- Tactical-pause as a *player* mechanic (design doc T4) is not decided here; R15 is a dev
  affordance only.
- Radar symbology is **purely graphical** in Phase 1 — no rendered text labels in the
  radar layer. If any human-readable text becomes necessary, it follows the
  strings.xml / `LFRes.String` convention from `CLAUDE.md`.

## Key Decisions

- **Replace, don't toggle, the literal rendering**: the radar view must be evaluated as
  *the* game, not compared side-by-side into indecision. The literal renderer is kept as a
  parked worked prototype for the future close-in view but treated as effectively dead
  code in the interim (it will need rework against the retuned speed regime when revived).
- **Individual blips + gradient trails over grouped salvo tracks** (design doc T2,
  display side): at the retuned timescale, blip density itself communicates weight of
  fire; grouping remains available later as a display optimisation if dense battles
  don't read or don't perform.
- **Map-app camera (constant-size symbology)** over fixed frame or scale-everything:
  keeps multi-km ranges honest while icons stay legible at any zoom; best fit for both
  desktop richness and mobile readability.
- **Tokenised theme from day one**: a small upfront build (no token infrastructure exists
  yet), justified because it enables the rapid palette iteration the visual-voice
  exploration needs, and keeps the customisation door open.

## Dependencies / Assumptions

- Rendering/simulation separation is real (verified: `Ship.kt` draws hull paths in
  `draw()`; `DebugVisualiser.kt` draws vectors/rings; Kubriko constraints doc mandates
  the split). The radar layer is new draw code, not a sim refactor.
- Kubriko clips actor drawing to `body.size` and draws in body-local space — the
  constant-screen-size symbology of R4 needs a deliberate mechanism (see deferred
  questions); the constraint is verified in `docs/ai_kubriko_constraints.md`.
- No position-history tracking exists today (verified) — trails (R7) add new state.
- No hit-event channel exists today (verified: `ImpactOutcome` is resolved and discarded
  inline in the bullet impact path; the only existing hook is `Ship.onLifecycleTransition`,
  a single nullable callback already used by game-state bookkeeping). R10's emission hook
  is a small, deliberate touch to combat code — the one scoped exception to "no sim
  changes".
- **Unverified assumption:** Kubriko exposes a usable time-scale hook for R15's speed
  multipliers. If not, the fallback is scaling `deltaMs` before it reaches actor updates —
  and no single central hook for that has been verified either; the fallback may need a
  wrapper at the actor-update boundary rather than a one-line change.

## Outstanding Questions

### Resolve Before Planning

- None.

### Deferred to Planning

- [Affects R4][Technical] Mechanism for constant-screen-size symbology under zoom:
  zoom-compensated drawing inside actors vs a screen-space radar layer that queries actor
  state. (The `body.size` clipping constraint and `DebugVisualiser`'s existing approach
  inform this.)
- [Affects R15][Needs research] Does Kubriko's `StateManager`/game loop support a
  game-speed/timescale modifier natively? If not, options are a multiplier applied to
  `deltaMs` in every actor's update, or an actor base class that respects a timescale
  modifier.
- [Affects R8][Technical] Range-arc affordance (global toggle vs per-team) and which
  range(s) to draw — max turret effective range already exists via
  `ProjectileStats.effectiveRangeM()`.
- [Affects R5, R10][Design] Icon and event-marker shape language (NTDS-inspired vs
  bespoke) — expected to be iterated visually during the build under R2's clarity rule,
  not specified up front.
- [Affects R10][Technical] Mechanism for surfacing impact outcomes to the radar layer
  (callback vs flow vs transient marker actors), and whether `Ship.onLifecycleTransition`'s
  single-subscriber slot must become multi-subscriber for ship-loss markers.
- [Affects R11][Technical] Inventory of damage states the current model actually exposes
  for status decoration.
- [Affects R7, R9][Technical] Trail length/fade and blip-trail parameters — pure tuning;
  candidates for theme/config tokens.
- [Affects R7, R9][Needs research] Efficient trail rendering: check whether Kubriko's
  particle system or other existing tooling covers this; consider drawing projectiles +
  trails via a shader in a single GPU call rather than per-actor draw overhead.
- [Affects R10][Design] `ImpactOutcome.Miss` is an evasion roll after contact — at plot
  zoom it should read as a near miss; watch that a blip passing through an icon doesn't
  read as a rendering bug.

## Next Steps

→ `/ce:plan` for structured implementation planning.
