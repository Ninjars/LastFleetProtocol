package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.graphics.drawscope.DrawScope
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.actor.traits.Overlay
import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.helpers.extensions.get
import com.pandulapeter.kubriko.helpers.extensions.length
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.types.Scale
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme

/**
 * The radar plot, drawn as a screen-space [Overlay] actor (Radar View Phase 1 / U3).
 *
 * Unlike world-space [com.pandulapeter.kubriko.actor.traits.Visible] actors,
 * [drawToViewport] draws in *raw screen pixels* above all world rendering. This is
 * what makes the tactical plot work:
 *
 *  - **Constant-screen-size symbology (R4):** icons and strokes are sized in px, so
 *    they never shrink/grow with zoom. World *positions* are projected via
 *    [worldToScreen] (camera-relative, scaled, viewport-centred — mirroring the
 *    engine's own viewport transform), so panning moves the plot and ships move
 *    apart as you zoom in, but each icon stays the same size — exactly the radar feel.
 *  - **Literal view off (R1):** the first draw call paints an opaque
 *    [BattleTheme.fieldBackground] rect over the entire viewport, covering every
 *    world-space draw beneath it (hulls, heading indicators, turrets, debug vectors).
 *    Symbology is then drawn on top. (`Ship` also binds a no-op renderer so it does
 *    no wasted hull drawing.)
 *
 * Pan/zoom is unaffected: an [Overlay] only draws and never consumes pointer events,
 * so the existing `InputController` keeps driving the camera.
 *
 * Reads all colours and stroke weights from the injected [theme] (R3). Trails,
 * blips, range rings, markers and status decoration are later units (U4/U5); U3 draws
 * only the field, class icons (R5) and velocity vectors (R6).
 */
class RadarOverlay(
    private val theme: BattleTheme,
) : Overlay, Dynamic {

    /**
     * Smaller draws on top (the engine inverts overlay order). A small value keeps
     * the radar above any other overlays.
     */
    override val overlayDrawingOrder: Float = -100f

    private lateinit var actorManager: ActorManager
    private lateinit var viewportManager: ViewportManager

    override fun onAdded(kubriko: Kubriko) {
        actorManager = kubriko.get()
        viewportManager = kubriko.get()
    }

    // U3 keeps simulation-coupled work out of the overlay; U4/U5 will sample trails
    // and age markers here on the simulation delta.
    override fun update(deltaTimeInMilliseconds: Int) = Unit

    override fun DrawScope.drawToViewport() {
        // 1. Opaque field over the whole viewport — hides all world rendering.
        drawRect(color = theme.fieldBackground, size = size)

        // 2. Ship symbology on top. Camera/scale sampled once per frame.
        val cameraPosition = viewportManager.cameraPosition.value
        val scaleFactor = viewportManager.scaleFactor.value
        val viewportCenter = Offset(size.width / 2f, size.height / 2f)
        for (actor in actorManager.allActors.value) {
            if (actor !is Ship) continue
            if (actor.lifecycle is ShipLifecycle.Destroyed) continue
            drawShip(actor, cameraPosition, scaleFactor, viewportCenter)
        }
    }

    private fun DrawScope.drawShip(
        ship: Ship,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val center = worldToScreen(ship.body.position, cameraPosition, scaleFactor, viewportCenter)
        val factionColor = when (ship.teamId) {
            Ship.TEAM_PLAYER -> theme.friendly
            Ship.TEAM_ENEMY -> theme.hostile
            else -> theme.neutral
        }

        // Velocity vector (R6): drawn first so the icon overlays its base. The end
        // point is a *world* position (position + velocity·scale) projected like the
        // ship itself, so the vector lengthens/shortens with zoom like real distances.
        val speed = ship.velocity.length().raw
        if (speed > MIN_VELOCITY_FOR_VECTOR) {
            val tip = worldToScreen(
                worldPosition = ship.body.position + ship.velocity * VECTOR_TIME_SCALE,
                cameraPosition = cameraPosition,
                scaleFactor = scaleFactor,
                viewportCenter = viewportCenter,
            )
            drawLine(
                color = theme.velocityVector,
                start = center,
                end = tip,
                strokeWidth = theme.vectorStrokeWidth,
            )
        }

        // Class icon (R5), constant screen size, rotated to heading.
        drawShipIcon(
            icon = iconFor(ship.shipClass),
            center = center,
            rotationRadians = ship.body.rotation.normalized,
            sizePx = ICON_SIZE_PX,
            color = factionColor,
            strokeWidth = theme.iconStrokeWidth,
        )
    }

    private companion object {
        /** Icon nominal half-extent in screen px (constant regardless of zoom, R4). */
        const val ICON_SIZE_PX = 9f

        /**
         * Seconds of projected travel the velocity vector represents. The tip is the
         * world position the ship would reach in this many seconds at current
         * velocity, so faster ships show longer vectors (length ∝ speed, R6).
         * A readable tunable — iterated visually later.
         */
        const val VECTOR_TIME_SCALE = 2f

        /** Below this speed (scene-units/s) the vector is skipped to avoid a zero-length artefact. */
        const val MIN_VELOCITY_FOR_VECTOR = 0.5f
    }
}
