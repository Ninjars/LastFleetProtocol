package jez.lastfleetprotocol.prototype.components.game.render.radar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.actor.traits.Overlay
import com.pandulapeter.kubriko.helpers.extensions.get
import com.pandulapeter.kubriko.helpers.extensions.length
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.types.Scale
import com.pandulapeter.kubriko.types.SceneOffset
import androidx.compose.ui.graphics.Color
import jez.lastfleetprotocol.prototype.components.game.actors.Bullet
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme
import kotlinx.coroutines.flow.StateFlow

/**
 * The radar plot, drawn as a screen-space [Overlay] actor (Radar View Phase 1 / U3+U4).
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
 * U4 adds motion & fire: fading ship trails sampled by a scene-scoped [TrailTracker]
 * (R7), projectile blips with velocity-derived gradient tails (R9), and per-ship
 * turret-range rings gated on the [showRangeRings] display layer (R8). Trail
 * sampling happens in [update] on the *simulation* delta, gated on
 * `StateManager.isRunning` (mirroring `Bullet`'s self-gate) so pausing appends no
 * samples. Reads all colours and stroke weights from the injected [theme] (R3).
 *
 * U5 adds combat legibility: TTL'd world-anchored impact/loss markers fed by
 * [BattleEvents] into a scene-scoped [ImpactMarkerTracker] (R10) — subscription
 * attaches in [onAdded], detaches in [onRemoved], and `clearScene` resets the
 * emission point as a backstop — plus ship-status decoration from lifecycle and
 * damage state (R11): a drifting `LiftFailed` ship draws in `statusDisabled`, an
 * Active-but-hurt ship gains a `statusDamaged` core dot. Markers age in [update]
 * on the same gated sim delta as trails, so pause freezes TTLs.
 */
class RadarOverlay(
    private val theme: BattleTheme,
    private val showRangeRings: StateFlow<Boolean>,
) : Overlay, Dynamic {

    /**
     * Smaller draws on top (the engine inverts overlay order). A small value keeps
     * the radar above any other overlays.
     */
    override val overlayDrawingOrder: Float = -100f

    private lateinit var actorManager: ActorManager
    private lateinit var viewportManager: ViewportManager
    private lateinit var stateManager: StateManager

    /**
     * Scene-scoped trail history (R7): this overlay is recreated per scene by
     * `GameStateManager.startScene` and removed with `clearScene`, so the tracker's
     * buffers can never leak across scenes. The `isRunning` gate stops sampling
     * (and trail aging) while paused.
     */
    private val trailTracker = TrailTracker(
        isRunning = { stateManager.isRunning.value },
    )

    /**
     * Scene-scoped impact/loss markers (R10): same ownership story as
     * [trailTracker] — recreated with the overlay each scene, gone with
     * `clearScene`, TTLs frozen while paused.
     */
    private val markerTracker = ImpactMarkerTracker(
        isRunning = { stateManager.isRunning.value },
    )

    /**
     * Stable subscriber reference so [onRemoved] detaches exactly what [onAdded]
     * attached (a method reference would allocate a fresh lambda per use site).
     */
    private val eventSubscriber: (ImpactEvent) -> Unit = markerTracker::record

    override fun onAdded(kubriko: Kubriko) {
        actorManager = kubriko.get()
        viewportManager = kubriko.get()
        stateManager = kubriko.get()
        BattleEvents.subscribe(eventSubscriber)
    }

    override fun onRemoved() {
        BattleEvents.unsubscribe(eventSubscriber)
    }

    // Simulation-coupled work only: trail sampling and marker aging advance on the
    // sim delta so sim-rate multipliers age them in sim time (pause freezes both).
    override fun update(deltaTimeInMilliseconds: Int) {
        trailTracker.advance(deltaTimeInMilliseconds, livePositionsByShip())
        markerTracker.advance(deltaTimeInMilliseconds)
    }

    /** Live (non-destroyed) ship positions keyed by ship identity, for [TrailTracker]. */
    private fun livePositionsByShip(): Map<Any, SceneOffset> = buildMap {
        for (actor in actorManager.allActors.value) {
            if (actor !is Ship) continue
            if (actor.lifecycle is ShipLifecycle.Destroyed) continue
            put(actor, actor.body.position)
        }
    }

    override fun DrawScope.drawToViewport() {
        // 1. Opaque field over the whole viewport — hides all world rendering.
        drawRect(color = theme.fieldBackground, size = size)

        // Camera/scale sampled once per frame.
        val cameraPosition = viewportManager.cameraPosition.value
        val scaleFactor = viewportManager.scaleFactor.value
        val viewportCenter = Offset(size.width / 2f, size.height / 2f)
        val ships = actorManager.allActors.value.filterIsInstance<Ship>()
            .filter { it.lifecycle !is ShipLifecycle.Destroyed }

        // 2. Range rings (R8) — bottom of the symbology stack so they never
        // obscure motion. Drawn only when the display layer is toggled on.
        if (showRangeRings.value) {
            for (ship in ships) {
                drawRangeRing(ship, cameraPosition, scaleFactor, viewportCenter)
            }
        }

        // 3. Ship trails (R7) — movement history under the live symbology.
        for (ship in ships) {
            drawTrail(ship, cameraPosition, scaleFactor, viewportCenter)
        }

        // 4. Projectile blips + tails (R9).
        for (actor in actorManager.allActors.value) {
            if (actor !is Bullet) continue
            drawProjectile(actor, cameraPosition, scaleFactor, viewportCenter)
        }

        // 5. Ship symbology.
        for (ship in ships) {
            drawShip(ship, cameraPosition, scaleFactor, viewportCenter)
        }

        // 6. Impact / loss markers (R10) — topmost: discrete combat moments must
        // never be buried under the continuous symbology they punctuate.
        for (marker in markerTracker.markers) {
            drawMarker(marker, cameraPosition, scaleFactor, viewportCenter)
        }
    }

    /**
     * Turret-range ring (R8): radius is the ship's best integrated-drag effective
     * range in scene units (metres), so the ring scales with zoom like a real
     * distance; only the stroke width is constant screen-space px.
     */
    private fun DrawScope.drawRangeRing(
        ship: Ship,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val rangeWorld = ship.maxTurretEffectiveRangeM()
        if (rangeWorld <= 0f) return
        drawCircle(
            color = theme.rangeRing,
            radius = rangeWorld * scaleFactor.horizontal,
            center = worldToScreen(ship.body.position, cameraPosition, scaleFactor, viewportCenter),
            style = Stroke(width = theme.ringStrokeWidth),
        )
    }

    /**
     * Fading movement trail (R7): segments between consecutive samples plus a
     * closing segment to the live position, alpha-faded from [TRAIL_MIN_ALPHA] at
     * the oldest sample to fully opaque at the ship. Zero-length segments (e.g. a
     * stationary ship sampling the same point) are skipped — no artefacts.
     */
    private fun DrawScope.drawTrail(
        ship: Ship,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val samples = trailTracker.trail(ship)
        if (samples.isEmpty()) return

        val segmentCount = samples.size // samples.size - 1 between samples + 1 to the live position
        var previous = worldToScreen(samples[0], cameraPosition, scaleFactor, viewportCenter)
        for (index in 1..segmentCount) {
            val current = worldToScreen(
                worldPosition = if (index < samples.size) samples[index] else ship.body.position,
                cameraPosition = cameraPosition,
                scaleFactor = scaleFactor,
                viewportCenter = viewportCenter,
            )
            if (current != previous) {
                val fade = TRAIL_MIN_ALPHA + (1f - TRAIL_MIN_ALPHA) * index / segmentCount
                drawLine(
                    color = theme.shipTrail.copy(alpha = theme.shipTrail.alpha * fade),
                    start = previous,
                    end = current,
                    strokeWidth = theme.trailStrokeWidth,
                )
            }
            previous = current
        }
    }

    /**
     * Projectile blip with a velocity-derived tail (R9): the tail end is the world
     * position [PROJECTILE_TAIL_TIME_SCALE] seconds *behind* the blip at current
     * velocity, so tail length ∝ speed and shrinks as drag bleeds the round —
     * no per-bullet history needed (plan decision; stored history is the fallback
     * if this reads poorly). Tail gradient runs projectileTrailStart→End.
     */
    private fun DrawScope.drawProjectile(
        bullet: Bullet,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val center = worldToScreen(bullet.body.position, cameraPosition, scaleFactor, viewportCenter)

        if (bullet.velocity.length().raw > MIN_VELOCITY_FOR_VECTOR) {
            val tail = worldToScreen(
                worldPosition = bullet.body.position - bullet.velocity * PROJECTILE_TAIL_TIME_SCALE,
                cameraPosition = cameraPosition,
                scaleFactor = scaleFactor,
                viewportCenter = viewportCenter,
            )
            if (tail != center) {
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(theme.projectileTrailStart, theme.projectileTrailEnd),
                        start = center,
                        end = tail,
                    ),
                    start = center,
                    end = tail,
                    strokeWidth = theme.trailStrokeWidth,
                )
            }
        }

        drawCircle(
            color = theme.projectileBlip,
            radius = BLIP_RADIUS_PX,
            center = center,
        )
    }

    /**
     * Ship icon + velocity vector + status decoration (R11). The status read is a
     * lifecycle inventory ([ShipLifecycle]: Active / LiftFailed / Destroyed —
     * Destroyed never reaches here, ships are pre-filtered):
     *
     *  - `LiftFailed` (drifting, controls dead): the whole icon strokes in
     *    `statusDisabled` instead of its faction colour — the ship literally reads
     *    as switched off.
     *  - `Active` but any internal system below max HP: faction icon plus a
     *    `statusDamaged` core dot — hurt, still fighting.
     */
    private fun DrawScope.drawShip(
        ship: Ship,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val center = worldToScreen(ship.body.position, cameraPosition, scaleFactor, viewportCenter)
        val isDrifting = ship.lifecycle is ShipLifecycle.LiftFailed
        val factionColor = when {
            isDrifting -> theme.statusDisabled
            ship.teamId == Ship.TEAM_PLAYER -> theme.friendly
            ship.teamId == Ship.TEAM_ENEMY -> theme.hostile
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

        // Damaged decoration (R11): a core dot inside the icon. Skipped while
        // drifting — statusDisabled already owns the whole icon there, and a
        // second colour would muddy the stronger signal.
        if (!isDrifting && ship.shipSystems.hasTakenDamage()) {
            drawCircle(
                color = theme.statusDamaged,
                radius = DAMAGE_DOT_RADIUS_PX,
                center = center,
            )
        }
    }

    /**
     * One TTL'd impact/loss marker (R10), world-anchored (the event position is
     * projected like any other world point) with a distinct constant-px symbol per
     * event type — purely graphical, colours from the theme tokens, alpha fading
     * with remaining TTL:
     *
     *  - Ricochet: a single shallow slash — "glanced off".
     *  - Deflect: a small open ring — "stopped square at the armour".
     *  - Penetrate: an × cross — "went in".
     *  - ShipLost: a large 8-arm starburst that expands slightly as it fades —
     *    unmistakable, and it lingers (longer TTL set by [ImpactMarkerTracker]).
     */
    private fun DrawScope.drawMarker(
        marker: ImpactMarkerTracker.Marker,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val center = worldToScreen(marker.event.position, cameraPosition, scaleFactor, viewportCenter)
        val fade = marker.fade
        when (marker.event) {
            is ImpactEvent.Ricochet -> drawCross(
                center = center,
                armPx = IMPACT_MARKER_SIZE_PX,
                color = theme.eventRicochet.fadedBy(fade),
                diagonal = true,
                singleSlash = true,
            )

            is ImpactEvent.Deflect -> drawCircle(
                color = theme.eventDeflect.fadedBy(fade),
                radius = IMPACT_MARKER_SIZE_PX,
                center = center,
                style = Stroke(width = theme.iconStrokeWidth),
            )

            is ImpactEvent.Penetrate -> drawCross(
                center = center,
                armPx = IMPACT_MARKER_SIZE_PX,
                color = theme.eventPenetrate.fadedBy(fade),
                diagonal = true,
            )

            is ImpactEvent.ShipLost -> {
                val arm = SHIP_LOSS_MARKER_SIZE_PX * (1f + SHIP_LOSS_EXPANSION * (1f - fade))
                val color = theme.eventShipLoss.fadedBy(fade)
                drawCross(center = center, armPx = arm, color = color, diagonal = false)
                drawCross(center = center, armPx = arm * 0.7f, color = color, diagonal = true)
            }
        }
    }

    /**
     * Axis-aligned plus ([diagonal] false), ×-rotated cross ([diagonal] true), or
     * a lone 45° slash ([singleSlash]) of half-extent [armPx], stroked at the
     * icon weight.
     */
    private fun DrawScope.drawCross(
        center: Offset,
        armPx: Float,
        color: Color,
        diagonal: Boolean,
        singleSlash: Boolean = false,
    ) {
        val a = if (diagonal) armPx * DIAGONAL_COMPONENT else armPx
        if (diagonal) {
            drawLine(
                color = color,
                start = Offset(center.x - a, center.y + a),
                end = Offset(center.x + a, center.y - a),
                strokeWidth = theme.iconStrokeWidth,
            )
            if (singleSlash) return
            drawLine(
                color = color,
                start = Offset(center.x - a, center.y - a),
                end = Offset(center.x + a, center.y + a),
                strokeWidth = theme.iconStrokeWidth,
            )
        } else {
            drawLine(
                color = color,
                start = Offset(center.x - a, center.y),
                end = Offset(center.x + a, center.y),
                strokeWidth = theme.iconStrokeWidth,
            )
            drawLine(
                color = color,
                start = Offset(center.x, center.y - a),
                end = Offset(center.x, center.y + a),
                strokeWidth = theme.iconStrokeWidth,
            )
        }
    }

    /** Marker fade: scale the token's own alpha by remaining-TTL fraction. */
    private fun Color.fadedBy(fade: Float): Color = copy(alpha = alpha * fade)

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

        /** Projectile blip radius in screen px (constant regardless of zoom, R4). */
        const val BLIP_RADIUS_PX = 2.5f

        /**
         * Seconds of travel the projectile tail represents (tail = position −
         * velocity × this), so tail length ∝ speed. Tuning token (R9).
         */
        const val PROJECTILE_TAIL_TIME_SCALE = 0.35f

        /** Trail fade floor: oldest trail segment alpha as a fraction of [BattleTheme.shipTrail]. */
        const val TRAIL_MIN_ALPHA = 0.1f

        /** Half-extent of ricochet/deflect/penetrate marker symbols in screen px (R4/R10). */
        const val IMPACT_MARKER_SIZE_PX = 6f

        /** Half-extent of the ship-loss starburst in screen px — bigger than any icon. */
        const val SHIP_LOSS_MARKER_SIZE_PX = 14f

        /** How much the ship-loss starburst grows over its fade (fraction of its size). */
        const val SHIP_LOSS_EXPANSION = 0.5f

        /** Per-axis component of a unit diagonal (1/√2) so × arms match + arm length. */
        const val DIAGONAL_COMPONENT = 0.70710678f

        /** Radius of the statusDamaged core dot inside a hurt ship's icon (R11). */
        const val DAMAGE_DOT_RADIUS_PX = 2.5f
    }
}
