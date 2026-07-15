package jez.lastfleetprotocol.prototype.components.game.combat

import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Unit A4: the pure proportional-attrition adjudicator (R20). Scores each side on the fraction of the
 * enemy's start mass it destroyed and awards the battle within a draw band; on a symmetric mirror this
 * collapses to the raw surviving-mass differential.
 */
class AttritionAdjudicatorTest {

    private val band = 0.1f

    private fun adjudicate(pStart: Float, pNow: Float, eStart: Float, eNow: Float) =
        AttritionAdjudicator.adjudicate(pStart, pNow, eStart, eNow, drawBandFraction = band)

    @Test
    fun theSideThatDestroyedTheLargerFractionWins() {
        // Player destroyed 60% of enemy mass; enemy destroyed 20% of player mass ⇒ VICTORY.
        assertEquals(GameResult.VICTORY, adjudicate(pStart = 1000f, pNow = 800f, eStart = 1000f, eNow = 400f))
        // Mirror the imbalance ⇒ DEFEAT.
        assertEquals(GameResult.DEFEAT, adjudicate(pStart = 1000f, pNow = 400f, eStart = 1000f, eNow = 800f))
    }

    @Test
    fun equalFractionsWithinTheBandDraw() {
        // Both sides lost exactly 50% ⇒ scores tie ⇒ DRAW.
        assertEquals(GameResult.DRAW, adjudicate(pStart = 1000f, pNow = 500f, eStart = 1000f, eNow = 500f))
        // A lead smaller than the band is still a DRAW (player 55% vs enemy 50% destroyed, lead 0.05 < 0.1).
        assertEquals(GameResult.DRAW, adjudicate(pStart = 1000f, pNow = 500f, eStart = 1000f, eNow = 450f))
    }

    @Test
    fun asymmetricHitAndRunWinsOnPoints() {
        // A light fleet (start 400) that killed a high-value enemy ship (destroyed 500 of the enemy's
        // 1000 = 50%) while losing only 40 of its own 400 (=10%) wins despite its inferior mass.
        assertEquals(GameResult.VICTORY, adjudicate(pStart = 400f, pNow = 360f, eStart = 1000f, eNow = 500f))
    }

    @Test
    fun symmetricMirrorCollapsesToRawMassDifferential() {
        // Equal start masses: the score difference is exactly the surviving-mass differential over the
        // shared start mass, so whoever has more surviving mass wins — the agency ladder is unperturbed.
        assertEquals(GameResult.VICTORY, adjudicate(pStart = 900f, pNow = 600f, eStart = 900f, eNow = 300f))
        assertEquals(GameResult.DEFEAT, adjudicate(pStart = 900f, pNow = 300f, eStart = 900f, eNow = 600f))
    }

    @Test
    fun degenerateZeroStartMassScoresZero() {
        // No enemy mass to destroy and no own mass lost ⇒ both scores 0 ⇒ DRAW (no crash / NaN).
        assertEquals(GameResult.DRAW, adjudicate(pStart = 0f, pNow = 0f, eStart = 0f, eNow = 0f))
    }
}
