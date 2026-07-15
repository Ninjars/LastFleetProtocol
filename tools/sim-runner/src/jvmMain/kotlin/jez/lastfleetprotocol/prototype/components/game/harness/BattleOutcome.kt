package jez.lastfleetprotocol.prototype.components.game.harness

import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult

/**
 * The **analysis-facing** battle outcome, distinct from the sim's player-centric [GameResult]
 * (harness plan U6 follow-up). The sim resolves a *mutual* wipe (both sides eliminated on the same
 * tick) to [GameResult.DEFEAT] — correct for the shipped, player-vs-world game, but misleading for
 * symmetric AI-vs-AI sweeps, where it is really a **draw**. Scoring every double-KO as a player loss
 * made the `heavy-mirror` probe read "0% win rate" when it was in fact 100% mutual annihilation.
 *
 * This is a *reporting* layer only — it does not change the sim's [GameResult] or any shipped
 * behaviour; it reclassifies the recorded result + survivor counts for the harness's summary and the
 * batch report.
 */
enum class BattleOutcome {
    /** Player side wiped the enemy and has survivors. */
    VICTORY,

    /** Enemy wiped the player; the player has no survivors, the enemy does. */
    DEFEAT,

    /** Mutual annihilation — both sides eliminated (the sim scores this as [GameResult.DEFEAT]). */
    DRAW,

    /** No side eliminated within the sim-time cap (the sim's [GameResult.NO_DECISION] stalemate). */
    NO_DECISION,

    /** The tick budget ran out before the sim resolved anything (result was still null). */
    UNDECIDED,
}

/**
 * Reclassify a battle's [result] into a [BattleOutcome] using the closing [playerSurvivors] /
 * [enemySurvivors] counts. The only reclassification is [GameResult.DEFEAT] with *both* sides at zero
 * survivors → [BattleOutcome.DRAW]; everything else maps straight through. A [GameResult.VICTORY]
 * always has surviving player ships (the resolver checks the both-empty case first), so it never
 * collides with the draw rule.
 */
fun classifyBattleOutcome(result: GameResult?, playerSurvivors: Int, enemySurvivors: Int): BattleOutcome =
    when (result) {
        GameResult.VICTORY -> BattleOutcome.VICTORY
        GameResult.NO_DECISION -> BattleOutcome.NO_DECISION
        GameResult.DEFEAT ->
            if (playerSurvivors == 0 && enemySurvivors == 0) BattleOutcome.DRAW else BattleOutcome.DEFEAT
        // R20 (A4): the battle clock adjudicated a proportional-attrition draw. Unit A5 refines the
        // reporting layer to score plan-active/plan-static on the recorded mass fractions.
        GameResult.DRAW -> BattleOutcome.DRAW
        null -> BattleOutcome.UNDECIDED
    }
