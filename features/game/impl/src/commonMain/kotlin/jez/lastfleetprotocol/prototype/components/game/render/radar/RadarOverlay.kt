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
import androidx.compose.ui.graphics.lerp
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import jez.lastfleetprotocol.prototype.components.game.actors.Bullet
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.gamecore.data.hullBoundsForClass
import kotlin.math.cos
import kotlin.math.sin
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.managers.CommandUiState
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.atan2
import kotlin.math.hypot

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
 * damage state (R11): a drifting `Withdrawing` ship draws in `statusDisabled`, an
 * Active-but-hurt ship gains a `statusDamaged` core dot. Markers age in [update]
 * on the same gated sim delta as trails, so pause freezes TTLs.
 */
class RadarOverlay(
    private val theme: BattleTheme,
    private val showRangeRings: StateFlow<Boolean>,
    /**
     * Arc/facing debug overlay (Turret-Arcs U1b): whether the radar draws each turret's firing
     * wedge + facing tick. Same display-layer shape as [showRangeRings]; defaults OFF so the
     * default layers (and goldens) are unchanged, and any call-site/test that omits it keeps the
     * prior behaviour.
     */
    private val showTurretArcs: StateFlow<Boolean> = MutableStateFlow(false),
    /**
     * Live per-turret arc snapshots for the arc overlay (Turret-Arcs U1b) — the same
     * "inject a live-data provider" shape as [squadronSnapshots]: the manager resolves each
     * turret into a pure [TurretArcSnapshot] once per frame, so this overlay never touches the
     * turret model. Empty default keeps Phase-1 behaviour for call-sites/tests that omit it.
     */
    private val turretArcs: () -> List<TurretArcSnapshot> = { emptyList() },
    /**
     * Live command-layer data (Phase 2, Unit 8). Same "inject a live-data provider" shape as
     * [showRangeRings] and the actor list: `GameStateManager` resolves each squadron's canonical
     * state + world positions (anchor, movement target, focus-target anchor) into a
     * [SquadronCommandSnapshot] once per frame and hands it here, so the overlay never reaches
     * into the squadron model. The default (empty / null) keeps Phase-1 behaviour for any
     * call-site that does not wire the command layer (and for tests).
     */
    private val squadronSnapshots: () -> List<SquadronCommandSnapshot> = { emptyList() },
    /** The MVI-owned command surface — drives the selection bracket. */
    private val commandState: StateFlow<CommandUiState>? = null,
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
    private val eventSubscriber: (ImpactEvent) -> Unit = { event ->
        // System-state narration (Phase 3 / U2, R13) is surfaced live by the module-status
        // icon strip (U3) and the combat console log — not as a positional impact marker,
        // so it never enters the marker tracker.
        if (event !is ImpactEvent.SystemStateChanged) markerTracker.record(event)
    }

    /**
     * Scene-scoped into-Idle completion pulse tracker (Unit 8): same ownership/gating story as
     * [trailTracker] — recreated with the overlay each scene, frozen while paused. Seeds
     * previous-state on first observation so battle-open Idle squadrons do not pulse.
     */
    private val idlePulseTracker = IdlePulseTracker(
        isRunning = { stateManager.isRunning.value },
    )

    /**
     * Per-frame cache of the command snapshots (PERF-04): built **once** in [update] each frame and
     * reused by [drawToViewport] / [drawCommandLayer] + the idle-pulse feed, instead of calling the
     * (squadron-iterating) [squadronSnapshots] provider twice per frame and `.map { it.record }`-ing
     * it a third time. Empty until the first [update].
     */
    private var frameSnapshots: List<SquadronCommandSnapshot> = emptyList()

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
        // Build the command snapshots ONCE per frame (PERF-04); drawToViewport reuses this.
        frameSnapshots = squadronSnapshots()
        // Detect into-Idle completion transitions + age the pulse on the sim delta (Unit 8). Fed
        // from the cached snapshots directly — no per-frame `.map { it.record }` allocation.
        idlePulseTracker.advanceFromSnapshots(deltaTimeInMilliseconds, frameSnapshots)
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

        // 2b. Turret firing arcs + facing ticks (Turret-Arcs U1b) — a dev debug layer, drawn just
        // above the range rings and gated on its own toggle (default off). Reads the pre-resolved
        // per-turret snapshots so it never touches the turret model.
        if (showTurretArcs.value) {
            for (arc in turretArcs()) {
                drawTurretArc(arc, cameraPosition, scaleFactor, viewportCenter)
            }
        }

        // 3. Ship trails (R7) — movement history under the live symbology. Iterates
        // *tracked* keys, not just live ships, so a destroyed ship's trail lingers
        // and fades out with its loss marker (TrailTracker.fadeFor); live ships get
        // a full-strength trail closing to their current position.
        val liveByKey: Map<Any, Ship> = ships.associateBy { it as Any }
        for (key in trailTracker.trackedKeys) {
            val samples = trailTracker.trail(key)
            if (samples.isEmpty()) continue
            drawTrail(
                samples = samples,
                liveTail = liveByKey[key]?.body?.position,
                globalFade = trailTracker.fadeFor(key),
                cameraPosition = cameraPosition,
                scaleFactor = scaleFactor,
                viewportCenter = viewportCenter,
            )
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

        // 6. Command layer (Phase 2, Unit 8) — squadron order/state symbology, selection
        // bracket, intent vectors, posture glyphs, focus lock-lines, into-Idle pulse, and the
        // awaiting-point reticle. Drawn over ships (it is the command read above the raw plot)
        // but under impact markers (combat moments stay topmost).
        drawCommandLayer(cameraPosition, scaleFactor, viewportCenter)

        // 7. Impact / loss markers (R10) — topmost: discrete combat moments must
        // never be buried under the continuous symbology they punctuate.
        for (marker in markerTracker.markers) {
            drawMarker(marker, cameraPosition, scaleFactor, viewportCenter)
        }
    }

    /**
     * Draw the whole command layer for this frame (Unit 8). Reads the per-frame
     * [squadronSnapshots] and the MVI [commandState]; the pure [markerSpecFor] mapping decides
     * *what* each squadron draws (Idle ≠ Held etc.), this method only turns a spec into strokes.
     * Constant screen-size symbology via [worldToScreen] + [BattleTheme] tokens (R4).
     */
    private fun DrawScope.drawCommandLayer(
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        // Reuse the per-frame cache built in update() (PERF-04) — do not rebuild here.
        val snapshots = frameSnapshots
        if (snapshots.isEmpty() && commandState == null) return

        val selectedId = commandState?.value?.selectedSquadronId

        for (snapshot in snapshots) {
            val anchor = snapshot.anchor ?: continue // no Active members → no marker
            val spec = markerSpecFor(snapshot.record, selected = snapshot.record.squadronId == selectedId)
                ?: continue // Eliminated → no command symbology
            val center = worldToScreen(anchor, cameraPosition, scaleFactor, viewportCenter)
            drawSquadronMarker(spec, snapshot, center, cameraPosition, scaleFactor, viewportCenter)
        }
    }

    /** Draw one squadron marker from its derived [spec] + position [snapshot]. */
    private fun DrawScope.drawSquadronMarker(
        spec: SquadronMarkerSpec,
        snapshot: SquadronCommandSnapshot,
        center: Offset,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        // Intent vector first (under the ring) for a Repositioning squadron.
        if (spec.drawIntentVector) {
            snapshot.movementTarget?.let { target ->
                drawIntentVector(
                    from = center,
                    to = worldToScreen(target, cameraPosition, scaleFactor, viewportCenter),
                )
            }
        }

        // Focus-fire lock-line (committed + focus set), drawn under the ring.
        if (spec.drawLockLine) {
            snapshot.focusTargetAnchor?.let { target ->
                drawLine(
                    color = theme.commandFocusLock,
                    start = center,
                    end = worldToScreen(target, cameraPosition, scaleFactor, viewportCenter),
                    strokeWidth = theme.vectorStrokeWidth,
                )
            }
        }

        // The state ring — the primary cue (Ready ≠ Hold ≠ Engaged).
        when (spec.ringStyle) {
            RingStyle.ReadyHollow -> drawCircle(
                color = theme.commandIdleRing,
                radius = COMMAND_RING_RADIUS_PX,
                center = center,
                style = Stroke(width = theme.commandRingStrokeWidth),
            )

            RingStyle.HeldSolidDim -> {
                // Solid (filled) dim ring + a small hold tick — calm, "parked on purpose".
                drawCircle(
                    color = theme.commandHeldRing,
                    radius = COMMAND_RING_RADIUS_PX,
                    center = center,
                    style = Stroke(width = theme.commandRingStrokeWidth),
                )
                if (spec.holdTick) {
                    drawLine(
                        color = theme.commandHeldRing,
                        start = Offset(center.x, center.y - COMMAND_RING_RADIUS_PX),
                        end = Offset(center.x, center.y - COMMAND_RING_RADIUS_PX - HOLD_TICK_PX),
                        strokeWidth = theme.commandRingStrokeWidth,
                    )
                }
            }

            RingStyle.Travelling -> drawCircle(
                color = theme.commandReposition,
                radius = COMMAND_RING_RADIUS_PX,
                center = center,
                style = Stroke(width = theme.commandRingStrokeWidth),
            )

            RingStyle.Withdrawing -> drawCircle(
                color = theme.commandHeldRing,
                radius = COMMAND_RING_RADIUS_PX,
                center = center,
                style = Stroke(width = theme.commandRingStrokeWidth),
            )

            RingStyle.EngagedBold -> {
                // Bold filled ring: a solid disc plus a heavier outline — unmistakably "engaged".
                // Close range tints the fill warmer/denser via a larger filled core.
                val coreRadius = if (spec.closeRange == true) {
                    COMMAND_RING_RADIUS_PX * COMMITTED_CLOSE_CORE_SCALE
                } else {
                    COMMAND_RING_RADIUS_PX * COMMITTED_EFFECTIVE_CORE_SCALE
                }
                drawCircle(color = theme.commandCommitted, radius = coreRadius, center = center)
                drawCircle(
                    color = theme.commandCommitted,
                    radius = COMMAND_RING_RADIUS_PX,
                    center = center,
                    style = Stroke(width = theme.commandRingStrokeWidth),
                )
            }
        }

        // Posture glyph (committed only).
        spec.postureGlyph?.let { glyph ->
            drawPostureGlyph(glyph, center)
        }

        // Into-Idle completion pulse: an expanding, fading ring (one-shot). Suppressed at
        // battle open by the tracker (first-observation Idle never fires).
        val pulse = idlePulseTracker.pulseFade(spec.squadronId)
        if (pulse > 0f) {
            // pulse 1→0 as it ages; ring expands and fades out.
            val expansion = 1f - pulse
            drawCircle(
                color = theme.commandIdlePulse.copy(alpha = theme.commandIdlePulse.alpha * pulse),
                radius = COMMAND_RING_RADIUS_PX + COMMAND_PULSE_EXPANSION_PX * expansion,
                center = center,
                style = Stroke(width = theme.commandRingStrokeWidth),
            )
        }

        // Selection bracket on top — neutral accent, corner brackets, screen-constant.
        if (spec.selected) {
            drawSelectionBracket(center)
        }
    }

    /** Dashed line + arrowhead from [from] to [to] — the Repositioning intent vector. */
    private fun DrawScope.drawIntentVector(from: Offset, to: Offset) {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len = hypot(dx, dy)
        if (len < 1f) return
        val ux = dx / len
        val uy = dy / len

        // Dashed shaft: alternate on/off segments in screen px.
        var travelled = 0f
        while (travelled < len) {
            val segEnd = (travelled + INTENT_DASH_ON_PX).coerceAtMost(len)
            drawLine(
                color = theme.commandReposition,
                start = Offset(from.x + ux * travelled, from.y + uy * travelled),
                end = Offset(from.x + ux * segEnd, from.y + uy * segEnd),
                strokeWidth = theme.vectorStrokeWidth,
            )
            travelled = segEnd + INTENT_DASH_OFF_PX
        }

        // Arrowhead at the destination.
        val angle = atan2(dy, dx)
        val leftAngle = angle + ARROWHEAD_SPREAD
        val rightAngle = angle - ARROWHEAD_SPREAD
        drawLine(
            color = theme.commandReposition,
            start = to,
            end = Offset(to.x - cos(leftAngle) * ARROWHEAD_PX, to.y - sin(leftAngle) * ARROWHEAD_PX),
            strokeWidth = theme.vectorStrokeWidth,
        )
        drawLine(
            color = theme.commandReposition,
            start = to,
            end = Offset(to.x - cos(rightAngle) * ARROWHEAD_PX, to.y - sin(rightAngle) * ARROWHEAD_PX),
            strokeWidth = theme.vectorStrokeWidth,
        )
    }

    /**
     * Posture glyph next to a committed squadron's ring: Orbit = a small circular arrow (a ring
     * arc + a tip), Chase = a forward chevron. Drawn to the side so it does not clash with the
     * filled ring.
     */
    private fun DrawScope.drawPostureGlyph(glyph: PostureGlyph, center: Offset) {
        val gx = center.x + COMMAND_RING_RADIUS_PX + GLYPH_OFFSET_PX
        val gy = center.y
        when (glyph) {
            PostureGlyph.OrbitArrow -> {
                // A small open ring (the "orbit") with an arrow tip — circular-arrow read.
                drawCircle(
                    color = theme.commandCommitted,
                    radius = GLYPH_SIZE_PX,
                    center = Offset(gx, gy),
                    style = Stroke(width = theme.iconStrokeWidth),
                )
                drawLine(
                    color = theme.commandCommitted,
                    start = Offset(gx + GLYPH_SIZE_PX, gy),
                    end = Offset(gx + GLYPH_SIZE_PX - GLYPH_SIZE_PX * 0.6f, gy - GLYPH_SIZE_PX * 0.6f),
                    strokeWidth = theme.iconStrokeWidth,
                )
            }

            PostureGlyph.ChaseChevron -> {
                // A forward (>) chevron — "closing".
                drawLine(
                    color = theme.commandCommitted,
                    start = Offset(gx - GLYPH_SIZE_PX, gy - GLYPH_SIZE_PX),
                    end = Offset(gx + GLYPH_SIZE_PX, gy),
                    strokeWidth = theme.iconStrokeWidth,
                )
                drawLine(
                    color = theme.commandCommitted,
                    start = Offset(gx + GLYPH_SIZE_PX, gy),
                    end = Offset(gx - GLYPH_SIZE_PX, gy + GLYPH_SIZE_PX),
                    strokeWidth = theme.iconStrokeWidth,
                )
            }
        }
    }

    /** Four corner brackets around [center] in the neutral selection accent (screen-constant). */
    private fun DrawScope.drawSelectionBracket(center: Offset) {
        val r = COMMAND_RING_RADIUS_PX + SELECTION_BRACKET_GAP_PX
        val a = SELECTION_BRACKET_ARM_PX
        val color = theme.commandSelection
        val w = theme.commandSelectionStrokeWidth
        // Each corner = two short arms forming an L.
        // Top-left
        drawLine(color, Offset(center.x - r, center.y - r), Offset(center.x - r + a, center.y - r), w)
        drawLine(color, Offset(center.x - r, center.y - r), Offset(center.x - r, center.y - r + a), w)
        // Top-right
        drawLine(color, Offset(center.x + r, center.y - r), Offset(center.x + r - a, center.y - r), w)
        drawLine(color, Offset(center.x + r, center.y - r), Offset(center.x + r, center.y - r + a), w)
        // Bottom-left
        drawLine(color, Offset(center.x - r, center.y + r), Offset(center.x - r + a, center.y + r), w)
        drawLine(color, Offset(center.x - r, center.y + r), Offset(center.x - r, center.y + r - a), w)
        // Bottom-right
        drawLine(color, Offset(center.x + r, center.y + r), Offset(center.x + r - a, center.y + r), w)
        drawLine(color, Offset(center.x + r, center.y + r), Offset(center.x + r, center.y + r - a), w)
    }

    /** Ghost destination reticle (awaiting-point): a crosshair + open ring at the cursor. */
    private fun DrawScope.drawReticle(center: Offset) {
        val color = theme.commandReticle
        drawCircle(
            color = color,
            radius = RETICLE_RADIUS_PX,
            center = center,
            style = Stroke(width = theme.commandRingStrokeWidth),
        )
        drawCross(center = center, armPx = RETICLE_RADIUS_PX + RETICLE_TICK_PX, color = color, diagonal = false)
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
     * Turret firing arc + facing tick (Turret-Arcs U1b, a dev debug aid). Constant-screen-px
     * symbology (R4) drawn at the turret's mount position:
     *
     *  - A **bounded** mount draws a wedge — two radial edges at the arc bounds plus a polyline arc
     *    between them (`[defaultFacing+minArc, defaultFacing+maxArc]`, lifted into world angles by
     *    the hull heading).
     *  - A **free-360** mount (null arc — the default fleet) draws a faint full ring instead, so a
     *    limited-arc mount and a free mount read differently at a glance.
     *  - The live hull-relative facing is a short brighter tick from the apex.
     *
     * World angles map straight to screen angles because [worldToScreen] preserves orientation
     * (positive scale, no axis flip), so edge endpoints are `apex + r·(cosθ, sinθ)` in px.
     */
    private fun DrawScope.drawTurretArc(
        snapshot: TurretArcSnapshot,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val apex = worldToScreen(snapshot.position, cameraPosition, scaleFactor, viewportCenter)
        val wedge = turretArcWedge(
            hullRotationRad = snapshot.hullRotationRad,
            defaultFacing = snapshot.defaultFacing,
            minArc = snapshot.minArc,
            maxArc = snapshot.maxArc,
            currentRotationRad = snapshot.currentRotationRad,
        )
        val r = TURRET_ARC_RADIUS_PX
        val edgeColor = theme.rangeRing
        if (wedge.isFree360) {
            // Free traverse — a faint full ring (no bounded wedge).
            drawCircle(
                color = edgeColor.copy(alpha = edgeColor.alpha * TURRET_ARC_FREE_ALPHA),
                radius = r,
                center = apex,
                style = Stroke(width = theme.ringStrokeWidth),
            )
        } else {
            fun edge(angle: Float) = Offset(apex.x + cos(angle) * r, apex.y + sin(angle) * r)
            // Two radial edges.
            drawLine(edgeColor, apex, edge(wedge.startAngleRad), strokeWidth = theme.ringStrokeWidth)
            drawLine(edgeColor, apex, edge(wedge.endAngleRad), strokeWidth = theme.ringStrokeWidth)
            // Arc between the edges, approximated by a short polyline.
            var previous = edge(wedge.startAngleRad)
            val span = wedge.endAngleRad - wedge.startAngleRad
            for (step in 1..TURRET_ARC_SEGMENTS) {
                val current = edge(wedge.startAngleRad + span * step / TURRET_ARC_SEGMENTS)
                drawLine(edgeColor, previous, current, strokeWidth = theme.ringStrokeWidth)
                previous = current
            }
        }
        // Live facing tick — brighter, slightly longer than the wedge radius.
        val tickEnd = Offset(
            apex.x + cos(wedge.facingAngleRad) * (r + TURRET_ARC_TICK_PX),
            apex.y + sin(wedge.facingAngleRad) * (r + TURRET_ARC_TICK_PX),
        )
        drawLine(
            color = theme.velocityVector,
            start = apex,
            end = tickEnd,
            strokeWidth = theme.vectorStrokeWidth,
        )
    }

    /**
     * Fading movement trail (R7): line segments between consecutive [samples],
     * alpha-faded from [TRAIL_MIN_ALPHA] at the oldest sample toward full at the
     * newest. A live ship passes its current position as [liveTail] so the trail
     * closes to where it is now; a destroyed ship's lingering trail passes `null`
     * (no live tail — just the frozen samples). [globalFade] (1 for live, decaying
     * for a lingering dead trail) scales the whole trail's alpha. Zero-length
     * segments (e.g. a stationary ship) are skipped — no artefacts.
     */
    private fun DrawScope.drawTrail(
        samples: List<SceneOffset>,
        liveTail: SceneOffset?,
        globalFade: Float,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        if (samples.isEmpty() || globalFade <= 0f) return

        // +1 segment to the live position when there is one; otherwise just the
        // segments between stored samples.
        val segmentCount = if (liveTail != null) samples.size else samples.size - 1
        if (segmentCount < 1) return

        var previous = worldToScreen(samples[0], cameraPosition, scaleFactor, viewportCenter)
        for (index in 1..segmentCount) {
            val worldPos = if (index < samples.size) samples[index] else liveTail!!
            val current = worldToScreen(worldPos, cameraPosition, scaleFactor, viewportCenter)
            if (current != previous) {
                val segFade = TRAIL_MIN_ALPHA + (1f - TRAIL_MIN_ALPHA) * index / segmentCount
                drawLine(
                    color = theme.shipTrail.copy(alpha = theme.shipTrail.alpha * segFade * globalFade),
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
     *
     * Blips are weighted by the round's [ProjectileStats.damage] (a proxy for
     * shell class): heavy rounds draw larger, opaque, and white; light rounds —
     * the ones fired in overwhelming numbers — draw smaller, dimmer, and greyer,
     * with a fainter tail, so a swarm of low-value fire stops drowning the plot
     * (Phase 1 checkpoint legibility).
     */
    private fun DrawScope.drawProjectile(
        bullet: Bullet,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val center = worldToScreen(bullet.body.position, cameraPosition, scaleFactor, viewportCenter)

        // 0 (lightest) → 1 (heaviest), from damage relative to a heavy-shell reference.
        val weight = (bullet.projectileStats.damage / PROJECTILE_DAMAGE_REF).coerceIn(0f, 1f)

        if (bullet.velocity.length().raw > MIN_VELOCITY_FOR_VECTOR) {
            val tail = worldToScreen(
                worldPosition = bullet.body.position - bullet.velocity * PROJECTILE_TAIL_TIME_SCALE,
                cameraPosition = cameraPosition,
                scaleFactor = scaleFactor,
                viewportCenter = viewportCenter,
            )
            if (tail != center) {
                // Fainter tail for lighter rounds (scales the gradient start alpha).
                val trailStart = theme.projectileTrailStart
                val dimmedStart = trailStart.copy(
                    alpha = trailStart.alpha * (TRAIL_WEIGHT_MIN + (1f - TRAIL_WEIGHT_MIN) * weight),
                )
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(dimmedStart, theme.projectileTrailEnd),
                        start = center,
                        end = tail,
                    ),
                    start = center,
                    end = tail,
                    strokeWidth = theme.trailStrokeWidth,
                )
            }
        }

        // Lighter rounds: smaller, greyer (lerp toward neutral), and more transparent.
        val blipColor = lerp(theme.neutral, theme.projectileBlip, weight)
            .copy(alpha = BLIP_ALPHA_MIN + (1f - BLIP_ALPHA_MIN) * weight)
        drawCircle(
            color = blipColor,
            radius = BLIP_RADIUS_MIN_PX + (BLIP_RADIUS_MAX_PX - BLIP_RADIUS_MIN_PX) * weight,
            center = center,
        )
    }

    /**
     * Ship icon + velocity vector + status decoration (R11). The status read is a
     * lifecycle inventory ([ShipLifecycle]: Active / Withdrawing / Destroyed —
     * Destroyed never reaches here, ships are pre-filtered):
     *
     *  - `Withdrawing` (drifting, controls dead, leaving combat): the whole icon
     *    strokes in `statusDisabled` instead of its faction colour — the ship
     *    literally reads as switched off.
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

        // Debug: faint world-scaled collision rectangle (Phase 1). Unlike the icon
        // this is a real world size, so it shrinks/grows with zoom — that's the
        // point: it shows the actual hit box against the constant-size symbol.
        drawHullBounds(ship, cameraPosition, scaleFactor, viewportCenter)

        val isDrifting = ship.lifecycle is ShipLifecycle.Withdrawing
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

        // Module-status icon strip (Phase 3 / U8, R12): per-module capability read beneath the
        // blip — one dot per impaired system, yellow → red → dark-red, hidden when healthy. This is
        // the §9 legibility checkpoint surface: a watcher should read *which* systems a ship is
        // losing, not just that it is hurt. Drawn for drifting ships too (their module truth still
        // tells the story of how they got there).
        // Repair-progress frame (U8): only ships with damage control draw it, in their team colour
        // (player blue / enemy red) — a watcher reads which modules the repair teams are clawing
        // back. Null for a ship with no DC, so no misleading "repairing" frame appears.
        val repairBorderColor = if (ship.spec.combatStats.repairRatePerSecond > 0f) {
            when (ship.teamId) {
                Ship.TEAM_PLAYER -> theme.friendly
                Ship.TEAM_ENEMY -> theme.hostile
                else -> theme.neutral
            }
        } else {
            null
        }
        drawModuleStatusStrip(
            cells = moduleStatusStrip(ship.shipSystems.stateSnapshot()),
            center = center,
            theme = theme,
            repairBorderColor = repairBorderColor,
        )
    }

    /**
     * One TTL'd impact/loss marker (R10), world-anchored (the event position is
     * projected like any other world point) with a distinct constant-px symbol per
     * event type — purely graphical, colours from the theme tokens, alpha fading
     * with remaining TTL:
     *
     *  - Ricochet: a single shallow slash — "glanced off".
     *  - Deflect: a small open grey ring — "stopped square at the armour"; muted,
     *    because a deflection is a non-event the eye should be able to dismiss.
     *  - Penetrate: an expanding orange burst — "went in"; the loud hit read.
     *  - ShipLost: a large 8-arm starburst that expands slightly as it fades —
     *    unmistakable, and it lingers (longer TTL set by [ImpactMarkerTracker]).
     *
     * (The old white × — formerly the penetration symbol — is freed for a future
     * internal-system-hit marker once the Phase 3 damage model can signal it.)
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

            is ImpactEvent.Penetrate -> drawCircle(
                // Filled burst that expands as it fades — an "explosion" read for a
                // successful hit, distinct from the muted grey deflect ring.
                color = theme.eventPenetrate.fadedBy(fade),
                radius = IMPACT_MARKER_SIZE_PX * (1f + PENETRATE_EXPANSION * (1f - fade)),
                center = center,
            )

            is ImpactEvent.ShipLost -> {
                val arm = SHIP_LOSS_MARKER_SIZE_PX * (1f + SHIP_LOSS_EXPANSION * (1f - fade))
                val color = theme.eventShipLoss.fadedBy(fade)
                drawCross(center = center, armPx = arm, color = color, diagonal = false)
                drawCross(center = center, armPx = arm * 0.7f, color = color, diagonal = true)
            }

            is ImpactEvent.VolatileDetonation -> {
                // A cook-off: a bright filled flash that expands hard as it fades, with a spiky
                // 8-arm burst over it — reads as an explosion, distinct from a plain penetration.
                val color = theme.eventVolatile.fadedBy(fade)
                val r = VOLATILE_MARKER_SIZE_PX * (1f + VOLATILE_EXPANSION * (1f - fade))
                drawCircle(color = color, radius = r, center = center)
                drawCross(center = center, armPx = r * 1.4f, color = color, diagonal = false)
                drawCross(center = center, armPx = r * 1.1f, color = color, diagonal = true)
            }

            // Narrated by the module-status icon strip (U3) + console log, never recorded as a
            // marker (filtered in eventSubscriber). Explicit no-op keeps the `when` exhaustive so a
            // future event nature can't silently slip past the marker renderer.
            is ImpactEvent.SystemStateChanged -> Unit
        }
    }

    /**
     * Faint debug outline of a ship's class collision rectangle ([hullBoundsForClass]),
     * world-anchored and rotated to heading — drawn in *world* scale (so it tracks
     * the real hit box as you zoom), unlike the constant-size icon. Phase 1 dev aid.
     */
    private fun DrawScope.drawHullBounds(
        ship: Ship,
        cameraPosition: SceneOffset,
        scaleFactor: Scale,
        viewportCenter: Offset,
    ) {
        val rot = ship.body.rotation.normalized
        val cosR = cos(rot)
        val sinR = sin(rot)
        val shipPos = ship.body.position
        val corners = hullBoundsForClass(ship.shipClass).rectangleVertices().map { local ->
            val lx = local.x.raw
            val ly = local.y.raw
            worldToScreen(
                worldPosition = SceneOffset(
                    (shipPos.x.raw + lx * cosR - ly * sinR).sceneUnit,
                    (shipPos.y.raw + lx * sinR + ly * cosR).sceneUnit,
                ),
                cameraPosition = cameraPosition,
                scaleFactor = scaleFactor,
                viewportCenter = viewportCenter,
            )
        }
        val color = theme.neutral.copy(alpha = HULL_BOUNDS_ALPHA)
        for (i in corners.indices) {
            drawLine(
                color = color,
                start = corners[i],
                end = corners[(i + 1) % corners.size],
                strokeWidth = HULL_BOUNDS_STROKE_PX,
            )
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

        /** Projectile blip radius range in screen px: lightest → heaviest round (R4). */
        const val BLIP_RADIUS_MIN_PX = 1.6f
        const val BLIP_RADIUS_MAX_PX = 3.6f

        /** Blip alpha for the lightest round (heaviest is fully opaque). */
        const val BLIP_ALPHA_MIN = 0.4f

        /** Tail-alpha floor for the lightest round (fraction of the heavy tail alpha). */
        const val TRAIL_WEIGHT_MIN = 0.35f

        /**
         * Damage of a heavy shell — the reference that maps [ProjectileStats.damage]
         * to a 0..1 blip weight. Rounds at or above this draw at full size/opacity.
         */
        const val PROJECTILE_DAMAGE_REF = 40f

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

        /** How much the penetration burst grows over its fade (fraction of its size). */
        const val PENETRATE_EXPANSION = 0.9f

        /** Base half-extent of a volatile cook-off flash (px) — bigger than a hit, below a ship loss. */
        const val VOLATILE_MARKER_SIZE_PX = 10f

        /** How much the volatile detonation grows over its fade (fraction of its size). */
        const val VOLATILE_EXPANSION = 1.2f

        /** Per-axis component of a unit diagonal (1/√2) so × arms match + arm length. */
        const val DIAGONAL_COMPONENT = 0.70710678f

        /** Radius of the statusDamaged core dot inside a hurt ship's icon (R11). */
        const val DAMAGE_DOT_RADIUS_PX = 2.5f

        /** Faint debug collision-bounds outline: alpha (fraction of neutral) and stroke px. */
        const val HULL_BOUNDS_ALPHA = 0.18f
        const val HULL_BOUNDS_STROKE_PX = 1f

        // --- Turret arc debug overlay (U1b) — constant screen-px symbology ---

        /** Wedge radius (px) — the arc apex-to-edge length of a turret firing arc. */
        const val TURRET_ARC_RADIUS_PX = 22f

        /** How far the live facing tick extends past the wedge radius (px). */
        const val TURRET_ARC_TICK_PX = 6f

        /** Polyline segments approximating the arc between the two wedge edges. */
        const val TURRET_ARC_SEGMENTS = 10

        /** Alpha (fraction of the ring token) for a free-360 mount's faint full ring. */
        const val TURRET_ARC_FREE_ALPHA = 0.4f

        // --- Command layer (Unit 8) — constant screen-px symbology sizes ---

        /** Squadron-anchor ring radius (px). Larger than a ship icon so it reads as the group. */
        const val COMMAND_RING_RADIUS_PX = 16f

        /** Held hold-tick length above the ring (px). */
        const val HOLD_TICK_PX = 5f

        /** Filled-core radius of a committed ring as a fraction of [COMMAND_RING_RADIUS_PX]. */
        const val COMMITTED_EFFECTIVE_CORE_SCALE = 0.4f
        const val COMMITTED_CLOSE_CORE_SCALE = 0.65f

        /** Dashed intent-vector on/off segment lengths (px). */
        const val INTENT_DASH_ON_PX = 7f
        const val INTENT_DASH_OFF_PX = 5f

        /** Intent-vector arrowhead arm length (px) and half-spread (radians). */
        const val ARROWHEAD_PX = 8f
        const val ARROWHEAD_SPREAD = 0.5f

        /** Posture glyph size + offset from the ring edge (px). */
        const val GLYPH_SIZE_PX = 5f
        const val GLYPH_OFFSET_PX = 6f

        /** Selection bracket: gap outside the ring, and L-arm length (px). */
        const val SELECTION_BRACKET_GAP_PX = 6f
        const val SELECTION_BRACKET_ARM_PX = 7f

        /** How far the into-Idle pulse ring expands past the squadron ring over its life (px). */
        const val COMMAND_PULSE_EXPANSION_PX = 14f

        /** Awaiting-point ghost reticle ring radius and crosshair tick beyond it (px). */
        const val RETICLE_RADIUS_PX = 8f
        const val RETICLE_TICK_PX = 5f
    }
}
