package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.helpers.extensions.angleTowards
import com.pandulapeter.kubriko.helpers.extensions.deg
import com.pandulapeter.kubriko.helpers.extensions.length
import com.pandulapeter.kubriko.helpers.extensions.normalized
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.utils.rotate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

/** The three phases of the C2 attack-run loop (Spinal-Weapons U4). */
enum class AttackRunPhase { REPOSITION, RUN, BREAK }

/**
 * The attack-run combat behaviour (Spinal-Weapons U4, R4) for light spinal craft
 * (`combatBehaviour = "attack_run"`). Implements the C2 loop:
 *
 * ```
 * REPOSITION ──(magazine ~ready, turn-in predicate)──▶ RUN ──(min-range floor / mag empty)──▶ BREAK ─┐
 *     ▲                                                                                              │
 *     └──────────────────────────(cleared the target)──────────────────────────────────────────────┘
 * ```
 *
 * - **REPOSITION** flies out to a run-start point off the target's rear/flank quarter (~1.1–1.3×
 *   spinal range, shrunk for a Close posture) while the magazine rearms; picks/refreshes the target.
 * - **RUN** turns in, holds the hull on the spinal firing solution (via `desiredHeading`), closes,
 *   and fires; the run target is *latched* at RUN entry so mid-pass geometry doesn't thrash.
 * - **BREAK** hard-turns away past the min-range floor and commands a premature rearm (U4a) so the
 *   magazine is refilling on the way back out.
 *
 * Runs exist only under [SquadronCommand.Committed]; any other command — or an offline/absent
 * primary spinal — drops to a REPOSITION-flavoured idle (turrets still fight; no run geometry).
 * Per-ship mutable state (phase + latched target) lives on this instance, which lives on the ship's
 * [BasicAI]; it dies with the actor. Purely geometry/state-driven — the only timer is the U4a rearm,
 * owned by the gun and observed through [Ship.primarySpinalRemainingRearmMs].
 */
class AttackRunBehaviour {

    var phase: AttackRunPhase = AttackRunPhase.REPOSITION
        private set

    /** The target latched at RUN entry — held through RUN/BREAK; re-picked only in REPOSITION. */
    private var runTarget: Ship? = null

    fun update(ship: Ship, command: SquadronCommand) {
        val committed = command as? SquadronCommand.Committed
        val spinalReady = ship.primarySpinalEffectiveRangeM() > 0f && ship.isPrimarySpinalOnline()
        if (committed == null || !spinalReady) {
            enterIdle(ship, holdStation = committed != null)
            return
        }
        when (phase) {
            AttackRunPhase.REPOSITION -> reposition(ship, committed)
            AttackRunPhase.RUN -> run(ship)
            AttackRunPhase.BREAK -> breakAway(ship, committed)
        }
    }

    /** Committed-only aborts / spinal offline: hold in REPOSITION, turrets still fight, no run. */
    private fun enterIdle(ship: Ship, holdStation: Boolean) {
        phase = AttackRunPhase.REPOSITION
        runTarget = null
        ship.setTarget(nearestValidTarget(ship, ship.targetProvider()))
        ship.setDesiredHeading(null)
        if (holdStation) ship.moveTo(ship.body.position)
    }

    private fun reposition(ship: Ship, committed: SquadronCommand.Committed) {
        val target = nearestValidTarget(ship, ship.targetProvider())
        ship.setTarget(target)
        ship.setDesiredHeading(null) // navigate nose-out toward the run-start point
        if (target == null) {
            ship.moveTo(ship.body.position)
            return
        }
        val range = ship.primarySpinalEffectiveRangeM()
        val approach = AttackRunGeometry.approachDirection(
            targetPos = target.body.position,
            targetVelocity = target.velocity,
            shipPos = ship.body.position,
        )
        val fraction = AttackRunGeometry.runStartFraction(committed.resolvedPosture(ship).range)
        val runStart = AttackRunGeometry.runStartPoint(
            targetPos = target.body.position,
            approachDir = approach,
            range = range,
            fraction = fraction,
            breakSideSign = breakSideSign(committed.orbitDirection),
        )
        ship.moveTo(runStart)

        val distance = (target.body.position - ship.body.position).length().raw
        val aim = ship.primarySpinalAimBearing()
        val headingError = if (aim != null) headingError(ship.body.rotation, aim) else PI.toFloat()
        val turnIn = AttackRunGeometry.shouldTurnIn(
            remainingRearmMs = ship.primarySpinalRemainingRearmMs().toFloat(),
            headingErrorRad = headingError,
            turnRateDegPerSec = ship.turnRateDegPerSec(),
            distanceToTarget = distance,
            spinalRange = range,
            speed = ship.velocity.length().raw,
        )
        if (turnIn) {
            runTarget = target // latch
            phase = AttackRunPhase.RUN
        }
    }

    private fun run(ship: Ship) {
        val target = runTarget
        if (target == null || !target.isValidTarget()) {
            enterBreak(ship) // target died mid-run → complete a BREAK, then re-engage in REPOSITION
            return
        }
        ship.setTarget(target) // latched target for every mount
        ship.setDesiredHeading(ship.primarySpinalAimBearing())
        ship.moveTo(target.body.position)

        val range = ship.primarySpinalEffectiveRangeM()
        val distance = (target.body.position - ship.body.position).length().raw
        if (AttackRunGeometry.insideMinRangeFloor(distance, range) || ship.primarySpinalRoundsRemaining() == 0) {
            enterBreak(ship)
        }
    }

    private fun enterBreak(ship: Ship) {
        phase = AttackRunPhase.BREAK
        // Rearm the spent rounds on the way out (no-op if the magazine is full, U4a).
        ship.beginPrimarySpinalRearm()
    }

    private fun breakAway(ship: Ship, committed: SquadronCommand.Committed) {
        val range = ship.primarySpinalEffectiveRangeM()
        val target = runTarget?.takeIf { it.isValidTarget() }
        val targetPos = target?.body?.position
        val heading = if (targetPos != null) {
            AttackRunGeometry.breakHeading(ship.body.position, targetPos, breakSideSign(committed.orbitDirection))
        } else {
            ship.body.rotation // target gone: fly straight out on the current heading
        }
        ship.setDesiredHeading(heading)
        ship.moveTo(AttackRunGeometry.breakDestination(ship.body.position, heading, range))
        ship.setTarget(target) // keep hammering the run target on the way out if it still lives

        val cleared = targetPos == null ||
            (targetPos - ship.body.position).length().raw >= range * AttackRunGeometry.BREAK_CLEAR_FRACTION
        if (cleared) {
            phase = AttackRunPhase.REPOSITION
            runTarget = null
        }
    }

    private fun breakSideSign(orbitDirection: OrbitDirection): Float =
        if (orbitDirection == OrbitDirection.Clockwise) 1f else -1f

    /** Absolute heading error (radians, 0..π) between the hull's [current] facing and the [target]. */
    private fun headingError(current: AngleRadians, target: AngleRadians): Float {
        val raw = (target - current).normalized
        val signed = if (raw > PI.toFloat()) raw - 2f * PI.toFloat() else raw
        return abs(signed)
    }
}

/**
 * Pure geometry + timing for [AttackRunBehaviour] (Spinal-Weapons U4). Extracted so the run-start
 * placement, the turn-in predicate, and the range gates are unit-testable without a ship or the
 * engine. Distances are scene units (≡ metres); angles radians.
 */
internal object AttackRunGeometry {
    /** Break out until the target is at least this fraction of spinal range away, then REPOSITION. */
    const val BREAK_CLEAR_FRACTION = 0.6f

    /** Run-start distance as a fraction of spinal range: wider for a stand-off Effective posture… */
    const val RUN_START_FRACTION_EFFECTIVE = 1.25f

    /** …tighter (more aggressive passes) for a Close posture. */
    const val RUN_START_FRACTION_CLOSE = 1.1f

    /** …widest of all for a Far (kite) posture — the longest stand-off before turning in. */
    const val RUN_START_FRACTION_FAR = 1.4f

    /** The min-range floor — break rather than stall once this close (fraction of spinal range). */
    const val MIN_RANGE_FRACTION = 0.3f

    /** Proportional slack on the turn-in budget so the magazine comes ready as the solution opens. */
    private const val TURN_IN_BUFFER = 0.15f

    /** Degrees off dead-astern for the flank quarter the run-start sits on. */
    private const val REAR_QUARTER_DEG = 45f

    /** Degrees the break heading turns off straight-away, for the sweep. */
    private const val BREAK_TURN_DEG = 30f

    private const val SPEED_EPSILON = 1f
    private val PI_F = PI.toFloat()

    fun runStartFraction(range: EngagementRange): Float = when (range) {
        EngagementRange.Effective -> RUN_START_FRACTION_EFFECTIVE
        EngagementRange.Close -> RUN_START_FRACTION_CLOSE
        EngagementRange.Far -> RUN_START_FRACTION_FAR
    }

    /**
     * Unit direction from the target out into the hemisphere the attacker should approach from —
     * the target's rear (opposite its motion) when it's moving; otherwise the attacker's current
     * side (accept a side aspect when there's no facing cue).
     */
    fun approachDirection(targetPos: SceneOffset, targetVelocity: SceneOffset, shipPos: SceneOffset): SceneOffset =
        if (targetVelocity.length().raw > SPEED_EPSILON) {
            targetVelocity.normalized() * -1f
        } else {
            (shipPos - targetPos).normalized()
        }

    /** A run-start point off the target's rear/flank quarter, [fraction]×[range] out. */
    fun runStartPoint(
        targetPos: SceneOffset,
        approachDir: SceneOffset,
        range: Float,
        fraction: Float,
        breakSideSign: Float,
    ): SceneOffset {
        val quarter = approachDir.rotate((REAR_QUARTER_DEG * breakSideSign).deg.rad)
        return targetPos + quarter * (range * fraction)
    }

    fun insideMinRangeFloor(distance: Float, range: Float): Boolean = distance <= range * MIN_RANGE_FRACTION

    /**
     * Turn-in predicate: begin the run when the magazine will be ready by the time the craft has
     * aligned and closed to firing range — i.e. `remainingRearm ≤ (timeToAlign + timeToClose)·
     * (1+buffer)`. A ready magazine (remainingRearm 0) turns in immediately; a reloading one keeps
     * repositioning until the timing lines up. Never turns in from inside the min-range floor
     * (extend the outbound leg first).
     */
    fun shouldTurnIn(
        remainingRearmMs: Float,
        headingErrorRad: Float,
        turnRateDegPerSec: Float,
        distanceToTarget: Float,
        spinalRange: Float,
        speed: Float,
    ): Boolean {
        if (distanceToTarget < spinalRange * MIN_RANGE_FRACTION) return false
        val turnRateRad = turnRateDegPerSec * (PI_F / 180f)
        val timeToAlignMs = if (turnRateRad > 0f) headingErrorRad / turnRateRad * 1000f else Float.MAX_VALUE
        val closeDistance = max(0f, distanceToTarget - spinalRange)
        val timeToCloseMs = if (speed > SPEED_EPSILON) closeDistance / speed * 1000f else 0f
        val budgetMs = (timeToAlignMs + timeToCloseMs) * (1f + TURN_IN_BUFFER)
        return remainingRearmMs <= budgetMs
    }

    /** Heading directly away from the target, turned to the break side for the outbound sweep. */
    fun breakHeading(shipPos: SceneOffset, targetPos: SceneOffset, breakSideSign: Float): AngleRadians =
        targetPos.angleTowards(shipPos) + (BREAK_TURN_DEG * breakSideSign).deg.rad

    /** An outbound destination along the break heading, ~one spinal range out. */
    fun breakDestination(shipPos: SceneOffset, breakHeading: AngleRadians, range: Float): SceneOffset =
        shipPos + SceneOffset(1f.sceneUnit, 0f.sceneUnit).rotate(breakHeading) * range
}
