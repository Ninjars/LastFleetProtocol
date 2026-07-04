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
 * This is the original v1 close-in-view rendering — same paths, colours, and
 * strokes — kept as dead/parked reference code behind the [ShipRenderer] seam.
 * `Ship` binds [NoOpShipRenderer] instead; the radar overlay is the game view.
 * Do not extend or re-style it — radar symbology lives in `render/radar`, not here.
 *
 * Drift presentation: while a ship is drifting under `Withdrawing` the hull is
 * desaturated (alpha halved on fill and stroke) — the v1 "visibly drift before
 * despawning" treatment, now owned here rather than computed by `Ship.draw()`.
 */
object LiteralShipRenderer : ShipRenderer {

    private const val DRIFT_ALPHA_SCALE = 0.5f

    override fun DrawScope.drawShip(
        hullLocalVertices: List<List<Offset>>,
        fillColor: Color,
        strokeColor: Color,
        isDrifting: Boolean,
    ) {
        val alphaScale = if (isDrifting) DRIFT_ALPHA_SCALE else 1f
        val fill = fillColor.copy(alpha = fillColor.alpha * alphaScale)
        val stroke = strokeColor.copy(alpha = strokeColor.alpha * alphaScale)
        for (verts in hullLocalVertices) {
            if (verts.size < 3) continue

            val path = Path()
            for (i in verts.indices) {
                if (i == 0) path.moveTo(verts[i].x, verts[i].y)
                else path.lineTo(verts[i].x, verts[i].y)
            }
            path.close()

            drawPath(path, fill, style = Fill)
            drawPath(path, stroke, style = Stroke(width = 2f))
        }
        // Heading indicator (nose marker) is a separate child actor — see HeadingIndicator
    }
}
