package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import jez.lastfleetprotocol.prototype.components.game.systems.DamageState
import jez.lastfleetprotocol.prototype.components.game.systems.SystemStateSnapshot
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme

/**
 * The always-on, glanceable per-ship capability strip drawn under a blip (Phase 3 Unit 8 / R12):
 * one dot per **impaired** module, colour-coded yellow → red → dark-red, hidden entirely when the
 * ship is healthy (no clutter).
 *
 * The selection + colour mapping are pure (and unit-tested in `ModuleStatusStripTest`); only the
 * dot layout in [drawModuleStatusStrip] touches Compose. Drawn in screen space at a constant pixel
 * size, screen-anchored (not heading-rotated) so the capability read stays steady as the ship turns
 * — matching the constant-size `drawShipIcon` convention.
 *
 * Phase A scope: this narrates the 4 core systems by **severity**, not yet by module identity
 * (turrets aren't damageable modules until Unit 6). Type-distinct glyphs arrive with the instance
 * roster, when the legibility check is re-run (see the Phase A note in the plan).
 */

/** Maximum dots shown before the overflow rule trims the least-severe (keeps the strip compact). */
const val MAX_MODULE_STATUS_CELLS = 5

/** Radius of one status dot, screen-space px. */
const val MODULE_CELL_RADIUS_PX = 2f

/** Centre-to-centre spacing between dots, screen-space px. */
const val MODULE_CELL_SPACING_PX = 5.5f

/** Vertical offset of the strip below the blip centre, screen-space px. */
const val MODULE_STRIP_Y_OFFSET_PX = 13f

/**
 * Select the impaired-module cells to render, most-severe first, capped at [maxCells].
 *
 * Healthy modules are dropped (the strip is hidden when every module is healthy). Ordering is
 * deterministic: severity descending ([DamageState] ordinal), ties broken by module type ordinal,
 * so the strip is stable frame-to-frame and the overflow cap drops the **least** severe.
 */
fun moduleStatusStrip(
    snapshot: List<SystemStateSnapshot>,
    maxCells: Int = MAX_MODULE_STATUS_CELLS,
): List<SystemStateSnapshot> {
    if (maxCells <= 0) return emptyList()
    return snapshot
        .filter { it.state != DamageState.HEALTHY }
        .sortedWith(
            compareByDescending<SystemStateSnapshot> { it.state.ordinal }
                .thenBy { it.type.ordinal },
        )
        .take(maxCells)
}

/**
 * The strip colour for [state], or `null` for [DamageState.HEALTHY] (drawn as nothing). Exhaustive
 * over [DamageState] so a new band can't silently render colourless.
 */
fun moduleStatusColor(state: DamageState, theme: BattleTheme): Color? = when (state) {
    DamageState.HEALTHY -> null
    DamageState.DAMAGED -> theme.moduleStatusDamaged
    DamageState.DISABLED -> theme.moduleStatusDisabled
    DamageState.DESTROYED -> theme.moduleStatusDestroyed
}

/**
 * Draw the module-status [cells] (from [moduleStatusStrip]) as a centred horizontal row of dots
 * beneath [center] (the blip's screen position). A no-op for an empty strip.
 */
fun DrawScope.drawModuleStatusStrip(
    cells: List<SystemStateSnapshot>,
    center: Offset,
    theme: BattleTheme,
) {
    if (cells.isEmpty()) return
    val totalWidth = (cells.size - 1) * MODULE_CELL_SPACING_PX
    val startX = center.x - totalWidth / 2f
    val y = center.y + MODULE_STRIP_Y_OFFSET_PX
    cells.forEachIndexed { i, cell ->
        val color = moduleStatusColor(cell.state, theme) ?: return@forEachIndexed
        drawCircle(
            color = color,
            radius = MODULE_CELL_RADIUS_PX,
            center = Offset(startX + i * MODULE_CELL_SPACING_PX, y),
        )
    }
}
