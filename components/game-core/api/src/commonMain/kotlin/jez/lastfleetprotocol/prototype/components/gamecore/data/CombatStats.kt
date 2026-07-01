package jez.lastfleetprotocol.prototype.components.gamecore.data

/**
 * Combat-related stats for a ship, used in hit resolution and damage control.
 *
 * @property evasionModifier the ship's contribution to a projectile's miss chance (R15). A shell
 *   misses when its `random ∈ [0,1)` draw falls below `evasionModifier - projectile.toHitModifier`,
 *   clamped to sane bounds in `KineticImpactResolver` (never over-100% hit, and never strictly
 *   un-hittable — see `KineticImpactResolver.MIN_HIT_CHANCE`). Higher evasion ⇒ harder to hit;
 *   this — not armour — is what disperses focus-fire onto light, fast ships. `0` ⇒ always hit
 *   (no evasion contribution). Per-ship values are authored with the validation fleet (U11).
 * @property damageControlTeams how many systems the ship can service concurrently (Phase 3 / U8,
 *   R10).
 * @property repairRatePerSecond how fast HP is restored per team. Destruction stays the DC-proof
 *   kill ratchet (KTD7) — repair never touches a destroyed system and never erodes max HP, so the
 *   lever is purely the *rate*. Defaults (`1` team, `0` rate) keep test fixtures repair-free and
 *   behaviour-identical; the converter sources real values from the keel, and U11 tunes them.
 */
data class CombatStats(
    val evasionModifier: Float,
    val damageControlTeams: Int = 1,
    val repairRatePerSecond: Float = 0f,
)
