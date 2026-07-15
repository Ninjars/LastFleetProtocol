package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PhaseTrigger
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanPhase

/**
 * The pure, deterministic phase state machine a [jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral]
 * walks on its decision cadence (Unit A2). Sealed [PhaseTrigger]s are evaluated exhaustively against a
 * cheap [Signals] snapshot, so the machine has no dependency on Kubriko or live actors and is tested
 * directly (engine-coupled-AI-as-pure-object pattern).
 *
 * State is a plain immutable [PhaseState]; the admiral owns the current value and passes it back in.
 */
internal object PlanPhaseMachine {

    /** Immutable phase-machine state: which authored phase is current, and time elapsed inside it. */
    data class PhaseState(val index: Int = 0, val elapsedMs: Long = 0L)

    /** The board reads a phase trigger evaluates against, sampled by the admiral on each beat. */
    data class Signals(
        /** Any own squadron in this plan has made contact (is engaged) — the [PhaseTrigger.OnContact] read. */
        val anyOwnEngaged: Boolean,
        /** The smallest enemy-wing surviving fraction (0..1) — the [PhaseTrigger.OnEnemyWingCollapsed] read. */
        val minEnemyWingFraction: Float,
    )

    /**
     * Advance the machine by [deltaMs] against [signals]. Returns the next [state]: the same phase with
     * accrued elapsed time, or the next phase (elapsed reset) when the current phase's [PlanPhase.advanceOn]
     * trigger fires and a next phase exists. A terminal phase (`advanceOn == null`) and an empty plan
     * both just accrue elapsed. Never skips more than one phase per beat (one transition per decision).
     *
     * [forceAdvance] is the [PlanExecutionMode.ACTIVE] intervention hook: when `true` the plan commits
     * the next phase regardless of the authored trigger (a live "seize the opening early" read). It
     * never affects a terminal/empty plan.
     */
    fun advance(
        phases: List<PlanPhase>,
        state: PhaseState,
        deltaMs: Int,
        signals: Signals,
        forceAdvance: Boolean = false,
    ): PhaseState {
        val phase = phases.getOrNull(state.index) ?: return state
        val elapsed = state.elapsedMs + deltaMs
        val trigger = phase.advanceOn ?: return state.copy(elapsedMs = elapsed)
        val fires = forceAdvance || when (trigger) {
            is PhaseTrigger.AfterElapsed -> elapsed >= trigger.ms
            PhaseTrigger.OnContact -> signals.anyOwnEngaged
            is PhaseTrigger.OnEnemyWingCollapsed -> signals.minEnemyWingFraction < trigger.fraction
        }
        val hasNext = state.index + 1 < phases.size
        return if (fires && hasNext) PhaseState(index = state.index + 1, elapsedMs = 0L) else state.copy(elapsedMs = elapsed)
    }

    /**
     * The roles committed (released to their full directive) in the phase at [index]. An empty plan (no
     * authored phases) is the "commit everything" default — every role runs immediately.
     */
    fun committedRoles(phases: List<PlanPhase>, index: Int): Set<DivisionRole> =
        phases.getOrNull(index)?.committedRoles?.toSet() ?: DivisionRole.entries.toSet()

    /** The authored phase id at [index], or `null` for an empty plan. Used to label [PhaseState] transitions. */
    fun phaseId(phases: List<PlanPhase>, index: Int): String? = phases.getOrNull(index)?.id
}
