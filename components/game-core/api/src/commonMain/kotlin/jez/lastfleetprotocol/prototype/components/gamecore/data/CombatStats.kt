package jez.lastfleetprotocol.prototype.components.gamecore.data

/**
 * Combat-related stats for a ship, used in hit resolution and damage control.
 *
 * [damageControlTeams] and [repairRatePerSecond] are the ship-level damage-control dial (Phase 3 /
 * U8, R10): how many systems can be serviced concurrently and how fast HP is restored per team.
 * Destruction stays the DC-proof kill ratchet (KTD7) — repair never touches a destroyed system and
 * never erodes max HP, so the lever is purely the *rate*. Defaults (`1` team, `0` rate) keep test
 * fixtures repair-free and behaviour-identical; the converter sources real values from the keel,
 * and U11 tunes them.
 */
data class CombatStats(
    val evasionModifier: Float,
    val damageControlTeams: Int = 1,
    val repairRatePerSecond: Float = 0f,
)
