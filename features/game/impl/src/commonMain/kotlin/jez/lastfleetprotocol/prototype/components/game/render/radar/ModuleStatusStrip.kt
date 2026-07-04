package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import jez.lastfleetprotocol.prototype.components.game.systems.DamageState
import jez.lastfleetprotocol.prototype.components.game.systems.SystemStateSnapshot
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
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
 * Each cell is a **pictogram of the module type** (reactor / engine / bridge / keel / weapon) tinted
 * by severity — so a watcher reads *which* systems are failing, not just how many. Phase A covered
 * the 4 core systems; U6 added the [InternalSystemType.WEAPON] glyph alongside the instance roster,
 * and the strip now tiebreaks on the instance key so several same-type modules read stably.
 */

/** Maximum glyphs shown before the overflow rule trims the least-severe (keeps the strip compact). */
const val MAX_MODULE_STATUS_CELLS = 5

/** Half-extent of one module pictogram, screen-space px (so a glyph is ~2× this tall/wide). */
const val MODULE_GLYPH_HALF_PX = 8f

/**
 * Centre-to-centre spacing between glyphs, screen-space px. Wider than the glyph so adjacent
 * pictograms read as separate symbols.
 */
const val MODULE_CELL_SPACING_PX = 20f

/**
 * Vertical offset of the strip below the blip centre, screen-space px. Sits clear below the
 * squadron engagement ring (radius 16px) so the engagement indicator never hides the strip.
 */
const val MODULE_STRIP_Y_OFFSET_PX = 32f

/**
 * Half-extent of the repair-progress border box, screen-space px. Slightly larger than
 * [MODULE_GLYPH_HALF_PX] so the team-coloured frame reads cleanly around the severity glyph.
 */
const val REPAIR_BORDER_HALF_PX = MODULE_GLYPH_HALF_PX + 2f

/** Stroke width of the repair-progress border, screen-space px. */
const val REPAIR_BORDER_STROKE_PX = 1.5f

/**
 * Progress at which the **top** edge of the repair border is finally drawn (U8). Held just under
 * 1.0 so the closed box is visible for a beat before the module heals to full and the strip drops
 * its glyph — i.e. you see the box complete, *then* the icon disappears.
 */
const val REPAIR_BORDER_TOP_REVEAL = 0.95f

/**
 * Which edges of the repair-progress border to draw for a given repair [progress] in `[0, 1]`
 * (the module's HP fraction). The frame reveals **upward**: the bottom edge appears first, the two
 * sides extend up by [sideFraction], and the top edge closes the box only at
 * [REPAIR_BORDER_TOP_REVEAL]. Pure (and unit-tested) so the reveal logic is verifiable without a
 * draw scope.
 */
data class RepairBorderReveal(
    val drawBottom: Boolean,
    val sideFraction: Float,
    val drawTop: Boolean,
)

fun repairBorderReveal(progress: Float): RepairBorderReveal {
    val p = progress.coerceIn(0f, 1f)
    return RepairBorderReveal(
        drawBottom = p > 0f,
        sideFraction = p,
        drawTop = p >= REPAIR_BORDER_TOP_REVEAL,
    )
}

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
                .thenBy { it.type.ordinal }
                // Stable across multiple same-type modules (U6) — e.g. two weapons — so the strip
                // doesn't flicker frame-to-frame and the overflow cap drops a deterministic cell.
                .thenBy { it.key },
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
 * Draw the module-status [cells] (from [moduleStatusStrip]) as a centred horizontal row of
 * severity-tinted module pictograms beneath [center] (the blip's screen position). A no-op for an
 * empty strip.
 */
fun DrawScope.drawModuleStatusStrip(
    cells: List<SystemStateSnapshot>,
    center: Offset,
    theme: BattleTheme,
    repairBorderColor: Color? = null,
) {
    if (cells.isEmpty()) return
    val totalWidth = (cells.size - 1) * MODULE_CELL_SPACING_PX
    val startX = center.x - totalWidth / 2f
    val y = center.y + MODULE_STRIP_Y_OFFSET_PX
    cells.forEachIndexed { i, cell ->
        val color = moduleStatusColor(cell.state, theme) ?: return@forEachIndexed
        val cellCenter = Offset(startX + i * MODULE_CELL_SPACING_PX, y)
        drawModuleGlyph(cell.type, cellCenter, color)
        // Damage-control repair progress (U8): a team-coloured frame that reveals upward as the
        // module heals. Only for recoverable (non-destroyed) modules on a ship that actually has
        // damage control — destroyed modules are DC-proof, so they get no progress frame.
        if (repairBorderColor != null && cell.state != DamageState.DESTROYED) {
            drawRepairBorder(cellCenter, repairBorderColor, cell.hpFraction)
        }
    }
}

/**
 * Draw the upward-revealing repair-progress border (U8) around the glyph at [center], in [color],
 * for repair [progress] (the module's HP fraction). See [repairBorderReveal] for the reveal model:
 * bottom first, sides growing up, top closing at [REPAIR_BORDER_TOP_REVEAL]. Screen-space, +Y down,
 * so "up" is toward smaller Y.
 */
private fun DrawScope.drawRepairBorder(center: Offset, color: Color, progress: Float) {
    val reveal = repairBorderReveal(progress)
    val b = REPAIR_BORDER_HALF_PX
    val left = center.x - b
    val right = center.x + b
    val bottom = center.y + b
    val top = center.y - b
    val w = REPAIR_BORDER_STROKE_PX

    if (reveal.drawBottom) {
        drawLine(color, Offset(left, bottom), Offset(right, bottom), strokeWidth = w)
    }
    // Sides extend up from the bottom by the revealed fraction of the full box height.
    val sideTopY = bottom - reveal.sideFraction * (2f * b)
    if (reveal.sideFraction > 0f) {
        drawLine(color, Offset(left, bottom), Offset(left, sideTopY), strokeWidth = w)
        drawLine(color, Offset(right, bottom), Offset(right, sideTopY), strokeWidth = w)
    }
    if (reveal.drawTop) {
        drawLine(color, Offset(left, top), Offset(right, top), strokeWidth = w)
    }
}

/**
 * Draw the pictogram for [type] centred at [center], filled with [color], at [MODULE_GLYPH_HALF_PX]
 * half-extent. Exhaustive over [InternalSystemType] (no `else`) so a new module type added in Unit 6
 * must be given a deliberate glyph rather than silently rendering blank.
 */
private fun DrawScope.drawModuleGlyph(type: InternalSystemType, center: Offset, color: Color) {
    val h = MODULE_GLYPH_HALF_PX
    when (type) {
        // Reactor: a solid power core.
        InternalSystemType.REACTOR -> drawCircle(color = color, radius = h, center = center)

        // Main engine: a back-pointing thrust triangle (apex toward the stern, left).
        InternalSystemType.MAIN_ENGINE -> drawPath(
            path = Path().apply {
                moveTo(center.x - h, center.y)
                lineTo(center.x + h, center.y - h)
                lineTo(center.x + h, center.y + h)
                close()
            },
            color = color,
        )

        // Bridge: a command block (square).
        InternalSystemType.BRIDGE -> drawRect(
            color = color,
            topLeft = Offset(center.x - h, center.y - h),
            size = Size(2f * h, 2f * h),
        )

        // Keel: the structural spine (a horizontal bar).
        InternalSystemType.KEEL -> drawRect(
            color = color,
            topLeft = Offset(center.x - h, center.y - h * 0.45f),
            size = Size(2f * h, h * 0.9f),
        )

        // Weapon: a forward-pointing barrel/diamond, distinct from the engine's rear triangle.
        InternalSystemType.WEAPON -> drawPath(
            path = Path().apply {
                moveTo(center.x + h, center.y)
                lineTo(center.x, center.y - h)
                lineTo(center.x - h, center.y)
                lineTo(center.x, center.y + h)
                close()
            },
            color = color,
        )
    }
}
