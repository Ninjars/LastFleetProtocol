package jez.lastfleetprotocol.prototype.components.game.navigation

import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig

/**
 * The ship turn-rate model, shared between [ShipNavigator] (which rotates the hull) and the
 * attack-run AI (Spinal-Weapons U4), whose turn-in predicate needs the same effective turn rate to
 * budget its alignment time. Previously [TURN_RATE_SCALE] was private to `ShipNavigator`; exposing
 * it here keeps a single source of truth so the AI's timing and the navigator's motion agree.
 */
object ShipTurnRate {
    /**
     * Multiplier on `angularThrust / mass` to produce a turn rate in degrees-per-second. Bumped from
     * 50 (~4°/s on the standard cruiser — a 90° turn took 21s, sluggish for combat) to 250 (~22°/s,
     * ~4s for 90°). The formula has no physical units, so the constant is purely a feel-tuning lever;
     * cruisers stay clearly slower than corvettes via their lower angularThrust:mass ratio.
     */
    const val TURN_RATE_SCALE = 250f

    /** Effective turn rate in degrees per second. Zero for a non-positive mass. */
    fun degreesPerSecond(movementConfig: MovementConfig, mass: Float): Float {
        if (mass <= 0f) return 0f
        return movementConfig.angularThrust / mass * TURN_RATE_SCALE
    }
}
