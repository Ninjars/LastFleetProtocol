package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

/**
 * The built-in presets lifted into named [Scenario] values so the harness corpus starts from
 * *exactly* the battles the player sees (R3). Each preset's `SLOTS` is the single source of
 * truth for its formation; wrapping it here (rather than re-authoring the layout) is what keeps
 * the exported JSON and the in-game battle the same composition.
 *
 * These are the seed of the harness's scenario corpus: `ScenarioJson.encode(DEMO)` produces the
 * JSON a sweep points at, and the same file decodes and launches in-game unchanged.
 */
object ScenarioPresets {

    /** Symmetric mixed-class 9v9, AI vs AI (the Radar Phase 1 spectator battle). */
    val DEMO: Scenario = Scenario(name = "demo-9v9", slots = DemoScenarioPreset.SLOTS)

    /** Asymmetric player-vs-RandomAdmiral squadron skirmish ("The Admiral's Hand"). */
    val COMMAND_PHASE_2: Scenario =
        Scenario(name = "command-phase-2", slots = CommandPhase2Preset.SLOTS)

    /** All-heavy symmetric 4v4 — the heavy-vs-heavy stalemate probe (harness plan U6 follow-up). */
    val HEAVY_MIRROR: Scenario =
        Scenario(name = "heavy-mirror", slots = HeavyMirrorPreset.SLOTS)

    /** Spinal-Weapons U7: a bomber flight silences a heavy in a few attack runs. */
    val PETREL_VS_HEAVY: Scenario =
        Scenario(name = "petrel-vs-heavy", slots = PetrelVsHeavyPreset.SLOTS)

    /** Spinal-Weapons U7: a PDC screen hard-counters an unescorted bomber flight. */
    val PETREL_VS_SCREEN: Scenario =
        Scenario(name = "petrel-vs-screen", slots = PetrelVsScreenPreset.SLOTS)

    /** Spinal-Weapons U7: a spinal-aim gun destroyer duels a line frigate. */
    val FALCHION_DUEL: Scenario =
        Scenario(name = "falchion-duel", slots = FalchionDuelPreset.SLOTS)

    /** Battleplans (Phase 4 / A5): the symmetric mirror scale ladder for the agency sweep. */
    val MIRROR_9V9: Scenario = MirrorLadderPresets.MIRROR_9V9
    val MIRROR_18V18: Scenario = MirrorLadderPresets.MIRROR_18V18
    val MIRROR_36V36: Scenario = MirrorLadderPresets.MIRROR_36V36

    /** Foundation A curated-reference gates and the reference-heavy pacing probe. */
    val REF_GATE1_LIGHT_RAID: Scenario = ReferenceGatePresets.GATE1_LIGHT_RAID
    val REF_GATE2_CONDITION_CHANGE: Scenario = ReferenceGatePresets.GATE2_CONDITION_CHANGE
    val REF_HEAVY_MIRROR: Scenario = ReferenceGatePresets.REFERENCE_HEAVY_MIRROR

    /** U14 Gate 2 sub-gate ladder + mirror + flank/arrival geometry corpus (R18/R19/R20). */
    val REF_GATE2_LINE_ONLY: Scenario = ReferenceGatePresets.GATE2_LINE_ONLY
    val REF_GATE2_MIRROR: Scenario = ReferenceGatePresets.GATE2_MIRROR
    val REF_GATE2_FLANK_NEAR: Scenario = ReferenceGatePresets.GATE2_FLANK_NEAR
    val REF_GATE2_FLANK_FAR: Scenario = ReferenceGatePresets.GATE2_FLANK_FAR
    val REF_GATE2_CONTRAST_ENGAGE: Scenario = ReferenceGatePresets.GATE2_CONTRAST_ENGAGE

    /** U15 reserved-holdout Gate 2 geometry (yBase 1200) — unseen at freeze; validation run only. */
    val REF_GATE2_HOLDOUT_Y1200: Scenario = ReferenceGatePresets.GATE2_HOLDOUT_Y1200

    /** U6 Gate 1 geometry corpus (R19) + density diagnostics (R20d). */
    val REF_GATE1_BEARING_AWAY: Scenario = ReferenceGatePresets.GATE1_BEARING_AWAY
    val REF_GATE1_BEARING_PERP: Scenario = ReferenceGatePresets.GATE1_BEARING_PERP
    val REF_GATE1_TIGHT: Scenario = ReferenceGatePresets.GATE1_TIGHT
    val REF_GATE1_WIDE: Scenario = ReferenceGatePresets.GATE1_WIDE
    val REF_GATE1_DENSITY_LOW: Scenario = ReferenceGatePresets.GATE1_DENSITY_LOW
    val REF_GATE1_DENSITY_HIGH: Scenario = ReferenceGatePresets.GATE1_DENSITY_HIGH

    /** Every built-in preset, in corpus order. */
    val ALL: List<Scenario> = listOf(
        DEMO,
        COMMAND_PHASE_2,
        HEAVY_MIRROR,
        PETREL_VS_HEAVY,
        PETREL_VS_SCREEN,
        FALCHION_DUEL,
        MIRROR_9V9,
        MIRROR_18V18,
        MIRROR_36V36,
        REF_GATE1_LIGHT_RAID,
        REF_GATE2_CONDITION_CHANGE,
        REF_HEAVY_MIRROR,
        REF_GATE2_LINE_ONLY,
        REF_GATE2_MIRROR,
        REF_GATE2_FLANK_NEAR,
        REF_GATE2_FLANK_FAR,
        REF_GATE2_CONTRAST_ENGAGE,
        REF_GATE2_HOLDOUT_Y1200,
        REF_GATE1_BEARING_AWAY,
        REF_GATE1_BEARING_PERP,
        REF_GATE1_TIGHT,
        REF_GATE1_WIDE,
        REF_GATE1_DENSITY_LOW,
        REF_GATE1_DENSITY_HIGH,
    )
}

/**
 * A [Scenario] dressed with human-readable text for the in-game test-scenario launcher, plus the
 * admiral pairing that best shows the matchup off. This is *data* (a catalog entry), not composable
 * UI text — the launcher screen renders [label]/[description] from here rather than hardcoding
 * strings, the same way a ship's name is data.
 *
 * [defaultPlayerAdmiral] / [defaultEnemyAdmiral] pre-select the pairing the U7 validation used
 * (e.g. the attack-run and spinal matchups need a non-passive player admiral to issue the
 * `Committed` orders those behaviours run under); the launcher lets the viewer override both.
 */
data class ScenarioChoice(
    val scenario: Scenario,
    val label: String,
    val description: String,
    val defaultPlayerAdmiral: AdmiralKind = AdmiralKind.RANDOM,
    val defaultEnemyAdmiral: AdmiralKind = AdmiralKind.RANDOM,
)

/**
 * The matchups offered by the in-game test-scenario launcher (dev-tools gated). Ordered
 * fleet-battles first, then the U7 spinal stories.
 */
object ScenarioCatalog {
    val PICKABLE: List<ScenarioChoice> = listOf(
        ScenarioChoice(
            scenario = ScenarioPresets.DEMO,
            label = "Demo — 9 v 9 mixed line",
            description = "Symmetric mixed-class fleet battle. Watch the retuned engagement ranges " +
                "and target-suitability picks play out at scale.",
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.HEAVY_MIRROR,
            label = "Heavy mirror — 4 v 4 cruisers",
            description = "All-heavy symmetric brawl. Post-retune this is a decisive result, not the " +
                "old mutual-annihilation stalemate.",
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.MIRROR_18V18,
            label = "Mirror — 18 v 18 (doctrine)",
            description = "The battleplans agency ladder at 18v18. Pick a Player/Enemy doctrine above " +
                "(Assault = van fixes + hammer envelops the weakest wing; Skirmish = dispersed Far-kite " +
                "screen) to watch the L3/L2 command layer drive the fleet.",
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.MIRROR_36V36,
            label = "Mirror — 36 v 36 (doctrine)",
            description = "The agency ladder's top rung. Watch concentration-and-defeat-in-detail at " +
                "scale; try Player=Assault + Intervention=Active vs Enemy=Assault to see the plan-active " +
                "re-targeting against a plan-executing foe.",
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.REF_GATE1_LIGHT_RAID,
            label = "Foundation A — Gate 1: light raid",
            description = "Four reference-light raiders must isolate and defeat a single reference-heavy: " +
                "evasive approach, heavy threat-facing, rear access, and slow rear attrition. The " +
                "light-raid gate (R17).",
            defaultPlayerAdmiral = AdmiralKind.PASSIVE,
            defaultEnemyAdmiral = AdmiralKind.PASSIVE,
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.REF_GATE2_CONDITION_CHANGE,
            label = "Foundation A — Gate 2: condition change",
            description = "Two line divisions (heavy + two medium screens) engage while a separately " +
                "positioned light flank division threatens the enemy heavy's rear. The staged " +
                "condition-change gate (R18); division goals arrive in Phase 2.",
            defaultPlayerAdmiral = AdmiralKind.PASSIVE,
            defaultEnemyAdmiral = AdmiralKind.PASSIVE,
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.REF_HEAVY_MIRROR,
            label = "Foundation A — reference heavy mirror",
            description = "Symmetric 4 v 4 of reference-heavies — the reference analogue of the heavy " +
                "mirror, used to characterize peer TTK against the reaction-window pacing target.",
            defaultPlayerAdmiral = AdmiralKind.PASSIVE,
            defaultEnemyAdmiral = AdmiralKind.PASSIVE,
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.PETREL_VS_HEAVY,
            label = "Petrel flight vs heavy",
            description = "Three attack-run bombers (burst-magazine spinal lance) silence a cruiser " +
                "in a few passes — watch the REPOSITION → RUN → BREAK loop.",
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.PETREL_VS_SCREEN,
            label = "Petrel flight vs PDC screen",
            description = "The same bombers against a point-defence screen — the screen should " +
                "hard-counter them. Bombers need escorts.",
            defaultEnemyAdmiral = AdmiralKind.PASSIVE,
        ),
        ScenarioChoice(
            scenario = ScenarioPresets.FALCHION_DUEL,
            label = "Falchion duel — spinal aim",
            description = "A gun destroyer with a hull-aimed heavy spinal points its nose at a " +
                "maneuvering frigate and lands the shot. Spinal-aim viability.",
        ),
    )
}
