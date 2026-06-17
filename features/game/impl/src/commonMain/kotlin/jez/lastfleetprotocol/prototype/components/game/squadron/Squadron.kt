package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.angleTowards
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle

/**
 * The lifecycle a [Squadron] sits in. Distinct from the [SquadronOrder] *verb* that
 * produces it: a verb is issued; a state is what the squadron *is* until completion or
 * the next order. Modelled as one sealed type, consumed via exhaustive `when` (Pattern A;
 * mirrors [ShipLifecycle]).
 *
 * | State | Fire-control | Cluster move | R6 target-relative move |
 * |---|---|---|---|
 * | Idle / Held | yes | station-keep | no |
 * | Repositioning | yes | move to anchor | no |
 * | Committed | yes | follow target | **yes** |
 * | Eliminated | none | none | none |
 *
 * [Idle] and [Held] are behaviourally identical (hold-and-fire) but **distinct states**
 * so the radar layer can render idle≠hold (R17). [Committed] is the only state carrying
 * the commit flag (it *is* the commit flag, made explicit as a state).
 */
sealed interface SquadronState {
    /** No order / order just completed — hold-and-fire, awaiting direction (drives R17 prompt). */
    data object Idle : SquadronState

    /** Player explicitly ordered hold — hold-and-fire. */
    data object Held : SquadronState

    /** Executing a movement verb (Advance/Reposition/Withdraw); cluster moves to its anchor target. */
    data object Repositioning : SquadronState

    /** Explicitly committed (Engage); R6 target-relative movement is released. */
    data object Committed : SquadronState

    /** No Active or LiftFailed members remain. Removed from the selectable/command set. */
    data object Eliminated : SquadronState
}

/**
 * The minimum a [Squadron] reads off a member to derive anchor/heading/survivor-count.
 * [Ship] satisfies this (lifecycle + `body.position`) — wired in a later unit; the
 * dependency stays one-directional (Squadron reads member; member does not know Squadron).
 *
 * A narrow interface (rather than a hard `List<Ship>` dependency) keeps the state-machine
 * unit-testable without constructing heavy `Ship` instances (ShipSpec + hulls + physics);
 * this is exactly the abstraction the Unit 1 tests need, not a speculative one.
 */
interface SquadronMember {
    /** Stable member id — used by focus-fire designation and membership keying. */
    val id: String

    /** Live lifecycle. Only [ShipLifecycle.Active] members count toward anchor/heading. */
    val lifecycle: ShipLifecycle

    /** Live scene position. */
    val position: SceneOffset
}

/** Adapt a live [Ship] (plus its stable id) as a [SquadronMember]. */
fun Ship.asSquadronMember(id: String): SquadronMember = object : SquadronMember {
    override val id: String = id
    override val lifecycle: ShipLifecycle get() = this@asSquadronMember.lifecycle
    override val position: SceneOffset get() = this@asSquadronMember.body.position
}

/**
 * Canonical, selection-independent snapshot of a squadron's command state for rendering
 * (R17): derivable from the runtime [Squadron] at any time *without* selection.
 *
 * @property state the current [SquadronState].
 * @property verb the current [SquadronOrder] verb driving that state.
 * @property posture the standing/active engagement posture.
 * @property focusTarget the focus-fire designation, or [FocusFire.None].
 * @property survivingMemberCount Active + LiftFailed members (0 ⇒ eliminated).
 */
data class SquadronStateRecord(
    val squadronId: String,
    val state: SquadronState,
    val verb: SquadronOrder,
    val posture: EngagementPosture,
    val focusTarget: FocusFire,
    val survivingMemberCount: Int,
)

/**
 * Runtime squadron — the unit of command (R1). Owns references to its member ships
 * (via [SquadronMember]), derives a cluster anchor + heading from **Active members only**
 * (LiftFailed/Destroyed excluded so a dying ship never skews the cluster), and runs the
 * order → state machine encoding the per-verb completion + carry-over tables.
 *
 * Pure runtime simulation state. Deterministic and allocation-conscious; no `Math.random`
 * / wall-clock reads.
 *
 * @param squadronId stable scoped id (membership keyed by id, never list index/name).
 * @param role role/class label (cluster is class-coherent, R2); carried for the command bar.
 * @param members the member ships; live state is read each call, never cached.
 */
class Squadron(
    val squadronId: String,
    val role: String,
    val members: List<SquadronMember>,
    initialPosture: EngagementPosture = EngagementPosture.Default,
) {

    var order: SquadronOrder = SquadronOrder.Idle
        private set

    var state: SquadronState = if (isEliminated()) SquadronState.Eliminated else SquadronState.Idle
        private set

    var posture: EngagementPosture = initialPosture
        private set

    var focusFire: FocusFire = FocusFire.None
        private set

    /**
     * Resolved fall-back point for a [SquadronOrder.Withdraw], captured at issue time
     * (anchor-at-issue + direction). Withdraw's destination must be a *fixed* point, not
     * recomputed against the moving anchor each tick — otherwise the cluster chases its
     * own retreat and never arrives. Null whenever the current order is not Withdraw.
     */
    private var withdrawTarget: SceneOffset? = null

    /**
     * Whether the squadron has explicitly committed (R12). True iff [state] is
     * [SquadronState.Committed]. Exposed as a flag for the commit seam consumers.
     */
    val isCommitted: Boolean get() = state == SquadronState.Committed

    // ---- Membership-derived geometry (Active members only) -------------------

    /**
     * Active-or-LiftFailed count. 0 ⇒ eliminated. Single-pass int loop — no intermediate list
     * (PERF-01; called multiple times per tick).
     */
    fun survivingMemberCount(): Int {
        var count = 0
        for (i in members.indices) {
            val lc = members[i].lifecycle
            if (lc is ShipLifecycle.Active || lc is ShipLifecycle.LiftFailed) count++
        }
        return count
    }

    /**
     * True when no Active *or* LiftFailed members remain. Short-circuits on the first surviving
     * member (PERF-01) — no list allocation.
     */
    fun isEliminated(): Boolean {
        for (i in members.indices) {
            val lc = members[i].lifecycle
            if (lc is ShipLifecycle.Active || lc is ShipLifecycle.LiftFailed) return false
        }
        return true
    }

    /**
     * Cluster anchor = centroid of **Active** members' positions, or `null` when there are
     * no Active members (e.g. all remaining members are LiftFailed, or eliminated). Callers
     * gate movement on a non-null anchor. Single index loop with an `is Active` guard — no
     * intermediate list (PERF-01).
     */
    fun anchor(): SceneOffset? {
        var sumX = 0f
        var sumY = 0f
        var n = 0
        for (i in members.indices) {
            val m = members[i]
            if (m.lifecycle !is ShipLifecycle.Active) continue
            sumX += m.position.x.raw
            sumY += m.position.y.raw
            n++
        }
        if (n == 0) return null
        return SceneOffset((sumX / n).sceneUnit, (sumY / n).sceneUnit)
    }

    /**
     * Cluster heading — the angle from the anchor toward the current movement target, or
     * `null` when there is no anchor or the verb implies no travel direction (Idle/Held/
     * Engage). Repositioning verbs derive it from their target; Withdraw from its direction.
     */
    fun heading(): AngleRadians? {
        val a = anchor() ?: return null
        val target: SceneOffset = when (val o = order) {
            is SquadronOrder.Advance.ToPoint -> o.point
            is SquadronOrder.Advance.ToEnemy -> o.point
            is SquadronOrder.Reposition -> o.point
            is SquadronOrder.Withdraw -> withdrawTarget ?: return null
            SquadronOrder.Idle, SquadronOrder.Hold, SquadronOrder.Engage -> return null
        }
        if (target.x.raw == a.x.raw && target.y.raw == a.y.raw) return null
        return a.angleTowards(target)
    }

    /** The scene point a movement verb is steering the anchor toward, or `null` if not moving. */
    fun movementTarget(): SceneOffset? = when (val o = order) {
        is SquadronOrder.Advance.ToPoint -> o.point
        is SquadronOrder.Advance.ToEnemy -> o.point
        is SquadronOrder.Reposition -> o.point
        is SquadronOrder.Withdraw -> withdrawTarget
        SquadronOrder.Idle, SquadronOrder.Hold, SquadronOrder.Engage -> null
    }

    // ---- Command (order issuance) --------------------------------------------

    /**
     * Issue [newOrder]. Applies the carry-over table (R13):
     * - new movement verb / same-verb-new-point: posture + focus persist; commit persists.
     * - [SquadronOrder.Withdraw]: posture + focus persist; commit **cleared**.
     * - [SquadronOrder.Engage]: sets commit; posture + focus persist.
     * - [SquadronOrder.Hold]: clears commit; posture + focus persist.
     *
     * Issuing to an **eliminated** squadron is a no-op (does not resurrect, does not throw).
     */
    fun issue(newOrder: SquadronOrder) {
        if (isEliminated()) {
            // Defensive: keep the eliminated state stable.
            state = SquadronState.Eliminated
            return
        }
        order = newOrder
        // Resolve Withdraw's fixed fall-back point once, at issue time (anchor-at-issue +
        // direction). Any other verb clears the snapshot.
        withdrawTarget = if (newOrder is SquadronOrder.Withdraw) {
            anchor()?.let { it + newOrder.direction }
        } else {
            null
        }
        state = when (newOrder) {
            SquadronOrder.Idle -> SquadronState.Idle
            SquadronOrder.Hold -> SquadronState.Held
            is SquadronOrder.Advance,
            is SquadronOrder.Reposition,
            is SquadronOrder.Withdraw -> SquadronState.Repositioning
            SquadronOrder.Engage -> SquadronState.Committed
        }
        // Carry-over: posture and focus-fire are NOT touched here — they persist across
        // orders and change only via setPosture / designateFocusFire. (Withdraw clearing
        // "commit" is expressed purely through the state transition above: Repositioning
        // is not committed.)
    }

    /** Posture toggle (R6): changes posture only; verb/state/focus untouched. No-op if eliminated. */
    fun setPosture(newPosture: EngagementPosture) {
        if (isEliminated()) return
        posture = newPosture
    }

    /** Focus-fire designate/clear (R7): changes focus only; verb/state/posture untouched. No-op if eliminated. */
    fun designateFocusFire(focus: FocusFire) {
        if (isEliminated()) return
        focusFire = focus
    }

    // ---- Per-tick completion -------------------------------------------------

    /**
     * Advance the state machine one step given the live member geometry. Movement verbs
     * complete when the anchor reaches within [ARRIVAL_RADIUS_M] of their target and
     * transition to [SquadronState.Idle] (hold-and-fire) — they **never** auto-commit.
     * Hold/Engage are terminal (no completion). Eliminates the squadron when no members
     * survive. Idempotent and allocation-light; safe to call every frame.
     *
     * @return the (possibly unchanged) [SquadronState] after this step.
     */
    fun tickCompletion(): SquadronState {
        if (isEliminated()) {
            state = SquadronState.Eliminated
            return state
        }
        when (state) {
            SquadronState.Repositioning -> {
                val anchor = anchor()
                val target = movementTarget()
                if (anchor == null || target == null) {
                    // No Active anchor (e.g. Withdraw issued with all members LiftFailed, so
                    // withdrawTarget could never be resolved) or no movement target: the verb can
                    // never complete by arrival. Fall back to Idle instead of stranding the
                    // squadron in Repositioning forever (A2). A surviving member that lifts back
                    // to Active is then free to receive a fresh order.
                    order = SquadronOrder.Idle
                    state = SquadronState.Idle
                    withdrawTarget = null
                } else if (withinArrival(anchor, target)) {
                    // Movement verb complete → Idle (hold-and-fire). Never auto-commit.
                    order = SquadronOrder.Idle
                    state = SquadronState.Idle
                    withdrawTarget = null
                }
            }
            // Idle / Held / Committed are terminal until re-ordered.
            SquadronState.Idle,
            SquadronState.Held,
            SquadronState.Committed,
            SquadronState.Eliminated -> Unit
        }
        return state
    }

    private fun withinArrival(anchor: SceneOffset, target: SceneOffset): Boolean {
        val dx = target.x.raw - anchor.x.raw
        val dy = target.y.raw - anchor.y.raw
        return dx * dx + dy * dy <= ARRIVAL_RADIUS_M * ARRIVAL_RADIUS_M
    }

    /**
     * The canonical [SquadronStateRecord] for rendering — derivable at any time without
     * selection (R17). Re-derives Eliminated from live membership so a squadron wiped out
     * since the last tick still reads correctly.
     */
    fun stateRecord(): SquadronStateRecord {
        val surviving = survivingMemberCount()
        val derivedState = if (surviving == 0) SquadronState.Eliminated else state
        return SquadronStateRecord(
            squadronId = squadronId,
            state = derivedState,
            verb = order,
            posture = posture,
            focusTarget = focusFire,
            survivingMemberCount = surviving,
        )
    }

    companion object {
        /**
         * Arrival radius (metres) for the anchor-reaches-target completion predicate.
         * **Placeholder — tunable.** Derived from the single hardcoded drift tolerance in a
         * later unit (Unit 4); set comfortably larger than the per-ship navigator arrival
         * (`<50m`) so a *cluster* anchor counts as arrived without every ship being on station.
         */
        const val ARRIVAL_RADIUS_M = 75f
    }
}
