package jez.lastfleetprotocol.prototype.components.game.combat

import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult

/**
 * Configuration for the **battle clock** (R20 / D1, Unit A4): a hard sim-time cap that adjudicates a
 * battle on relative mass-attrition instead of hanging on `NO_DECISION`. Passed to
 * `GameStateManager.startScene`; **`null` there = the feature is off** and the shipped elimination-only
 * win condition (with the historical `NO_DECISION` timeout) is unchanged (R7). The battleplan harness
 * (Unit A5) supplies a config; the launcher/game does not, so the clock defaults off outside doctrine
 * scenarios until it is proven.
 *
 * The cap is **sim time** (accumulated tick deltas), never wall-clock, so a fixed master seed replays
 * to the identical adjudicated result.
 *
 * @param capMs hard cap (ms of sim time). At the cap the battle is adjudicated on attrition.
 * @param drawBandFraction half-width of the draw band: if the two sides' mass-destroyed *scores* differ
 *   by no more than this, the battle is a [GameResult.DRAW]. Tunable (A4/A5).
 */
data class BattleClockConfig(
    val capMs: Long,
    val drawBandFraction: Float,
)

/**
 * Pure, deterministic proportional-attrition adjudication (R20). Scores each side on the **fraction of
 * the enemy's starting mass it destroyed**, and awards the battle to whoever destroyed proportionally
 * more — within a draw band. Mass (not a non-existent tonnage field) is the currency: each side's
 * starting total ship mass is snapshotted at scene start, and the surviving mass is summed at the cap
 * (Withdrawing ships count as *not yet destroyed*, consistent with `isContesting`).
 *
 * On a **symmetric mirror** (equal start masses) the score difference collapses to the raw surviving-mass
 * differential normalised by the shared start mass, so the agency ladder's mirror battles are
 * unperturbed by the choice of currency.
 *
 * An `internal object` + direct unit test — the codebase pattern for deterministic combat maths.
 */
internal object AttritionAdjudicator {

    /**
     * Adjudicate from the four mass readings and a [drawBandFraction]. `playerScore` = fraction of the
     * *enemy's* start mass the player destroyed; `enemyScore` = fraction of the player's start mass the
     * enemy destroyed. VICTORY when the player's score leads by more than the band, DEFEAT when it
     * trails by more than the band, else DRAW.
     */
    fun adjudicate(
        playerStartMass: Float,
        playerCurrentMass: Float,
        enemyStartMass: Float,
        enemyCurrentMass: Float,
        drawBandFraction: Float,
    ): GameResult {
        val playerScore = destroyedFraction(enemyStartMass, enemyCurrentMass)
        val enemyScore = destroyedFraction(playerStartMass, playerCurrentMass)
        val lead = playerScore - enemyScore
        return when {
            lead > drawBandFraction -> GameResult.VICTORY
            lead < -drawBandFraction -> GameResult.DEFEAT
            else -> GameResult.DRAW
        }
    }

    /** Fraction of [startMass] destroyed given [currentMass] survives; 0 when there was no start mass. */
    private fun destroyedFraction(startMass: Float, currentMass: Float): Float =
        if (startMass <= 0f) 0f else ((startMass - currentMass) / startMass).coerceIn(0f, 1f)
}
