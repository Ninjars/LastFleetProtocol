package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

/**
 * Launch-path seam between a scenario writer (the scenario builder, or the in-game test-scenario
 * launcher) and the Game screen (reader). Provided as a singleton via the DI graph.
 *
 * Lifecycle is **consume-on-read**: a writer sets [slots] (and, for the launcher, the
 * [playerAdmiral] / [enemyAdmiral] it wants) before navigating to Game; `GameVM.init` calls
 * [consume] once, which returns a [PendingLaunch] and clears the holder in one step. The production
 * Play-from-landing path always sees null and runs the demo, regardless of whether a writer was
 * used earlier in the session.
 *
 * The scenario-builder writer only sets [slots]; the admiral fields keep their defaults
 * (passive player / random enemy — the shipped live-game behaviour). The test-scenario launcher
 * sets all three so a matchup can be watched under a chosen pair of admirals.
 *
 * Persistent "what's currently running" state lives in `GameStateManager.lastLaunched` — this
 * holder is just a one-shot transport.
 */
class PendingScenario {

    var slots: List<SpawnSlotConfig>? = null

    /** Player-side admiral for the pending launch. Defaults to the shipped live behaviour. */
    var playerAdmiral: AdmiralKind = AdmiralKind.PASSIVE

    /** Enemy-side admiral for the pending launch. Defaults to the shipped live behaviour. */
    var enemyAdmiral: AdmiralKind = AdmiralKind.RANDOM

    /**
     * Optional per-side battleplan for the pending launch (Phase 4 — doctrine). `null` = no doctrine
     * (the shipped behaviour); a side with a plan runs a `BattleplanAdmiral`, overriding that side's
     * admiral selector. Set by the test-scenario launcher's doctrine selector; the scenario builder
     * leaves it null.
     */
    var battleplans: BattleplanAssignment? = null

    /** Player-side plan-execution mode (faithful vs intervening) when the player has a battleplan. */
    var playerPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC

    /**
     * Atomically read and clear the holder. Returns a [PendingLaunch] when [slots] was set (the
     * launcher/builder wrote a scenario), else `null` (the Play-from-landing demo path). Clearing
     * every field back to its default keeps a later builder launch on shipped behaviour.
     */
    fun consume(): PendingLaunch? {
        val pendingSlots = slots
        val launch = pendingSlots?.let { PendingLaunch(it, playerAdmiral, enemyAdmiral, battleplans, playerPlanMode) }
        slots = null
        playerAdmiral = AdmiralKind.PASSIVE
        enemyAdmiral = AdmiralKind.RANDOM
        battleplans = null
        playerPlanMode = PlanExecutionMode.STATIC
        return launch
    }
}

/**
 * One consumed launch: the spawn [slots] plus the [playerAdmiral] / [enemyAdmiral], optional
 * [battleplans], and [playerPlanMode] the reader (`GameVM`) passes straight to
 * `GameStateManager.startScene`.
 */
data class PendingLaunch(
    val slots: List<SpawnSlotConfig>,
    val playerAdmiral: AdmiralKind = AdmiralKind.PASSIVE,
    val enemyAdmiral: AdmiralKind = AdmiralKind.RANDOM,
    val battleplans: BattleplanAssignment? = null,
    val playerPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
)
