package jez.lastfleetprotocol.prototype.components.game.squadron

/**
 * Engagement posture + focus-fire types for a [Squadron].
 *
 * The fleet-relative command model (see
 * `docs/plans/2026-06-20-001-feat-fleet-relative-command-model.md`) replaced the old
 * `SquadronOrder` verb tree with [StandingOrder] (persistent, player-set) × [CombatState]
 * (reactive, sim-derived). The orthogonal **engagement posture** (how a squadron fights once it
 * is [CombatState.Engaged]) and the **focus-fire** target filter survive that change unchanged —
 * the engagement lock now drives the focus-fire target-filter seam.
 */

/**
 * R6 Tier-2 engagement movement behaviour. Orthogonal to [EngagementRange]; only takes
 * effect while the squadron is engaged. Minimum-viable set with room to grow.
 */
enum class MovementBehaviour { Orbit, Chase }

/**
 * R6 Tier-2 engagement range band, as a fraction of the squadron's main-weapon range.
 * Orthogonal to [MovementBehaviour]; only takes effect while engaged.
 *
 * - [Effective] — orbit inside firing range where AP is still marginal (the Phase-1 band).
 * - [Close] — press nearer the target than Effective (more aggressive, brawl).
 * - [Far] — Phase-4 (battleplans) kite band: hold at the *outer* edge of firing range with
 *   neutral/negative closure. The one sanctioned new L0/L1 behaviour (R7), required by the Skirmish
 *   plan's dispersed screen. Shipped fleets author no `Far`, so the default impact digest is
 *   unchanged; a squadron only enters `Far` via the doctrine executor or an explicit player toggle.
 */
enum class EngagementRange { Effective, Close, Far }

/**
 * The standing engagement posture a squadron carries. Pre-settable while unengaged (a
 * "standing" posture); actively executed once engaged. Persists across new standing orders unless
 * explicitly changed.
 */
data class EngagementPosture(
    val movement: MovementBehaviour = MovementBehaviour.Orbit,
    val range: EngagementRange = EngagementRange.Effective,
) {
    companion object {
        /** Default standing posture for a freshly-spawned squadron. */
        val Default = EngagementPosture()
    }
}

/**
 * R7 focus-fire designation. [None] = autonomous nearest-target selection (R10);
 * [Ship]/[Squadron] constrain target priority to a designated enemy. In the fleet-relative model
 * the engagement lock reuses this seam: an [CombatState.Engaged] squadron filters its members'
 * targets to the locked enemy squadron's ships. Manual focus-fire UI is deferred, but the
 * mechanism remains the lock.
 */
sealed interface FocusFire {
    data object None : FocusFire
    data class Ship(val shipId: String) : FocusFire
    data class Squadron(val squadronId: String) : FocusFire
}
