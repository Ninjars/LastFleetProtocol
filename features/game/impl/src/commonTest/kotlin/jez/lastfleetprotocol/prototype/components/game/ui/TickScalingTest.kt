package jez.lastfleetprotocol.prototype.components.game.ui

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.managers.isSelectableSlot
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.SpawnSlotConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit 6 (R15/R14) coverage for the parts that are pure and harness-free: the
 * sim-rate delta scaling that drives the manual tick, and the spectator selection
 * gate. The manual-tick frame loop itself, the settle-window timing, and the
 * no-decision timeout are coroutine/Manager-scope bound and are verified at
 * runtime (they require a live Kubriko instance — see GameStateManager KDoc).
 */
class TickScalingTest {

    // --- Sim-rate delta scaling (drives ManualTickSource.tick) ---

    @Test
    fun normalRate_passesDeltaThroughUnchanged() {
        assertEquals(16, scaledTickDelta(16f, 1f))
    }

    @Test
    fun fastRate_quadruplesDelta() {
        assertEquals(64, scaledTickDelta(16f, 4f))
    }

    @Test
    fun slowRate_halvesDelta() {
        assertEquals(8, scaledTickDelta(16f, 0.5f))
    }

    @Test
    fun fastRate_accumulatesFourTimesTheDeltaOverEqualWallTime() {
        // Same wall-clock frame cadence, different multiplier → 4× the sim time.
        val frames = List(60) { 16f }
        val atOne = frames.sumOf { scaledTickDelta(it, 1f) }
        val atFour = frames.sumOf { scaledTickDelta(it, 4f) }
        assertEquals(atOne * 4, atFour)
    }

    @Test
    fun resumeAtSlowRate_staysSlow_notNormal() {
        // The frame loop reads the multiplier fresh each frame, so "resuming at
        // 0.5×" is simply scaling by 0.5× — never silently reverting to 1×.
        assertEquals(8, scaledTickDelta(16f, 0.5f))
        assertEquals(scaledTickDelta(16f, 1f) / 2, scaledTickDelta(16f, 0.5f))
    }

    @Test
    fun subMillisecondScaledDelta_roundsToZero_soCallerCanSkip() {
        // 1ms at 0.25× = 0.25 → rounds to 0; the loop skips tick(0).
        assertEquals(0, scaledTickDelta(1f, 0.25f))
    }

    // --- Sub-tick splitting (keeps each engine tick near a normal frame) ---

    @Test
    fun normalFrame_isASingleSubTick() {
        // 60fps 1× stays one tick — unchanged from the pre-split behaviour.
        assertEquals(listOf(16), simTickDeltas(16f, 1f))
    }

    @Test
    fun slowRate_isASingleSubTick() {
        assertEquals(listOf(8), simTickDeltas(16f, 0.5f))
    }

    @Test
    fun fastRate_splitsIntoBoundedSubTicks() {
        // 16ms × 4 = 64ms total → four ~16ms sub-ticks, none near the 64ms step
        // that desynced lead-aim/turret/bullet integration.
        val steps = simTickDeltas(16f, 4f)
        assertEquals(listOf(16, 16, 16, 16), steps)
    }

    @Test
    fun subTicks_neverExceedMaxStep_andSumToScaledTotal() {
        // Cover a range of frame sizes and multipliers, including a low frame rate
        // (which enlarges the delta the same way a multiplier does).
        val cases = listOf(16f to 4f, 16f to 0.5f, 50f to 1f, 16f to 8f, 33f to 2f, 21f to 1f)
        for ((frame, mult) in cases) {
            val steps = simTickDeltas(frame, mult)
            assertTrue(
                steps.all { it in 1..MAX_TICK_STEP_MILLIS },
                "every sub-tick must be 1..$MAX_TICK_STEP_MILLIS ms, got $steps for frame=$frame mult=$mult",
            )
            assertEquals(
                scaledTickDelta(frame, mult), steps.sum(),
                "sub-ticks must sum to the scaled total (no sim-time lost) for frame=$frame mult=$mult",
            )
        }
    }

    @Test
    fun zeroScaledDelta_yieldsNoSubTicks() {
        // 1ms at 0.25× rounds to 0 → nothing to emit.
        assertEquals(emptyList(), simTickDeltas(1f, 0.25f))
    }

    // --- Spectator selection gating (Phase 1 is watch-only) ---

    private fun slot(teamId: String, withAI: Boolean) = SpawnSlotConfig(
        designName = "enemy_heavy",
        position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
        teamId = teamId,
        withAI = withAI,
        drawOrder = 10f,
    )

    @Test
    fun allAiScene_registersNoSelectableShips() {
        val spectatorSlots = listOf(
            slot(Ship.TEAM_PLAYER, withAI = true),
            slot(Ship.TEAM_PLAYER, withAI = true),
            slot(Ship.TEAM_ENEMY, withAI = true),
            slot(Ship.TEAM_ENEMY, withAI = true),
        )
        assertTrue(
            spectatorSlots.none { isSelectableSlot(it) },
            "an all-AI spectator scene must expose nothing to select",
        )
    }

    @Test
    fun mixedScene_registersOnlyHumanControlledPlayerShips() {
        val humanPlayer = slot(Ship.TEAM_PLAYER, withAI = false)
        val aiPlayer = slot(Ship.TEAM_PLAYER, withAI = true)
        val enemy = slot(Ship.TEAM_ENEMY, withAI = true)

        assertTrue(isSelectableSlot(humanPlayer), "human player ship must be selectable")
        assertFalse(isSelectableSlot(aiPlayer), "AI player ship must not be selectable")
        assertFalse(isSelectableSlot(enemy), "enemy ship must never be selectable")
    }

    @Test
    fun humanEnemyShip_isNeverSelectable() {
        // selectableTeamId is the player team only — a (hypothetical) human enemy
        // ship is still not selectable by the player.
        assertFalse(isSelectableSlot(slot(Ship.TEAM_ENEMY, withAI = false)))
    }
}
