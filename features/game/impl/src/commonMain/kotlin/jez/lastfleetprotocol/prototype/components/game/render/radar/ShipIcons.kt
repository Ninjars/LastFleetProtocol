package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tactical-plot ship icons (Radar View Phase 1 / Unit 3, R5).
 *
 * A small vector symbology set, one shape per hull class, plus a generic fallback
 * for blank/unknown classes. Shapes are drawn in raw *screen space* at a fixed
 * pixel size by [drawShipIcon], rotated to the ship's heading — so they stay a
 * constant on-screen size regardless of zoom (R4 falls out of screen-space drawing).
 *
 * The class→icon mapping ([iconFor]) is intentionally pure and free of Compose draw
 * types so it can be unit-tested in isolation.
 */
enum class ShipIcon {
    FIGHTER,
    FRIGATE,
    CRUISER,

    /** Generic shape for blank or unrecognised ship classes (R5 fallback). */
    FALLBACK,
}

/**
 * Map a [shipClass] string to its [ShipIcon]. Matching is case-insensitive and
 * trims surrounding whitespace. Blank or unrecognised classes return
 * [ShipIcon.FALLBACK].
 */
fun iconFor(shipClass: String): ShipIcon = when (shipClass.trim().lowercase()) {
    "fighter" -> ShipIcon.FIGHTER
    "frigate" -> ShipIcon.FRIGATE
    "cruiser" -> ShipIcon.CRUISER
    else -> ShipIcon.FALLBACK
}

// Icon geometry is constant per shape — pre-built once rather than allocated per
// ship per frame inside the overlay's draw loop (hot path).

// Fighter: small forward-pointing chevron/arrowhead.
private val FIGHTER_POINTS = listOf(
    Offset(1.0f, 0f),
    Offset(-0.7f, 0.8f),
    Offset(-0.3f, 0f),
    Offset(-0.7f, -0.8f),
)

// Frigate: elongated diamond (longer along the heading axis).
private val FRIGATE_POINTS = listOf(
    Offset(1.3f, 0f),
    Offset(0f, 0.6f),
    Offset(-1.3f, 0f),
    Offset(0f, -0.6f),
)

// Cruiser: larger hexagon, also stretched along the heading axis.
private val CRUISER_POINTS = listOf(
    Offset(1.4f, 0f),
    Offset(0.7f, 0.9f),
    Offset(-0.7f, 0.9f),
    Offset(-1.4f, 0f),
    Offset(-0.7f, -0.9f),
    Offset(0.7f, -0.9f),
)

// Fallback: simple square (axis-aligned in local space, rotated with heading).
private val FALLBACK_POINTS = listOf(
    Offset(1.0f, 1.0f),
    Offset(-1.0f, 1.0f),
    Offset(-1.0f, -1.0f),
    Offset(1.0f, -1.0f),
)

private val ShipIcon.localPoints: List<Offset>
    get() = when (this) {
        ShipIcon.FIGHTER -> FIGHTER_POINTS
        ShipIcon.FRIGATE -> FRIGATE_POINTS
        ShipIcon.CRUISER -> CRUISER_POINTS
        ShipIcon.FALLBACK -> FALLBACK_POINTS
    }

/**
 * Draw [icon] centred at [center] (screen-space px), rotated by [rotationRadians]
 * (the ship's heading), at the given [sizePx] (the icon's nominal half-extent in
 * px), stroked with [color] at [strokeWidth]. The +X axis at rotation 0 points in
 * the ship's forward/nose direction, matching the world heading convention.
 */
fun DrawScope.drawShipIcon(
    icon: ShipIcon,
    center: Offset,
    rotationRadians: Float,
    sizePx: Float,
    color: Color,
    strokeWidth: Float,
) {
    val points = icon.localPoints

    val cosR = cos(rotationRadians)
    val sinR = sin(rotationRadians)
    val path = Path()
    points.forEachIndexed { i, p ->
        val sx = p.x * sizePx
        val sy = p.y * sizePx
        val x = center.x + sx * cosR - sy * sinR
        val y = center.y + sx * sinR + sy * cosR
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color, style = Stroke(width = strokeWidth))
}
