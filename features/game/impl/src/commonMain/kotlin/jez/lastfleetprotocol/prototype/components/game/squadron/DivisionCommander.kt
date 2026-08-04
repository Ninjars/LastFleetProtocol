package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.DivisionGoalChanged
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionGoalKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.RiskPosture

/**
 * The runtime owner of **one division's goal** (Autonomous Combat Foundation, Phase 2 / Unit 7).
 *
 * A `DivisionCommander` is compiled ONCE from an opening [Battleplan] at `startScene`
 * ([compileOpeningOrders]) and then owns its division's tactical execution for the rest of the
 * battle **with no recurring admiral coordination** (R1–R3). It is a *new* deterministic component,
 * NOT an extension of [BattleplanAdmiral]: the recurring L3/L2 executor stays fully functional for
 * the existing plan-active / mirror-ladder / B4 scenarios, and the two coexist — a side picks one via
 * its [jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind].
 *
 * ### Authority boundary (structural, not by convention — the crux of AE9)
 * The constructor exposes ONLY: its own [divisionId]/[goal]/[role] (and the [RiskPosture] the role
 * carries), and its own [squadrons]. The per-tick enemy input is a **team-relative** [EnemyObservation]
 * — externally observable enemy state only (rough position + visible strength), reduced by the sim
 * loop *before* it reaches the commander. There is deliberately:
 *  - **no reference** to any other division's commander or goal, and
 *  - **no accessor** for enemy privileged state (enemy orders / goals / combat-state / posture).
 *
 * So a commander *cannot* redistribute another division's forces or build a cross-division manoeuvre
 * — the "second hidden admiral" risk is closed by the type surface, not a code-review rule (R6, R7b).
 *
 * ### Kubriko-pure
 * Touches only the pure [Squadron] order surface (`issue`), never a `Ship` `lateinit` manager, so it
 * is unit-testable with plain [Squadron]s outside the engine — like [BattleplanAdmiral] and the other
 * pure policies. Deterministic: closed-form over stable squadron/observation order, no RNG.
 *
 * @param divisionId stable division id ([jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Division.id]).
 * @param goal the opening goal kind this division pursues (R2).
 * @param role the division's battlefield role; only its [RiskPosture] is read in Unit 7 (drives the
 *   R4 fallback posture). Role-aware formation/movement is layered on in later Phase-2 units.
 * @param squadrons this division's OWN live squadrons (never another division's).
 * @param teamId owning side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`), stamped onto emitted [DivisionGoalChanged].
 */
class DivisionCommander(
    val divisionId: String,
    val goal: DivisionGoalKind,
    role: DivisionRole,
    private val squadrons: List<Squadron>,
    private val teamId: String = "",
) {
    private val risk: RiskPosture = role.profile.risk

    /** The current machine-readable goal state (R7). Starts [DivisionGoalState.Active]. */
    var state: DivisionGoalState = DivisionGoalState.Active
        private set

    /**
     * `false` once the whole division has been destroyed — the commander then deactivates cleanly and
     * ticks become no-ops (it never resurrects, never issues orders to eliminated squadrons).
     */
    var isActive: Boolean = true
        private set

    /**
     * Advance the division one frame: evaluate its goal state from its own squadrons + the
     * team-relative [enemy] observation, apply the resulting standing order to its squadrons, and emit
     * a [DivisionGoalChanged] on any transition. Runs between the (inert) admiral tick and the squadron
     * tick, so orders it issues take effect the same frame (admiral → division → squadron → ship).
     *
     * [deltaMs] is accepted for future timing/hysteresis (Unit 11) but unused in Unit 7's minimal model.
     */
    fun tick(enemy: EnemyObservation, @Suppress("UNUSED_PARAMETER") deltaMs: Int) {
        if (!isActive) return
        // Division destroyed → deactivate cleanly (no surviving members anywhere).
        if (squadrons.all { it.isEliminated() }) {
            isActive = false
            return
        }

        val prior = state
        val next = advance(prior, enemy)
        if (next != prior) {
            state = next
            BattleEvents.emit(
                DivisionGoalChanged(teamId, divisionId, goal.name, prior.label, next.label),
            )
        }
        applyOrders(next)
    }

    /**
     * The goal-state transition function — a total, exhaustive [when] over [DivisionGoalState] (the
     * sealed-state + exhaustive-when plan-deepening learning). Unit 11 layers the four *structured
     * responses* on top of these goal states; the model is kept minimal here but extensible.
     */
    private fun advance(current: DivisionGoalState, enemy: EnemyObservation): DivisionGoalState =
        when (current) {
            DivisionGoalState.Active -> when {
                // Goal achieved: no observable enemy strength remains to engage/attack.
                enemy.contacts.none { it.shipCount > 0 } -> DivisionGoalState.Complete
                // Goal infeasible: survivors remain but none can pursue (no Active member ⇒ no anchor).
                squadrons.none { it.anchor() != null } -> DivisionGoalState.Infeasible
                else -> DivisionGoalState.Active
            }
            // R4: after signalling completion or infeasibility, settle into the local fallback…
            DivisionGoalState.Complete -> DivisionGoalState.Fallback(fallbackPosture())
            DivisionGoalState.Infeasible -> DivisionGoalState.Fallback(fallbackPosture())
            // …and stay there absent a re-tasking admiral (AE9): no self-assigned new strategic goal.
            is DivisionGoalState.Fallback -> current
        }

    /** Apply the order for [state] to each own squadron, guarded like [BattleplanAdmiral]: skip an */
    private fun applyOrders(state: DivisionGoalState) {
        val order = orderFor(state)
        for (squadron in squadrons) {
            // …eliminated squadron, an engaged one (a new order would break its lock), or a no-op
            // re-issue. So the opening order is issued exactly once, then execution is the squadron's.
            if (squadron.isEliminated() || squadron.isEngaged || squadron.order == order) continue
            squadron.issue(order)
        }
    }

    /** The [StandingOrder] a division in [state] drives its squadrons under. Exhaustive over the state. */
    private fun orderFor(state: DivisionGoalState): StandingOrder = when (state) {
        DivisionGoalState.Active -> when (goal) {
            DivisionGoalKind.ENGAGE_LINE -> StandingOrder.Assault
            DivisionGoalKind.FLANK_AND_ATTACK_REAR -> StandingOrder.AttackFlank
        }
        // Goal complete: nothing left to fight — hold, but still engage anything that reappears.
        DivisionGoalState.Complete -> StandingOrder.Ready
        // Goal infeasible: begin preserving/holding per the risk posture straight away.
        DivisionGoalState.Infeasible -> fallbackOrder(fallbackPosture())
        is DivisionGoalState.Fallback -> fallbackOrder(state.posture)
    }

    /** The R4 fallback posture from the division's risk: aggressive/measured engage, cautious preserves. */
    private fun fallbackPosture(): FallbackPosture = when (risk) {
        RiskPosture.AGGRESSIVE, RiskPosture.MEASURED -> FallbackPosture.ENGAGE_OPPORTUNISTICALLY
        RiskPosture.CAUTIOUS -> FallbackPosture.PRESERVE
    }

    private fun fallbackOrder(posture: FallbackPosture): StandingOrder = when (posture) {
        // Hold position, but lock on and fight anything that comes into range (opportunistic).
        FallbackPosture.ENGAGE_OPPORTUNISTICALLY -> StandingOrder.Ready
        // Fall back away from the nearest enemy, preserving strength; never locks on.
        FallbackPosture.PRESERVE -> StandingOrder.Withdraw
    }

    companion object {
        /**
         * Compile a side's opening [plan] into one [DivisionCommander] per [Division] (R2), resolving
         * each division's authored `squadronIds` against the live [squadronsById] built at spawn.
         *
         * Fails **at compilation** (throws), not mid-battle, when the plan is malformed for the
         * opening-orders path (the "error" acceptance case): a division with no [goal], or one that
         * references a squadron id absent from the scenario. `startScene` calls this once, so an
         * authoring mistake surfaces as a clean scene-start failure rather than silent no-command.
         */
        fun compileOpeningOrders(
            plan: Battleplan,
            teamId: String,
            squadronsById: Map<String, Squadron>,
        ): List<DivisionCommander> = plan.divisions.map { division ->
            val goal = division.goal
                ?: error(
                    "opening-orders plan '${plan.id}' division '${division.id}' has no goal — " +
                        "OPENING_ORDERS requires a DivisionGoalKind on every division",
                )
            val squadrons = division.squadronIds.map { id ->
                squadronsById[id]
                    ?: error(
                        "opening-orders plan '${plan.id}' division '${division.id}' references unknown " +
                            "squadron '$id' (not present in the scenario)",
                    )
            }
            DivisionCommander(division.id, goal, division.role, squadrons, teamId)
        }
    }
}

/**
 * The sealed **goal-state machine** a [DivisionCommander] runs (Unit 7, R4). Sealed so every
 * transition and order mapping is an exhaustive `when` the compiler checks — the plan-deepening
 * learning. Kept minimal but extensible: Unit 11 adds the four structured *responses* (Full Commit /
 * Regroup and Reattempt / Take the Initiative / Preserve and Request Reassignment) on top of these
 * goal states rather than replacing them.
 */
sealed interface DivisionGoalState {
    /** A short stable label for the [DivisionGoalChanged] event / logs. */
    val label: String

    /** The division is actively pursuing its assigned goal. */
    data object Active : DivisionGoalState {
        override val label get() = "active"
    }

    /** The goal has been achieved (nothing observable left to engage/attack). Transient → [Fallback]. */
    data object Complete : DivisionGoalState {
        override val label get() = "complete"
    }

    /** The goal can no longer be pursued (survivors remain, but none can act). Transient → [Fallback]. */
    data object Infeasible : DivisionGoalState {
        override val label get() = "infeasible"
    }

    /**
     * The terminal local behaviour a division holds after its goal completes or becomes infeasible,
     * absent a re-tasking admiral (R4). [posture] is derived once from the division's risk posture.
     */
    data class Fallback(val posture: FallbackPosture) : DivisionGoalState {
        override val label get() = "fallback:${posture.name.lowercase()}"
    }
}

/** The two R4 fallback stances a division settles into when its goal ends (chosen by risk posture). */
enum class FallbackPosture {
    /** Keep fighting locally — hold and engage opportunistically (aggressive / measured risk). */
    ENGAGE_OPPORTUNISTICALLY,

    /** Withdraw and preserve combat strength, keeping a reassignment implicitly pending (cautious risk). */
    PRESERVE,
}

/**
 * One **externally observable** enemy contact — the ONLY enemy state a [DivisionCommander] may read
 * (R7b). Carries a rough [anchor] (visible position) and [shipCount] (visible strength). It
 * deliberately carries NO enemy order/goal/combat-state/posture — that privileged command state is
 * never handed to a division. Built by the sim loop from live enemy squadrons and reduced to these
 * fields before it reaches the commander.
 */
data class EnemyContact(
    val anchor: SceneOffset?,
    val shipCount: Int,
)

/**
 * The team-relative enemy picture passed to a [DivisionCommander] each tick: a flat list of visible
 * [EnemyContact]s. Flat (not grouped by division/side) precisely so the commander cannot infer enemy
 * command structure from it.
 */
data class EnemyObservation(val contacts: List<EnemyContact>) {
    companion object {
        /** No visible enemy — the observation that drives a division's goal to [DivisionGoalState.Complete]. */
        val NONE = EnemyObservation(emptyList())
    }
}
