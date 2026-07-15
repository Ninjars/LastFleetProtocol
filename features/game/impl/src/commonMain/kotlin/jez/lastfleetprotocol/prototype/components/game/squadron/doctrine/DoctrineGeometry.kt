package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import kotlin.math.sqrt

/**
 * The pure, deterministic geometry a [jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral]
 * reads to compile a battleplan into Phase-2 orders (Unit A2). Extracted into an `internal object` and
 * tested directly — the codebase pattern for engine-coupled AI (TurretArc / SpinalAim / AttackRunGeometry)
 * — so the admiral itself stays thin field-I/O drivable without Kubriko.
 *
 * All math is closed-form (physics-tuning learning: read equilibrium, don't chase a setpoint) and
 * allocation-conscious; the concentration lever is the R11 agency pillar.
 */
internal object DoctrineGeometry {

    /**
     * The **weakest** live opposing squadron — fewest surviving members, ties broken by `squadronId`
     * so the pick is stable across a replay (the same rule [jez.lastfleetprotocol.prototype.components.game.squadron.ScriptedAdmiral]
     * uses). `null` when the enemy has no live squadron (nothing to concentrate on).
     */
    fun weakestOpposing(opposing: List<Squadron>): Squadron? =
        opposing
            .filter { !it.isEliminated() }
            .minWithOrNull(compareBy({ it.survivingMemberCount() }, { it.squadronId }))

    /** Centroid of the live (Active-member) anchors of [squadrons], or `null` when none have an anchor. */
    fun centroid(squadrons: List<Squadron>): SceneOffset? {
        var sumX = 0f
        var sumY = 0f
        var n = 0
        for (sq in squadrons) {
            val a = sq.anchor() ?: continue
            sumX += a.x.raw
            sumY += a.y.raw
            n++
        }
        return if (n == 0) null else SceneOffset((sumX / n).sceneUnit, (sumY / n).sceneUnit)
    }

    /**
     * The own-relative flank side [point] sits on: the sign of `cross(axis, point − ownCentre)` where
     * `axis` is the unit vector own→enemy. Left → [OrbitDirection.Clockwise], right →
     * [OrbitDirection.CounterClockwise]. Mirrors `FleetGeometry.sideFor` so the doctrine's "which wing
     * is weakest" read agrees with the movement layer's flank convention. `null` when the fleet centres
     * coincide (degenerate — no axis).
     */
    fun sideOf(point: SceneOffset, ownCentre: SceneOffset, enemyCentre: SceneOffset): OrbitDirection? {
        val ax = enemyCentre.x.raw - ownCentre.x.raw
        val ay = enemyCentre.y.raw - ownCentre.y.raw
        val len = sqrt(ax * ax + ay * ay)
        if (len < 1e-3f) return null
        val ux = ax / len
        val uy = ay / len
        val rx = point.x.raw - ownCentre.x.raw
        val ry = point.y.raw - ownCentre.y.raw
        val cross = ux * ry - uy * rx
        return if (cross < 0f) OrbitDirection.Clockwise else OrbitDirection.CounterClockwise
    }

    /**
     * The flank side the hammer should envelop to concentrate on [weakest] — the own-relative side the
     * weakest wing sits on, from the two fleet centroids. `null` when there is no weakest squadron, no
     * anchor, or degenerate geometry (the caller then skips the flank hint and relies on focus-fire).
     */
    fun weakWingSide(weakest: Squadron?, ownSquadrons: List<Squadron>, opposing: List<Squadron>): OrbitDirection? {
        val target = weakest?.anchor() ?: return null
        val own = centroid(ownSquadrons) ?: return null
        val enemy = centroid(opposing) ?: return null
        return sideOf(target, own, enemy)
    }
}
