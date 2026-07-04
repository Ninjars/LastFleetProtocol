package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.math.sqrt

/**
 * Closed-form, allocation-free 2D geometry shared by the precise inner-hull hit gate (`Ship`) and
 * the area-burst overlap test (`AreaBurst`) — Phase 3 / U7. All inputs are in the canonical
 * ship-local frame (metres, centre origin, +X forward); nothing here allocates per call, honouring
 * the hot-path rule.
 */
internal object Geometry2D {

    /** True if point ([px],[py]) is inside the (possibly concave) polygon [verts] (ray-cast / even-odd). */
    fun pointInPolygon(px: Float, py: Float, verts: List<SceneOffset>): Boolean {
        if (verts.size < 3) return false
        var inside = false
        var j = verts.size - 1
        for (i in verts.indices) {
            val xi = verts[i].x.raw; val yi = verts[i].y.raw
            val xj = verts[j].x.raw; val yj = verts[j].y.raw
            if (((yi > py) != (yj > py)) &&
                (px < (xj - xi) * (py - yi) / (yj - yi) + xi)
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    /** Distance from point ([px],[py]) to the segment a→b. */
    fun distancePointToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq < 1e-12f) 0f else (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * dx
        val cy = ay + t * dy
        val ex = px - cx
        val ey = py - cy
        return sqrt(ex * ex + ey * ey)
    }

    /**
     * True if the circle (centre ([cx],[cy]), radius [r] ≥ 0) intersects the polygon [verts] — i.e.
     * the centre is inside, or the circle reaches any edge. A radius-0 circle reduces to a
     * point-in-polygon test (the point-burst case). Empty/degenerate polygons never intersect.
     */
    fun circleIntersectsPolygon(cx: Float, cy: Float, r: Float, verts: List<SceneOffset>): Boolean {
        if (verts.size < 3) return false
        if (pointInPolygon(cx, cy, verts)) return true
        if (r <= 0f) return false
        var j = verts.size - 1
        for (i in verts.indices) {
            val d = distancePointToSegment(
                cx, cy,
                verts[j].x.raw, verts[j].y.raw,
                verts[i].x.raw, verts[i].y.raw,
            )
            if (d <= r) return true
            j = i
        }
        return false
    }
}
