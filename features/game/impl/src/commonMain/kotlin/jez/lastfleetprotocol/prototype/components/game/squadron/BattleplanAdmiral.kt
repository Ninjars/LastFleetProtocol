package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.PlanPhaseChanged
import jez.lastfleetprotocol.prototype.components.game.squadron.doctrine.DoctrineGeometry
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanExecutionMode
import jez.lastfleetprotocol.prototype.components.game.squadron.doctrine.PlanPhaseMachine
import jez.lastfleetprotocol.prototype.components.game.squadron.doctrine.ScriptedInterventionPolicy
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.EngagementPolicy
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.EngagementStance
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.MovementDirective
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.RoleProfile

/**
 * A **battleplan executor** as an [Admiral] (Phase 4 — doctrine layer, Unit A2). The L3/L2 half of the
 * command stack: on a throttled decision cadence it reads fleet geometry + a plan-phase state machine
 * and compiles the authored [Battleplan] into the shipped Phase-2 squadron order surface
 * (`Squadron.issue` / `setPosture` / `designateFocusFire` / `setFlankOverride`). It never touches the
 * Phase-2 mechanics themselves (P1) — same seam [ScriptedAdmiral] / [RandomAdmiral] use.
 *
 * [PlanExecutionMode.STATIC] executes plans **faithfully** (the agency control): authored phase
 * triggers advance the plan and the concentration target is **latched** (chosen once, re-selected only
 * when eliminated). [PlanExecutionMode.ACTIVE] layers the [ScriptedInterventionPolicy] on top —
 * re-targeting the currently-weakest wing every beat and committing a phase early off a live read — so
 * `agency = win%(plan-active) − win%(plan-static)` measures intervention, not order count (A2b).
 *
 * Deterministic (no randomness — same battle, same orders; the reserved doctrine RNG stream is
 * `BattleSeeds.Consumer.DOCTRINE`, currently undrawn). All geometry is closed-form in the pure
 * [DoctrineGeometry] / [PlanPhaseMachine] objects; this class is thin field-I/O, so it is drivable by
 * plain test [Squadron]s with no Kubriko.
 *
 * @param plan the authored plan this admiral executes.
 * @param teamId owning side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`), stamped onto emitted [PlanPhaseChanged].
 * @param mode faithful [PlanExecutionMode.STATIC] (default) or intervening [PlanExecutionMode.ACTIVE].
 * @param cadenceMs decision cadence (ms). Doctrine decides slowly (10–30 s) and compiles to Phase-2
 *   orders; the 16 ms squadron/ship tick is never touched. **Tunable — v0 placeholder** (A6 sweep).
 */
class BattleplanAdmiral(
    private val plan: Battleplan,
    private val teamId: String,
    private val mode: PlanExecutionMode = PlanExecutionMode.STATIC,
    private val cadenceMs: Int = DEFAULT_CADENCE_MS,
) : Admiral {

    /** Sim-time toward the next decision beat. Pre-armed so the first tick decides (as [ScriptedAdmiral]). */
    private var msSinceDecision: Float = cadenceMs.toFloat()

    /** Current plan-phase machine state. */
    private var phaseState: PlanPhaseMachine.PhaseState = PlanPhaseMachine.PhaseState()

    /** Opposing squadrons' starting survivor counts, snapshotted on the first beat (wing-collapse read). */
    private var enemyStartCounts: Map<String, Int>? = null

    /**
     * The squadron id concentration is focused on. Latched (faithful semantics): set on the first beat a
     * concentrating role is committed and re-selected only when the current target is eliminated. While
     * intervening (ACTIVE or human-toggled) [chooseConcentrationTarget] re-picks the weakest wing every beat.
     */
    private var concentrationTargetId: String? = null

    /**
     * Human-commanded intervention latch (Unit B4). When `true`, a STATIC player plan executes the same
     * [ScriptedInterventionPolicy] the ACTIVE gate rung uses (re-target + mass-concentrate the hammer on
     * the weakest wing, commit early) — so a person can invoke, on demand, the lever B3 validated. Off by
     * default; a plan authored ACTIVE always intervenes regardless. Toggled via [setManualIntervening].
     */
    private var manualIntervening: Boolean = false

    /** Whether this admiral is currently intervening (authored ACTIVE, or human-toggled on a STATIC plan). */
    val isIntervening: Boolean get() = mode == PlanExecutionMode.ACTIVE || manualIntervening

    /** Turn the human intervention latch on/off (B4 "Concentrate" verb). No-op on an ACTIVE-authored plan. */
    fun setManualIntervening(on: Boolean) {
        manualIntervening = on
    }

    /** Whether this plan fields a concentrating (enveloping) division — gates the "Concentrate" verb UI. */
    val hasConcentratingRole: Boolean
        get() = plan.divisions.any { it.role.profile.movement.concentratesFire }

    override fun command(ownSquadrons: List<Squadron>, opposingSquadrons: List<Squadron>, deltaMs: Int) {
        msSinceDecision += deltaMs
        if (msSinceDecision < cadenceMs) return
        val beatMs = msSinceDecision.toInt()
        msSinceDecision = 0f

        if (enemyStartCounts == null) {
            enemyStartCounts = opposingSquadrons.associate { it.squadronId to it.survivingMemberCount() }
        }

        // --- Advance the phase machine off the authored triggers. -------------------------------
        val planSquadronIds = plan.divisions.flatMapTo(HashSet()) { it.squadronIds }
        val anyOwnEngaged = ownSquadrons.any { it.squadronId in planSquadronIds && it.isEngaged }
        val signals = PlanPhaseMachine.Signals(
            anyOwnEngaged = anyOwnEngaged,
            minEnemyWingFraction = minEnemyWingFraction(opposingSquadrons),
        )
        // Intervention (authored ACTIVE or human-toggled) re-times: commit early off a live "opening"
        // read, ahead of the trigger.
        val intervening = isIntervening
        val forceAdvance = intervening && ScriptedInterventionPolicy.shouldForceAdvance(signals)
        val previous = phaseState
        phaseState = PlanPhaseMachine.advance(plan.phases, previous, beatMs, signals, forceAdvance = forceAdvance)
        if (phaseState.index != previous.index) {
            BattleEvents.emit(
                PlanPhaseChanged(
                    teamId = teamId,
                    planId = plan.id,
                    fromPhaseId = PlanPhaseMachine.phaseId(plan.phases, previous.index).orEmpty(),
                    toPhaseId = PlanPhaseMachine.phaseId(plan.phases, phaseState.index).orEmpty(),
                ),
            )
        }
        val committed = PlanPhaseMachine.committedRoles(plan.phases, phaseState.index)

        // --- Resolve the concentration target (the wing to focus fire on). ---------------------
        concentrationTargetId = chooseConcentrationTarget(opposingSquadrons, committed, intervening)

        // Intervention-only mass lever: the weakest enemy wing's *side*, so the enveloping (hammer)
        // division physically concentrates there (defeat-in-detail) instead of flanking on its own lane.
        // Null when faithful (never re-derives a flank side) or when the geometry is degenerate → Auto.
        val concentrationFlankSide = if (intervening) {
            ScriptedInterventionPolicy.concentrationFlankSide(ownSquadrons, opposingSquadrons)
        } else {
            null
        }

        // --- Compile each division's role into Phase-2 orders. ---------------------------------
        val ownById = ownSquadrons.associateBy { it.squadronId }
        for (division in plan.divisions) {
            val isCommitted = division.role in committed
            for (squadronId in division.squadronIds) {
                val squadron = ownById[squadronId] ?: continue
                if (squadron.isEliminated()) continue
                applyRole(squadron, division.role, isCommitted, concentrationFlankSide)
            }
        }
    }

    /**
     * Pick the squadron concentration focuses on. Faithful execution latches the weakest wing on the
     * first committed concentrating beat and holds it (re-selecting only when the latched target is
     * eliminated) — the "plan can't see the wing shift" control. While [intervening] (ACTIVE or
     * human-toggled) it delegates to [ScriptedInterventionPolicy.reTarget], re-picking the weakest wing.
     */
    private fun chooseConcentrationTarget(
        opposing: List<Squadron>,
        committedRoles: Set<DivisionRole>,
        intervening: Boolean,
    ): String? {
        val concentrationActive = committedRoles.any { it.profile.movement.concentratesFire }
        if (!concentrationActive) return concentrationTargetId
        return if (intervening) {
            ScriptedInterventionPolicy.reTarget(opposing)
        } else {
            val latchedAlive = concentrationTargetId?.let { id -> opposing.any { it.squadronId == id && !it.isEliminated() } } ?: false
            if (latchedAlive) concentrationTargetId else DoctrineGeometry.weakestOpposing(opposing)?.squadronId
        }
    }

    private fun applyRole(
        squadron: Squadron,
        role: DivisionRole,
        committed: Boolean,
        concentrationFlankSide: OrbitDirection?,
    ) {
        if (!committed) {
            // Staged: hold Ready (ready to engage on contact) and drop any concentration focus/mass.
            squadron.designateFocusFire(FocusFire.None)
            squadron.setFlankOverride(null)
            reissueIfChanged(squadron, StandingOrder.Ready)
            return
        }
        val profile = role.profile
        squadron.setPosture(profile.toEngagementPosture())
        // Concentration has two levers: FOCUS-FIRE (which wing to shoot) for any concentrating role, and
        // — ACTIVE only — MASS (which wing to physically flank onto) for the enveloping hammer.
        val focusTarget = concentrationTargetId
        if (profile.movement.concentratesFire && focusTarget != null) {
            squadron.designateFocusFire(FocusFire.Squadron(focusTarget))
        } else {
            squadron.designateFocusFire(FocusFire.None)
        }
        // ACTIVE mass concentration: send the enveloping (hammer) division onto the weakest enemy wing's
        // side (defeat-in-detail) via a flank override. STATIC leaves [concentrationFlankSide] null, so
        // the hammer stays **lane-aware** (the tick's own `sideFor`) — faithful execution never crosses
        // the formation to a single designated wing. Non-enveloping roles keep Auto.
        if (profile.movement == MovementDirective.ENVELOP_WEAK_WING) {
            squadron.setFlankOverride(concentrationFlankSide)
        } else {
            squadron.setFlankOverride(null)
        }
        reissueIfChanged(squadron, profile.movement.toStandingOrder())
    }

    /** Issue [order] only when it differs and the squadron isn't engaged — never break an active lock. */
    private fun reissueIfChanged(squadron: Squadron, order: StandingOrder) {
        if (squadron.isEngaged) return
        if (squadron.order == order) return
        squadron.issue(order)
    }

    /** The smallest enemy-wing surviving fraction (0..1) vs its start count; 1 when nothing has thinned. */
    private fun minEnemyWingFraction(opposing: List<Squadron>): Float {
        val starts = enemyStartCounts ?: return 1f
        var min = 1f
        for (squadron in opposing) {
            val start = starts[squadron.squadronId] ?: continue
            if (start <= 0) continue
            val fraction = squadron.survivingMemberCount().toFloat() / start
            if (fraction < min) min = fraction
        }
        return min
    }

    companion object {
        /** Decision cadence (ms) — the low end of the 10–30 s doctrine band. **Tunable** (A6 sweep). */
        const val DEFAULT_CADENCE_MS = 10_000
    }
}

// --- Role library → Phase-2 order vocabulary (the api→impl mapping the executor owns) --------------

/** Map a role's [MovementDirective] to the Phase-2 [StandingOrder] that realises it. */
private fun MovementDirective.toStandingOrder(): StandingOrder = when (this) {
    MovementDirective.ADVANCE_CENTRE -> StandingOrder.Assault
    MovementDirective.ENVELOP_WEAK_WING -> StandingOrder.AttackFlank
    MovementDirective.HOLD_STATION -> StandingOrder.Hold
    // A dispersed screen advances via the flanks (lane-aware) and skirmishes at Far range — actively
    // engaging at max standoff rather than halting at spawn (which, unengaged at range, did nothing).
    MovementDirective.SCREEN_DISPERSE -> StandingOrder.AttackFlank
}

/** Whether a role concentrates focus-fire on the weakest enemy wing (the R11 agency lever). */
private val MovementDirective.concentratesFire: Boolean
    get() = this == MovementDirective.ADVANCE_CENTRE || this == MovementDirective.ENVELOP_WEAK_WING

private fun EngagementPolicy.toRange(): EngagementRange = when (this) {
    EngagementPolicy.EFFECTIVE -> EngagementRange.Effective
    EngagementPolicy.CLOSE -> EngagementRange.Close
    EngagementPolicy.FAR -> EngagementRange.Far
}

private fun EngagementStance.toMovement(): MovementBehaviour = when (this) {
    EngagementStance.ORBIT -> MovementBehaviour.Orbit
    EngagementStance.CHASE -> MovementBehaviour.Chase
}

/** The Phase-2 [EngagementPosture] a role fights under. (Risk posture is a reserved v0 knob.) */
private fun RoleProfile.toEngagementPosture(): EngagementPosture =
    EngagementPosture(movement = posture.toMovement(), range = engagement.toRange())
