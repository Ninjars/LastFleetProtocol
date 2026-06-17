package jez.lastfleetprotocol.prototype.components.game.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.helpers.extensions.get
import com.pandulapeter.kubriko.helpers.extensions.toSceneOffset
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.pointerInput.PointerInputAware
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import kotlin.time.TimeSource

/**
 * Plot pointer input for the game viewport (Unit 7).
 *
 * **Pan/zoom (Phase 1, preserved):** [onPointerDrag] pans the camera, [onPointerZoom] scales it —
 * this is the *only* pan/zoom implementation, so the controller is always installed.
 *
 * **Command taps (Unit 7):** a coarse tap (`<20px`, `<300ms`) is forwarded to [onPlotTap] — a
 * lambda wired to `SquadronCommandManager.onPlotTap`. The controller resolves the tap to a *player*
 * squadron id (own-squadron selection) and/or an *enemy* squadron id (focus-fire designation) by
 * hull hit-testing the registered ships, then hands both ids (either may be `null`) plus the scene
 * point to the command manager — which owns the verb/mode state machine. The controller holds **no**
 * selection or command state itself (MVI seam: that lives in the manager's `StateFlow`, reachable
 * from the VM; an actor field is not).
 *
 * **Spectator gate (Phase 1, preserved):** only ships from registered *player* squadrons are
 * selectable. When no player squadron ships are registered (an all-AI / spectator scene with no
 * commandable player side), no tap can select or issue, while pan/zoom still works. The selectable
 * set is now player **squadron** ids (derived from registered ships' squadrons), not single ships.
 */
class InputController(
    private val onPlotTap: (scenePos: com.pandulapeter.kubriko.types.SceneOffset, playerSquadronId: String?, enemySquadronId: String?) -> Unit = { _, _, _ -> },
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

        val playerSquadronId = playerShips.firstOrNull { reg ->
            reg.ship.lifecycle is ShipLifecycle.Active && reg.ship.isPointInHull(scenePos)
        }?.squadronId

        val enemySquadronId = enemyShips.firstOrNull { reg ->
            reg.ship.lifecycle is ShipLifecycle.Active && reg.ship.isPointInHull(scenePos)
        }?.squadronId

        onPlotTap(scenePos, playerSquadronId, enemySquadronId)
    }

    private class RegisteredShip(val ship: Ship, val squadronId: String)

    private companion object {
        const val TAP_DISTANCE_THRESHOLD = 20f
        const val TAP_TIME_THRESHOLD = 300L
    }
}
