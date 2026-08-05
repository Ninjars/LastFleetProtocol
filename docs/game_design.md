# Last Fleet Protocol — Core Design Document

**Status:** Active — v3 ("Fleet Admiral foundations"), 2026-08-02.
**Supersedes:** the v1 prototype framing previously in this file, and the sequencing in the
old core-gameplay roadmap brainstorm (2026-04-24; removed in the 2026-07-04 docs cleanup —
git history preserves it).
**Companions:** `docs/ship.md` and `docs/weapons.md` remain the detailed mechanics references;
where this document conflicts with them, this document wins and they get updated (same rule as
the old CCD-4: docs never silently rot).

> **Where we are (2026-08-02).** The radar, command-model, and impact-model phases have shipped.
> Battleplan experiments proved that physical concentration can change outcomes, but also exposed that
> doctrine win-rate tuning is premature while autonomous formations, evasion, fire control, and reaction
> time remain incoherent. **Current phase: Foundation A — Autonomous Combat Foundation**
> (`docs/plans/2026-08-02-001-feat-autonomous-combat-foundation-plan.md`). The roadmap in §9 supersedes
> the pending work in the July battleplans brainstorm and implementation plan.

---

## 1. Vision

You are a fleet admiral, not a helmsman. Two fleets of flying warships meet in a pitched
skirmish that resolves in about five minutes. You watch the engagement through something like a
naval combat-information-center display: vector graphics, ship icons with class and status
markers, movement tracks, engagement-range arcs, salvo traces. You issue broad, strategic
orders — push the flank, hold at range, concentrate fire on the wounded battleship — and your
ships execute them with autonomous intelligence. Damage is not a shrinking health bar; shells
trace real paths through hulls, knock out turrets and engines and magazines, and ships
gradually lose fighting capability until they sink out of the engagement or explode.

The fantasy is the *weight of command*: reading a developing battle, making a handful of
consequential decisions, and watching well-designed ships fight well.

### Scope: Skirmish mode

We are building the **skirmish mode** of a notionally larger game. Three surfaces, in order of
importance:

1. **The Battle** — a pitched fleet engagement between two sides. This is the product.
2. **Skirmish Setup** — choose ships per side, assign them to squadrons, position them, set
   initial parameters, launch. (Grows out of the existing scenario builder core.)
3. **Ship Designer** — customise ship loadouts within a constrained, section-based system.
   (Grows out of the existing ship builder, with a deliberately reduced design surface.)

Everything else — campaign, progression, economy, multiplayer — is out of scope and should not
shape architecture decisions beyond "don't actively preclude it."

---

## 2. Why the reframe — learnings from prototype v1

The first prototype iterations got bogged down. The specific lessons, so we don't relearn them:

1. **Free-form ship authoring was a tar pit.** Letting players (and devs) draw arbitrary hull
   polygons and free-place modules created a massive design and balance surface area, and most
   of the iteration effort went into authoring tooling rather than gameplay. The v4 slot system
   was the first correction; this document completes it by constraining hull shape itself
   (pre-defined sections, see §3).
2. **Feel was never validated before structure.** The old roadmap sequenced data-model and
   tooling work (asset export, scenario builder, slot refactor) ahead of the "is this actually
   fun?" checkpoint. Items A–D shipped; the feel checkpoint kept slipping. The battle still
   reads as two clumps of sprites slugging at awkward middle-distance — neither the intimacy of
   close combat nor the sweep of fleet action. **The new validation path (§9) puts presentation
   and command feel first.**
3. **The rendering scale problem was treated as a tuning problem.** "Make the ships smaller /
   the map bigger / the zoom wider" never resolved the tension between realistic engagement
   ranges and a readable, charming battlefield. It is a *representation* problem: a literal
   top-down sprite view cannot show 10 km engagements and 100 m ships simultaneously. The radar
   presentation (§7) attacks the representation, not the numbers.
4. **Dev tooling has gravity.** The ship builder accumulated authoring UX debt (see
   `docs/playtest-notes/2026-05-24-shipbuilder-scenario-builder-manual-test-findings.md`)
   because it was one mixed surface serving authoring, assembly, and testing. Tools get built
   to the minimum that serves the current validation question, and no further.

What v1 got **right** and we keep: the api/impl module discipline, the Kubriko simulation core,
physically-simulated movement with mass and momentum, the v4 slot data model, the kinetic
projectile model with drag and velocity-decayed penetration, and the scenario-composition core.

---

## 3. Pillar 1 — Ships are customisable, within a sectional grammar

### The model

- **Hulls are assembled from pre-defined sections.** A ship class defines an ordered sequence
  of section *sockets* (e.g. bow / midship / stern for a destroyer; bow / forward / midship /
  aft / stern for a battleship). A small gunship might have two sockets, a battleship five.
- **Each socket accepts a small set of interchangeable section variants.** A "gun bow" carries
  two medium turret slots; an "armoured ram bow" carries one turret slot and heavy frontal
  armour; a "sensor bow" carries utility module slots and a fire-control bonus. Variants are
  where specialism lives.
- **Sections carry the slots.** Each section variant declares its module slots and turret
  slots (count, size, firing arcs, position). Players never place slots — they pick sections,
  then fill slots with modules and weapons.
- **The trade-off structure is the point.** Section choice trades armament vs. armour vs.
  utility per zone of the ship; slot filling trades within that envelope. Two layers of choice,
  both bounded, both legible.

### Relationship to the existing v4 slot system

The v4 data model survives almost intact: a *section* is an exterior part (today's
`PlacedHullPiece` / `PlacedKeel`) that declares `SlotDefinition`s, and a design records
`SlotAssignment`s against placed parts. What changes:

- **Assembly grammar replaces free placement.** Instead of polygons placed anywhere, a ship
  class defines socket sequence + which section variants fit each socket. Section geometry is
  authored once (dev-side), then snapped into sockets.
- **The Keel concept generalises.** Today the Keel owns the mandatory reactor slot; in the
  sectional model that likely becomes a property of a specific section (e.g. the midship /
  engineering section). Whether "Keel" remains a distinct part type or becomes "the section
  that carries lift + reactor" is an open question (§8).
- **The dev ship builder narrows.** Its polygon tool remains the dev path for authoring
  section geometry and slots. The player-facing experience is a separate, far simpler surface:
  pick class → pick sections → fill slots. The playtest-notes mode-split recommendation
  (part authoring / assembly / equipment authoring) maps directly onto this.

### Deliberately out

- Player-authored hull outlines. Gone, permanently, for skirmish mode.
- Free module placement. Gone (already removed by v4).
- Crew, captains, morale, XP (in `docs/ship.md`) — deferred indefinitely; remove from active
  mechanics docs when next revised.

---

## 4. Pillar 2 — Detailed impact model

(Conceptually inspired by World of Warships / World of Tanks armour penetration; inspiration,
not implementation model.)

### The model

The existing `docs/weapons.md` kinetic flow is the right backbone and most of it stands:

1. **Hit determination** — projectile path vs. hull, with accuracy/evasion modifiers.
2. **Ricochet check** — angle of incidence vs. armour hardness. Shallow hits glance off.
   This is what makes *facing* a tactical verb (see Pillar 3: ships angle armour toward fire).
3. **Penetration check** — armour piercing (decayed by velocity over range) vs. armour values.
4. **Internal line trace** — a penetrating round draws a line through the ship's interior and
   damages the modules it crosses, in order, with residual damage carried forward and
   overpenetration out the far side.

What the reframe **changes in emphasis**:

- **No abstract ship hit-point pool.** A ship's combat state *is* the state of its modules.
  Loss happens through accumulated capability damage: turrets silenced, engines crippled, fire
  control blinded — or catastrophically, through secondary explosions (magazine, reactor).
- **Critical hits are the dramatic currency.** The damage model should be tuned so that most
  hits do attritional module damage, and a meaningful minority produce *events*: a magazine
  detonation, a steering jam, a reactor scram. Events are what the radar view surfaces loudly.
- **Ships "sink" out of the engagement.** The setting is flying battleships: sufficient
  accumulated damage (lift loss? engineering casualties? — open question §8) causes a ship to
  drop out of the battle plane and disengage, removed from play without exploding. This gives
  battles a second loss texture besides detonation, and gives crippled ships a story.
- **Directional armour matters.** Per-section, per-facing armour weight is what gives section
  choice and AI facing behaviour their meaning. The v1 fallback of uniform hull armour
  (old roadmap item E) is rejected — directional armour is core, not polish.

### Deliberately deferred

- **Heat as a disabling mechanic.** The original space-setting heat system (`docs/ship.md`
  §Heat Management) is explicitly parked. The design space of "alternatives to shooting ships
  to death" is real and attractive — *after* the core shooting loop feels satisfying. The
  data model shouldn't preclude it (modules already have active/disabled states), but no heat
  work happens before the §9 checkpoints pass.
- Beam and Thermal weapon families — kinetic and concussive first.
- Damage control / repair behaviour — decide during the impact-model phase whether a minimal
  version is needed for pacing (so early crits don't snowball every battle identically) or
  whether it waits.

---

## 5. Pillar 3 — Player interactions are limited and strategic

### The model

> **Fleet-Admiral authority reframe (2026-08-02).** The Phase-2 fleet-relative squadron commands
> remain useful implementation vocabulary and diagnostic controls, but they are no longer the target
> player altitude. The intended product surface is **admiral goals to divisions; autonomous tactical
> execution below them**. This supersedes the pending command expansion in the July battleplans plan.

- **The admiral commands divisions through strategic goals.** A goal describes an intended enemy,
  position, role, or outcome and a risk posture. The admiral coordinates across divisions and changes
  their goals when circumstances demand; they do not steer ships or continuously plot squadron paths.
- **Divisions own tactics.** A division chooses its tactical path, target priorities, squadron
  commitments and recalls, regrouping, and preservation response while pursuing the goal. A battleplan
  provides the opening goal set; it is not a standing coordinator that competes with the admiral.
- **Squadrons and ships make the order look intelligent.** Squadrons maintain role-aware formation
  intent through contact. Ships handle station-keeping, bounded evasion, weapon-suitable fire control,
  threat-facing, and self-preservation, then re-form when the local need ends.
- **Authority is symmetric between human and AI admirals.** Both consume the same division state and
  decision events and issue the same goal vocabulary. A fleet without an active admiral still fights
  through local division judgement, but cannot redistribute forces or create cross-division schemes.
- **Decision moments are visible.** Goal completion, infeasibility, commitment, regrouping, initiative,
  and preservation requests are battle events with division-anchored cues. They are the prompts around
  which a human or AI admiral acts.
- **One strategic surface across input devices.** Mobile and desktop may expose different inspection
  density, but neither gains per-ship or continuous squadron move-and-attack control as a substitute for
  autonomy.

### Decision cadence (the pacing contract)

A 5-minute battle should contain roughly **8–15 meaningful player decisions** — an order every
20–40 seconds, clustered around developing situations (contact, first blood, a flank
collapsing). Between decisions, the player is *reading* the battle. This number is the tuning
anchor for AI competence: if the player is ordering more often, ships are too dumb; far less
often, the game is an auto-battler.

### Existing assets

`BasicAI`, Phase-2 squadron orders, and the first battleplan interpreter are implementation seeds and
diagnostic seams. They are not acceptance authorities: per-ship override and continuous squadron
command are not goals, and the existing battleplan must relinquish recurring tactical coordination to
divisions before Fleet Admiral agency can be judged.

---

## 6. Pillar 4 — Combat feel: the radar view and the timescale

### The presentation bet

Primary view: a **naval command display aesthetic** — vector graphics on a muted field.
Terrain and navigable space as boundary lines and tinted regions; ships as class-coded icons
with heading, velocity vector, and status decorations; movement trails; engagement-range arcs;
salvos as tracked clusters in flight; events (penetration, magazine explosion, sinking) as
distinct, loud symbol-language moments.

Why this is the right bet to *test first*:

- **It dissolves the scale problem.** Radar displays exist precisely to make sparse,
  long-range situations legible. Icons need not be to-scale; ranges can be honest.
- **It matches the fantasy.** The player is an admiral at a plot table, not a camera drone.
- **It is cheap and ownable for a solo dev.** Vector iconography and line-work can look
  *deliberate* and stylish without an art team. A distinctive UI voice (phosphor glow? plotting
  table? annotated chart?) is achievable; a charming literal battlefield at this scale is not.

Known risk (stated upfront): **too abstract, too cold, too far from the action.** Mitigations
to explore in order: (1) make the symbol language expressive and dramatic — events should
*feel* loud through animation, sound, and annotation, the way a torpedo warning cuts through a
CIC; (2) a toggleable **close-in squadron view** reusing the existing literal Kubriko
rendering — battle damage, salvo launches, impacts — as a "spectate" lens, not a command lens.
The close view is a *deferred mitigation*, not part of the first validation slice. If the
radar view alone can't carry feel, that's a checkpoint finding (§9).

### The timescale (this is a real design problem, not a tuning detail)

Goals in tension: realistic multi-km engagement ranges; a ~5-minute battle; dynamic,
Age-of-Sail-recalling formation movement; salvos the player can *see coming*.

A single uniform time-compression factor cannot satisfy these. Worked example: compress time
~15× so a 30-knot fleet crosses a 10 km field in ~45 game-seconds (nicely dynamic) — but an
800 m/s shell then crosses the same field in under one game-second, invisible. Compress less,
and movement is glacial.

**Therefore: ship motion and projectile flight are tuned independently as *fictional* speeds,
anchored to experiential targets, and we stop pretending there's a single real-world clock.**
Anchor numbers, first tuned and validated in Phase 1 (outcome:
`docs/playtest-notes/2026-06-15-radar-phase1-checkpoint.md` — salvo flight times
land in the 2–6 s band, ship motion within the 30–60 s reposition window):

| Experiential target | Anchor |
|---|---|
| Battle duration | ~5 minutes |
| Player decision cadence | every 20–40 s |
| Salvo flight time at typical range | 2–6 s (visible, dodge-relevant, dread-inducing) |
| Meaningful squadron repositioning (e.g. cross half the field) | 30–60 s |
| Time from "ship starts losing a fight" to "ship lost" | 30–90 s (time to react, not insta-delete) |

The radar presentation helps here too: salvo *icons* tracked over multi-second flights are
natural radar language (and recall the missile-track footage inspiration), in a way that
literal shell sprites never were. Whether individual shells aggregate into salvo objects for
simulation, or only for display, is an open question (§8) with real implications for the
impact model.

The existing physical-plausibility tuning work (`docs/playtest-notes/2026-05-01-cruiser-baseline.md`,
projectile drag closed-forms in `docs/weapons.md`) remains valid machinery — what changes is
that the target numbers now come from the experiential anchors above, not from real-world
plausibility (the old "R4 plausibility target" is retired as a goal in itself).

> **Phase 1 outcome (2026-06-16):** the radar presentation carries legibility and
> the engagement shows promise — Phase 1 passes (proceed). Battle *duration* is not
> yet reliably ~5 min: heavy-vs-heavy duels stalemate (shells orbit out of range /
> fail to penetrate), and the realistic class collision sizes lower hit rates. That
> tempo work is structural — projectile penetration, an AI disengage/commit
> behaviour, and a possible ship-evasion stat — and carries into Phase 2–3 rather
> than blocking the radar bet. See the checkpoint note for the full verdict.

---

## 7. What carries over, what is cut

### Keep (with reorientation)

| Asset | Disposition |
|---|---|
| Kubriko simulation core, physics movement model | Keep. Retune to experiential anchors. |
| v4 slot data model (`SlotDefinition`/`SlotAssignment`) | Keep. Extend with section/socket grammar. |
| Kinetic/concussive projectile + drag + penetration decay | Keep. Feeds the impact model phase. |
| Scenario builder composition core | Keep. Becomes Skirmish Setup's foundation. |
| Dev ship builder polygon tooling | Keep as dev-only section-authoring tool. |
| `BasicAI` | Keep as seed of ship-level autonomy. |
| Literal top-down ship rendering | Keep, demoted: future close-in squadron view. |

### Cut or parked

| Item | Status |
|---|---|
| Player-authored hull polygons | Cut permanently from skirmish scope. |
| Abstract ship HP pool as loss condition | Cut — module-state is the loss model. |
| Heat management | Parked until core shooting loop validates. |
| Beam/Thermal weapons | Parked (kinetic + concussive first). |
| Crew/captains/morale, boarding, ramming | Parked indefinitely. |
| Old roadmap items E/F/G as specified | Superseded — re-derived through §9 phases. |
| Terrain + structures (old item F) | Parked. Radar view makes terrain attractive later (coastlines and channels are great radar-language), but it is not needed to validate the core loop. |
| Per-ship player override commands (old item G) | Cut — squadron-level command instead. |
| Strike-craft & missile command verbs (bomber waves, fighter screens, missile salvos) | Future command-vocabulary horizon (Phase 2 brainstorm "Tier 3"). Documented to revisit in a later content phase; needs new sim entity classes — no code references in skirmish-core scope yet. |

---

## 8. Open questions and key tensions

The things that need deepening before or during implementation. Grouped; each is a candidate
for its own brainstorm when its phase (§9) comes up. **Bold** = highest leverage.

### Presentation & timescale (Phase 1 questions)

- **T1. Can the radar view carry charm and drama alone?** The central aesthetic risk. What is
  the visual voice (phosphor CIC, paper plot, modern glass cockpit)? What makes an event feel
  loud? Prototype answers this; no amount of doc-work does.
- **T2. Salvo abstraction.** *Resolved (2026-07-04,
  `docs/brainstorms/2026-07-04-t2-salvo-aggregation-decision.md`):* **individual
  per-projectile simulation is the model**; statistical salvo objects are rejected — the
  Phase 3 impact model's currency (incidence-angle ricochet, drag-decayed penetration,
  burst placement, per-projectile to-hit latch, seeded replay) is per-shell geometry, and
  aggregation would fake all of it. The "grouped display" half resolved by lighter means:
  Phase 1's individual blips + velocity-gradient tails carried salvo legibility without
  clustering. Surviving concern is performance only (~70–210 concurrent bullets in a hot
  9v9, no pooling/broad-phase): if measurement shows projectile cost dominating, the
  mitigation ladder is semantics-preserving optimizations only. Revisit aggregation solely
  as a *new-weapon-type* question (Tier 3 massed missiles/strike craft), not a reopening.
- T3. Does the battle need a camera at all (pan/zoom over one continuous plot), or
  fixed-frame with the whole engagement always visible? Mobile readability pushes toward
  mostly-fixed; multi-km ranges push toward zoom.
- T4. Time controls: pause-and-order? Slow-mo during salvo impacts? A 5-minute real-time
  battle on mobile may need a tactical-pause affordance; this interacts with decision cadence.

### Command & AI (Phase 2 questions)

> **Resolved in the Phase 2 brainstorm (2026-06-16,
> `docs/brainstorms/2026-06-16-command-phase2-requirements.md`).** Summary below; the brainstorm
> is the authority for the detail.

> **Command-model reframe (2026-06-20).** C2's *command surface* below was superseded by the
> fleet-relative model (§5; `docs/plans/2026-06-20-001-feat-fleet-relative-command-model.md`): orders
> became broad, fleet-relative (Ready/Hold/Assault/Attack-Flank/Withdraw, geometry-derived targets) and
> the explicit commit seam became **contact-driven engagement** (a combat state, not an act). C1 (the
> agency line) stands; C3/C4 stand.

- **C1. The agency line.** *Resolved (stands):* agency = **force geometry + commitment timing** — where
  squadrons are pointed, and *when* to commit / hold / withdraw on a live read of the battle. Under the
  reframe, commitment timing is expressed by *which order* you give (Assault/Attack-Flank vs Hold vs
  Withdraw) rather than a separate Engage tap. The ship-AI's competence ceiling is set so this read is
  never taken away. The primary gate is the subjective "the win was mine" read; the §5 cadence is a
  *necessary-not-sufficient* secondary signal.
- C2. Command vocabulary. *Superseded by the 2026-06-20 reframe* (the brainstorm's advance/reposition
  tap-points + explicit-commit seam are replaced): standing orders **Ready / Hold / Assault / Attack
  Flank / Withdraw** with fleet-geometry-derived targets × a contact-driven **combat state**
  (Unengaged → Engaged, locking the closest in-range enemy squadron); engagement posture = **two axes**
  (orbit/chase × effective/close, see §5). Orders are immediate; the player re-orders at will. Manual
  focus-fire is deferred (the engagement lock now drives targeting); Switch-Flank deferred.
- C3. Squadron cohesion model. *Resolved:* squadrons are **role/class-coherent** (sidesteps the
  mismatched-speed case); cohesion is **cluster-and-move around an anchor** with a hardcoded
  drift tolerance for Phase 2. Named formation shapes and a per-squadron discipline stat are
  **deferred to Phase 3** (where damage-degraded cohesion lives).
- C4. "Shielded by squadmates". *Resolved:* the **cheap heuristic** (damaged ships drift to the
  disengaged side of the formation axis) is the fidelity bar; genuine cover-geometry deferred.

### Impact model & ship state (Phase 3 questions)

- **I1. The legibility problem: the detailed impact model is invisible at radar zoom.** If
  shells trace through modules but the player sees an icon, the simulation depth must be
  *narrated* — status decorations, event callouts, a damage-report panel for the selected
  ship/squadron. The impact model is only worth its complexity if the player can perceive its
  outcomes. This is the bridge between Pillars 2 and 4 and needs deliberate design.
- I2. "Sinking out": what accumulates to it (lift-system damage? engineering threshold? per-ship
  flotation pool — careful, that's an HP pool wearing a hat)? Is it reversible? Can a sinking
  ship be finished off, and is there a reason to?
- I3. ~~RNG model: per-projectile seeded (reproducible, replayable) vs. per-check.~~ **Resolved
  (2026-07-04, harness U2): per-consumer seeded.** One `masterSeed` per battle splits (via
  `BattleSeeds` / `CombatRandom.mixSeed`, a SplitMix64 finalizer) into decorrelated sub-seeds —
  per-projectile impact resolution (`CombatRandom`) and the enemy admiral order stream — so
  `(scenario, masterSeed)` replays byte-identically and two seeds diverge across every consumer.
  Enables the replay/balance tooling the harness plan builds on.
- I4. Damage pacing: what fraction of penetrations should be "events" vs. attrition; does v1
  need damage control to avoid every battle snowballing from first crit?
- I5. Directional armour granularity: per-section per-facing (bow/flank/stern weights as
  section stats) vs. per-perimeter-segment (current `docs/ship.md` model). Sectional grammar
  suggests per-section facing weights are enough and far more legible.

### Ship design & content (Phase 4 questions)

- S1. Section grammar specifics: socket sequences per class; how many classes (working
  proposal: 3 — gunship, destroyer/cruiser, battleship) and variants per socket (2–3) for the
  validation fleet. Combinatorics stay small deliberately.
- S2. Keel disposition: distinct part type vs. "the engineering section". Affects data
  migration of v4 designs. The v1 keel/lift spec
  (`docs/brainstorms/2026-04-10-atmospheric-movement-requirements.md`, Slice B) is the
  standing input — consult before resolving.
- S3. Does validating the direction need the player-facing designer at all, or do hand-authored
  loadout variants suffice until the loop is proven? (Leans: data model + dev authoring first,
  player UI later — but the *trade-off structure* must be exercised by the validation fleet's
  designs, or Pillar 1 goes untested.)
- S4. Module roster v1: which modules beyond reactor/engine/bridge/fire-control/magazine
  actually earn a slot in the validation build.

### Meta

- M1. **Mobile is a stated goal but desktop is the dev platform.** Decide per-phase what gets
  touch-tested, so coarse-command viability isn't discovered to be broken at the end.
- M2. Multiplayer/networking remains out of scope, but the seeded-RNG and order-based command
  model are cheap hedges; don't spend more than that.

---

## 9. Validation roadmap

The first three shipped phases established the radar presentation, a deterministic command/simulation
seam, and legible sectional damage. They did **not** validate the final player-command altitude: Phase 2
was inconclusive on agency, and later doctrine experiments showed that win rates were dominated by
unfinished autonomous behaviour and lethality. The roadmap therefore validates the product from the
bottom of the command stack upward.

Each foundation has its own question and checkpoint. A failed checkpoint returns to the layer that
cannot yet express the intended behaviour; it is not repaired by tuning a doctrine matchup above it.

### Shipped foundation — presentation, simulation, and impact model

- **Retained:** radar language, deterministic seeds and harness, squadron/order plumbing, directional
  armour, projectile flight, sectional damage, and turret arcs.
- **Evidence:** Phase 3 verdict **PROCEED**
  (`docs/playtest-notes/2026-07-12-damage-phase3-checkpoint.md`); B3 later showed that physical mass
  concentration can create a meaningful outcome difference
  (`docs/playtest-notes/2026-07-29-battleplans-b3-agency-regate.md`).
- **Not established:** coherent autonomous formations, role execution, reaction time, or Fleet Admiral
  agency. The old battleplan outcomes are diagnostic baselines, not balance targets.

### Foundation A — Autonomous Combat Foundation (checkpoint reached — PASS-with-caveats)

Build ship, squadron, and division intelligence together with a curated real light/medium/heavy roster.
Validate first through a light-squadron raid on an isolated heavy, then through a staged change in
conditions: two even line divisions engage before a separately ordered light division arrives on a
flank, attempts the heavies' rear arcs, and causes defending mediums to screen at a cost elsewhere.
Mechanics such as evasion, projectile deviation, fire control, formation persistence, threat-facing,
armour relationships, and resilience enter only to enable named readable behaviours.

- **Question:** without an active admiral, do divisions pursue opening goals through coherent,
  role-aware tactics, survive long enough for reaction, and expose legible decision moments?
- **Checkpoint:** both reference gates pass across varied geometry, mirrored flank ownership, and
  deterministic tuning/holdout seeds under the real combat model. Opening division goals produce
  distinct behaviour and the staged threat creates a legible autonomous response. Doctrine win-rate
  tuning is prohibited until these behaviours pass.
- **Authority:** `docs/plans/2026-08-02-001-feat-autonomous-combat-foundation-plan.md`.
- **Checkpoint verdict (2026-08-05): PASS-with-caveats.** Both gates passed their tuning corpora
  (Gate 1: `docs/playtest-notes/2026-08-04-foundation-a-u6-gate1-light-raid.md`; Gate 2:
  `docs/playtest-notes/2026-08-05-foundation-a-u14-gate2-condition-change.md`) and the U15 locked
  seed/geometry **holdout** — including the mirror and an unseen `yBase 1200` flank — reproduces the
  same qualitative behaviours with different concrete manoeuvres (AE13). Per-mechanic ablations show
  deviation, threat-facing, and fire-reservations are causal; density variants show no scale reversal;
  AE15 information symmetry holds structurally and by test. Full validation round:
  `docs/playtest-notes/2026-08-05-foundation-a-u15-validation-signoff.md` (manifest:
  `…-u15-holdout-manifest.md`). **Accepted caveats:** the losing-to-lost reaction window sits at
  ~17 s (Gate 1) with a Gate-2 fast tail dipping to ~20–23 s below the strict 30 s floor (medians
  in-band); evasion and attack-geometry are near-inert in the autonomous gate configs (necessity
  awaits an actively-commanded raid in Foundation B) and intent-persistence has no ablation toggle;
  the AE14 masked-legibility pass validated author recall and event-stream completeness but still
  needs an independent observer for blind legibility.
- **Consequence:** this clears **R21's precondition** — doctrine win-rate tuning may now begin, but it
  remains **outside Foundation A scope**. Foundation B (Fleet Admiral agency) is the next phase.

### Foundation B — Fleet Admiral agency

Add the strategic action/reaction layer on top of Foundation A. Human and AI admirals set and revise
division goals, coordinate forces across divisions, respond to goal-complete/infeasible/support events,
and use the same command vocabulary. This is where the final command altitude and decision cadence are
validated; the shipped B4.1 Concentrate control is reusable experimental plumbing, not the interaction
contract.

- **Question:** can an admiral read the battle, make a small number of legible division-level decisions,
  and substantially alter outcomes without tactical micro?
- **Checkpoint:** human playtests establish felt agency and the deterministic harness shows that a
  competent action/reaction policy materially outperforms the same autonomous fleet left uncoordinated,
  without requiring excessive command frequency. The same event/state surface must be actionable by an
  AI admiral.
- **Planning boundary:** exact goals, intervention verbs, UI, and agency metrics are defined only after
  Foundation A exposes stable division decisions and response windows.

### Mechanics and content expansion — broaden the useful decision space

After B validates the Fleet Admiral experience, deepen the roster and mechanics that give admirals and
divisions distinct tools: sectional ship authoring and skirmish setup, additional weapon families and
ship roles, faction doctrine seams, terrain or objectives where justified, and full-roster balance.
Each addition still needs a named behaviour or strategic decision it enables.

- **Question:** do authored force and loadout choices visibly change the plans available in battle?
- **Checkpoint:** selected content creates legible trade-offs in Foundation A/B scenarios before the
  roster expands further or a player-facing ship designer is built.

### Foundation C — Sophisticated doctrine choreography (deferred)

Build richer multi-division operations only after B and the content expansion provide enough tactical
tools: fixing one force while another regroups, deliberate pursuit bait, exploitation of an opening,
reserves, and faction- or commander-shaped doctrine. Battleplans may offer opening schemes and doctrine
preferences, but recurring inter-division goal-setting remains admiral authority.

- **Question:** can complex operations unfold readably as coordinated division decisions rather than
  scripted formations or hidden bonuses?
- **Checkpoint:** multi-division plans remain interruptible, explainable, and executable by both human
  and AI admirals without weakening the Foundation A autonomy contract.

### Roadmap disposition of the July battleplan work

- **Retain as foundations/evidence:** deterministic plan execution, division data seams, battle events,
  fixed-clock harness support, B3 mass-concentration evidence, and the B4.1 human command path.
- **Retire as active tasks:** the five-plan pentagram, doctrine classifier, expanded plan-gated verb set,
  detach/release and re-plan flow, old doctrine HUD, and matchup soft-edge tuning.
- **Reconsider later:** Fleet Admiral goal UI and AI coordination in B; broader plan recognition and
  multi-division doctrine in C; battle-clock adjudication only if the eventual skirmish structure needs
  it independently of the retired pentagram.

---

## 10. Document maintenance

- This file is the top of the design-doc hierarchy. `docs/ship.md` and `docs/weapons.md` are
  mechanics references subordinate to it; both contain v1-era material (heat, crew, free
  placement) that should be revised when an active foundation touches their subjects — not speculatively.
- Each foundation or expansion phase opens with its own brainstorm (`docs/brainstorms/`) and plan (`docs/plans/`),
  inheriting this document's decisions. Divergences discovered during a phase are folded back
  into this file in the same change.
- The old roadmap brainstorm (2026-04-24) and the other superseded v1-era plan/brainstorm
  docs were removed in the 2026-07-04 docs cleanup; git history preserves them.
