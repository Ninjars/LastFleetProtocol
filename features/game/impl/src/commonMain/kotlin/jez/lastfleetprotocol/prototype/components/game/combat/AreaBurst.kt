package jez.lastfleetprotocol.prototype.components.game.combat

import jez.lastfleetprotocol.prototype.components.game.systems.ArmourSegments
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems

/**
 * The one area-burst primitive (Phase 3 / U7, KTD4/R3): a circle in the **canonical ship-local
 * frame** that deposits a payload across every module whose bounds it overlaps and weakens every
 * external armour segment it reaches. It is *source-placed* — the caller positions the centre at an
 * AP fuse terminus, an HE detonation, or (U9) a volatile-module cascade — so this object only knows
 * "circle ∩ geometry → apply", not where bursts come from.
 *
 * Replaced `ArcDamageRouter`'s direction-bucketed routing with spatial overlap (U7e). Closed-form and
 * allocation-free over [ShipSystems.allSystems] / [ArmourSegments.segments]; a radius-0 burst is a
 * point hit (only the module containing the centre).
 */
object AreaBurst {

    /** Where and how hard a burst lands, in the canonical ship-local frame (metres). */
    data class Spec(
        val centerX: Float,
        val centerY: Float,
        val radius: Float,
        /** Damage deposited into each overlapped module (density-vs-[armourPiercing] absorbed). */
        val payload: Float,
        val armourPiercing: Float,
        /** Persistent armour weakening applied to each overlapped external segment (R5). 0 = none. */
        val weakenAmount: Float = 0f,
    )

    /** What the burst touched — for narration/debug and tests. */
    data class Result(val modulesDamaged: Int, val segmentsWeakened: Int)

    /**
     * Apply [spec] to [systems] (module damage) and [segments] (armour weakening). The caller
     * snapshots system state either side of this for the narration diff (the existing `Bullet`
     * pattern), so this just mutates and reports counts.
     */
    fun apply(spec: Spec, systems: ShipSystems, segments: ArmourSegments): Result {
        var modulesDamaged = 0
        for (system in systems.allSystems) {
            if (system.isDestroyed) continue
            val bounds = system.spec.bounds
            if (bounds.isEmpty()) continue
            if (Geometry2D.circleIntersectsPolygon(spec.centerX, spec.centerY, spec.radius, bounds)) {
                if (systems.applyDamageTo(system, spec.payload, spec.armourPiercing) > 0f) modulesDamaged++
            }
        }

        var segmentsWeakened = 0
        if (spec.weakenAmount > 0f) {
            for (seg in segments.segments) {
                if (!seg.isExternal) continue
                val d = Geometry2D.distancePointToSegment(
                    spec.centerX, spec.centerY,
                    seg.start.x.raw, seg.start.y.raw,
                    seg.end.x.raw, seg.end.y.raw,
                )
                if (d <= spec.radius) {
                    seg.weaken(spec.weakenAmount)
                    segmentsWeakened++
                }
            }
        }
        return Result(modulesDamaged, segmentsWeakened)
    }
}
