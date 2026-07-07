package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.helpers.extensions.length
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U4 (R4): the pure geometry + timing behind the attack-run loop — run-start
 * placement, the min-range floor, and the turn-in predicate. Extracted from [AttackRunBehaviour] so
 * these are testable without a ship or the engine. (The actual per-pass magazine/hit/speed gates are
 * physics-dependent and validated in U7 harness sweeps.)
 */
class AttackRunGeometryTests {

    private val range = 800f
    private fun point(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)

    @Test
    fun runStartFraction_widerForEffectiveThanClose() {
        assertTrue(
            AttackRunGeometry.runStartFraction(EngagementRange.Effective) >
                AttackRunGeometry.runStartFraction(EngagementRange.Close),
        )
    }

    @Test
    fun approachDirection_isBehindAMovingTarget() {
        // Target moving +x → approach from its rear (−x hemisphere).
        val dir = AttackRunGeometry.approachDirection(
            targetPos = point(0f, 0f),
            targetVelocity = point(120f, 0f),
            shipPos = point(-50f, 300f),
        )
        assertTrue(dir.x.raw < 0f, "approach should be behind a +x-moving target, was ${dir.x.raw}")
    }

    @Test
    fun runStartPoint_sitsAtRunStartDistanceBehindTarget() {
        val target = point(0f, 0f)
        val approach = AttackRunGeometry.approachDirection(target, point(150f, 0f), point(0f, 100f))
        val runStart = AttackRunGeometry.runStartPoint(
            targetPos = target,
            approachDir = approach,
            range = range,
            fraction = AttackRunGeometry.RUN_START_FRACTION_EFFECTIVE,
            breakSideSign = -1f,
        )
        val distance = (runStart - target).length().raw
        assertEquals(range * AttackRunGeometry.RUN_START_FRACTION_EFFECTIVE, distance, 1f)
        assertTrue(runStart.x.raw < 0f, "run-start should be behind a +x-moving target")
    }

    @Test
    fun insideMinRangeFloor_atBoundary() {
        assertTrue(AttackRunGeometry.insideMinRangeFloor(range * 0.29f, range))
        assertFalse(AttackRunGeometry.insideMinRangeFloor(range * 0.31f, range))
    }

    @Test
    fun shouldTurnIn_readyMagazineTurnsInImmediately() {
        assertTrue(
            AttackRunGeometry.shouldTurnIn(
                remainingRearmMs = 0f,
                headingErrorRad = 0.5f,
                turnRateDegPerSec = 250f,
                distanceToTarget = 1000f,
                spinalRange = range,
                speed = 100f,
            ),
        )
    }

    @Test
    fun shouldTurnIn_reloadingMagazineWaits() {
        assertFalse(
            AttackRunGeometry.shouldTurnIn(
                remainingRearmMs = 5000f, // long way from ready → keep repositioning
                headingErrorRad = 0.1f,
                turnRateDegPerSec = 250f,
                distanceToTarget = 1000f,
                spinalRange = range,
                speed = 100f,
            ),
        )
    }

    @Test
    fun shouldTurnIn_neverFromInsideMinRangeFloor() {
        assertFalse(
            AttackRunGeometry.shouldTurnIn(
                remainingRearmMs = 0f, // even ready
                headingErrorRad = 0f,
                turnRateDegPerSec = 250f,
                distanceToTarget = range * 0.2f, // inside the floor → extend out first
                spinalRange = range,
                speed = 100f,
            ),
        )
    }
}
