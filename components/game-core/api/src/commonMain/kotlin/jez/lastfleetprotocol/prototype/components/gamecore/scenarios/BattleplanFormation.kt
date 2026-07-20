package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.math.sqrt

/**
 * Tier-1 **plan-driven spawn formation** (Phase 4 — doctrine). Repositions a side's spawn slots by the
 * battleplan it will execute, so the doctrines are structurally distinct from the first frame (the
 * thing that made Assault and Skirmish feel the same was that both spawned from the identical layout):
 *
 *  - **Assault CONCENTRATES** — compresses the cross-axis (lateral) spread into a tight wedge;
 *  - **Skirmish DISPERSES** — widens the lateral spread into a broad screen;
 *  - **roles stagger in depth** along the inter-fleet axis (van leads, hammer trails).
 *
 * A pure, deterministic transform in `game-core:api` so the launcher, the harness, and `startScene`
 * all deploy identically. It only touches slots for a side that has an **assigned plan**, so a
 * doctrine-free scenario is returned byte-identical (R7). Tier 2 (stats-aware placement — slow heavies
 * central, long-range ships back, by role) is a separate, larger change.
 *
 * The frame is derived per-side from the two fleet centroids (unit axis own→enemy, lateral = perp), so
 * it is orientation-independent, not hard-coded to any spawn column.
 */
object BattleplanFormation {

    const val TEAM_PLAYER = "player"
    const val TEAM_ENEMY = "enemy"

    /** Lateral-spread multiplier per plan: <1 concentrates, >1 disperses. **Tunable.** */
    private const val ASSAULT_SPREAD = 0.55f
    private const val SKIRMISH_SPREAD = 1.8f

    /** Along-axis stagger (m) by role: van forward (toward enemy), hammer trailing. **Tunable.** */
    private const val DEPTH_STAGGER_M = 500f

    /**
     * Return [slots] with each plan-assigned side repositioned into its doctrine's formation. Unchanged
     * when [battleplans] is null or neither side has a plan.
     */
    fun apply(slots: List<SpawnSlotConfig>, battleplans: BattleplanAssignment?): List<SpawnSlotConfig> {
        battleplans ?: return slots
        if (battleplans.player == null && battleplans.enemy == null) return slots
        val playerCentroid = centroid(slots, TEAM_PLAYER)
        val enemyCentroid = centroid(slots, TEAM_ENEMY)
        return slots.map { slot ->
            val plan = when (slot.teamId) {
                TEAM_PLAYER -> battleplans.player
                TEAM_ENEMY -> battleplans.enemy
                else -> null
            } ?: return@map slot
            val own = if (slot.teamId == TEAM_PLAYER) playerCentroid else enemyCentroid
            val foe = if (slot.teamId == TEAM_PLAYER) enemyCentroid else playerCentroid
            if (own == null || foe == null) slot else reposition(slot, plan, own, foe)
        }
    }

    private fun reposition(slot: SpawnSlotConfig, plan: Battleplan, own: SceneOffset, foe: SceneOffset): SpawnSlotConfig {
        val ax = foe.x.raw - own.x.raw
        val ay = foe.y.raw - own.y.raw
        val len = sqrt(ax * ax + ay * ay)
        if (len < 1e-3f) return slot // degenerate — coincident centroids, no axis
        val ux = ax / len // forward (toward the enemy)
        val uy = ay / len
        val px = -uy // lateral (perpendicular to the axis)
        val py = ux
        val ox = slot.position.x.raw - own.x.raw
        val oy = slot.position.y.raw - own.y.raw
        val along = ox * ux + oy * uy + roleDepth(plan, slot.squadronId)
        val lateral = (ox * px + oy * py) * spreadFactor(plan)
        return slot.copy(
            position = SceneOffset(
                (own.x.raw + ux * along + px * lateral).sceneUnit,
                (own.y.raw + uy * along + py * lateral).sceneUnit,
            ),
        )
    }

    private fun spreadFactor(plan: Battleplan): Float = when (DoctrineKind.byId(plan.id)) {
        DoctrineKind.ASSAULT -> ASSAULT_SPREAD
        DoctrineKind.SKIRMISH -> SKIRMISH_SPREAD
        null -> 1f
    }

    private fun roleDepth(plan: Battleplan, squadronId: String?): Float {
        val role = squadronId?.let { id -> plan.divisions.firstOrNull { id in it.squadronIds }?.role } ?: return 0f
        return when (role) {
            DivisionRole.VAN -> DEPTH_STAGGER_M
            DivisionRole.HAMMER -> -DEPTH_STAGGER_M * 0.5f
            DivisionRole.SCREEN -> 0f
        }
    }

    private fun centroid(slots: List<SpawnSlotConfig>, teamId: String): SceneOffset? {
        var sumX = 0f
        var sumY = 0f
        var n = 0
        for (s in slots) {
            if (s.teamId != teamId) continue
            sumX += s.position.x.raw
            sumY += s.position.y.raw
            n++
        }
        return if (n == 0) null else SceneOffset((sumX / n).sceneUnit, (sumY / n).sceneUnit)
    }
}
