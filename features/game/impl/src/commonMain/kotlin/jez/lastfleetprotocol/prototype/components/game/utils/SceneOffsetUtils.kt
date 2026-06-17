package jez.lastfleetprotocol.prototype.components.game.utils

import com.pandulapeter.kubriko.helpers.extensions.cos
import com.pandulapeter.kubriko.helpers.extensions.sin
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset

fun SceneOffset.rotate(angle: AngleRadians) =
    SceneOffset(
        x = (this.x * angle.cos - this.y * angle.sin),
        y = this.x * angle.sin + this.y * angle.cos,
    )

/**
 * The arithmetic mean (centroid) of every offset in the receiver, or `null` when empty (D1 —
 * the single home for the sumX/sumY/n centroid loop previously duplicated across the squadron
 * geometry call-sites). Single pass; no intermediate allocation.
 */
internal fun Iterable<SceneOffset>.centroidOrNull(): SceneOffset? {
    var sumX = 0f
    var sumY = 0f
    var n = 0
    for (o in this) {
        sumX += o.x.raw
        sumY += o.y.raw
        n++
    }
    if (n == 0) return null
    return SceneOffset((sumX / n).sceneUnit, (sumY / n).sceneUnit)
}
