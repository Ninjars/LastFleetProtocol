package jez.lastfleetprotocol.prototype.components.game.render.literal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * A [ShipRenderer] that draws nothing.
 *
 * Radar View Phase 1 / Unit 3: the literal close-in hull view is turned off by
 * binding this no-op renderer into `Ship.draw()`. World-space ship symbology now
 * comes exclusively from the screen-space `RadarOverlay` (see `render/radar`), which
 * also paints an opaque field over the world. Switching `Ship`'s renderer here (in
 * addition to the overlay's field rect) honours the plan's "literal path off"
 * intent and avoids per-ship hull draw work that would only be painted over.
 *
 * [LiteralShipRenderer] is retained intact as parked reference code.
 */
object NoOpShipRenderer : ShipRenderer {

    override fun DrawScope.drawShip(
        hullLocalVertices: List<List<Offset>>,
        fillColor: Color,
        strokeColor: Color,
        isDrifting: Boolean,
    ) {
        // Intentionally empty — ships are drawn by the radar overlay in screen space.
    }
}
