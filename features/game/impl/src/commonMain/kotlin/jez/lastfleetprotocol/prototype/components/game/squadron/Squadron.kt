package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.angleTowards
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.EngagementChanged
import jez.lastfleetprotocol.prototype.components.game.combat.OrderIssued
import jez.lastfleetprotocol.prototype.components.game.combat.UnderFireChanged
import kotlin.math.sqrt

/**
 * The minimum a [Squadron] reads off a member to derive anchor/heading/survivor-count.
 * [Ship] satisfies this (lifecycle + `body.position`) — the dependency stays one-directional
 * (Squadron reads member; member does not know Squadron).
 *
 * A narrow interface (rather than a hard `List<Ship>` dependency) keeps the state model
 * unit-testable without constructing heavy `Ship` instances (ShipSpec + hulls + physics).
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
 * The squadron's "state" is now the `(order, combatState)` pair; [eliminated] is surfaced
 * separately (Eliminated is a derived predicate, not a state value).
 *
 * @property order the persistent player-set [StandingOrder].
 * @property combatState the reactive [CombatState] (Unengaged / Engaged(lockedTarget, direction)).
 * @property posture the standing/active engagement posture for display. When the squadron has no
 *   explicit posture (U5 — members fight on their authored defaults) this reports
 *   [EngagementPosture.Default], the historical display value, so the command bar stays unchanged
 *   until the player sets an explicit posture.
 * @property survivingMemberCount Active + Withdrawing members (0 ⇒ eliminated).
 * @property eliminated whether no Active *or* Withdrawing members remain.
 */
data class SquadronStateRecord(
    val squadronId: String,
    val order: StandingOrder,
    val combatState: CombatState,
    val posture: EngagementPosture,
    val survivingMemberCount: Int,
    val eliminated: Boolean,
    /** Player flank-side override, or `null` for Auto (side-of-axis). Drives the command-bar toggle. */
    val flankOverride: OrbitDirection? = null,
)

/**
 * Runtime squadron — the unit of command (R1). Owns references to its member ships
 * (via [SquadronMember]), derives a cluster anchor + heading from **Active members only**
 * (Withdrawing/Destroyed excluded so a dying ship never skews the cluster), and carries the
 * `(order, combatState)` command pair.
 *
 * Pure runtime simulation state. Deterministic and allocation-conscious; no `Math.random`
 * / wall-clock reads.
 *
 * @param squadronId stable scoped id (membership keyed by id, never list index/name).
 * @param role role/class label (cluster is class-coherent, R2); carried for the command bar.
 * @param members the member ships; live state is read each call, never cached.
 * @param teamId owning admiral side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`), stamped onto the
 *   [OrderIssued] / [EngagementChanged] events this squadron emits. Defaults blank for the pure
 *   unit fixtures that construct a squadron without a side (they never inspect the emitted team).
 * @param deviationEnvelope the formation **deviation envelope** radius (scene units) shared by this
 *   squadron's slots (Unit 8 output; slots of one squadron are class-coherent, so they carry the
 *   same envelope — the first non-null is taken at grouping). The bound within which an engaged
 *   member's combat manoeuvre may deviate from its formation slot before it is re-anchored (Unit 9,
 *   R9). `null` ⇒ no authored envelope (every legacy preset); consumers substitute
 *   [SquadronController.NEUTRAL_DEVIATION_ENVELOPE_M] so the *same* clamp runs (no legacy fork).
 */
class Squadron(
    val squadronId: String,
    val role: String,
    val members: List<SquadronMember>,
    val teamId: String = "",
    initialPosture: EngagementPosture? = null,
    initialOrder: StandingOrder = StandingOrder.Ready,
    val deviationEnvelope: Float? = null,
) {

    /** The persistent, player-set standing order. Default [StandingOrder.Ready]. */
    var order: StandingOrder = initialOrder
        private set

    /** The reactive combat state (lock-on). Default [CombatState.Unengaged]. */
    var combatState: CombatState = CombatState.Unengaged
        private set

    /**
     * The reactive **under-fire** signal (is this squadron currently taking rounds, and from where).
     * Default [UnderFire.None]; driven each tick by [updateUnderFire] from rounds arriving at member
     * ships, decayed over [UNDER_FIRE_WINDOW_MS]. Read by the squadron reflex (a Ready squadron under
     * fire closes to contact instead of halting) and by the admiral layer (re-task a wing coming
     * under fire). Independent of [combatState]: a squadron can be under fire from beyond its own
     * weapon range while still [CombatState.Unengaged] — exactly the case the reflex exists for.
     */
    var underFire: UnderFire = UnderFire.None
        private set

    /**
     * The squadron's **explicit** standing engagement posture, or `null` when unspecified
     * (Spinal-Weapons U5, R5). `null` means "no admiral posture in force" → each member ship fights
     * with its own [jez.lastfleetprotocol.prototype.components.game.actors.Ship.defaultCombatPosture]
     * (authored ammunition doctrine). An explicit posture (player toggle / admiral order) wins for the
     * whole squadron while it stands. Freshly-spawned squadrons start unspecified.
     */
    var posture: EngagementPosture? = initialPosture
        private set

    /**
     * Focus-fire designation. Retained for the (deferred) manual focus-fire UI; the engagement
     * lock itself is carried by [combatState], not this field, so it stays [FocusFire.None] in the
     * fleet-relative model. Kept so the target-filter resolution seam compiles unchanged.
     */
    var focusFire: FocusFire = FocusFire.None
        private set

    /** True iff the squadron is currently locked onto an enemy squadron. */
    val isEngaged: Boolean get() = combatState is CombatState.Engaged

    /**
     * Attack-Flank phase latch: false while still swinging out to the flank point, set once the
     * squadron has reached it. After that the squadron advances to contact instead of holding the
     * flank stand-off (avoids stalling). Latched (not re-evaluated each tick) so advancing in toward
     * the enemy doesn't snap the target back to the flank point — no oscillation. Reset by [issue]
     * (a new order restarts the flank).
     */
    var flankReached: Boolean = false
        private set

    /**
     * Player override for which flank this squadron attacks / which way it orbits. `null` = **Auto**
     * (use the side-of-axis the squadron is currently on — the default); otherwise the explicit side.
     * Persists until changed (a standing preference), letting the player send a centrally-located
     * squadron to a *chosen* flank so cruiser + frigates don't split to opposite sides. The resolved
     * side (override ?: auto) feeds both the flank target and the engaged orbit direction.
     */
    var flankOverride: OrbitDirection? = null
        private set

    /** Set/clear the flank-side override (see [flankOverride]). `null` restores Auto. No-op if eliminated. */
    fun setFlankOverride(side: OrbitDirection?) {
        if (!isEliminated()) flankOverride = side
    }

    /**
     * U5 (R17): the **stabilised observed facing of the current engagement target**, the anchor the
     * squadron tick fans its members' attack bearings around ([AttackGeometry]). Latched across frames
     * with hysteresis so the fan doesn't thrash on target-hull jitter; `NaN` ([AttackGeometry.NO_FACING])
     * means "not currently distributing" and is reset on [disengage]. Owned by the runtime tick, not the
     * pure state model — a mutable scratch field like [flankOverride].
     */
    var attackFacing: Float = Float.NaN

    /**
     * Tactical **screen station** (Unit 10, R3/R6) — an explicit interpose destination set by this
     * squadron's [DivisionCommander] when it re-tasks the squadron to screen a recognised flanking
     * threat. `null` (the default) means "no screen tasking": the squadron follows its ordinary
     * fleet-relative order target. While non-null it is the point the squadron movement tick steers
     * the cluster toward *instead of* the order's computed target — the one thing the fleet-relative
     * order surface (a [StandingOrder] with a geometry-derived target) cannot express, hence a new
     * field rather than a reused verb.
     *
     * Crucially it does **not** change [order]: screening is a tactic *within the division's current
     * goal* (R6), so the standing order and its auto-engage behaviour persist — the squadron still
     * locks onto whatever reaches its guns, it just holds the interpose line rather than pressing the
     * front. A scratch runtime override like [flankOverride] / [attackFacing], not part of the
     * persistent `(order, combatState)` pair. Consumed by the squadron movement tick at Gate 2
     * integration (Unit 14); emits no event, so setting/clearing it never perturbs the recorded stream.
     */
    var screenStation: SceneOffset? = null
        private set

    /** Re-task this squadron to hold the interpose [station] (see [screenStation]). No-op if eliminated. */
    fun assignScreenStation(station: SceneOffset) {
        if (!isEliminated()) screenStation = station
    }

    /** Clear any screen tasking — the squadron re-forms onto its ordinary order target. No-op if eliminated. */
    fun clearScreenStation() {
        if (!isEliminated()) screenStation = null
    }

    // ---- Membership-derived geometry (Active members only) -------------------

    /**
     * Active-or-Withdrawing count. 0 ⇒ eliminated. Single-pass int loop — no intermediate list
     * (PERF-01; called multiple times per tick).
     */
    fun survivingMemberCount(): Int {
        var count = 0
        for (i in members.indices) {
            val lc = members[i].lifecycle
            if (lc is ShipLifecycle.Active || lc is ShipLifecycle.Withdrawing) count++
        }
        return count
    }

    /**
     * True when no Active *or* Withdrawing members remain. Short-circuits on the first surviving
     * member (PERF-01) — no list allocation.
     */
    fun isEliminated(): Boolean {
        for (i in members.indices) {
            val lc = members[i].lifecycle
            if (lc is ShipLifecycle.Active || lc is ShipLifecycle.Withdrawing) return false
        }
        return true
    }

    /**
     * Cluster anchor = centroid of **Active** members' positions, or `null` when there are
     * no Active members. Callers gate movement on a non-null anchor. Single index loop with an
     * `is Active` guard — no intermediate list (PERF-01).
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
     * Cluster heading toward [target] (the order's computed movement target), or `null` when
     * there is no anchor / no target / the target coincides with the anchor. The fleet-relative
     * movement target is supplied by the squadron tick from per-frame geometry, so heading is a
     * pure function of (anchor, target) rather than a stored order point.
     */
    fun headingToward(target: SceneOffset?): AngleRadians? {
        val a = anchor() ?: return null
        if (target == null) return null
        if (target.x.raw == a.x.raw && target.y.raw == a.y.raw) return null
        return a.angleTowards(target)
    }

    // ---- Command (order issuance) --------------------------------------------

    /**
     * Issue [newOrder]. A new order **always clears any engagement lock** → [CombatState.Unengaged]
     * (the "new order breaks the lock" rule); posture and focus-fire persist. Issuing to an
     * **eliminated** squadron is a no-op (does not resurrect, does not throw).
     */
    fun issue(newOrder: StandingOrder) {
        if (isEliminated()) return
        val previousOrder = order
        val previousState = combatState
        order = newOrder
        combatState = CombatState.Unengaged
        flankReached = false
        BattleEvents.emit(OrderIssued(teamId, squadronId, order, previousOrder, anchor()))
        // A new order breaks any lock — surface that as an explicit engagement change too.
        if (previousState != combatState) {
            BattleEvents.emit(EngagementChanged(teamId, squadronId, combatState, previousState, anchor()))
        }
    }

    /** Mark that an Attack-Flank squadron has reached its flank point (latches advance-to-contact). */
    fun markFlankReached() {
        if (!isEliminated()) flankReached = true
    }

    /**
     * Lock onto enemy squadron [targetSquadronId] with the latched [orbitDirection] → [CombatState.Engaged].
     * Only legal for auto-engaging orders (the caller — the squadron tick — enforces contact gating);
     * a no-op if eliminated or the order is Hold/Withdraw (defensive). Idempotent re-locks onto the
     * same target replace the state (keeping the latched direction the caller passed).
     */
    fun engage(targetSquadronId: String, orbitDirection: OrbitDirection) {
        if (isEliminated()) return
        if (!order.autoEngages) return
        val previousState = combatState
        val next = CombatState.Engaged(targetSquadronId, orbitDirection)
        if (next == previousState) return // idempotent re-lock — no state change, no event
        combatState = next
        BattleEvents.emit(EngagementChanged(teamId, squadronId, combatState, previousState, anchor()))
    }

    /**
     * Drop the engagement lock → [CombatState.Unengaged], **keeping the standing order** (so it
     * resumes). Used when the locked target squadron is destroyed. No-op if already unengaged.
     */
    fun disengage() {
        attackFacing = Float.NaN // U5: drop the attack-geometry facing latch when the lock ends.
        val previousState = combatState
        if (previousState is CombatState.Unengaged) return // already unengaged — no-op, no event
        combatState = CombatState.Unengaged
        BattleEvents.emit(EngagementChanged(teamId, squadronId, combatState, previousState, anchor()))
    }

    /**
     * Aggregated incoming fire for one squadron tick — the sum across the squadron's members of the
     * per-ship [jez.lastfleetprotocol.prototype.components.game.actors.IncomingFireSample]s drained
     * this frame. Plain input to [updateUnderFire]; `null` (no member took a round) is passed as no
     * fire this frame.
     */
    class IncomingFire(
        val hitCount: Int,
        val bearingSumX: Float,
        val bearingSumY: Float,
        val shooterTeamId: String,
    )

    /**
     * Advance the under-fire signal one tick (fleet-relative command model). [incoming] is this
     * frame's aggregated member fire, or `null` for a frame with no rounds arriving; [deltaMs] ages
     * the decay window. A frame with fire refreshes to [UnderFire.Taking] (window reset, mean threat
     * bearing recomputed from the accumulated per-round bearings); a frame without ages the existing
     * state and decays it to [UnderFire.None] once past [UNDER_FIRE_WINDOW_MS]. Emits a single
     * [UnderFireChanged] on the taking↔not-taking flip (never per-frame while sustained), the tactical
     * seam an admiral latches onto. Deterministic: integer/float maths only, member-order stable.
     */
    internal fun updateUnderFire(deltaMs: Int, incoming: IncomingFire?) {
        val wasTaking = underFire is UnderFire.Taking
        underFire = if (incoming != null && incoming.hitCount > 0) {
            val len = sqrt(incoming.bearingSumX * incoming.bearingSumX + incoming.bearingSumY * incoming.bearingSumY)
            val dirX = if (len > 1e-3f) incoming.bearingSumX / len else 0f
            val dirY = if (len > 1e-3f) incoming.bearingSumY / len else 0f
            UnderFire.Taking(
                msSinceLastHit = 0,
                threatDirX = dirX,
                threatDirY = dirY,
                shooterTeamId = incoming.shooterTeamId,
            )
        } else when (val current = underFire) {
            is UnderFire.None -> UnderFire.None
            is UnderFire.Taking -> {
                val aged = current.msSinceLastHit + deltaMs
                if (aged >= UNDER_FIRE_WINDOW_MS) UnderFire.None else current.copy(msSinceLastHit = aged)
            }
        }
        val nowTaking = underFire is UnderFire.Taking
        if (wasTaking != nowTaking) {
            BattleEvents.emit(UnderFireChanged(teamId, squadronId, nowTaking, anchor()))
        }
    }

    /**
     * Posture set/clear (R6; nullable since Spinal-Weapons U5). A non-null value is an explicit
     * standing posture for the whole squadron; `null` clears back to unspecified (members fall back to
     * their authored defaults). Changes posture only; order/combat-state/focus untouched. No-op if
     * eliminated.
     */
    fun setPosture(newPosture: EngagementPosture?) {
        if (isEliminated()) return
        posture = newPosture
    }

    /** Focus-fire designate/clear (R7): changes focus only. No-op if eliminated. (Deferred UI.) */
    fun designateFocusFire(focus: FocusFire) {
        if (isEliminated()) return
        focusFire = focus
    }

    /**
     * The canonical [SquadronStateRecord] for rendering — derivable at any time without
     * selection (R17). Re-derives eliminated from live membership so a squadron wiped out
     * since the last tick still reads correctly.
     */
    fun stateRecord(): SquadronStateRecord {
        val surviving = survivingMemberCount()
        return SquadronStateRecord(
            squadronId = squadronId,
            order = order,
            combatState = combatState,
            // Unspecified posture displays as the historical Default (see [SquadronStateRecord.posture]).
            posture = posture ?: EngagementPosture.Default,
            survivingMemberCount = surviving,
            eliminated = surviving == 0,
            flankOverride = flankOverride,
        )
    }

    companion object {
        /**
         * Arrival radius (metres) for the anchor-reaches-target completion predicate. Retained as a
         * tuning constant for movement consumers. **Placeholder — tunable.**
         */
        const val ARRIVAL_RADIUS_M = 75f
    }
}
