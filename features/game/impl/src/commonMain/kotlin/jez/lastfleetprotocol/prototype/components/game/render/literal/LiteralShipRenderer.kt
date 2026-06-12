package jez.lastfleetprotocol.prototype.components.game.render.literal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Renders a ship as the literal top-down vector hull silhouette: translucent fill
 * plus a bright outline stroke, drawn in body-local scene space.
 *
 * PARKED LITERAL PROTOTYPE (Radar View Phase 1, R1).
 *
 * This is the original v1 close-in-view rendering. It is retained verbatim — same
 * paths, colours, and strokes — as the *active* ship renderer behind the
 * [ShipRenderer] seam until Unit 3 swaps in the screen-space radar overlay. At that
 * point this implementation is "turned off" simply by no longer delegating
 * `Ship.draw()` to it (or binding a no-op renderer); the code stays as dead/parked
 * reference for the close-in prototype. Do not extend or re-style it — radar
 * symbology lives in `render/radar`, not here.
 */
object LiteralShipRenderer : ShipRenderer {

    override fun DrawScope.drawShip(
        hullLocalVertices: List<List<Offset>>,
        fillColor: Color,
        strokeColor: Color,
    ) {
        for (verts in hullLocalVertices) {
            if (verts.size < 3) continue

            val path = Path()
            for (i in verts.indices) {
                if (i == 0) path.moveTo(verts[i].x, verts[i].y)
                else path.lineTo(verts[i].x, verts[i].y)
            }
            path.close()

            drawPath(path, fillColor, style = Fill)
            drawPath(path, strokeColor, style = Stroke(width = 2f))
        }
        // Heading indicator (nose marker) is a separate child actor — see HeadingIndicator
    }
}
