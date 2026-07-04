package jez.lastfleetprotocol.prototype.components.game.actors

/**
 * Three-state lifecycle for a [Ship]. Replaces the Slice A `isDestroyed: Boolean` flag.
 *
 * Transitions (see [Ship.updateLifecycle]) under the Phase 3 two-texture loss model (U9, R9):
 * - `Active` → `Destroyed(HULL)` — a hard-critical system (reactor / main-engine / keel) is
 *   destroyed. A permanent, unrecoverable kill; no drift window.
 * - `Active` → `Withdrawing` — the ship can no longer fight but is not dead: its bridge is offline
 *   (uncommandable) or its disabled criticals exceed damage-control capacity. It drifts off the plot.
 * - `Withdrawing` → `Active` — damage control claws the offending systems back within capacity
 *   (recovery). Only possible while the loss was recoverable (disabled, not destroyed).
 * - `Withdrawing` → `Destroyed(HULL)` — a hard-critical is destroyed while withdrawing (finished off,
 *   or a volatile cascade tips it over).
 * - `Withdrawing` → `Destroyed(WITHDRAWN)` — the withdrawal timer elapses; the ship has left combat.
 *
 * A hard-critical destruction takes precedence over withdrawal on the same frame — a hit that both
 * disables the bridge and destroys the reactor resolves as `Destroyed(HULL)` directly.
 *
 * `Withdrawing` is a singleton: its drift countdown lives in a private field on [Ship]
 * ([Ship.driftRemainingMs]) so the state's identity stays stable across the drift window.
 * Subscribers observing `onLifecycleTransition` only see the transition *into* `Withdrawing` (and
 * back out on recovery), never per-frame countdown ticks.
 */
sealed interface ShipLifecycle {
    /** Ship is flying, controllable, and a valid combat target. */
    data object Active : ShipLifecycle

    /**
     * The ship is combat-ineffective but not destroyed (Phase 3 / U9, R9): drifting under drag with
     * controls disengaged, guns silenced, leaving the battle. Still present in the scene and a valid
     * *target* (it can be finished off for a permanent kill) but uncommandable and unselectable for
     * orders. Remaining drift time is tracked by `Ship.driftRemainingMs`. Recovers to [Active] if
     * damage control restores the offending systems within capacity before the timer; otherwise
     * transitions to `Destroyed(WITHDRAWN)` when the countdown reaches zero.
     *
     * Counts as **still contesting** in the match tally (a side is not defeated while a cripple is
     * still on the plot) — only removal / destruction drops it from the tally.
     */
    data object Withdrawing : ShipLifecycle

    /** Terminal state. Actor is being or has been removed. Cause distinguishes R19 log events. */
    data class Destroyed(val cause: DestructionCause) : ShipLifecycle
}

/** Why a ship reached `ShipLifecycle.Destroyed`. Surfaces in the combat `println` log. */
enum class DestructionCause {
    /**
     * A hard-critical system (reactor / main-engine / keel) was destroyed — a permanent, catastrophic
     * kill (possibly via a volatile cascade). The unrecoverable loss texture (R9).
     */
    HULL,

    /**
     * A withdrawing ship's drift timer elapsed — it left combat without being finished off. The
     * recoverable loss texture that timed out (R9).
     */
    WITHDRAWN,
}
