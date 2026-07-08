package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * The Spinal-Weapons U7 validation matchups, promoted from the hand-authored sweep JSONs to Kotlin
 * presets (plan 2026-07-03-001 §11 — "add each matchup to `ScenarioPresets` so it stays a regression
 * baseline"). Presets are the single source of truth: the harness resolves them by name
 * (`--scenario petrel-vs-heavy`) and the in-game test-scenario launcher spawns the same `SLOTS`.
 *
 * These use hand-authored **test-fixture** ships (`petrel`, `falchion`) balanced against the current
 * pre-rebalance validation fleet, not the `fleet_design.md` §4.1 design scale — see
 * `docs/playtest-notes/2026-07-07-spinal-weapons-u7-validation.md`. `teamId` / `drawOrder` are inlined
 * literals for the same module-direction reason as [DemoScenarioPreset]; the closing separation is set
 * at the battle-start seam from weapon range, so the authored positions only fix formation shape.
 */

/** 3× Petrel bomber flight vs a lone heavy — raiders silence a capital in a few attack runs. */
object PetrelVsHeavyPreset {
    val SLOTS: List<SpawnSlotConfig> = listOf(
        SpawnSlotConfig(
            designName = "enemy_heavy",
            position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
            teamId = "enemy",
            withAI = true,
            drawOrder = 20f,
            squadronId = "enemy-capital",
            squadronRole = "battle line",
        ),
        SpawnSlotConfig("petrel", SceneOffset(2600f.sceneUnit, 0f.sceneUnit), "player", true, 10f, 180f, "player-bomber-flight", "bomber flight"),
        SpawnSlotConfig("petrel", SceneOffset(2700f.sceneUnit, 260f.sceneUnit), "player", true, 10f, 180f, "player-bomber-flight", "bomber flight"),
        SpawnSlotConfig("petrel", SceneOffset(2700f.sceneUnit, (-260f).sceneUnit), "player", true, 10f, 180f, "player-bomber-flight", "bomber flight"),
    )
}

/** 3× Petrel flight vs a 3-ship PDC screen — the screen must hard-counter unescorted bombers. */
object PetrelVsScreenPreset {
    val SLOTS: List<SpawnSlotConfig> = listOf(
        SpawnSlotConfig("enemy_light", SceneOffset(0f.sceneUnit, 0f.sceneUnit), "enemy", true, 20f, 0f, "enemy-screen", "point-defence screen"),
        SpawnSlotConfig("enemy_light", SceneOffset(0f.sceneUnit, 300f.sceneUnit), "enemy", true, 20f, 0f, "enemy-screen", "point-defence screen"),
        SpawnSlotConfig("enemy_light", SceneOffset(0f.sceneUnit, (-300f).sceneUnit), "enemy", true, 20f, 0f, "enemy-screen", "point-defence screen"),
        SpawnSlotConfig("petrel", SceneOffset(2600f.sceneUnit, 0f.sceneUnit), "player", true, 10f, 180f, "player-bomber-flight", "bomber flight"),
        SpawnSlotConfig("petrel", SceneOffset(2700f.sceneUnit, 260f.sceneUnit), "player", true, 10f, 180f, "player-bomber-flight", "bomber flight"),
        SpawnSlotConfig("petrel", SceneOffset(2700f.sceneUnit, (-260f).sceneUnit), "player", true, 10f, 180f, "player-bomber-flight", "bomber flight"),
    )
}

/** 1v1 duel: a spinal-aim Falchion gun destroyer vs a line frigate — spinal-aim viability. */
object FalchionDuelPreset {
    val SLOTS: List<SpawnSlotConfig> = listOf(
        SpawnSlotConfig("enemy_medium", SceneOffset(0f.sceneUnit, 0f.sceneUnit), "enemy", true, 20f, 0f, "enemy-line", "line ship"),
        SpawnSlotConfig("falchion", SceneOffset(2400f.sceneUnit, 400f.sceneUnit), "player", true, 10f, 200f, "player-gun-destroyer", "gun destroyer"),
    )
}
