package jez.lastfleetprotocol.prototype.components.game.actors

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * Simple class-based hull collision rectangles (Radar View Phase 1 checkpoint).
 *
 * The literal keel polygons were authored for the old close-in view (roughly
 * square, ~100×100 m) and read as far too large for the iconographic radar plot.
 * Collision now uses a plain rectangle per ship class sized to recall real warship
 * proportions — long and thin — with the length along the hull's forward (+X) axis.
 *
 * Used both for the live collision mask ([HullCollider]) and the faint
 * debug-bounds outline the radar overlay draws around each ship.
 *
 * Multi-hull ships are out of scope for Phase 1 (the bundled fleet is keel-only);
 * the per-hull armour model is a Phase 3 concern. Until then every hull collider
 * on a ship shares the ship-class rectangle.
 */
data class HullBounds(
    /** Length along the forward/heading (+X) axis, metres. */
    val lengthM: Float,
    /** Beam (Y) width, metres. */
    val widthM: Float,
) {
    /**
     * Rectangle corners in hull-local space (centre origin, +X forward), CCW.
     * 1 scene unit = 1 m.
     */
    fun rectangleVertices(): List<SceneOffset> {
        val halfLength = lengthM / 2f
        val halfWidth = widthM / 2f
        return listOf(
            SceneOffset(halfLength.sceneUnit, (-halfWidth).sceneUnit),
            SceneOffset(halfLength.sceneUnit, halfWidth.sceneUnit),
            SceneOffset((-halfLength).sceneUnit, halfWidth.sceneUnit),
            SceneOffset((-halfLength).sceneUnit, (-halfWidth).sceneUnit),
        )
    }
}

/**
 * Hull collision rectangle for a [shipClass] string (case-insensitive). Unknown /
 * blank classes fall back to frigate-ish dimensions. Gunships are the `fighter`
 * class. Sizes recall real warships (checkpoint decision):
 * cruiser 200×15, frigate 100×12, gunship 25×5.
 */
fun hullBoundsForClass(shipClass: String): HullBounds = when (shipClass.trim().lowercase()) {
    "cruiser" -> HullBounds(lengthM = 200f, widthM = 15f)
    "frigate" -> HullBounds(lengthM = 100f, widthM = 12f)
    "fighter" -> HullBounds(lengthM = 25f, widthM = 5f)
    else -> HullBounds(lengthM = 100f, widthM = 12f)
}
