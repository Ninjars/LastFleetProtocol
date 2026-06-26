package jez.lastfleetprotocol.prototype.components.gamecore.data

import kotlin.math.sqrt

/**
 * Hybrid directional armour (Phase 3 Unit 5, R4): a base [hardness] + [density] with per-facing
 * multipliers (front / side / rear). The effective armour at a struck point is the base scaled by
 * a **smooth blend** of those multipliers weighted by the impact's outward normal — so there is no
 * exploitable hardness cliff at a facing boundary, and an oblique hit reads a mix of the two
 * facings it sits between (R4's "geometry-derived per perimeter segment").
 *
 * Multipliers default to 1 → uniform armour, so existing data (and tests) are unchanged.
 *
 * `hardness` resists penetration/ricochet (consumed by `KineticImpactResolver`); `density` is the
 * absorption "defence value". Persistent **weakening** (R5) reduces these at different rates and is
 * tracked at runtime per perimeter segment (`ArmourSegments`), not here — this type is static
 * authored data.
 */
data class ArmourStats(
    val hardness: Float,
    val density: Float,
    val frontMultiplier: Float = 1f,
    val sideMultiplier: Float = 1f,
    val rearMultiplier: Float = 1f,
) {
    /**
     * Effective armour for an impact whose **outward** surface normal (ship-local, +X = forward)
     * is ([normalX], [normalY]). Blends the facing multipliers by `front = max(0,nx)²`,
     * `rear = max(0,-nx)²`, `side = ny²` (these sum to 1 for a unit normal), then scales the base.
     * The returned armour is uniform (multipliers reset to 1) — it is already direction-resolved.
     *
     * Cardinal normals read a pure facing: +X → front, −X → rear, ±Y → side. A degenerate
     * (zero-length) normal falls back to the base unscaled.
     */
    fun forNormal(normalX: Float, normalY: Float): ArmourStats {
        val len = sqrt(normalX * normalX + normalY * normalY)
        if (len < 1e-6f) return ArmourStats(hardness, density)
        val nx = normalX / len
        val ny = normalY / len
        val frontW = if (nx > 0f) nx * nx else 0f
        val rearW = if (nx < 0f) nx * nx else 0f
        val sideW = ny * ny
        val mult = frontW * frontMultiplier + rearW * rearMultiplier + sideW * sideMultiplier
        return ArmourStats(hardness = hardness * mult, density = density * mult)
    }
}
