package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.squadron.doctrine.PlanExecutionMode
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanPresets
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DoctrineKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Scenario

/**
 * The player-side policy the agency sweep runs (Unit A5 / R19). The three-control-rung agency metric is
 * `agency = win%(PLAN_ACTIVE) − win%(PLAN_STATIC)`, with [PASSIVE] as the balance-drift baseline; the
 * legacy [RANDOM] / [SCRIPTED] rungs are retained for the pre-doctrine probes. A plan rung is driven by
 * an assigned [Battleplan] (not the admiral enum), so its [admiralKind] is [jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind.PASSIVE]
 * — the battleplan overrides the admiral selector in `startScene`.
 */
enum class PlayerPolicy(val cliToken: String) {
    PASSIVE("passive"),
    RANDOM("random"),
    SCRIPTED("scripted"),

    /** Faithful plan execution — the agency-delta control (`PlanExecutionMode.STATIC`). */
    PLAN_STATIC("plan-static"),

    /** Plan + scripted intervention — the agency-delta numerator (`PlanExecutionMode.ACTIVE`). */
    PLAN_ACTIVE("plan-active"),
    ;

    /** Whether this rung executes a battleplan (vs a plain admiral). */
    val isPlan: Boolean get() = this == PLAN_STATIC || this == PLAN_ACTIVE

    /**
     * The player-side [AdmiralKind] for a non-plan rung. Plan rungs map to
     * [AdmiralKind.PASSIVE] because the assigned battleplan drives the side (the admiral is a no-op).
     */
    val admiralKind: AdmiralKind
        get() = when (this) {
            PASSIVE, PLAN_STATIC, PLAN_ACTIVE -> AdmiralKind.PASSIVE
            RANDOM -> AdmiralKind.RANDOM
            SCRIPTED -> AdmiralKind.SCRIPTED
        }

    /** The plan-execution mode for a plan rung (STATIC otherwise — unused for non-plan rungs). */
    val planMode: PlanExecutionMode
        get() = if (this == PLAN_ACTIVE) PlanExecutionMode.ACTIVE else PlanExecutionMode.STATIC

    companion object {
        /** Parse a `--player-admiral` token (case-insensitive), or `null` if unknown. */
        fun fromToken(raw: String): PlayerPolicy? =
            entries.firstOrNull { it.cliToken.equals(raw.trim(), ignoreCase = true) }
    }
}

/**
 * Build the player-side [Battleplan] for [kind], bound to [scenario]'s own player squadron ids so any
 * mirror composition works without the scenario hard-coding a plan. Assault splits the player squadrons
 * into a van (first half) and a hammer (rest); Skirmish assigns all to the dispersed screen. The split
 * is a stable, deterministic function of the authored slot order.
 */
fun buildPlayerBattleplan(kind: DoctrineKind, scenario: Scenario): Battleplan {
    val playerSquadronIds = scenario.slots
        .asSequence()
        .filter { it.teamId == Ship.TEAM_PLAYER }
        .mapNotNull { it.squadronId }
        .distinct()
        .toList()
    return when (kind) {
        DoctrineKind.ASSAULT -> {
            val vanCount = (playerSquadronIds.size / 2).coerceAtLeast(1)
            BattleplanPresets.assault(
                vanSquadrons = playerSquadronIds.take(vanCount),
                hammerSquadrons = playerSquadronIds.drop(vanCount),
            )
        }
        DoctrineKind.SKIRMISH -> BattleplanPresets.skirmish(playerSquadronIds)
    }
}
