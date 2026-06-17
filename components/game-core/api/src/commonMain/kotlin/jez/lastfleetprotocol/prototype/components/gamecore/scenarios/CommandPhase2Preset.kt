package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * **The Admiral's Hand — Phase 2 squadron skirmish (the feel harness).** A hand-authored
 * player-vs-RandomAdmiral battle whose only job is to let a human play the full squadron command
 * loop end-to-end and answer the §9 checkpoint question: does issuing broad orders at the cadence
 * feel like *being the reason your fleet wins* — agency without micro? (Unit 10.)
 *
 * This is **not** the symmetric AI-vs-AI [DemoScenarioPreset] used for the Radar Phase 1 spectator
 * checkpoint. The differences are deliberate:
 *
 *  - **Asymmetric admirals.** The `player` side runs on player input (commandable squadrons,
 *    spawned with `withAI = true` so the per-ship [BasicAI] still flies them, but *gated* by the
 *    squadron command layer); the `enemy` side runs on the `RandomAdmiral`. Both sides draw from the
 *    same one squadron model (R4) — the asymmetry is who issues the orders, not the data shape.
 *
 *  - **Class-coherent squadrons, 4 per side (R2).** Per side: one **strike wing** (3 light
 *    gunships), one **escort wing** (3 light gunships), one **line** (2 medium frigates), one
 *    **flagship** (1 heavy cruiser). 9 ships per side. Four commandable squadrons is enough surface
 *    to plausibly produce the 8–15-decision cadence over ~5 minutes (select → verb → posture →
 *    commit, across four squadrons and the developing situation) without overwhelming the coarse
 *    command bar.
 *
 *  - **A scripted overextension (the load-bearing authoring choice).** The hold/withdraw half of the
 *    command vocabulary (C1: commitment *timing*) is only exercised if the player is reliably baited
 *    into an overcommit. Emergent RandomAdmiral pressure under a seed *may never bait*, so the bait
 *    is authored into the disposition rather than left to chance:
 *
 *      The enemy **strike wing** ([ENEMY_FORMATION]'s `strike` squadron) is placed **forward and
 *      flanking** — pushed well ahead of the rest of the enemy line and offset to the player's top
 *      flank, presenting itself as an isolated, killable target right at the opening. It is the
 *      obvious thing to lunge at. But the enemy **line + flagship** sit back and centre with the
 *      longest guns; a player who commits their own top wing forward to crush the dangling strike
 *      wing pushes *into* the flagship's effective range and gets caught from the side by the enemy
 *      escort wing. **Refusing that flank — holding the top wing back, or withdrawing it once
 *      committed — is the winning read.** The bait is geometric (position + the enemy's longest-range
 *      flagship behind it), so it does not depend on the admiral's random stream choosing to advance.
 *
 *      The RandomAdmiral's aggression weighting then *reinforces* the bait (the dangling strike wing
 *      tends to keep pressing forward), but the trap exists in the static disposition even at the
 *      pure-random ablation setting — exactly so the U10 admiral-mode lever can be varied without
 *      destroying the scenario's reason to exist.
 *
 * **Layout** (1 SU = 1 m). Authored positions define each fleet's *formation shape* and centroid
 * only; `GameStateManager.startScene` rigidly translates each side along the closing axis to the
 * computed Unit 9 dynamic separation and launches them at a cruising velocity, so the absolute gap
 * here is not load-bearing — the *relative* disposition (strike wing forward + flanking, line +
 * flagship back) is. The player column sits at x < 0 facing +X; the enemy column mirrors at x > 0
 * facing the player (rotated 180°), **except** the enemy strike wing, which is pulled forward and up
 * to dangle the bait.
 *
 * Design idiom mirrors [DemoScenarioPreset]: `teamId` / `drawOrder` are inlined literals (the
 * `Ship.TEAM_*` / `DrawOrder.*` constants live downstream in `:features:game:impl`); squadron
 * membership is bound by stable per-team-scoped `squadronId`, never by list index (slot-system
 * authoring learnings); `squadronRole` carries the R2 class label to the command bar.
 */
object CommandPhase2Preset {

    /**
     * One ship in a per-side formation. [squadron] is the per-side suffix (scoped to
     * `"player-…"` / `"enemy-…"` at [SLOTS] build time so the two fleets never share an id);
     * [role] is the class-coherence label shown on the command bar (R2).
     */
    private data class FormationShip(
        val design: String,
        val x: Float,
        val y: Float,
        val squadron: String,
        val role: String,
    )

    /**
     * Player formation (x < 0, facing +X toward the enemy). Four class-coherent squadrons:
     *  - `strike` — 3 light gunships, top flank (the wing the player is tempted to throw forward).
     *  - `escort` — 3 light gunships, bottom flank.
     *  - `line`   — 2 medium frigates, centre.
     *  - `flagship` — 1 heavy cruiser, centre rear (longest guns, the anchor to fight around).
     */
    private val PLAYER_FORMATION: List<FormationShip> = listOf(
        // Strike wing — top flank, forward triangle.
        FormationShip("enemy_light", -2300f, -1000f, "strike", "strike wing"),
        FormationShip("enemy_light", -2600f, -1150f, "strike", "strike wing"),
        FormationShip("enemy_light", -2600f, -850f, "strike", "strike wing"),
        // Escort wing — bottom flank, forward triangle.
        FormationShip("enemy_light", -2300f, 1000f, "escort", "escort wing"),
        FormationShip("enemy_light", -2600f, 1150f, "escort", "escort wing"),
        FormationShip("enemy_light", -2600f, 850f, "escort", "escort wing"),
        // Line — two frigates, centre.
        FormationShip("enemy_medium", -2500f, -250f, "line", "frigate line"),
        FormationShip("enemy_medium", -2500f, 250f, "line", "frigate line"),
        // Flagship — single cruiser, centre rear (longest range).
        FormationShip("enemy_heavy", -2800f, 0f, "flagship", "flagship"),
    )

    /**
     * Enemy formation (x > 0, facing the player). **Not** a pure mirror of the player: the bait is
     * authored here. The enemy `strike` wing is pushed FORWARD (smaller |x| → closer to the player)
     * and UP onto the player's top flank, dangling as an isolated, killable target. The enemy
     * `line` + `flagship` sit BACK (larger |x|) and centre with the longest guns, so a player who
     * lunges their top wing at the dangling strike wing pushes into the flagship's effective range
     * and exposes that wing's flank to the enemy escort. Holding / refusing the flank / withdrawing
     * once committed is the winning read — the half of the vocabulary the harness must exercise.
     */
    private val ENEMY_FORMATION: List<FormationShip> = listOf(
        // Strike wing — pushed FORWARD (x ~1700 vs the line's ~2900) and UP onto the player's
        // top flank. This is the bait: isolated, forward, and the obvious thing to lunge at.
        FormationShip("enemy_light", 1700f, -1300f, "strike", "strike wing"),
        FormationShip("enemy_light", 2000f, -1450f, "strike", "strike wing"),
        FormationShip("enemy_light", 2000f, -1150f, "strike", "strike wing"),
        // Escort wing — bottom flank, normal range, positioned to catch the side of a player wing
        // that overcommits to the dangling strike wing.
        FormationShip("enemy_light", 2400f, 1000f, "escort", "escort wing"),
        FormationShip("enemy_light", 2700f, 1150f, "escort", "escort wing"),
        FormationShip("enemy_light", 2700f, 850f, "escort", "escort wing"),
        // Line — two frigates, centre, held back.
        FormationShip("enemy_medium", 2900f, -250f, "line", "frigate line"),
        FormationShip("enemy_medium", 2900f, 250f, "line", "frigate line"),
        // Flagship — cruiser, centre rear, longest guns: the jaws of the trap.
        FormationShip("enemy_heavy", 3200f, 0f, "flagship", "flagship"),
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
        } + ENEMY_FORMATION.map { ship ->
            SpawnSlotConfig(
                designName = ship.design,
                position = SceneOffset(ship.x.sceneUnit, ship.y.sceneUnit),
                teamId = "enemy",
                withAI = true,
                drawOrder = 20f,
                rotationDegrees = 180f,
                squadronId = "enemy-${ship.squadron}",
                squadronRole = ship.role,
            )
        }
}
