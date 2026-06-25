package jez.lastfleetprotocol.prototype.components.gamecore.data

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * The canonical ship-geometry frame (Phase 3 Unit 4, KTD3): a simple class-based hull rectangle.
 *
 * The literal keel polygons were authored for the old close-in view (roughly square, ~100×100 m)
 * and read as far too large for the iconographic radar plot. Collision, damage geometry, and burst
 * placement now all share this one frame — a plain rectangle per ship class sized to recall real
 * warship proportions (long and thin), with the length along the hull's forward (+X) axis.
 *
 * This lives in game-core `api` (not impl) because it is the single coordinate frame that both the
 * runtime collision mask ([HullBounds.rectangleVertices] via the impl `HullCollider`) **and** the
 * pure ship-design converter reconcile into — so module `bounds` and the collision rectangle are
 * guaranteed to agree (KTD3: one frame). 1 scene unit = 1 m.
 */
data class HullBounds(
    /** Length along the forward/heading (+X) axis, metres. */
    val lengthM: Float,
    /** Beam (Y) width, metres. */
    val widthM: Float,
) {
    /**
     * Rectangle corners in hull-local space (centre origin, +X forward), CCW.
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
 * Hull collision rectangle for a [shipClass] string (case-insensitive). Unknown / blank classes
 * fall back to frigate-ish dimensions. Gunships are the `fighter` class. Sizes recall real warships
 * (checkpoint decision): cruiser 200×15, frigate 100×12, gunship 25×5.
 */
fun hullBoundsForClass(shipClass: String): HullBounds = when (shipClass.trim().lowercase()) {
    "cruiser" -> HullBounds(lengthM = 200f, widthM = 15f)
    "frigate" -> HullBounds(lengthM = 100f, widthM = 12f)
    "fighter" -> HullBounds(lengthM = 25f, widthM = 5f)
    else -> HullBounds(lengthM = 100f, widthM = 12f)
}
