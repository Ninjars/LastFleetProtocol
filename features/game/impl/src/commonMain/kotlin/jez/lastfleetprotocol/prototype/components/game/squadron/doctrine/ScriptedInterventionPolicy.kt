package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron

/**
 * The scripted-intervention policy that defines [PlanExecutionMode.ACTIVE] (Unit A2b) — the gate's
 * numerator. A pure, deterministic `internal object` (tested directly) of the *live reads* a human
 * commander would act on, which faithful [PlanExecutionMode.STATIC] execution deliberately ignores:
 *
 *  - **re-target** concentration onto the *currently*-weakest enemy wing every decision beat, so the
 *    hammer chases a collapsing wing instead of holding a wing chosen once (R11 concentration lever);
 *  - **re-time** a phase commit: seize an opening *early* when a wing has already thinned past
 *    [EXPLOIT_FRACTION], even if the authored phase trigger (e.g. OnContact) hasn't fired yet.
 *
 * The `plan-active − plan-static` delta is therefore a semantic difference (different targeting/timing
 * decisions), not an order-count artefact — the measurement-fairness requirement the agency gate rests on.
 */
internal object ScriptedInterventionPolicy {

    /**
     * Re-target: the currently-weakest opposing squadron id (re-evaluated every beat), or `null` when
     * the enemy has no live wing. Contrast STATIC, which latches its first pick and holds it.
     */
    fun reTarget(opposing: List<Squadron>): String? =
        DoctrineGeometry.weakestOpposing(opposing)?.squadronId

    /**
     * Re-time: whether to force the plan into its next phase *now* off a live read, ahead of the
     * authored trigger. True once the weakest enemy wing has thinned below [EXPLOIT_FRACTION] of its
     * start strength — the "the wing is already breaking, commit early" intervention.
     */
    fun shouldForceAdvance(signals: PlanPhaseMachine.Signals): Boolean =
        signals.minEnemyWingFraction < EXPLOIT_FRACTION

    /** Wing-strength fraction below which the active policy commits early. **Tunable** (A6 sweep). */
    const val EXPLOIT_FRACTION: Float = 0.6f
}
