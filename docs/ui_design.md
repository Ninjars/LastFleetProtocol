# Last Fleet Protocol — UI Design Language ("Admiralty Pattern")

**Status:** Draft v1, 2026-07-04 — high-level direction document, for discussion/adoption.
**Position:** subordinate to `docs/game_design.md` (same rule as `ship.md`/`weapons.md`);
sibling to `fleet_design.md`/`factions.md`, whose visual lore it materializes.
**Resolves (on adoption):** the *visual voice* half of design-doc open question **T1**
("phosphor CIC, paper plot, modern glass cockpit?") — answer: **the interwar plotting room**.

---

## 1. The thesis

**Art deco meets war utilitarianism** is not a style collision — it is a real historical
moment. 1930s–40s naval command spaces *were* deco-era utilitarian instruments: plot tables
with brass fittings, bakelite switches, stencilled placards, phosphor scopes, stepped
geometric frames on the officer-country doors. The UI's fiction is that every screen is an
**instrument of the player's admiralty** — built by a navy design bureau that allows itself
deco grandeur in structure and lettering, but is ruthlessly functional at the point of use.

This grounds directly in the faction lore (`docs/factions.md`): the Concordat's *"cathedral
gravity — gilded prows, ceremonial cowling"* and the Veresk Combine's *"riveted
utilitarianism — uniform grey geometry, stencilled hull numbers"* are the two poles of the
same naval-institutional lineage. The UI chrome is the **shared Admiralty pattern** that
lineage implies — which is why it can stay constant while faction identity lives in content
(ship silhouettes, insignia, blueprint title-blocks), never in chrome.

## 2. Principles

- **P1. The plot is sacred.** Data surfaces (the radar plot, schematics, gauges' needles)
  stay austere and high-contrast; decoration lives in the chrome *around* data, never on it.
  The shipped `DefaultBattleTheme` plot voice (dark field `#06090E`, cyan/red symbology,
  1–2.5 px strokes) **passed the Phase 1 checkpoint and is kept** — the chrome moves toward
  the plot, not the reverse.
- **P2. UI as instrument.** Components read as physical, operable hardware: bezels, placards,
  status lamps, toggle switches, dial gauges. If a control couldn't plausibly be bolted to a
  console, restyle it until it could.
- **P3. Deco in structure, utility at the point of use.** Deco geometry (stepped frames,
  chamfered corners, chevrons, sunburst fans, symmetry) belongs to *frames, titles, and
  decals*. Labels, states, and data use stencil-flavoured functional treatment. A button's
  bezel may be handsome; its label is a placard.
- **P4. One navy's chrome.** Faction visual vocabulary appears as *content* — insignia,
  hull art, blueprint styling — behind constant chrome. (Exception candidate: campaign-era
  reskins, far future.)
- **P5. Slices behind feel gates, never a big-bang reskin.** The v1 lesson (structure
  outrunning feel) applies to art too. The language ships in staged slices (§7), each
  earning its keep; the first slice is *functional* UI the game is missing, styled in the
  new language — not a restyle of what works.

## 3. Foundations (token plan)

All authored in `:components:design` as design tokens (the module today is stock Material 3
— tokens are the first concrete work item).

- **Palette.** Deck greys and gunmetal for surfaces; bakelite near-blacks for wells and
  recesses; **brass/bronze as the single warm accent** (frames, decals, selected states);
  the plot's phosphor cyan `#36D6E7` reserved as "instrument light" (live data, active
  readouts); signal red/amber reserved for alarm/warning states only. Paper/ink pair for
  report-flavoured surfaces (damage reports, blueprints).
- **Typography.** Keep both existing faces — they already lean correctly: **Megrim** as the
  deco display/decal face (titles, screen decals, numerals on gauges — evaluate legibility;
  replace with custom lettering only if it fails in use, open question U6), **Saira
  Condensed** as the workhorse (its condensed geometry takes all-caps letterspaced "stencil"
  treatment well). Add a data/numeral style (tabular figures, wide tracking) before
  considering any third font.
- **Shape.** Chamfers and stepped corners, not round ones. Corner radius ≈ 0; a stepped
  double-line frame is the signature panel silhouette.
- **Depth.** Elevation as physical layering, not soft shadows: raised bezel / flush panel /
  recessed well. Three levels, drawn (strokes + subtle gradient), not blurred.
- **Motion.** Mechanical: instant switch snaps, damped needle sweeps, shutter/iris reveals.
  No bouncy overshoot easing anywhere.
- **Iconography.** A drawn instrument-icon set (replacing stock Material icons) grows
  slice-by-slice; radar symbology (blips, class icons) is *not* part of this set — it
  belongs to the plot (P1).
- **Sound hooks (note only).** Switch clacks, relay thunks, teletype for event tickers —
  design the component API so sound can attach later; no audio work now.

## 4. Component library (the "pattern book")

Built in `:components:design` over Compose/M3 primitives — keep M3 semantics, focus,
and accessibility underneath; the pattern is drawn chrome on top. Core set, roughly in
build order:

| Component | Reads as | Notes |
|---|---|---|
| `LFPanel` | riveted/stepped frame with title placard | the workhorse; every surface sits in one |
| `LFPlacard` | engraved/stencil label plate | section headers, control labels |
| `LFStatusLamp` | indicator lamp | maps to existing module-status ramp tokens |
| `LFButton` | push-button (momentary) / toggle switch (latched) | replaces M3 buttons; latched = orders, momentary = actions |
| `LFSegmented` | multi-position switch | posture toggles (orbit/chase, range bands) |
| `LFGauge` | dial with damped needle | TTK/clock/points readouts later |
| `LFTicker` | teletype strip | battle event feed |
| `LFTitleDecal` | deco lettering + flourish | splash, screen titles |
| `LFDialog` | pediment-framed modal | confirmations, settings |
| `LFSchematic` | ship silhouette + module/armour overlay | the damage-board heart (§5) |

## 5. First functional slice — the Damage Control Board (I1 expansion)

**The gap:** Phase 3 simulates directional armour, module state machines, DC queues, and
loss textures — and the player can see none of it beyond a 1 px status strip. The natural
first slice is *new capability in the new language*, and it has a perfect period artifact:
the warship **damage-control status board** (ship outline studded with lamps).

On squadron selection, alongside the command bar (desktop: side panel; mobile: bottom
sheet):

- **Squadron roster** — one card per ship: class icon, name/number, lifecycle state
  (Active / Withdrawing / lost), aggregate condition.
- **Ship detail (tap a card)** — an `LFSchematic`:
  - **hull silhouette** from the design's convex-polygon outline;
  - **module glyphs** positioned by slot layout, coloured by the existing
    healthy→damaged→disabled→destroyed ramp (reuse `DefaultBattleTheme` module tokens);
  - **armour status as directional arc bands** around the silhouette (front/side/rear
    segments; brightness/thickness = remaining defence value, showing Phase 3's persistent
    weakening — the mechanic most invisible today);
  - **DC readout** — teams, current repair target, queue;
  - **event ticker** — last N `BattleEvents` for this ship (penetrations, crits, cook-offs).
- **Data reality check:** everything above already exists in sim state
  (`ShipSystems` snapshots, armour segments, repair queue, the `BattleEvents` seam +
  `CombatEventLogger`) — this slice is presentation only, no simulation changes.
- **Pause interaction:** reading a damage board mid-battle competes with the decision
  cadence; this slice is where open question **T4 (tactical pause)** gets its first real
  test data.

## 6. Surface-by-surface application

- **Splash/title:** deco poster treatment — `LFTitleDecal`, sunburst fan, fleet silhouette;
  recruitment-poster energy. (Today: plain text on a primary-colour box.)
- **Landing:** title decal + the menu as an instrument panel (latched `LFButton` column);
  keep the Kubriko ambient background behind glass.
- **Battle screen:** chrome slice — `SquadronCommandBar` restyled as a console (orders as
  latched toggles, postures as multi-position switches, squadron readout as placard +
  lamps); time controls as transport switches; the plot itself untouched (P1).
- **Ship designer:** the **blueprint/drafting-table idiom** — vellum or blue substrate,
  title-block (ship name, class, design bureau = faction hook), the existing grid canvas
  leans in rather than fights. This slice should land *with* the 2026-05-24 mode-split UX
  fixes (part authoring / assembly / equipment), not before them.
- **Skirmish setup / scenario builder:** the **plotting-table idiom** — map sheet, grease-
  pencil annotations, unit counters; squadron/element assignment as a fleet list "orders
  sheet" (this is also where battleplan selection lands when that phase arrives).
- **Settings/dialogs:** `LFDialog` + switches; smallest surfaces, do last or opportunistically.

## 7. Staging (deliberately conservative)

| Slice | What | When |
|---|---|---|
| 0 | This doc adopted; tokens (palette/type/shape) in `:components:design`; `LFPanel`/`LFPlacard`/`LFStatusLamp`/`LFButton` | first — small, unblocks everything |
| 1 | **Damage Control Board** (§5) | near-term: it serves the Phase 3 legibility bridge (I1) and the overdue Phase 3 checkpoint story |
| 2 | Battle chrome (command bar console, time controls) | with or after the battleplan phase's command-UI work — one restyle, not two |
| 3 | Title + landing | any gap between phases; highest first-impression value per effort |
| 4 | Designer (blueprint) + setup (plotting table) | alongside Phase 5 (sectional design / skirmish setup), which rebuilds those surfaces anyway |
| — | Full sweep, faction insignia set, motion/sound polish | the post-validation content/polish roadmap (`game_design.md` §9 "After Phase 4") |

The staging rule: **slices 1–4 attach to phases that already touch those surfaces.** The
design language never becomes its own blocking phase.

## 8. Open questions

- **U1. Plot texture.** *Resolved (2026-07-04):* the plot's style is revisited **after** the
  rest of the UI — ship chrome first, judge the plot inside it. Never at the cost of
  legibility.
- **U2. The player's navy.** *Resolved (2026-07-04):* chrome ships **generic** (unnamed
  player admiralty) — but the token layer is designed for **runtime theme-detail swapping**
  from day one (insignia, accent hue, decal set as theme tokens, not baked into components),
  so faction-chosen chrome details can arrive later without a rework. This is a slice-0
  architecture requirement, not deferred polish.
- **U3. Blueprint substrate** (designer): cyanotype blue vs vellum/ink. Cheap to prototype
  both in slice 4.
- **U4. Accessibility.** Cyan/red friend/foe + red/amber alarms needs a colourblind audit;
  contrast targets for placard text on gunmetal; instrument chrome must not shrink touch
  targets below M3 minimums (M1 mobile goal).
- **U5. Mobile density.** Bezels and placards cost pixels; define a compact variant of
  `LFPanel`/`LFButton` early (slice 0) rather than discovering the problem on a phone.
- **U6. Megrim's ceiling.** It is the right *kind* of face; verify it survives at decal
  sizes and in numerals before investing it with the whole identity.

## 9. Maintenance

Same contract as the other design docs: slices open with their own plan docs inheriting
this direction; divergences discovered in build fold back here in the same change. On
adoption, `game_design.md` §8 T1 gets a pointer to this doc for the visual-voice half
(the "can radar carry drama" half of T1 stays with the plot itself).
