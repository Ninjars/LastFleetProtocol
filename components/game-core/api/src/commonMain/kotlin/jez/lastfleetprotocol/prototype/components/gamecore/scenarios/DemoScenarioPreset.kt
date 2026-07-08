package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * Single source of truth for the canonical demo combat scenario. Both
 * `GameStateManager.startDemoScene` and the scenario builder's "Use demo
 * defaults" button read from [SLOTS]; `DemoScenarioPresetParityTest` pins
 * the exact shape so drift fails CI loudly.
 *
 * Radar View Phase 1 / U8: a **symmetric mixed-class 9v9** so the checkpoint
 * can judge the difference in weapon behaviour on the radar plot. Per side:
 *   - 1 **cruiser** (`enemy_heavy`, `turret_heavy`) — heavy weapons, longest range
 *   - 2 **frigates** (`enemy_medium`, `turret_standard`) — standard weapons, mid range
 *   - 6 **light gunships** (`enemy_light`, `turret_light`) — light weapons, short
 *     range, in two forward-pointing triangular wings (3 per flank) screening the
 *     cruiser + frigate core.
 * Both sides field identical fleets, so the fight stays fair while the three
 * weapon classes (and their distinct salvo speeds / ranges / blip colours) are
 * all on screen at once. Note the ship tiers sit on very different mass scales
 * (cruiser is far slower and tankier than the gunships) — expect staggered
 * arrival (fast gunship wings reach the enemy well before the cruisers).
 *
 * **Layout** (1 SU = 1 m): each side is a column centred on x = ±2500 m (5 km
 * apart — beyond every class's orbit-engagement distance, largest is the cruiser
 * at ≈2.16 km = ORBIT_RANGE_FRACTION 0.65 × turret_heavy effective range 3321 m
 * (Spinal-Weapons U5 retune, was 0.8 ⇒ 2.66 km — still well inside the 5 km gap),
 * so all ships approach and engage on scene start). The core (frigate / cruiser
 * / frigate) sits on the column at y = -300 / 0 / +300; each gunship wing is an
 * isosceles triangle centred at y = ±1000 with its apex pushed 200 m toward the
 * enemy and two ships trailing 100 m back and ±150 m to either side. The
 * per-side X offsets sum to zero so the column centre stays exactly at ±2500 m.
 *
 * The formation is defined once for the player ([PLAYER_FORMATION]); the enemy
 * side is its mirror image — X negated and rotated 180° to face the player — so
 * the two fleets are guaranteed symmetric by construction.
 *
 * Radar View Phase 1 / U6: BOTH teams run `withAI = true`. Phase 1 is
 * spectator-only (no player commands or ship selection — that is Phase 2), so the
 * demo is an AI-vs-AI battle the player only watches; the selection half of the
 * input controller registers nothing for an all-AI scene.
 *
 * `teamId` values are inlined string literals because `Ship.TEAM_PLAYER` /
 * `TEAM_ENEMY` constants live in `:features:game:impl` (downstream of this
 * module). The parity test validates the literals match.
 *
 * `drawOrder` values mirror `DrawOrder.PLAYER_SHIP` (10f) and
 * `DrawOrder.ENEMY_SHIP` (20f) for the same reason.
 */
object DemoScenarioPreset {

    /**
     * One ship in the per-side formation, expressed for the player team.
     *
     * [squadron] is the **per-side** squadron suffix (e.g. `"top-wing"`); the actual
     * stable [SpawnSlotConfig.squadronId] is scoped per team at [SLOTS] build time
     * (`"player-top-wing"` / `"enemy-top-wing"`) so the two fleets never share a
     * squadron id. [role] is the class-coherence label (R2).
     */
    private data class FormationShip(
        val design: String,
        val x: Float,
        val y: Float,
        val squadron: String,
        val role: String,
    )

    /**
     * Player-team formation (x < 0, facing +X toward the enemy). Slot order:
     * top gunship wing (3), core (frigate / cruiser / frigate), bottom gunship
     * wing (3). Each wing is a forward-pointing triangle — apex first.
     *
     * Phase 2 grouping: four **class-coherent** squadrons per side (R2) — the two
     * 3-ship gunship wings (`top-wing` / `bottom-wing`, all light), the single
     * cruiser (`cruiser`, heavy), and the two frigates (`frigates`, medium). Mixed
     * class within a squadron is out of scope, so the heavy core ship and the two
     * mediums form distinct squadrons rather than one "core".
     */
    private val PLAYER_FORMATION: List<FormationShip> = listOf(
        // Top gunship wing — triangle, apex toward the enemy.
        FormationShip("enemy_light", -2300f, -1000f, "top-wing", "gunship wing"),
        FormationShip("enemy_light", -2600f, -1150f, "top-wing", "gunship wing"),
        FormationShip("enemy_light", -2600f, -850f, "top-wing", "gunship wing"),
        // Core: frigate / cruiser / frigate down the column centre.
        FormationShip("enemy_medium", -2500f, -300f, "frigates", "frigates"),
        FormationShip("enemy_heavy", -2500f, 0f, "cruiser", "cruiser"),
        FormationShip("enemy_medium", -2500f, 300f, "frigates", "frigates"),
        // Bottom gunship wing — triangle, apex toward the enemy.
        FormationShip("enemy_light", -2300f, 1000f, "bottom-wing", "gunship wing"),
        FormationShip("enemy_light", -2600f, 850f, "bottom-wing", "gunship wing"),
        FormationShip("enemy_light", -2600f, 1150f, "bottom-wing", "gunship wing"),
    )

    val SLOTS: List<SpawnSlotConfig> =
        PLAYER_FORMATION.map { ship ->
            SpawnSlotConfig(
                designName = ship.design,
                position = SceneOffset(ship.x.sceneUnit, ship.y.sceneUnit),
                teamId = "player",
                withAI = true,
                drawOrder = 10f,
                squadronId = "player-${ship.squadron}",
                squadronRole = ship.role,
            )
        } + PLAYER_FORMATION.map { ship ->
            // Enemy mirror: X negated, rotated 180° to face the player.
            SpawnSlotConfig(
                designName = ship.design,
                position = SceneOffset((-ship.x).sceneUnit, ship.y.sceneUnit),
                teamId = "enemy",
                withAI = true,
                drawOrder = 20f,
                rotationDegrees = 180f,
                squadronId = "enemy-${ship.squadron}",
                squadronRole = ship.role,
            )
        }
}
