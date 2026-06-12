package jez.lastfleetprotocol.prototype.components.game.render.literal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Swappable seam for how a [jez.lastfleetprotocol.prototype.components.game.actors.Ship]
 * draws itself in its `DrawScope.draw()`.
 *
 * Introduced by Radar View Phase 1 / Unit 1 so the literal hull rendering can be
 * isolated as parked dead code and later turned off in one place. The current (and
 * only) implementation is [LiteralShipRenderer]; `Ship.draw()` delegates to it.
 * Unit 3 replaces the literal view with the screen-space radar overlay — at which
 * point `Ship` either stops delegating here or binds a no-op renderer, without
 * touching the parked literal draw code.
 */
interface ShipRenderer {

    /**
     * Draw the ship hull in body-local scene space. [hullLocalVertices] are the
     * pre-computed hull polygons; [fillColor] / [strokeColor] already have any
     * lifecycle alpha scaling applied by the caller.
     */
    fun DrawScope.drawShip(
        hullLocalVertices: List<List<Offset>>,
        fillColor: Color,
        strokeColor: Color,
    )
}
