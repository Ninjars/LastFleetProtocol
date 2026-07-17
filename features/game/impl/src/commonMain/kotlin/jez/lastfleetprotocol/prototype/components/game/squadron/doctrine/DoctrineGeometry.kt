package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron

/**
 * The pure, deterministic geometry a [jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral]
 * reads to compile a battleplan into Phase-2 orders (Unit A2). Extracted into an `internal object` and
 * tested directly — the codebase pattern for engine-coupled AI (TurretArc / SpinalAim / AttackRunGeometry)
 * — so the admiral itself stays thin field-I/O drivable without Kubriko.
 *
 * The concentration lever is **focus-fire** on the weakest wing (the R11 agency pillar); flank *movement*
 * is left lane-aware to the squadron tick's own `sideFor` (a flanking squadron sweeps to the enemy flank
 * on its own side), so the doctrine never re-derives a flank side here.
 */
internal object DoctrineGeometry {

    /**
     * The **weakest** live opposing squadron — fewest surviving members, ties broken by `squadronId`
     * so the pick is stable across a replay (the same rule [jez.lastfleetprotocol.prototype.components.game.squadron.ScriptedAdmiral]
     * uses). `null` when the enemy has no live squadron (nothing to concentrate on).
     */
    fun weakestOpposing(opposing: List<Squadron>): Squadron? =
        opposing
            .filter { !it.isEliminated() }
            .minWithOrNull(compareBy({ it.survivingMemberCount() }, { it.squadronId }))
}
