package jez.lastfleetprotocol.prototype.components.game.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.helpers.extensions.get
import com.pandulapeter.kubriko.helpers.extensions.toSceneOffset
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.pointerInput.PointerInputAware
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import kotlin.math.hypot
import kotlin.time.TimeSource

/**
 * Plot pointer input for the game viewport (Unit 7).
 *
 * **Pan/zoom (Phase 1, preserved):** [onPointerDrag] pans the camera, [onPointerZoom] scales it —
 * this is the *only* pan/zoom implementation, so the controller is always installed.
 *
 * **Command taps (Unit 7):** a coarse tap (`<20px`, `<300ms`) is forwarded to [onPlotTap] — a
 * lambda wired to `SquadronCommandManager.onPlotTap`. The controller resolves the tap to the
 * *ordered list* of *player* squadrons (own-squadron selection) and *enemy* squadrons (focus-fire
 * designation) whose **selection target** contains the tap, then hands both lists (either may be
 * empty) plus the scene point to the command manager — which owns the verb/mode state machine and
 * cycles selection through overlapping candidates on repeated taps. The controller holds **no**
 * selection or command state itself (MVI seam: that lives in the manager's `StateFlow`, reachable
 * from the VM; an actor field is not).
 *
 * **Selection targets (issue-1 usability):** tapping the exact hull polygon is far too small at
 * radar zoom, so each squadron exposes two generous, screen-space targets resolved here:
 *  - a **per-ship circle** of [PER_SHIP_HIT_RADIUS_PX] around every active member, and
 *  - a **squadron-centroid circle** whose radius is the cluster's on-screen spread, capped at
 *    [CENTROID_MAX_HIT_RADIUS_PX] and floored at the per-ship radius.
 * Radii are screen-space (converted to scene via the live zoom `scaleFactor`) so they stay a
 * constant finger/cursor size at any zoom. A squadron is a candidate if either target contains the
 * tap; candidates are returned nearest-first (ties by id) so the manager's cycling order is stable.
 * (Constants are px tuned to meet a ≥30dp-diameter floor even at Retina density 2 — tunable.)
 *
 * **Spectator gate (Phase 1, preserved):** only ships from registered *player* squadrons are
 * selectable. When no player squadron ships are registered (an all-AI / spectator scene with no
 * commandable player side), no tap can select or issue, while pan/zoom still works. The selectable
 * set is now player **squadron** ids (derived from registered ships' squadrons), not single ships.
 */
class InputController(
    private val onPlotTap: (scenePos: SceneOffset, playerCandidates: List<String>, enemyCandidates: List<String>) -> Unit = { _, _, _ -> },
) : PointerInputAware, Dynamic {

    override val isAlwaysActive: Boolean = true

    private lateinit var viewportManager: ViewportManager

    /** Player ships paired with their squadron id — the selectable set (spectator gate). */
    private val playerShips = mutableListOf<RegisteredShip>()

    /** Enemy ships paired with their squadron id — focus-fire designation targets. */
    private val enemyShips = mutableListOf<RegisteredShip>()

    private val timeSource = TimeSource.Monotonic
    private val pointerPressPositions = mutableMapOf<PointerId, Offset>()
    private val pointerPressTimes = mutableMapOf<PointerId, TimeSource.Monotonic.ValueTimeMark>()

    /**
     * Last pointer position in **scene/world** space (press / drag), or `null` until the first
     * interaction. The awaiting-point ghost reticle (Unit 8) follows this: on touch it is the last
     * touch point, on desktop the last press/drag point. A true hover-follow desktop cursor and the
     * live anchor→cursor preview vector are deferred polish (Command-UI Design) — the reticle here is
     * the minimum the plan asks to ship for the gate. Stored in scene space (not screen) so it stays
     * world-anchored across pan/zoom between interaction and draw.
     */
    private var lastPointerScenePos: com.pandulapeter.kubriko.types.SceneOffset? = null

    /** Last pointer position in scene/world space, or `null` if never interacted. */
    fun lastPointerScene(): com.pandulapeter.kubriko.types.SceneOffset? = lastPointerScenePos

    override fun onAdded(kubriko: Kubriko) {
        viewportManager = kubriko.get()
    }

    override fun update(deltaTimeInMilliseconds: Int) = Unit

    /**
     * Register a [ship] as belonging to player [squadronId] — makes its squadron selectable. Ships
     * with no squadron (`squadronId == null`) are not registered for selection (ungrouped ships are
     * not commandable). The selectable set is the union of registered player squadron ids.
     */
    fun registerPlayerShip(ship: Ship, squadronId: String?) {
        if (squadronId == null) return
        playerShips.add(RegisteredShip(ship, squadronId))
    }

    /**
     * Register an enemy [ship] as belonging to enemy [squadronId] — makes its squadron a valid
     * focus-fire designation target. Ungrouped enemy ships are not registered.
     */
    fun registerEnemyShip(ship: Ship, squadronId: String?) {
        if (squadronId == null) return
        enemyShips.add(RegisteredShip(ship, squadronId))
    }

    override fun onPointerPressed(pointerId: PointerId, screenOffset: Offset) {
        pointerPressPositions[pointerId] = screenOffset
        pointerPressTimes[pointerId] = timeSource.markNow()
        lastPointerScenePos = screenOffset.toSceneOffset(viewportManager)
    }

    override fun onPointerReleased(pointerId: PointerId, screenOffset: Offset) {
        val pressPos = pointerPressPositions.remove(pointerId) ?: return
        val pressMark = pointerPressTimes.remove(pointerId) ?: return

        val distance = (screenOffset - pressPos).getDistance()
        val elapsed = pressMark.elapsedNow().inWholeMilliseconds

        if (distance < TAP_DISTANCE_THRESHOLD && elapsed < TAP_TIME_THRESHOLD) {
            handleTap(screenOffset)
        }
    }

    override fun onPointerDrag(screenOffset: Offset) {
        viewportManager.addToCameraPosition(-screenOffset)
    }

    override fun onPointerZoom(position: Offset, factor: Float) {
        viewportManager.multiplyScaleFactor(factor)
    }

    private fun handleTap(screenOffset: Offset) {
        val scenePos = screenOffset.toSceneOffset(viewportManager)
        // Screen-space radii → scene units via the live zoom, so a target stays a constant
        // on-screen size at any zoom. scaleFactor is px-per-scene-unit; guard against a
        // zero/degenerate scale.
        val scale = viewportManager.scaleFactor.value.horizontal.coerceAtLeast(1e-4f)
        val perShipRadius = PER_SHIP_HIT_RADIUS_PX / scale
        val centroidCap = CENTROID_MAX_HIT_RADIUS_PX / scale

        val playerCandidates = squadronCandidatesAt(scenePos, playerShips, perShipRadius, centroidCap)
        val enemyCandidates = squadronCandidatesAt(scenePos, enemyShips, perShipRadius, centroidCap)

        onPlotTap(scenePos, playerCandidates, enemyCandidates)
    }

    /**
     * The squadrons (from [registered]) whose selection target contains [tap], nearest-first. A
     * squadron is a candidate if the tap is within [perShipRadius] of any active member (or inside a
     * member's hull) OR within the squadron-centroid circle (radius = the cluster's spread, capped at
     * [centroidCap] and floored at [perShipRadius]). Sorted by the nearest hit distance (ties by id)
     * so the manager cycles overlapping squadrons in a stable order. Allocation is per-tap (cold
     * path — not the per-frame sim loop), so a small map/list here is fine.
     */
    private fun squadronCandidatesAt(
        tap: SceneOffset,
        registered: List<RegisteredShip>,
        perShipRadius: Float,
        centroidCap: Float,
    ): List<String> {
        val tx = tap.x.raw
        val ty = tap.y.raw

        val bySquadron = LinkedHashMap<String, MutableList<Ship>>()
        for (reg in registered) {
            if (reg.ship.lifecycle !is ShipLifecycle.Active) continue
            bySquadron.getOrPut(reg.squadronId) { mutableListOf() }.add(reg.ship)
        }

        val hits = mutableListOf<Pair<String, Float>>()
        for ((squadronId, ships) in bySquadron) {
            if (ships.isEmpty()) continue

            var nearestMember = Float.MAX_VALUE
            var sumX = 0f
            var sumY = 0f
            var hullHit = false
            for (ship in ships) {
                val p = ship.body.position
                val d = hypot(p.x.raw - tx, p.y.raw - ty)
                if (d < nearestMember) nearestMember = d
                sumX += p.x.raw
                sumY += p.y.raw
                if (!hullHit && ship.isPointInHull(tap)) hullHit = true
            }
            val cx = sumX / ships.size
            val cy = sumY / ships.size

            var spread = 0f
            for (ship in ships) {
                val p = ship.body.position
                val d = hypot(p.x.raw - cx, p.y.raw - cy)
                if (d > spread) spread = d
            }
            val centroidRadius = spread.coerceIn(perShipRadius, centroidCap)
            val centroidDist = hypot(cx - tx, cy - ty)

            val perShipHit = hullHit || nearestMember <= perShipRadius
            val centroidHit = centroidDist <= centroidRadius
            if (perShipHit || centroidHit) {
                hits.add(squadronId to minOf(nearestMember, centroidDist))
            }
        }

        return hits.sortedWith(compareBy({ it.second }, { it.first })).map { it.first }
    }

    private class RegisteredShip(val ship: Ship, val squadronId: String)

    private companion object {
        const val TAP_DISTANCE_THRESHOLD = 20f
        const val TAP_TIME_THRESHOLD = 300L

        /**
         * Per-ship selection-circle radius (screen px). Sized so the target is **≥30dp diameter even
         * at Retina density 2** (30px ⇒ 30dp diameter at density 2, 60dp at density 1) — a generous
         * click/touch area far larger than the hull. Tunable. (For exact dp independent of density,
         * thread `LocalDensity` into the controller; px-tuned-for-worst-case is the pragmatic choice.)
         */
        const val PER_SHIP_HIT_RADIUS_PX = 30f

        /**
         * Maximum squadron-centroid selection-circle radius (screen px). Caps the centroid target so a
         * tightly-clustered squadron still has a usable grab area while a spread-out one doesn't claim
         * the whole plot. Tunable (≈60dp radius at density 1, ≈30dp at Retina density 2).
         */
        const val CENTROID_MAX_HIT_RADIUS_PX = 60f
    }
}
