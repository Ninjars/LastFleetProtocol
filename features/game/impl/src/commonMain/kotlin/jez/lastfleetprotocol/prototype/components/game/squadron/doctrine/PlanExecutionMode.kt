package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

/**
 * How a [jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral] executes its
 * plan — the operational definition of the agency gate's two upper rungs (Unit A2b). Orthogonal to
 * `AdmiralKind` (a plan-driven side is selected by an assigned battleplan, not the admiral enum), so
 * the harness `--player-admiral plan-static|plan-active` maps here.
 *
 * `agency = win%(plan-active) − win%(plan-static)` — the two rungs must differ *semantically* (which
 * wing is targeted, when a phase commits), not merely in order count, which is what these two modes
 * are defined to make true.
 */
enum class PlanExecutionMode {
    /**
     * **Faithful execution.** The authored plan runs its fixed phase timeline + authored phase triggers
     * only; it does NOT re-read live geometry to re-target concentration or re-time a commit. The
     * concentration target is latched. "A plan that never deviates" — the agency-delta control.
     */
    STATIC,

    /**
     * **Static + scripted intervention** ([ScriptedInterventionPolicy]): continuously re-target
     * concentration onto the currently-weakest enemy wing (chase the collapse) and advance a phase
     * commit early off a live "opening" read. The operational stand-in for a human's timed intervention.
     */
    ACTIVE,
}
