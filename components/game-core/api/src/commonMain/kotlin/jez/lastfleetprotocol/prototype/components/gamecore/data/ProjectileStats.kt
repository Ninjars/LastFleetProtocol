package jez.lastfleetprotocol.prototype.components.gamecore.data

import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.ln

/**
 * Stats for a kinetic projectile, used for impact resolution.
 *
 * **Drag model (item C — battle-feel pass).** When [dragK] > 0, the projectile's
 * velocity decays each frame as `velocity *= exp(-dragK * dt)` (`dt` in seconds).
 * When the current speed drops below [expirationVelocityFraction] * [speed], the
 * projectile expires — replacing [lifetimeMs] as the *primary* expiration mechanism.
 * [lifetimeMs] is retained as a safety cap for legacy projectiles and as a
 * defensive ceiling for drag-aware projectiles that never quite reach the
 * velocity threshold.
 *
 * Drag is intentionally first-order linear in velocity, not the physically-correct
 * quadratic `F = ½ρv²C_dA` — simplification chosen for the prototype. The integrated
 * effective range follows from `v(t) = v0·exp(-k·t)`:
 *
 * ```
 * effectiveRange = ∫₀^T v(t) dt where v(T) = expirationFraction * v0
 *                = (v0 / k) * (1 − expirationFraction)
 * ```
 *
 * Default [dragK] = 0 and [expirationVelocityFraction] = 0 preserve legacy
 * behaviour: no drag, no velocity-based expiration; range governed by [lifetimeMs].
 *
 * The brainstorm refers to the base penetration value as `basePenetration`; in this
 * codebase that quantity is [armourPiercing] — the names refer to the same field.
 */
/**
 * Ammunition archetype (Phase 3 / U7, R1). Branches the kinetic resolution: [AP] pierces toward a
 * deep internal burst (fail-prone vs light craft), [HE] strips armour facings and detonates on the
 * surface until a facing is compromised, then pierces shallow with a large payload.
 */
@Serializable
enum class AmmoType { AP, HE }

@Serializable
data class ProjectileStats(
    val damage: Float,
    val armourPiercing: Float,
    val toHitModifier: Float,
    val speed: Float,
    val lifetimeMs: Int,
    val dragK: Float = 0f,
    val expirationVelocityFraction: Float = 0f,
    /** Ammunition archetype (R1). Default [AmmoType.AP] preserves the legacy kinetic round. */
    val ammoType: AmmoType = AmmoType.AP,
    /**
     * Radius in metres of the terminal area-burst (R3). 0 ⇒ a point burst that touches only the
     * module at the burst centre. All burst geometry is in the canonical ship-local frame (U4).
     */
    val burstRadius: Float = 0f,
    /**
     * Payload damage the terminal burst deposits (R3/R8). 0 falls back to [damage] (see
     * [effectiveBurstDamage]) so a round with no distinct payload simply deposits its damage.
     */
    val burstDamage: Float = 0f,
    /**
     * AP pierce-depth coefficient (R2): trace depth ≈ [damage] × overpen-margin × this, where the
     * overpen-margin is `armourPiercing − struck hardness`. 0 ⇒ no depth trace (burst at the surface).
     * **Placeholder — tuned in U11.**
     */
    val apDepthCoefficient: Float = 0f,
    /**
     * AP true-overpen cutoff (R2): when the overpen-margin exceeds this, the round passes clean
     * through light armour and deposits little damage (AP is poor vs light craft). 0 ⇒ no tail.
     * **Placeholder — tuned in U11.**
     */
    val apOverpenCutoff: Float = 0f,
    /**
     * HE pierce-compromise threshold (R2b): HE pierces only once the struck segment's density has
     * been weakened to/below this. Above it, HE detonates on the surface (strip, no pierce).
     * **Placeholder — tuned in U11.**
     */
    val hePierceCompromiseThreshold: Float = 0f,
    /** HE maximum random pierce depth in metres once the segment is compromised (R2b). */
    val heMaxPierceDepth: Float = 0f,
    // --- Autonomous Combat Foundation / U3: weapon-authored range-dependent deviation (R12) ---
    /**
     * Deviation floor (R12): the lateral shot-spread in metres at point-blank (range 0). Together
     * with [deviationPerMeter]/[deviationMotionCoefficient] it drives a *geometric* hit factor that
     * shrinks the effective hit chance against small, fast, distant targets while leaving large slow
     * ones near-unaffected. **All three default to 0 ⇒ no geometric deviation** (legacy: to-hit is
     * evasion-vs-toHit only), so a weapon that does not author them is byte-identical to today.
     */
    val deviationBaseM: Float = 0f,
    /**
     * Deviation growth per metre of range (R12): adds `deviationPerMeter × rangeM` metres of lateral
     * spread — an opening dispersion cone. 0 ⇒ range does not degrade accuracy.
     */
    val deviationPerMeter: Float = 0f,
    /**
     * Deviation added by target motion (R12): adds `deviationMotionCoefficient × targetCrossSpeed ×
     * rangeM` metres of lead-error spread (motion matters more the longer the shell flies). 0 ⇒ a
     * moving target is no harder to hit than a stationary one of the same size.
     */
    val deviationMotionCoefficient: Float = 0f,
    // --- U3: class-differential over-penetration deposit curve (R15) ---
    /**
     * Over-pen deposited-damage fraction at the over-pen boundary (penetration margin just past
     * [apOverpenCutoff]) — the *most* an over-penetrating shell deposits (R15). 0 (with
     * [apOverpenMinDepositFraction] also 0) ⇒ the legacy flat over-pen fraction is used, so a weapon
     * that does not author the curve is byte-identical to today.
     */
    val apOverpenMaxDepositFraction: Float = 0f,
    /**
     * Over-pen deposited-damage fraction once the penetration margin has run [apOverpenFalloffMargin]
     * past the cutoff — the deep-over-pen floor (a shell that hugely out-penetrates thin armour punches
     * clean through and deposits almost nothing, R15).
     */
    val apOverpenMinDepositFraction: Float = 0f,
    /**
     * Penetration-margin span (beyond [apOverpenCutoff]) over which the deposited fraction falls from
     * [apOverpenMaxDepositFraction] to [apOverpenMinDepositFraction] (R15). Must be > 0 whenever the
     * curve is authored (validated at conversion time — see [curveConfigError]).
     */
    val apOverpenFalloffMargin: Float = 0f,
)

/**
 * True when this projectile authors the U3 range-dependent geometric deviation curve (R12). When
 * false the resolver leaves the hit chance at the legacy evasion-vs-toHit value (byte-identical).
 */
val ProjectileStats.hasDeviationCurve: Boolean
    get() = deviationBaseM > 0f || deviationPerMeter > 0f || deviationMotionCoefficient > 0f

/**
 * True when this projectile authors the U3 class-differential over-pen deposit curve (R15). When
 * false the resolver falls back to the legacy flat over-pen fraction (byte-identical).
 */
val ProjectileStats.hasOverpenDepositCurve: Boolean
    get() = apOverpenMaxDepositFraction > 0f || apOverpenMinDepositFraction > 0f

/**
 * Conversion-time validation (R12/R15): rejects zero/negative curve inputs so a malformed weapon
 * fails at load rather than mid-battle. Returns a human-readable message on the first fault, or null
 * when the projectile's curves are well-formed. Unauthored (all-zero) curves are valid — they simply
 * disable the feature.
 */
fun ProjectileStats.curveConfigError(): String? {
    if (deviationBaseM < 0f) return "deviationBaseM must be >= 0 (was $deviationBaseM)"
    if (deviationPerMeter < 0f) return "deviationPerMeter must be >= 0 (was $deviationPerMeter)"
    if (deviationMotionCoefficient < 0f) {
        return "deviationMotionCoefficient must be >= 0 (was $deviationMotionCoefficient)"
    }
    if (apOverpenMaxDepositFraction < 0f) {
        return "apOverpenMaxDepositFraction must be >= 0 (was $apOverpenMaxDepositFraction)"
    }
    if (apOverpenMinDepositFraction < 0f) {
        return "apOverpenMinDepositFraction must be >= 0 (was $apOverpenMinDepositFraction)"
    }
    if (apOverpenFalloffMargin < 0f) {
        return "apOverpenFalloffMargin must be >= 0 (was $apOverpenFalloffMargin)"
    }
    if (hasOverpenDepositCurve && apOverpenFalloffMargin <= 0f) {
        return "over-pen deposit curve authored (max=$apOverpenMaxDepositFraction " +
            "min=$apOverpenMinDepositFraction) but apOverpenFalloffMargin must be > 0 " +
            "(was $apOverpenFalloffMargin) — a zero falloff would divide by zero mid-battle"
    }
    return null
}

/**
 * The damage the terminal area-burst deposits: the explicit [ProjectileStats.burstDamage] when
 * authored (> 0), otherwise the round's [ProjectileStats.damage] (R3).
 */
val ProjectileStats.effectiveBurstDamage: Float
    get() = if (burstDamage > 0f) burstDamage else damage

/**
 * Effective range in metres, computed from drag tuning when both [ProjectileStats.dragK]
 * and [ProjectileStats.expirationVelocityFraction] are positive — uses the integrated
 * distance from `v(t) = v0·exp(-k·t)`. Falls back to the legacy lifetime-based range
 * (`speed * lifetimeMs / 1000`) when drag is unconfigured, so existing projectile
 * configurations keep their current effective range.
 */
fun ProjectileStats.effectiveRangeM(): Float =
    if (dragK > 0f && expirationVelocityFraction > 0f) {
        (speed / dragK) * (1f - expirationVelocityFraction)
    } else {
        speed * lifetimeMs / 1000f
    }

/**
 * Current speed at time [tSeconds] under exponential drag, given [ProjectileStats.speed]
 * as the muzzle velocity. Closed-form helper for tests and tuning calculations;
 * the in-flight `Bullet` integrates per-frame via `velocity *= exp(-dragK * dt)`
 * directly rather than calling this. Returns [ProjectileStats.speed] unchanged
 * when [ProjectileStats.dragK] is zero.
 */
fun ProjectileStats.speedAt(tSeconds: Float): Float =
    if (dragK > 0f) speed * exp(-dragK * tSeconds) else speed

/**
 * Time in seconds until the projectile's velocity decays to [ProjectileStats.expirationVelocityFraction]
 * of the muzzle speed. Closed-form tuning helper — useful when picking drag
 * coefficients against a target effective-range time-of-flight. Not called from
 * `Bullet.update`, which checks the current-velocity threshold each frame.
 * Returns `Float.POSITIVE_INFINITY` when drag is unconfigured.
 */
fun ProjectileStats.timeToExpirationVelocity(): Float =
    if (dragK > 0f && expirationVelocityFraction > 0f) {
        -ln(expirationVelocityFraction) / dragK
    } else {
        Float.POSITIVE_INFINITY
    }
