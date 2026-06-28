package jez.lastfleetprotocol.prototype.components.game.systems

import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType

/**
 * The narration vocabulary for a single module's condition (R7, Unit 1).
 *
 * Derived from HP — never stored — so there is no second source of truth to drift from
 * [InternalSystem.currentHp]. Declared in **increasing severity order**: the icon-strip colour
 * ramp (Unit 3) and transition detection (Unit 2) rely on the ordinal.
 *
 * This is an impl-side render/narration concern with no api consumer; it stays out of the
 * game-core contract until something across the module boundary needs it.
 */
enum class DamageState {
    /** No damage taken. */
    HEALTHY,

    /** Hurt, but still functional — above the disable threshold. */
    DAMAGED,

    /** At or below 1/3 HP (>=2/3 lost): offline but recoverable, not yet gone. */
    DISABLED,

    /** HP at zero: gone for good (DC-proof in Phase B). */
    DESTROYED,
}

/**
 * A stable, value-typed view of one system's condition for narration (events, icon strip).
 *
 * Carries the system's stable instance [id] (Unit 6): `ShipSystems` is instance-keyed, so several
 * modules can share a [type] (e.g. two weapons) and stay individually addressable. [key] is the
 * de-duplication / pairing key for the event diff and the strip tiebreak — it falls back to
 * `type.name` for fixtures that build a snapshot without an id, so the one-per-type fixtures keep
 * working unchanged.
 */
data class SystemStateSnapshot(
    val type: InternalSystemType,
    val state: DamageState,
    val id: String = "",
    /**
     * Current HP as a fraction in `[0, 1]` of the module's max (U8). The radar repair-progress
     * border reveals upward with this value, completing as the module heals back to full and the
     * strip drops it. Defaults to full so fixtures that omit it never render a partial border.
     */
    val hpFraction: Float = 1f,
) {
    val key: String get() = id.ifBlank { type.name }
}
