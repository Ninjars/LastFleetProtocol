package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.types.Scale
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * Convert a world position to raw screen-space pixels for [RadarOverlay] drawing.
 *
 * Mirrors the engine's own world→screen viewport transform
 * (`screen = (world − camera) · scale + viewportSize/2`). Kubriko's
 * `SceneOffset.toOffset(viewportManager)` extension must NOT be used for positions:
 * it applies scale only — no camera term, no viewport centring — so a plot built on
 * it ignores panning and zooms around the top-left corner instead of the view
 * centre. (Its inverse, `Offset.toSceneOffset`, IS camera-aware; the asymmetry is
 * the trap.)
 */
fun worldToScreen(
    worldPosition: SceneOffset,
    cameraPosition: SceneOffset,
    scaleFactor: Scale,
    viewportCenter: Offset,
): Offset = Offset(
    x = (worldPosition.x - cameraPosition.x).raw * scaleFactor.horizontal + viewportCenter.x,
    y = (worldPosition.y - cameraPosition.y).raw * scaleFactor.vertical + viewportCenter.y,
)
