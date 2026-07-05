package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * An **all-heavy symmetric 4v4** — every ship is the `enemy_heavy` cruiser (`turret_heavy`, longest
 * range, highest HP, slowest). Built for the harness's *heavy-vs-heavy stalemate* probe (harness plan
 * U6 follow-up): Radar Phase 1 flagged a felt tendency for heavy-only engagements to grind without a
 * decision, and this is the scenario that lets a sweep put a number on it — the fraction of battles
 * that reach the 10-min no-decision cap, and how duration/TTK shift versus the mixed-class `demo-9v9`.
 *
 * Same construction discipline as [DemoScenarioPreset]: the formation is authored once for the player
 * side ([PLAYER_FORMATION]) and the enemy side is its mirror image (X negated, rotated 180° to face
 * the player), so the fleets are symmetric *by construction*. Layout is a 2×2 box per side — a front
 * pair (`van`) and a rear pair (`rear`), two class-coherent squadrons the admiral can maneuver
 * independently (so the passive-vs-commanded comparison has something to move). The battle-start seam
 * (`computeTeamSpawnTransforms`) sets the actual closing separation from the fleet's weapon range, so
 * the authored X only fixes the intra-side formation shape; the ±y spread and front/rear depth are
 * what matter here.
 *
 * `teamId` / `drawOrder` are inlined literals for the same module-direction reason noted on
 * [DemoScenarioPreset]; the round-trip in `ScenarioPresetsTest` guards the shape.
 */
object HeavyMirrorPreset {

    private data class FormationShip(
        val x: Float,
        val y: Float,
        val squadron: String,
    )

    /** Player-team formation (x < 0, facing +X toward the enemy): a 2×2 box, van (front) + rear. */
    private val PLAYER_FORMATION: List<FormationShip> = listOf(
        FormationShip(-2400f, -400f, "van"),
        FormationShip(-2400f, 400f, "van"),
        FormationShip(-2700f, -400f, "rear"),
        FormationShip(-2700f, 400f, "rear"),
    )

    val SLOTS: List<SpawnSlotConfig> =
        PLAYER_FORMATION.map { ship ->
            SpawnSlotConfig(
                designName = "enemy_heavy",
                position = SceneOffset(ship.x.sceneUnit, ship.y.sceneUnit),
                teamId = "player",
                withAI = true,
                drawOrder = 10f,
                squadronId = "player-${ship.squadron}",
                squadronRole = "cruiser line",
            )
        } + PLAYER_FORMATION.map { ship ->
            // Enemy mirror: X negated, rotated 180° to face the player.
            SpawnSlotConfig(
                designName = "enemy_heavy",
                position = SceneOffset((-ship.x).sceneUnit, ship.y.sceneUnit),
                teamId = "enemy",
                withAI = true,
                drawOrder = 20f,
                rotationDegrees = 180f,
                squadronId = "enemy-${ship.squadron}",
                squadronRole = "cruiser line",
            )
        }
}
