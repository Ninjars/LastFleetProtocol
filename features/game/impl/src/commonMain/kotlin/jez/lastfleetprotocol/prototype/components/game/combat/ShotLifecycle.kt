package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.math.sqrt

/**
 * Autonomous Combat Foundation — Unit 2. The deterministic **shot lifecycle** substrate that gives
 * every projectile a durable intent and guarantees **exactly one resolution event per shot**, plus a
 * closed-form **pre-impact incoming-threat** evaluation over live projectile trajectories.
 *
 * This is the explicit shot-lifecycle signal the plan's *Dependencies and Assumptions* demands: the
 * existing [jez.lastfleetprotocol.prototype.components.game.squadron.Squadron] `underFire` state
 * begins at hull *impact*, and projectiles carried no durable intended-target commitment. R10
 * (pre-impact evasion, Unit 4) and R13 (expected-damage reservations, Unit 12) build on the two
 * signals here; both are derived from *observable* world state (a projectile's position and velocity
 * are externally visible), so R7b information symmetry holds by construction.
 *
 * **The registry is the single source of in-flight truth.** Threat evaluation and (later) the U12
 * fire-reservation ledger query THIS registry, never Kubriko's `ActorManager`: its collision buffers
 * are a reused, call-scoped `List<Collidable>` valid only during the collision call
 * (`docs/ai_kubriko_constraints.md`). The registry preserves deterministic **insertion order** (a
 * [LinkedHashMap] keyed by a monotonic [shotId]) so any iteration — flush, threat eval, ledger — is
 * replay-stable.
 *
 * **Domain events, not diffed state.** [ShotFired]/[ShotResolved] are named events emitted at the
 * single mutation funnel ([fire] when a [jez.lastfleetprotocol.prototype.components.game.actors.Bullet]
 * is created, [resolve]/[flushExpired] when it is destroyed) — the
 * `emit-explicit-domain-events-instead-of-diffing-state` learning. They are *tactical* [BattleEvent]s,
 * not [ImpactEvent]s, so — exactly like `OrderIssued`/`EngagementChanged` — they ride the all-events
 * bus for the recorder while remaining **inert to the impact-only R7 digest** (additive telemetry).
 *
 * **Process-singleton lifecycle.** Like [BattleEvents], this is a process-wide object shared across
 * Kubriko instances. It is [reset] from [BattleEvents.reset] (scene teardown) so a battle always
 * begins with `shotId == 0`, and the headless harness resets it once more at the top of a run so a
 * sweep's per-battle JSONL is byte-reproducible regardless of position in the sweep.
 *
 * Single-threaded by design, like the Kubriko update loop that drives it.
 */
object ShotLifecycle {

    /** Cadence at which a ship recomputes its incoming-threat signal (Unit 4 evasion consumes it). */
    const val THREAT_EVAL_CADENCE_MS = 100

    /** How far ahead (ms) a shot's constant-velocity trajectory is projected when scoring threat. */
    const val THREAT_HORIZON_MS = 2000f

    /** Slack (scene units) added to the target radius so a near-graze still counts as incoming. */
    const val THREAT_RADIUS_MARGIN = 20f

    // Insertion-ordered so flush / threat eval / ledger iterate in a replay-stable order.
    private val inFlight = LinkedHashMap<Long, InFlightShot>()
    private var nextShotId = 0L
    private var nextSalvoId = 0L

    /** Live in-flight shot count. Exposed for diagnostics / tests. */
    val inFlightCount: Int get() = inFlight.size

    /**
     * Allocate a fresh salvo id — the shared identity for the group of shots fired together (one gun
     * burst). Monotonic and deterministic (call order is the tick order).
     */
    fun newSalvoId(): Long = nextSalvoId++

    /**
     * Register a newly created shot and emit its [ShotFired]. Returns the mutable [InFlightShot]
     * handle the owning `Bullet` keeps to update its live trajectory each frame and to resolve it.
     * The [origin]/[velocity] are the launch geometry (muzzle point + muzzle vector).
     *
     * U12 (R13): [reservedDamage] is this shot's discounted expected contribution against
     * [intendedTargetId] (computed by the firing `Turret` from observable state; 0f when the shot has
     * no intended target or the reservation ablation is off). It is recorded in the team-local
     * [FireReservationLedger] here — the single fire funnel — and released the instant the shot
     * resolves, so the ledger updates only from the shot lifecycle, never a per-tick diff.
     */
    fun fire(
        salvoId: Long,
        firingShipId: String,
        teamId: String,
        intendedTargetId: String?,
        origin: SceneOffset,
        velocity: SceneOffset,
        reservedDamage: Float = 0f,
    ): InFlightShot {
        val shot = InFlightShot(
            shotId = nextShotId++,
            salvoId = salvoId,
            firingShipId = firingShipId,
            teamId = teamId,
            intendedTargetId = intendedTargetId,
            originX = origin.x.raw,
            originY = origin.y.raw,
            launchVelX = velocity.x.raw,
            launchVelY = velocity.y.raw,
        )
        inFlight[shot.shotId] = shot
        // U12 (R13): register this shot's committed expected contribution against its intended target.
        if (intendedTargetId != null) {
            FireReservationLedger.reserve(shot.shotId, teamId, intendedTargetId, reservedDamage)
        }
        BattleEvents.emit(
            ShotFired(
                shotId = shot.shotId,
                salvoId = salvoId,
                teamId = teamId,
                firingShipId = firingShipId,
                intendedTargetId = intendedTargetId,
                origin = origin,
                velocity = velocity,
            ),
        )
        return shot
    }

    /**
     * Resolve the shot [shotId] with [outcome] at [position], striking [struckShipId] (null for
     * [ShotOutcome.Miss]/[ShotOutcome.Expired]). **Idempotent:** a shot already removed (resolved, or
     * flushed at termination) is a silent no-op, which is what guarantees "exactly one [ShotResolved]
     * per [ShotFired]" even when a target dies mid-flight and the round flies on.
     */
    fun resolve(shotId: Long, outcome: ShotOutcome, struckShipId: String?, position: SceneOffset) {
        val shot = inFlight.remove(shotId) ?: return
        // U12 (R13): the shot can no longer contribute — release its reservation (idempotent).
        FireReservationLedger.release(shotId)
        BattleEvents.emit(
            ShotResolved(
                shotId = shot.shotId,
                salvoId = shot.salvoId,
                teamId = shot.teamId,
                firingShipId = shot.firingShipId,
                intendedTargetId = shot.intendedTargetId,
                struckShipId = struckShipId,
                outcome = outcome,
                position = position,
            ),
        )
    }

    /**
     * Termination flush (victory OR tick-budget exhaustion): every still-in-flight shot resolves as
     * [ShotOutcome.Expired] at its last known position, so the "exactly one resolution per shot"
     * invariant holds even on a truncated run. Iterated in shot-id order (deterministic). Snapshots
     * first so the emit fan-out cannot mutate the map mid-iteration.
     */
    fun flushExpired() {
        if (inFlight.isEmpty()) return
        val remaining = inFlight.values.toList()
        inFlight.clear()
        for (shot in remaining) {
            FireReservationLedger.release(shot.shotId) // U12: release every terminated shot's reservation.
            BattleEvents.emit(
                ShotResolved(
                    shotId = shot.shotId,
                    salvoId = shot.salvoId,
                    teamId = shot.teamId,
                    firingShipId = shot.firingShipId,
                    intendedTargetId = shot.intendedTargetId,
                    struckShipId = null,
                    outcome = ShotOutcome.Expired,
                    position = SceneOffset(shot.currentX.sceneUnit, shot.currentY.sceneUnit),
                ),
            )
        }
    }

    /** Drop all in-flight shots and rewind the id counters — a battle always starts at `shotId == 0`. */
    fun reset() {
        inFlight.clear()
        nextShotId = 0L
        nextSalvoId = 0L
        // U12: the team-local fire-reservation ledger is 1:1 with in-flight shots, so it rides this
        // reset — a battle (and a sweep's per-battle run) always begins with an empty ledger.
        FireReservationLedger.reset()
    }

    /**
     * The in-flight shots in deterministic (shot-id) order — the query surface for the U12 fire
     * reservation ledger and tests. Returns a snapshot copy; callers never mutate the registry.
     */
    fun inFlightShots(): List<InFlightShot> = inFlight.values.toList()

    /**
     * Closed-form **pre-impact incoming-threat** signal for a ship at ([posX], [posY]) on team
     * [teamId], with effective [radius] (scene units). Considers only *enemy* in-flight shots
     * (different team) whose constant-velocity trajectory passes within `radius + THREAT_RADIUS_MARGIN`
     * of the ship within [horizonMs]. Uses observable state only (projectile position + velocity), so
     * it is symmetric across sides and RNG-free.
     *
     * Two cheap culls run before the closest-approach test: a **bearing** cull (the shot must be
     * closing, `dot(v, ship−shot) > 0`) and a **horizon** cull (time-to-closest ≤ [horizonMs]). The
     * returned [ThreatEvaluation.bearingX]/[bearingY] is the unit mean *toward the incoming fire*
     * (i.e. −velocity), for Unit 4 evasion and Unit 5 threat-facing to steer against.
     */
    fun evaluateThreat(
        teamId: String,
        posX: Float,
        posY: Float,
        radius: Float,
        horizonMs: Float = THREAT_HORIZON_MS,
    ): ThreatEvaluation {
        if (inFlight.isEmpty()) return ThreatEvaluation.NONE
        val hitR = radius + THREAT_RADIUS_MARGIN
        val hitR2 = hitR * hitR
        val horizonSec = horizonMs * 0.001f
        var count = 0
        var magnitude = 0f
        var bearingX = 0f
        var bearingY = 0f
        for (shot in inFlight.values) {
            if (shot.teamId == teamId) continue // only enemy fire threatens
            val vx = shot.velX
            val vy = shot.velY
            val speed2 = vx * vx + vy * vy
            if (speed2 < 1e-6f) continue
            val rx = posX - shot.currentX
            val ry = posY - shot.currentY
            // Bearing cull: shot must be closing on the ship, not moving away / already past.
            val along = vx * rx + vy * ry
            if (along <= 0f) continue
            // Time of closest approach (seconds, since velocity is scene-units/second).
            val tSec = along / speed2
            if (tSec > horizonSec) continue // horizon cull
            val closestX = shot.currentX + vx * tSec
            val closestY = shot.currentY + vy * tSec
            val dx = posX - closestX
            val dy = posY - closestY
            if (dx * dx + dy * dy > hitR2) continue
            count++
            // Closer-in-time shots weigh more heavily.
            magnitude += 1f / (1f + tSec)
            val speed = sqrt(speed2)
            bearingX += -vx / speed
            bearingY += -vy / speed
        }
        if (count == 0) return ThreatEvaluation.NONE
        val blen = sqrt(bearingX * bearingX + bearingY * bearingY)
        return if (blen > 1e-6f) {
            ThreatEvaluation(count, magnitude, bearingX / blen, bearingY / blen)
        } else {
            ThreatEvaluation(count, magnitude, 0f, 0f)
        }
    }
}

/** Terminal disposition of a fired shot. Exactly one is reported per [ShotFired]. */
enum class ShotOutcome {
    /** The round's terminal impact struck the ship it was intended for. */
    HitIntended,

    /** The round's terminal impact struck a ship other than the intended target. */
    HitOther,

    /** The round rolled a to-hit miss against its intended target and then ran out without a hit. */
    Miss,

    /** The round ran out (lifetime / velocity threshold / termination flush) without engaging intended. */
    Expired,
}

/**
 * A shot's durable intent (immutable) plus its live trajectory (mutable, updated by the owning
 * `Bullet`). Owned by the [ShotLifecycle] registry; the `Bullet` keeps a reference to write its
 * current position/velocity each frame so [ShotLifecycle.evaluateThreat] reads live world state
 * without ever touching the `ActorManager`.
 */
class InFlightShot(
    val shotId: Long,
    val salvoId: Long,
    val firingShipId: String,
    val teamId: String,
    val intendedTargetId: String?,
    /** Launch geometry — muzzle point (scene units). */
    val originX: Float,
    val originY: Float,
    /** Launch geometry — muzzle vector (scene units per second). */
    val launchVelX: Float,
    val launchVelY: Float,
) {
    var currentX: Float = originX
    var currentY: Float = originY
    var velX: Float = launchVelX
    var velY: Float = launchVelY

    /** Advance the live trajectory (called by the owning `Bullet` after it integrates a frame). */
    fun updateTrajectory(x: Float, y: Float, vx: Float, vy: Float) {
        currentX = x
        currentY = y
        velX = vx
        velY = vy
    }
}

/**
 * The pre-impact incoming-threat readout for one ship at one instant. [incomingCount] enemy shots are
 * on a converging trajectory; [magnitude] is their time-weighted aggregate (nearer-in-time weighs
 * more); ([bearingX], [bearingY]) is the unit mean bearing *toward* the incoming fire. [NONE] is the
 * no-threat sentinel.
 */
data class ThreatEvaluation(
    val incomingCount: Int,
    val magnitude: Float,
    val bearingX: Float,
    val bearingY: Float,
) {
    /** True when at least one enemy shot is on a converging trajectory. */
    val isThreatened: Boolean get() = incomingCount > 0

    companion object {
        val NONE = ThreatEvaluation(0, 0f, 0f, 0f)
    }
}

/**
 * A projectile was created and now carries durable intent (Unit 2). Emitted from the single firing
 * funnel ([ShotLifecycle.fire], called by `Gun` at spawn). A *tactical* [BattleEvent] (not an
 * [ImpactEvent]) — additive telemetry inert to the impact-only R7 digest, recorded by the harness.
 */
data class ShotFired(
    val shotId: Long,
    val salvoId: Long,
    val teamId: String,
    val firingShipId: String,
    val intendedTargetId: String?,
    /** Launch origin (muzzle point). */
    val origin: SceneOffset,
    /** Launch velocity (muzzle vector, scene units/second, shooter motion included). */
    val velocity: SceneOffset,
) : BattleEvent

/**
 * A projectile reached its single terminal disposition (Unit 2). Emitted from the resolution funnel
 * ([ShotLifecycle.resolve] at impact/expiry, [ShotLifecycle.flushExpired] at termination). Exactly one
 * is emitted per [ShotFired]. [struckShipId] is null for [ShotOutcome.Miss]/[ShotOutcome.Expired].
 */
data class ShotResolved(
    val shotId: Long,
    val salvoId: Long,
    val teamId: String,
    val firingShipId: String,
    val intendedTargetId: String?,
    val struckShipId: String?,
    val outcome: ShotOutcome,
    val position: SceneOffset,
) : BattleEvent
