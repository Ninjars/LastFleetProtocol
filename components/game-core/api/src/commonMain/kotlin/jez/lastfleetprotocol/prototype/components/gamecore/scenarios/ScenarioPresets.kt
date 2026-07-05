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

    /** Every built-in preset, in corpus order. */
    val ALL: List<Scenario> = listOf(DEMO, COMMAND_PHASE_2, HEAVY_MIRROR)
}
