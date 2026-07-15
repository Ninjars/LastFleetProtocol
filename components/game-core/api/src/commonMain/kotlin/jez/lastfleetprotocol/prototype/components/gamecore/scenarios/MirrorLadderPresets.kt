package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * The symmetric mirror **scale ladder** for the battleplans agency sweep (Phase 4 / Unit A5, R19): the
 * same fleet at 9v9 / 18v18 / 36v36 so the gate can test whether the `plan-active − plan-static` edge
 * **rises with engagement scale** (concentrate-and-defeat-in-detail).
 *
 * Each rung tiles the canonical symmetric demo formation ([DemoScenarioPreset.SLOTS]) along the Y axis
 * `copies` times, offsetting each copy and suffixing its squadron ids so every squadron stays uniquely
 * identifiable. Tiling a symmetric formation keeps every rung symmetric by construction, so a mirror
 * fight stays fair while the fleet count scales without re-authoring ship layout — and the plan's
 * `buildPlayerBattleplan` splits the per-side squadron ids into divisions regardless of rung size.
 */
object MirrorLadderPresets {

    /** Vertical gap (m) between tiled copies — clear of the demo formation's ~2.3 km height. */
    private const val TILE_Y_STRIDE_M = 3_200f

    /** Tile the demo formation [copies] times along Y, centred on y = 0, with per-copy squadron ids. */
    private fun tiled(name: String, copies: Int): Scenario {
        val base = DemoScenarioPreset.SLOTS
        val y0 = -(copies - 1) * TILE_Y_STRIDE_M / 2f
        val slots = (0 until copies).flatMap { copy ->
            val dy = y0 + copy * TILE_Y_STRIDE_M
            base.map { slot ->
                slot.copy(
                    position = SceneOffset(slot.position.x, (slot.position.y.raw + dy).sceneUnit),
                    squadronId = slot.squadronId?.let { "$it-$copy" },
                )
            }
        }
        return Scenario(name = name, slots = slots)
    }

    /** 9v9 — one tile (the canonical demo composition under the mirror-ladder name). */
    val MIRROR_9V9: Scenario = Scenario(name = "mirror-9v9", slots = DemoScenarioPreset.SLOTS)

    /** 18v18 — two tiles. */
    val MIRROR_18V18: Scenario = tiled("mirror-18v18", copies = 2)

    /** 36v36 — four tiles (the scale the agency thesis rests on). */
    val MIRROR_36V36: Scenario = tiled("mirror-36v36", copies = 4)
}
