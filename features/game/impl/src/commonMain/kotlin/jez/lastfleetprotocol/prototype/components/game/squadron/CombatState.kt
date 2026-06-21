package jez.lastfleetprotocol.prototype.components.game.squadron

/**
 * Which way an engaged squadron sweeps around its locked target. Latched when the squadron first
 * engages (from its side of the inter-fleet axis) and recomputed only on a new order, so crossing
 * the axis mid-fight does not flip-flop it.
 */
enum class OrbitDirection { Clockwise, CounterClockwise }

/**
 * The reactive, sim-derived **combat state** of a [Squadron] (fleet-relative command model). Layered
 * on top of the persistent [StandingOrder]: an auto-engaging order flips [Unengaged] → [Engaged] on
 * contact and stays engaged with that specific enemy squadron until it is destroyed or a new order
 * arrives (no per-frame re-evaluation, so no Unengaged↔Engaged flicker).
 *
 * Modelled as one sealed type consumed via an exhaustive `when` (Pattern A).
 */
sealed interface CombatState {
    /** Not locked on: turrets fire at any valid in-range target; the cluster follows the order's target. */
    data object Unengaged : CombatState

    /**
     * Locked on [targetSquadronId] (the enemy squadron's stable id), orbiting per [orbitDirection].
     * The standing order persists underneath and resumes when the target is destroyed.
     */
    data class Engaged(
        val targetSquadronId: String,
        val orbitDirection: OrbitDirection,
    ) : CombatState
}
