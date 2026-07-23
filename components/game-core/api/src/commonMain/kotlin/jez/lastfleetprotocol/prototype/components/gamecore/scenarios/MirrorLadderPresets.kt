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

    /**
     * Extra stand-off (m) each side is pushed out from centre, **doubling** the fleet start separation:
     * the demo's ~5 km gap (centres at x = ±2500) becomes ~10 km (centres at ±5000). Gives the L3/L2
     * doctrine room to manoeuvre — van advance, hammer swing wide — before contact, so the behaviour is
     * watchable. Scoped to the mirror ladder; the shipped demo formation is unchanged.
     */
    private const val SEPARATION_SHIFT_M = 2_500f

    /** Push a slot's x outward from centre by [SEPARATION_SHIFT_M] (doubling the inter-fleet gap). */
    private fun spreadX(x: Float): Float = if (x >= 0f) x + SEPARATION_SHIFT_M else x - SEPARATION_SHIFT_M

    /**
     * Tile the demo formation [copies] times along Y (centred on y = 0), doubling the inter-fleet gap.
     * Squadron ids are suffixed per copy only when tiling (copies > 1), so the 9v9 rung keeps the demo's
     * original ids.
     */
    private fun tiled(name: String, copies: Int): Scenario {
        val base = DemoScenarioPreset.SLOTS
        val y0 = -(copies - 1) * TILE_Y_STRIDE_M / 2f
        val slots = (0 until copies).flatMap { copy ->
            val dy = y0 + copy * TILE_Y_STRIDE_M
            base.map { slot ->
                slot.copy(
                    position = SceneOffset(spreadX(slot.position.x.raw).sceneUnit, (slot.position.y.raw + dy).sceneUnit),
                    squadronId = if (copies == 1) slot.squadronId else slot.squadronId?.let { "$it-$copy" },
                )
            }
        }
        return Scenario(name = name, slots = slots)
    }

    /** 9v9 — one tile (the demo composition at doubled fleet separation). */
    val MIRROR_9V9: Scenario = tiled("mirror-9v9", copies = 1)

    /** 18v18 — two tiles. */
    val MIRROR_18V18: Scenario = tiled("mirror-18v18", copies = 2)

    /** 36v36 — four tiles (the scale the agency thesis rests on). */
    val MIRROR_36V36: Scenario = tiled("mirror-36v36", copies = 4)
}
