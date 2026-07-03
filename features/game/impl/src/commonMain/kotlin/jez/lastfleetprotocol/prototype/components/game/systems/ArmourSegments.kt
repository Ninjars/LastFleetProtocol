package jez.lastfleetprotocol.prototype.components.game.systems

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import kotlin.math.sqrt

/**
 * Runtime per-perimeter-segment armour state with persistent weakening (Phase 3 Unit 5, R4/R5).
 *
 * A ship's hull perimeter is broken into one [ArmourSegment] per polygon edge, each carrying its
 * directional baseline armour (the static [ArmourStats] resolved for that edge's outward normal —
 * front edges start tougher) and its **current**, weakened armour. Weakening is persistent for the
 * battle: an [ArmourSegment.weaken] call drops the defence value (density) quickly and hardness
 * slowly, and never restores — sustained fire on a facing measurably opens it (R5). The combat path
 * (Unit 7: area bursts, HE non-pierce, AP no-fuse) calls `weaken`; this unit only builds and tracks.
 *
 * **Composite-collider ready (KTD3 amended):** each segment carries an [ArmourSegment.isExternal]
 * flag. Today's ships are a single convex hull piece (all edges external), but when a concave hull
 * is composed from convex sub-pieces, the edges shared between pieces are tagged internal — they
 * carry no armour and a penetrating ray (Unit 7) crosses them freely until it re-crosses an
 * external edge. Lookups here only ever consider external segments.
 */
class ArmourSegment(
    /** Edge endpoints in the canonical ship-local frame. */
    val start: SceneOffset,
    val end: SceneOffset,
    /** Outward unit normal (ship-local, +X = forward). */
    val normalX: Float,
    val normalY: Float,
    /** False for an edge shared with a neighbouring hull piece (carries no armour). */
    val isExternal: Boolean,
    baseline: ArmourStats,
) {
    var currentHardness: Float = baseline.hardness
        private set
    var currentDensity: Float = baseline.density
        private set

    /** This segment's current (weakened) armour. */
    val armour: ArmourStats get() = ArmourStats(currentHardness, currentDensity)

    /**
     * Weaken this segment by [amount] of incident punishment. The defence value (density) erodes at
     * [DENSITY_WEAKEN_RATE] and hardness more slowly at [HARDNESS_WEAKEN_RATE] (R5: "defence value +
     * slowly hardness"). Monotonic and clamped at zero — armour never recovers within a battle.
     */
    fun weaken(amount: Float) {
        if (amount <= 0f) return
        currentDensity = (currentDensity - amount * DENSITY_WEAKEN_RATE).coerceAtLeast(0f)
        currentHardness = (currentHardness - amount * HARDNESS_WEAKEN_RATE).coerceAtLeast(0f)
    }

    companion object {
        /**
         * Weakening rates per unit of incident punishment — tuned in U11 (R16). Density (the
         * absorption defence value) erodes faster than hardness so a facing first becomes easier to
         * pierce, then degrades structurally.
         *
         * The rates are small because incident punishment (`weakenAmount`) is payload-scaled — an HE
         * strip feeds tens, an AP no-fuse hit feeds ~half its damage (hundreds) — while armour
         * hardness/density sit in single digits. At `0.04`, an HE medium strip (`weakenAmount ≈ 50`)
         * knocks ~2 density off a facing per hit, so opening a thick facing takes a **sustained few
         * hits** (the combined-arms currency, R5) rather than one shot. Kept named constants so U11
         * can retune the strip cadence without touching the resolver's payload fractions.
         */
        const val DENSITY_WEAKEN_RATE = 0.04f
        const val HARDNESS_WEAKEN_RATE = 0.01f
    }
}

class ArmourSegments(
    val segments: List<ArmourSegment>,
) {
    /**
     * The external segment whose outward normal best aligns with [normalX],[normalY] (the impact's
     * outward normal), or null if there are no external segments. Used to attribute a hit to the
     * facing it struck.
     */
    fun bestAlignedExternal(normalX: Float, normalY: Float): ArmourSegment? {
        var best: ArmourSegment? = null
        var bestDot = Float.NEGATIVE_INFINITY
        for (s in segments) {
            if (!s.isExternal) continue
            val dot = s.normalX * normalX + s.normalY * normalY
            if (dot > bestDot) {
                bestDot = dot
                best = s
            }
        }
        return best
    }

    /** The external segment whose edge is nearest [point] (the contact point), or null. */
    fun nearestExternal(point: SceneOffset): ArmourSegment? {
        var best: ArmourSegment? = null
        var bestDist = Float.MAX_VALUE
        for (s in segments) {
            if (!s.isExternal) continue
            val d = distanceToSegment(point.x.raw, point.y.raw, s)
            if (d < bestDist) {
                bestDist = d
                best = s
            }
        }
        return best
    }

    companion object {
        /**
         * Build armour segments from a single convex hull polygon (every edge external) with a
         * directional [base] profile. Each edge's baseline is [base] resolved for that edge's
         * outward normal, so front-facing edges start tougher (R4). An empty or degenerate polygon
         * yields no segments (a sane no-op rather than a crash — R5 error path).
         */
        fun fromHullPolygon(vertices: List<SceneOffset>, base: ArmourStats): ArmourSegments {
            if (vertices.size < 2) return ArmourSegments(emptyList())
            val centreX = vertices.sumOf { it.x.raw.toDouble() }.toFloat() / vertices.size
            val centreY = vertices.sumOf { it.y.raw.toDouble() }.toFloat() / vertices.size
            val segments = ArrayList<ArmourSegment>(vertices.size)
            for (i in vertices.indices) {
                val a = vertices[i]
                val b = vertices[(i + 1) % vertices.size]
                val (nx, ny) = outwardNormal(a, b, centreX, centreY) ?: continue
                segments += ArmourSegment(
                    start = a,
                    end = b,
                    normalX = nx,
                    normalY = ny,
                    isExternal = true,
                    baseline = base.forNormal(nx, ny),
                )
            }
            return ArmourSegments(segments)
        }

        /**
         * Outward unit normal of edge a→b, oriented away from the polygon centroid so it is correct
         * regardless of winding order. Returns null for a degenerate (zero-length) edge.
         */
        private fun outwardNormal(a: SceneOffset, b: SceneOffset, centreX: Float, centreY: Float): Pair<Float, Float>? {
            val dx = b.x.raw - a.x.raw
            val dy = b.y.raw - a.y.raw
            val len = sqrt(dx * dx + dy * dy)
            if (len < 1e-6f) return null
            var nx = dy / len
            var ny = -dx / len
            // Flip toward "away from centroid" using the edge midpoint.
            val midX = (a.x.raw + b.x.raw) / 2f
            val midY = (a.y.raw + b.y.raw) / 2f
            if (nx * (midX - centreX) + ny * (midY - centreY) < 0f) {
                nx = -nx
                ny = -ny
            }
            return nx to ny
        }

        private fun distanceToSegment(px: Float, py: Float, s: ArmourSegment): Float {
            val ax = s.start.x.raw
            val ay = s.start.y.raw
            val bx = s.end.x.raw
            val by = s.end.y.raw
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq < 1e-12f) 0f else (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
            val cx = ax + t * dx
            val cy = ay + t * dy
            val ex = px - cx
            val ey = py - cy
            return sqrt(ex * ex + ey * ey)
        }
    }
}
