package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.types.SceneOffset

/**
 * The runtime command vocabulary for a [Squadron] — Phase 2 ("The Admiral's Hand").
 *
 * Modelled as **one sealed type** so the squadron tick and (later) `BasicAI` consume
 * it through a single exhaustive `when`, never via parallel boolean flags — see
 * `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md` Pattern A and
 * the `ShipLifecycle` sealed shape in `actors/Ship.kt`.
 *
 * These are **pure runtime simulation state** with no cross-module consumer, so they
 * live in `impl`, not the game-core data api (only squadron *data identity* — id +
 * role + member refs — is scenario data; that lands in Unit 2).
 *
 * ## Order vs. resulting state
 *
 * A [SquadronOrder] is the *verb* the player (or RandomAdmiral) issues. Processing it
 * yields a [SquadronState] (the lifecycle the squadron sits in until the next order or
 * an order completes). The mapping and completion predicates are encoded on [Squadron].
 *
 * **Commit is never an input to an order.** The committed flag is a *consequence* of
 * processing [Engage]; [Withdraw] clears it; movement verbs leave it unchanged and never
 * auto-commit. This keeps *commitment timing* a deliberate player act (the locked C1
 * agency line).
 */
sealed interface SquadronOrder {

    /**
     * No current order, or an order just completed — hold station and fire freely while
     * awaiting direction. Behaviourally identical to [Hold] but a **distinct state**: Idle
     * drives the "needs orders" cadence prompt (R17), Hold is an explicit parked order.
     */
    data object Idle : SquadronOrder

    /** Explicit player hold — hold station and fire freely. Terminal until re-ordered. */
    data object Hold : SquadronOrder

    /**
     * Move the cluster to an anchor target. Two flavours share one completion rule
     * (anchor within arrival radius → [SquadronState.Idle]); neither auto-commits.
     */
    sealed interface Advance : SquadronOrder {
        /** Advance toward a fixed scene point. */
        data class ToPoint(val point: SceneOffset) : Advance

        /** Advance toward an enemy entity, captured as a snapshot scene point at issue time. */
        data class ToEnemy(val point: SceneOffset) : Advance
    }

    /** Move the cluster to a point; on arrival → [SquadronState.Idle]. Does not commit. */
    data class Reposition(val point: SceneOffset) : SquadronOrder

    /**
     * Fall back along [direction] (a unit-ish vector away from the threat). Clears the
     * committed flag (un-commits); on arrival at the fall-back distance → [SquadronState.Idle].
     */
    data class Withdraw(val direction: SceneOffset) : SquadronOrder

    /**
     * Explicit commit. Processing this sets the committed flag and releases R6
     * target-relative movement. No-arg: the committed flag is a consequence of
     * processing [Engage], never an input to it. Terminal until re-ordered or withdrawn.
     */
    data object Engage : SquadronOrder
}

/**
 * R6 Tier-2 engagement movement behaviour. Orthogonal to [EngagementRange]; only takes
 * effect while the squadron is committed. Minimum-viable set with room to grow.
 */
enum class MovementBehaviour { Orbit, Chase }

/**
 * R6 Tier-2 engagement range band, as a fraction of the squadron's main-weapon range.
 * Orthogonal to [MovementBehaviour]; only takes effect while committed.
 */
enum class EngagementRange { Effective, Close }

/**
 * The standing engagement posture a squadron carries. Pre-settable while held/idle (a
 * "standing" posture); actively executed once committed. Persists across new movement
 * orders unless explicitly changed (carry-over table, R13).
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
 * [Ship]/[Squadron] constrain target priority to a designated enemy. Termination
 * (target destroyed → fall back to autonomous) is handled where targeting consumes this.
 */
sealed interface FocusFire {
    data object None : FocusFire
    data class Ship(val shipId: String) : FocusFire
    data class Squadron(val squadronId: String) : FocusFire
}
