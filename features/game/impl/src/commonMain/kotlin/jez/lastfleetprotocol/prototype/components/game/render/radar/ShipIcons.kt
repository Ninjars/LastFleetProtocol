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
//
// Each icon is a set of open polylines (strips). All classes share the same
// forward-pointing OPEN-BACKED ARROW so heading is unambiguous at a glance
// (the checkpoint flagged the larger closed icons as reading direction poorly);
// the geometry *behind* the arrow grows with hull class so role stays legible.
// Local space: +X is the nose (heading), unit ≈ icon half-extent.

/** Shared prow: an open chevron pointing +X — the unambiguous heading cue. */
private val FORWARD_ARROW = listOf(
    Offset(-0.5f, 0.7f),
    Offset(1.1f, 0f),
    Offset(-0.5f, -0.7f),
)

// Fighter: just the arrow — smallest, fastest, nothing behind it.
private val FIGHTER_STRIPS = listOf(FORWARD_ARROW)

// Frigate: arrow + a short hull body trailing behind the prow.
private val FRIGATE_STRIPS = listOf(
    FORWARD_ARROW,
    listOf(
        Offset(-0.4f, 0.5f),
        Offset(-1.3f, 0.35f),
        Offset(-1.3f, -0.35f),
        Offset(-0.4f, -0.5f),
    ),
)

// Cruiser: arrow + a long hull body + a beam line — clearly the largest.
private val CRUISER_STRIPS = listOf(
    FORWARD_ARROW,
    listOf(
        Offset(-0.4f, 0.6f),
        Offset(-1.9f, 0.45f),
        Offset(-1.9f, -0.45f),
        Offset(-0.4f, -0.6f),
    ),
    listOf(
        Offset(-1.0f, 0.6f),
        Offset(-1.0f, -0.6f),
    ),
)

// Fallback: arrow + a closed square (first point repeated to close the polyline).
private val FALLBACK_STRIPS = listOf(
    FORWARD_ARROW,
    listOf(
        Offset(-0.4f, 0.8f),
        Offset(-1.6f, 0.8f),
        Offset(-1.6f, -0.8f),
        Offset(-0.4f, -0.8f),
        Offset(-0.4f, 0.8f),
    ),
)

private val ShipIcon.localStrips: List<List<Offset>>
    get() = when (this) {
        ShipIcon.FIGHTER -> FIGHTER_STRIPS
        ShipIcon.FRIGATE -> FRIGATE_STRIPS
        ShipIcon.CRUISER -> CRUISER_STRIPS
        ShipIcon.FALLBACK -> FALLBACK_STRIPS
    }

/**
 * Per-class size multiplier applied to the nominal icon size, so bigger hulls draw
 * bigger symbols (heading clarity + class legibility). Fighter is the baseline.
 */
private val ShipIcon.sizeScale: Float
    get() = when (this) {
        ShipIcon.FIGHTER -> 1.0f
        ShipIcon.FRIGATE -> 1.3f
        ShipIcon.CRUISER -> 1.5f
        ShipIcon.FALLBACK -> 1.0f
    }

/**
 * Draw [icon] centred at [center] (screen-space px), rotated by [rotationRadians]
 * (the ship's heading), at the given [sizePx] (the icon's nominal half-extent in
 * px), stroked with [color] at [strokeWidth]. The +X axis at rotation 0 points in
 * the ship's forward/nose direction, matching the world heading convention.
 *
 * Each icon is one or more open polylines (strips) — the shared forward arrow plus
 * class-specific body geometry — drawn open (not auto-closed); shapes that should
 * read as closed repeat their first point.
 */
fun DrawScope.drawShipIcon(
    icon: ShipIcon,
    center: Offset,
    rotationRadians: Float,
    sizePx: Float,
    color: Color,
    strokeWidth: Float,
) {
    val cosR = cos(rotationRadians)
    val sinR = sin(rotationRadians)
    val scaledSize = sizePx * icon.sizeScale
    val path = Path()
    for (strip in icon.localStrips) {
        strip.forEachIndexed { i, p ->
            val sx = p.x * scaledSize
            val sy = p.y * scaledSize
            val x = center.x + sx * cosR - sy * sinR
            val y = center.y + sx * sinR + sy * cosR
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
    }
    drawPath(path, color, style = Stroke(width = strokeWidth))
}
