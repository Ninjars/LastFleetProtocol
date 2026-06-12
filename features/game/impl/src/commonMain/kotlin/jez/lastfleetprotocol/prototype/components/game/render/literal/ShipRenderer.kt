package jez.lastfleetprotocol.prototype.components.game.render.literal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Swappable seam for how a [jez.lastfleetprotocol.prototype.components.game.actors.Ship]
 * draws itself in its `DrawScope.draw()` (Radar View Phase 1).
 *
 * Two implementations exist: [NoOpShipRenderer] is the one `Ship` binds — the game
 * view is the screen-space `RadarOverlay` (see `render/radar`), so ships draw no
 * literal hulls. [LiteralShipRenderer] is the parked v1 close-in hull prototype,
 * retained as reference code behind this seam.
 */
interface ShipRenderer {

    /**
     * Draw the ship hull in body-local scene space. [hullLocalVertices] are the
     * pre-computed hull polygons; [fillColor] / [strokeColor] are the base team
     * colours. Lifecycle presentation (e.g. drift desaturation while [isDrifting])
     * is the implementation's concern, so no per-frame colour work happens when the
     * bound renderer draws nothing.
     */
    fun DrawScope.drawShip(
        hullLocalVertices: List<List<Offset>>,
        fillColor: Color,
        strokeColor: Color,
        isDrifting: Boolean,
    )
}
