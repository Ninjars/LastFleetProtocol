package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.cos
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.helpers.extensions.sin
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure cluster-and-move geometry for the squadron tick (Unit 4, R8/R9). Translates a
 * squadron's anchor + heading + active-member roster into a per-member station offset and
 * a world destination, with a single hardcoded drift tolerance governing re-anchoring.
 *
 * **Deliberately free of [Squadron] / [Ship] / Kubriko** so the cluster geometry is
 * unit-testable in isolation (mirrors the narrow [SquadronMember] interface in Unit 1).
 * The thin glue that applies these results to real `Ship`s + `BasicAI`s lives in
 * `GameStateManager` (it is the only place that holds both the [Squadron] and the concrete
 * ships/AI modules).
 *
 * ## Cluster-and-move (R8)
 *
 * Each member is assigned a fixed **local-frame offset** (a tight ring around the anchor,
 * the centre slot first so a 1-ship squadron is a degenerate cluster on the anchor itself).
 * Per frame the offset is rotated by the cluster [heading][AngleRadians] so the formation
 * faces its travel direction, then added to the live anchor to produce a world destination.
 * Members are steered to those destinations via `ship.moveTo` + the existing closed-form
 * [navigation.ShipNavigator] — **no velocity-chasing loop** (institutional learnings).
 *
 * ## Drift tolerance (R9)
 *
 * [DRIFT_TOLERANCE_M] bounds how far engagement may pull a committed ship off its station
 * before the tick re-pushes it toward station. A single hardcoded value (the per-squadron
 * discipline dial is Phase 3). Repositioning re-pushes every frame regardless (the navigator
 * clears its destination on arrival, so a non-committed ship would otherwise strand).
 *
 * All per-frame methods are allocation-light and deterministic (no `Math.random`, no
 * wall-clock) so results match across Android + Desktop.
 */
object SquadronController {

    /**
     * The local-frame station offset for the member at [index] of [activeCount] active
     * members. Slot 0 is the anchor centre; further slots fan out on a tightening ring so
     * the cluster reads as one coherent body. Pure function of (index, count) → recomputing
     * after a membership change automatically re-tightens the cluster (resolved gap: a
     * member death mid-move re-packs the survivors with no permanent hole).
     *
     * The local frame has +x = cluster "forward" (the heading direction once rotated); the
     * ring is centred so the anchor stays the centroid-ish middle of the formation.
     */
    fun stationOffset(index: Int, activeCount: Int): SceneOffset {
        if (activeCount <= 1 || index <= 0) return SceneOffset.Zero
        // Ring members: index 1..activeCount-1 spread evenly around a circle. Using
        // (activeCount - 1) slots on the ring keeps slot 0 at the centre.
        val ringCount = activeCount - 1
        val ringIndex = index - 1
        val angle = (2.0 * PI) * (ringIndex.toDouble() / ringCount.toDouble())
        val x = (CLUSTER_SPACING_M * cos(angle)).toFloat()
        val y = (CLUSTER_SPACING_M * sin(angle)).toFloat()
        return SceneOffset(x.sceneUnit, y.sceneUnit)
    }

    /**
     * Rotate a local-frame [offset] by [heading] (the cluster's travel direction) and add it
     * to the world [anchor], yielding the member's world station point. When [heading] is
     * null (no travel direction — Idle/Held/Committed), the offset is applied un-rotated so a
     * stationary cluster still holds a stable, non-overlapping formation.
     */
    fun stationDestination(anchor: SceneOffset, heading: AngleRadians?, offset: SceneOffset): SceneOffset {
        if (offset.x.raw == 0f && offset.y.raw == 0f) return anchor
        val ox = offset.x.raw
        val oy = offset.y.raw
        val rx: Float
        val ry: Float
        if (heading == null) {
            rx = ox
            ry = oy
        } else {
            val c = heading.cos
            val s = heading.sin
            rx = ox * c - oy * s
            ry = ox * s + oy * c
        }
        return SceneOffset((anchor.x.raw + rx).sceneUnit, (anchor.y.raw + ry).sceneUnit)
    }

    /**
     * Whether a member at [memberPos] has drifted further than [DRIFT_TOLERANCE_M] from its
     * assigned [stationPos]. Used by the committed branch to decide when to re-push a ship
     * toward station (engagement orbit is otherwise allowed to roam within tolerance, so
     * cluster-keeping does not fight the orbit every frame).
     */
    fun isOffStation(memberPos: SceneOffset, stationPos: SceneOffset): Boolean {
        val dx = memberPos.x.raw - stationPos.x.raw
        val dy = memberPos.y.raw - stationPos.y.raw
        return dx * dx + dy * dy > DRIFT_TOLERANCE_M * DRIFT_TOLERANCE_M
    }

    /**
     * The world destination to push to the [index]-th Active member of a Repositioning
     * squadron with [activeCount] Active members, forming up around [anchor] oriented by
     * [heading]. While repositioning the caller passes the squadron's **destination point**
     * (the order's `movementTarget`) as [anchor] — the cluster forms up ON the target so it
     * advances there, rather than around its current centroid (which would hold station). Pure
     * composition of [stationOffset] + [stationDestination] — the single point the tick uses
     * so the cluster geometry is testable end-to-end without real `Ship`s.
     *
     * When [damaged] is set, the member's local-frame offset is first biased toward the
     * **disengaged side** of the formation axis ([selfPreservationOffset], R11) before the heading
     * rotation, so a hurt ship slips toward cover behind its squadmates.
     */
    fun repositionDestination(
        index: Int,
        activeCount: Int,
        anchor: SceneOffset,
        heading: AngleRadians?,
        damaged: Boolean = false,
    ): SceneOffset {
        val base = stationOffset(index, activeCount)
        val biased = if (damaged) selfPreservationOffset(base) else base
        return stationDestination(anchor, heading, biased)
    }

    /**
     * Self-preservation drift (R11) — a cheap pure offset bias for a **damaged** member: push its
     * local-frame station offset toward the **disengaged side** of the formation axis. The local
     * frame has +x = cluster "forward" (the heading / travel / threat direction once rotated), so
     * "disengaged" = the rear, −x. We translate the offset back by [SELF_PRESERVATION_DRIFT_M]
     * along −x, sliding the ship behind its squadmates relative to the engagement direction.
     *
     * This is a deliberately cheap heuristic (~90% of the "shielded by squadmates" read; genuine
     * cover-geometry is deferred): it does not consider which squadmate is between the ship and the
     * threat, only that the rear of the formation is safer than the front. Pure and allocation-light
     * (one [SceneOffset]); an **undamaged** member never calls this, so its offset is unchanged.
     */
    fun selfPreservationOffset(baseOffset: SceneOffset): SceneOffset =
        SceneOffset(
            (baseOffset.x.raw - SELF_PRESERVATION_DRIFT_M).sceneUnit,
            baseOffset.y.raw.sceneUnit,
        )

    /**
     * Cluster spacing (metres) — the station ring radius. **Placeholder — tunable.** Sized
     * a touch above the per-ship navigator arrival threshold (`<50m`, `ShipNavigator`) so
     * adjacent members settle on distinct stations rather than stacking, while staying tight
     * enough that the cluster reads as one body at cruiser scale (~3km engagements). Tune
     * against the validated Phase 1 movement feel during execution.
     */
    const val CLUSTER_SPACING_M = 120f

    /**
     * Single hardcoded drift tolerance (metres) (R9). How far engagement may pull a committed
     * ship off its station before the tick re-anchors it. **Placeholder — tunable.** The
     * per-squadron discipline dial is Phase 3; this is one global value. Comfortably larger
     * than [CLUSTER_SPACING_M] so a ship orbiting within its slot is not constantly yanked.
     */
    const val DRIFT_TOLERANCE_M = 250f

    /**
     * **Neutral default deviation envelope (metres) (Unit 9, R9).** The formation-deviation bound
     * substituted for a squadron whose slots carry **no authored envelope** (`deviationEnvelope ==
     * null` — every legacy preset: `demo-9v9`, the mirrors, etc.). Applying this default means the
     * *same* movement-intent-persistence code path runs for legacy and role-placed (Unit 8)
     * scenarios alike — no legacy-vs-new fork.
     *
     * Sized to the combat-neighbourhood scale (cf. `BasicAI.THREAT_FACING_RANGE_M` = 4000m) so a
     * legacy engaged ship can still reach essentially its Phase-1 orbit standoff
     * (`ORBIT_RANGE_FRACTION` × effective range, low-thousands of metres for the default roster):
     * the clamp only gently bounds an orbit that would otherwise run further from the cluster than
     * the whole combat neighbourhood. Legacy movement therefore **approximates** — not reproduces —
     * today's orbit: the cluster movement intent now persists as the deviation *base* and a ship
     * with no local target re-forms to its slot. That bounded drift is deliberate and tracked by
     * the legacy behavioural tripwire (System-Wide Impact), not special-cased away. **Tunable.**
     */
    const val NEUTRAL_DEVIATION_ENVELOPE_M = 4000f

    /**
     * How far (metres) a **damaged** member's station offset is biased toward the disengaged
     * (rear, −x local) side of the formation axis (R11). **Placeholder — tunable.** Sized in the
     * same band as [CLUSTER_SPACING_M] so the slip is a visible "fall back behind the line" read
     * without ejecting the ship from the cluster. The richer cover-geometry model is deferred.
     */
    const val SELF_PRESERVATION_DRIFT_M = 100f
}
