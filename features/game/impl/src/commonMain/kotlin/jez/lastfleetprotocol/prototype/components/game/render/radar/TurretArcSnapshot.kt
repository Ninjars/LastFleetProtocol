package jez.lastfleetprotocol.prototype.components.game.render.radar

import com.pandulapeter.kubriko.types.SceneOffset

/**
 * A per-turret render snapshot for the arc/facing debug overlay (Turret-Arcs U1b). Built once per
 * frame by `GameStateManager.buildTurretArcSnapshots()` and handed to [RadarOverlay] through a
 * provider — the same "manager resolves live data into a value type, the overlay never touches the
 * model" shape as the range-ring and command snapshots.
 *
 * All angles are radians. [defaultFacing], [minArc], [maxArc] and [currentRotationRad] are in the
 * mount's hull-relative frame (straight from the live [jez.lastfleetprotocol.prototype.components.game.actors.Turret]);
 * [hullRotationRad] is the parent ship's world heading, so the overlay can lift the wedge into world
 * space. [minArc]/[maxArc] are null on a free-360 mount (the default fleet authors no arcs).
 */
data class TurretArcSnapshot(
    /** Turret mount world position — the wedge apex. */
    val position: SceneOffset,
    /** Parent hull world heading (radians). */
    val hullRotationRad: Float,
    /** Mount rest bearing, hull-relative (radians). */
    val defaultFacing: Float,
    /** Signed lower traverse edge about [defaultFacing]; null = free 360°. */
    val minArc: Float?,
    /** Signed upper traverse edge about [defaultFacing]; null = free 360°. */
    val maxArc: Float?,
    /** Live hull-relative turret facing (radians) — where the facing tick points. */
    val currentRotationRad: Float,
)

/**
 * Pure wedge geometry for the arc overlay (Turret-Arcs U1b), factored out of the engine-coupled
 * [RadarOverlay] draw so it can be unit-tested directly.
 *
 * Lifts a mount's hull-relative arc into **world** angles: the wedge spans
 * `[hull + defaultFacing + minArc, hull + defaultFacing + maxArc]` and the facing tick points at
 * `hull + currentRotation`. A mount with either edge null is a free-360 traverse ([isFree360] true):
 * it has no bounded wedge, so the caller draws a full ring instead. All angles are radians in the
 * world frame (world +x = 0, growing toward world +y — the same sense `worldToScreen` preserves).
 */
internal data class TurretArcWedge(
    /** World angle of the lower arc edge (meaningless when [isFree360]). */
    val startAngleRad: Float,
    /** World angle of the upper arc edge (meaningless when [isFree360]). */
    val endAngleRad: Float,
    /** World angle the live facing tick points along. */
    val facingAngleRad: Float,
    /** True when the mount has no bounded arc (free 360° traverse). */
    val isFree360: Boolean,
)

/** Compute the world-frame [TurretArcWedge] for a mount. Pure — no allocation beyond the result. */
internal fun turretArcWedge(
    hullRotationRad: Float,
    defaultFacing: Float,
    minArc: Float?,
    maxArc: Float?,
    currentRotationRad: Float,
): TurretArcWedge {
    val facing = hullRotationRad + currentRotationRad
    return if (minArc == null || maxArc == null) {
        TurretArcWedge(
            startAngleRad = hullRotationRad + defaultFacing,
            endAngleRad = hullRotationRad + defaultFacing,
            facingAngleRad = facing,
            isFree360 = true,
        )
    } else {
        TurretArcWedge(
            startAngleRad = hullRotationRad + defaultFacing + minArc,
            endAngleRad = hullRotationRad + defaultFacing + maxArc,
            facingAngleRad = facing,
            isFree360 = false,
        )
    }
}
