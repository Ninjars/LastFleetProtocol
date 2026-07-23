package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

/**
 * How a battleplan is executed by the `BattleplanAdmiral` — the operational definition of the agency
 * gate's two upper rungs (Unit A2b). Orthogonal to [AdmiralKind] (a plan-driven side is selected by an
 * assigned [Battleplan], not the admiral enum).
 *
 * Lives in `game-core:api` (alongside [AdmiralKind] / [DoctrineKind]) because it is a **launch contract**
 * shared by three callers: the headless sweep CLI (`--player-admiral plan-static|plan-active`), the
 * in-game test-scenario launcher (which can only see `api` types), and `startScene`. `impl` maps it onto
 * the executor's behaviour.
 *
 * `agency = win%(plan-active) − win%(plan-static)` — the two modes must differ *semantically* (which
 * wing is targeted, when a phase commits), not merely in order count.
 */
enum class PlanExecutionMode {
    /**
     * **Faithful execution.** The authored plan runs its fixed phase timeline + authored phase triggers
     * only; it does NOT re-read live geometry to re-target concentration or re-time a commit. The
     * concentration target is latched. "A plan that never deviates" — the agency-delta control.
     */
    STATIC,

    /**
     * **Static + scripted intervention:** continuously re-target concentration onto the currently-weakest
     * enemy wing (chase the collapse) and advance a phase commit early off a live "opening" read. The
     * operational stand-in for a human's timed intervention.
     */
    ACTIVE,
}
