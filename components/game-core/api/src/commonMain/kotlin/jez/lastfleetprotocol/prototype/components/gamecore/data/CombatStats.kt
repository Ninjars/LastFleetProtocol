package jez.lastfleetprotocol.prototype.components.gamecore.data

/**
 * Combat-related stats for a ship, used in hit resolution.
 *
 * @property evasionModifier the ship's contribution to a projectile's miss chance (R15). A shell
 *   misses when its `random ∈ [0,1)` draw falls below `evasionModifier - projectile.toHitModifier`,
 *   clamped to sane bounds in `KineticImpactResolver` (never over-100% hit, and never strictly
 *   un-hittable — see `KineticImpactResolver.MIN_HIT_CHANCE`). Higher evasion ⇒ harder to hit;
 *   this — not armour — is what disperses focus-fire onto light, fast ships. `0` ⇒ always hit
 *   (no evasion contribution). Per-ship values are authored with the validation fleet (U11).
 */
data class CombatStats(
    val evasionModifier: Float,
)
