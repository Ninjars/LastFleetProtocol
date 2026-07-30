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
 * Two concentration levers:
 *  - **focus-fire** on the weakest wing ([weakestOpposing]) — the R11 firepower pillar, used by both
 *    faithful (STATIC) and intervening (ACTIVE) execution;
 *  - **mass** ([flankSideTowardWeakest]) — the *physical* defeat-in-detail lever: send the enveloping
 *    (hammer) division onto the weakest enemy wing's *side* rather than its own lane. This is the
 *    ACTIVE-only strengthening added after the B3 re-gate found focus-fire-only intervention
 *    outcome-neutral (docs/playtest-notes/2026-07-29-battleplans-b3-agency-regate.md): concentrating
 *    fire on a wing without concentrating *mass* there did not convert to wins.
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

    /**
     * The flank [OrbitDirection] that steers a division onto the **weakest** enemy wing's side — the
     * physical mass-concentration lever. Matches the squadron tick's own `sideFor` convention exactly
     * (`cross(unitAxis, target − ownCenter) < 0 → Clockwise, else CounterClockwise`), so passing this as
     * a `flankOverride` sends the division to the same side the geometry would compute for a squadron
     * sitting on that wing. Centres are centroids of live squadron [Squadron.anchor]s.
     *
     * `null` (→ caller keeps Auto / lane-aware) when the geometry is degenerate: no weakest wing, either
     * centre absent, coincident centres, or the target sits exactly on the axis (no defined side).
     */
    fun flankSideTowardWeakest(own: List<Squadron>, opposing: List<Squadron>): OrbitDirection? {
        val target = weakestOpposing(opposing)?.anchor() ?: return null
        val ownCenter = centroid(own) ?: return null
        val enemyCenter = centroid(opposing) ?: return null
        val ax = enemyCenter.x.raw - ownCenter.x.raw
        val ay = enemyCenter.y.raw - ownCenter.y.raw
        val len = sqrt(ax * ax + ay * ay)
        if (len < 1e-3f) return null
        val nx = ax / len
        val ny = ay / len
        val rx = target.x.raw - ownCenter.x.raw
        val ry = target.y.raw - ownCenter.y.raw
        val cross = nx * ry - ny * rx
        if (cross == 0f) return null
        return if (cross < 0f) OrbitDirection.Clockwise else OrbitDirection.CounterClockwise
    }

    /** Centroid of the live (non-null [Squadron.anchor]) squadrons, or `null` when none are live. */
    private fun centroid(squadrons: List<Squadron>): SceneOffset? {
        var sumX = 0f
        var sumY = 0f
        var n = 0
        for (squadron in squadrons) {
            val a = squadron.anchor() ?: continue
            sumX += a.x.raw
            sumY += a.y.raw
            n++
        }
        if (n == 0) return null
        return SceneOffset((sumX / n).sceneUnit, (sumY / n).sceneUnit)
    }
}
