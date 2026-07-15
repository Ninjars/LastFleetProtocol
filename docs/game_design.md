# Last Fleet Protocol — Core Design Document

**Status:** Active — v2 ("skirmish reframe"), 2026-06-12.
**Supersedes:** the v1 prototype framing previously in this file, and the sequencing in the
old core-gameplay roadmap brainstorm (2026-04-24; removed in the 2026-07-04 docs cleanup —
git history preserves it).
**Companions:** `docs/ship.md` and `docs/weapons.md` remain the detailed mechanics references;
where this document conflicts with them, this document wins and they get updated (same rule as
the old CCD-4: docs never silently rot).

> **Where we are (2026-07-12).** Phases 1 (radar), 2 (command), and 3 (impact model) have shipped and
> merged to `main`. Phase 2 verdict INCONCLUSIVE on agency; **Phase 3 verdict PROCEED**
> (`docs/playtest-notes/2026-07-12-damage-phase3-checkpoint.md`) — death is legible/attributable and
> battles tell different stories run-to-run. The spinal-weapons/combat-AI plan (`2026-07-03-001`) and
> the post-spinal agency re-test (`docs/playtest-notes/2026-07-12-agency-retest-post-spinal.md`) are
> also merged/done. **Next phase: battleplans/doctrine** (`docs/brainstorms/2026-07-04-battleplans-doctrine-requirements.md`,
> proposed §9 Phase 4; entering planning). Keep this line current as phases advance.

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

> **Command-model reframe (2026-06-20, `docs/plans/2026-06-20-001-feat-fleet-relative-command-model.md`).**
> Playtesting the first cut showed tap-a-point movement + an explicit Engage commit invited *micro*
> (hand-dodging fire), and the verbs read as redundant. The model below is the reframe: **fleet-relative
> orders × combat state, with contact-driven engagement.** It *reverses* the original C2 "explicit
> commit seam" (see §8); the C1 agency line — geometry + commitment timing — is preserved, but
> commitment is now expressed by *which order* you give, not a separate act.

- **The player commands squadrons, not ships, with broad fleet-relative orders.** Ships are grouped
  into squadrons at setup. A squadron carries a persistent **standing order** — **Ready** (hold
  position, fight on contact), **Hold** (hold, never engage), **Assault** (drive at the enemy centre),
  **Attack Flank** (swing wide to the enemy's flank), **Withdraw** (fall back) — whose movement target
  is *computed from fleet geometry* (the inter-fleet centres/axis), not a tapped point. Orders are
  immediate; the player re-orders at will.
- **Engagement is contact-driven (combat state), not a separate command.** Layered on the standing
  order is a reactive **combat state**: **Unengaged** (executing the order; turrets fire at any
  in-range target) → **Engaged** (locked onto the *closest* enemy squadron in range, orbiting/closing
  per posture) the moment an enemy enters firing range. Hold and Withdraw never engage; Ready/Assault/
  Attack-Flank do. The lock releases (resuming the order) when the target squadron dies or a new order
  is issued.
- **Engagement posture sets behavioural intent while Engaged**, on **two orthogonal axes** (supersedes
  the original single *aggressive/defensive* stance): *movement behaviour* (**orbit / chase**) — orbit
  sweeps in the squadron's flank-derived direction (CW/CCW), chase closes straight in — and
  *engagement range* (**effective ≈ 50–75% / close ≈ 30–40%** of main-weapon range). A minimum-viable
  set intended to expand; the coarse knob that must be enough to play on a phone.
- **The AI is layered, and symmetric with the player.** Every ship runs its own local
  decision-making AI, beneath a squadron-level decision layer and (potentially) a
  fleet-level orchestrator. The player *is* the fleet-level layer for their side; the
  enemy fleet's orchestrator is an AI admiral that may eventually issue the same command
  vocabulary the player uses — one command surface, two kinds of admiral.
- **Ships are autonomous and intelligent within orders.** Ship-level AI handles: maintaining
  formation station, target selection within fire intent, **presenting strongest armour facing
  toward the dominant threat axis**, and self-preservation repositioning (a damaged ship slips
  behind healthier squadmates). The player should never feel ships are dumb; the player should
  also never need to micro a ship.
- **Two-tier input fidelity, one command model.** Mobile gets the coarse interface: select
  squadron, tap order, set stance. Desktop gets the same verbs plus richer expression
  (drag-drawn movement paths, facing hints, finer target priority). Depth comes from the
  *systems interacting*, not from a bigger desktop-only command vocabulary — otherwise mobile
  becomes a second game.

### Decision cadence (the pacing contract)

A 5-minute battle should contain roughly **8–15 meaningful player decisions** — an order every
20–40 seconds, clustered around developing situations (contact, first blood, a flank
collapsing). Between decisions, the player is *reading* the battle. This number is the tuning
anchor for AI competence: if the player is ordering more often, ships are too dumb; far less
often, the game is an auto-battler.

### Existing assets

`BasicAI` (orbit-and-engage) is the seed of ship-level autonomy. Squadron structure, orders,
and stances are new layers above it. The old roadmap's item G (per-ship tap-commands) is
superseded: per-ship override is *not* a goal; squadron command is.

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

## 9. Validation path

The build order exists to answer feel questions in risk order, cheapest first. Each phase has
a question and a checkpoint; **a failed checkpoint stops forward motion and reframes** —
that's the lesson of v1, where checkpoints slipped behind structural work. Phases produce
their own brainstorm + plan docs when they start; this section is the contract between them.

### Phase 1 — The plot comes alive (presentation + timescale)

Render the *existing* simulation through the radar view: vector field, ship icons with heading
and velocity vectors, trails, range arcs, salvo tracks. Retune ship and projectile speeds to
the experiential anchors (§6). Two AI fleets, no player commands yet. Watch battles.

- **Question:** does watching two fleets maneuver and trade salvos in this presentation, at
  this tempo, feel tense and legible — something you'd lean toward?
- **Checkpoint:** if no amount of symbol-language iteration makes it compelling, the radar bet
  fails → revisit presentation (close-view-primary? hybrid?) before building anything on top.
- Answers: T1, T2 (display side), T3; first pass at timescale anchors.

### Phase 2 — The admiral's hand (squadrons + command)

Squadron grouping, the command verbs, the two-axis engagement posture (see §5), and the
ship-level behaviours that make orders look intelligent (station keeping, target selection,
engagement). Playable skirmish vs. AI admiral (can be dumb). Brainstorm + requirements:
`docs/brainstorms/2026-06-16-command-phase2-requirements.md`. **Mid-Phase-2 the command surface was
reframed to fleet-relative orders × contact-driven combat state** (§5;
`docs/plans/2026-06-20-001-feat-fleet-relative-command-model.md`) — the original explicit
held/committed commit seam is superseded by automatic engagement on contact.

The Phase 2 opponent is an **aggression-weighted RandomAdmiral** — a placeholder, not the
"two admirals, one surface" enemy promised in §5. The competent enemy admiral is a substantial
effort and is scheduled as its own phase below (*Future — the AI admiral*); armour-facing
behaviour is deferred to Phase 3 (no directional armour until then, so nothing to validate).

- **Question:** does issuing broad orders at the §5 cadence feel like *being the reason your
  fleet wins* — agency without micro?
- **Checkpoint:** if the game feels like a screensaver (too autonomous) or an RTS (too needy),
  iterate on the agency line (C1) before deepening damage.
- Answers: C1–C4 (resolved in the brainstorm; see §8); validates decision-cadence contract.
- **Outcome (checkpoint 2026-06-21, `docs/playtest-notes/2026-06-17-command-phase2-checkpoint.md`):**
  **INCONCLUSIVE on agency.** The command layer is sound — orders produce the intended behaviours and
  read legibly — but agency can't be *proven* yet: **passive play (stationary focus-fire) is viable**,
  so commanding isn't demonstrably the reason you win. The blocking confounds are **carried-forward /
  future-scope**: survivability/balance (nothing punishes passivity) and ship-AI competence
  (whole-fleet aggro on first contact, auto-targeting). Not a fail — the command design ships; its
  *sufficiency* re-tests once Phase 3 damage/weapons give the fleet tools to punish static play.

### Phase 3 — Damage tells stories (impact model)

The full kinetic flow on directional sectional armour: ricochet, penetration, internal line
trace, module crits, secondary explosions, sinking out — *and* the radar-language narration
layer (I1) that makes all of it perceptible. Concussive follows kinetic.

- **Question:** when a ship dies, do you know *why*, and does the why feel earned and
  dramatic? Do battles produce different stories run-to-run?
- **Checkpoint:** if module-level damage isn't perceptibly different from an HP pool at the
  command layer, either the narration layer or the model's depth is wrong — fix legibility
  before adding more simulation.
- Answers: I1–I5.
- **Outcome (checkpoint 2026-07-12, `docs/playtest-notes/2026-07-12-damage-phase3-checkpoint.md`):**
  **PROCEED.** Death is a legible, attributable chain — armour outcome (ricochet/deflect/penetrate) →
  module state changes → critical destruction or damage-control saturation → withdrawal/kill, with
  volatile cook-offs as catastrophe — perceptibly *not* an HP pool at the command layer. Battles tell
  different stories run-to-run (deterministic per seed, divergent across seeds; the harness records the
  full causal texture). The R17 legibility gate passed mid-phase; the "earned and dramatic" read rests
  on the pre-merge feel playtest that gated the merge. Soft edge: the subjective drama read wasn't
  granularly logged — the battleplans phase (more deaths on screen) re-exercises it; a finding there
  that deaths read arbitrary reopens I1 narration, not model depth.

### Phase 4 — Ships you authored (sectional design + skirmish setup)

Section/socket grammar in the data model, a hand-authored validation fleet exercising real
trade-offs (S1, S4), dev-tool reorientation (section authoring mode split), and Skirmish Setup
matured from the scenario builder (squadron assignment, both-side composition, positions,
facings — folding in the 2026-05-24 manual-test findings).

- **Question:** do loadout choices made before battle visibly change how battles play out —
  is the customisation pillar load-bearing?
- **Checkpoint:** if section/loadout differences wash out in play, the trade-off structure
  needs redesign before any player-facing designer UI is contemplated.
- Answers: S1–S4. Player-facing designer UI is sequenced *after* this passes.

### Future — the AI admiral (enemy command intelligence)

Not numbered among the four validation phases because it is a *depth* effort, not a feel-risk
checkpoint, but called out explicitly because §5 promises "two admirals, one surface" and the
validation path otherwise never schedules it. Phase 2 ships an aggression-weighted RandomAdmiral
placeholder; the real enemy admiral — issuing the player's own command vocabulary through
genuine tactical decision-making (force concentration, commitment timing, reading the player) —
is its own body of work, sequenced when the command and impact loops are validated. It inherits
the command surface built in Phase 2 directly.

### After Phase 4

If all four checkpoints pass, the direction is validated: the project graduates to a
content/polish/depth roadmap (the AI admiral above; heat, beam/thermal, terrain, close-in view,
player designer UI, sound/music — drawn from §7's parked list). That roadmap gets written then,
not now.

---

## 10. Document maintenance

- This file is the top of the design-doc hierarchy. `docs/ship.md` and `docs/weapons.md` are
  mechanics references subordinate to it; both contain v1-era material (heat, crew, free
  placement) that should be revised when Phases 3–4 touch their subjects — not speculatively.
- Each phase opens with its own brainstorm (`docs/brainstorms/`) and plan (`docs/plans/`),
  inheriting this document's decisions. Divergences discovered during a phase are folded back
  into this file in the same change.
- The old roadmap brainstorm (2026-04-24) and the other superseded v1-era plan/brainstorm
  docs were removed in the 2026-07-04 docs cleanup; git history preserves them.
