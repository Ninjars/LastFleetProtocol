package jez.lastfleetprotocol.prototype.components.game.actors

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.body.BoxBody
import com.pandulapeter.kubriko.helpers.extensions.angleTowards
import com.pandulapeter.kubriko.helpers.extensions.deg
import com.pandulapeter.kubriko.helpers.extensions.get
import com.pandulapeter.kubriko.helpers.extensions.length
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.rotateTowards
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import com.pandulapeter.kubriko.types.SceneSize
import jez.lastfleetprotocol.prototype.components.game.ai.TargetSuitability
import jez.lastfleetprotocol.prototype.components.game.combat.LeadAim
import jez.lastfleetprotocol.prototype.components.game.data.DrawOrder
import jez.lastfleetprotocol.prototype.components.game.data.Gun
import jez.lastfleetprotocol.prototype.components.game.managers.Phase2AblationConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.effectiveRangeM
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Turret size in scene units (isoceles triangle half-dimensions).
 * Length = apex to base centre; width = half the base width.
 */
private const val TURRET_HALF_LENGTH = 16f
private const val TURRET_HALF_WIDTH = 8f

class Turret(
    parent: Parent,
    offsetFromParentPivot: SceneOffset,
    private val gunData: GunData,
    val teamId: String,
    private val rotationSpeed: AngleRadians = gunData.traverseDegPerSec.deg.rad,
    /**
     * Whether this turret's backing [jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType.WEAPON]
     * module is online (Phase 3 / U6, R6). The owning [Ship] supplies a closure over the linked
     * weapon system's state; while it returns `false` (module disabled or destroyed) the turret
     * ceases fire and tracking. Unlike [firingEnabled] — a one-way latch flipped at the lifecycle
     * exit from `Active` — this is re-evaluated every frame, so a weapon that damage control brings
     * back online (U8) resumes firing on its own. Defaults to always-operational for unarmed mounts
     * and test fixtures with no linked module.
     */
    private val weaponModuleOperational: () -> Boolean = { true },
    /**
     * Draws the deterministic per-projectile RNG for each shot (Phase 3 / U7, KTD8) — passed straight
     * through to the [Gun]. Supplied by the owning [Ship] from the battle's `CombatRandom`; defaults
     * to `{ Random.Default }` for test fixtures and unarmed mounts.
     */
    private val nextProjectileRandom: () -> Random = { Random.Default },
    /**
     * Spinal-Weapons U1 (R1): the mount's firing arc, in radians and in the same
     * turret-relative-to-hull-forward frame as [currentRotation]. [minArc]/[maxArc] are signed
     * offsets about [defaultFacing] (min ≤ max, e.g. ∓2.5° on a spinal mount). When **both** are
     * non-null the turret's traverse is clamped into the arc and firing is gated to it — widened by
     * the target's angular half-extent (the hull-tolerant gate, C1). When either is null the turret
     * keeps today's free 360° traverse and range-only fire gate, so the default fleet (which authors
     * no arcs) stays byte-identical.
     */
    private val defaultFacing: Float = 0f,
    private val minArc: Float? = null,
    private val maxArc: Float? = null,
    /**
     * Autonomous Combat Foundation / U2: the owning ship's battle-stable id, stamped onto every shot
     * this turret's [Gun] fires (durable shot intent). Defaults blank for unarmed mounts / fixtures.
     */
    private val firingShipId: String = "",
) : Child(
    parent = parent,
    offsetFromParentPivot = offsetFromParentPivot,
) {
    /** True iff this mount has a bounded firing arc (both edges authored). */
    private val hasArc: Boolean = minArc != null && maxArc != null

    /**
     * Read-only arc geometry, surfaced for the arc/facing debug overlay (Turret-Arcs U1b). Same
     * hull-relative frame the turret traverses in: [arcDefaultFacing] is the mount's rest bearing,
     * [arcMinOffset]/[arcMaxOffset] the signed traverse edges about it (both null = free 360°), and
     * [turretFacingRad] the live hull-relative facing the overlay draws its tick from. These are the
     * existing Spinal-Weapons U1 fields, not a new arc model — the overlay only reads them.
     */
    internal val arcDefaultFacing: Float get() = defaultFacing
    internal val arcMinOffset: Float? get() = minArc
    internal val arcMaxOffset: Float? get() = maxArc
    internal val turretFacingRad: Float get() = currentRotation.raw
    /**
     * Shooter rig — read for velocity (lead-aim relative motion + bullet
     * inheritance at spawn). Same instance the [Child] base captures privately;
     * we keep our own reference because [Child.parent] isn't exposed.
     */
    private val shooter: Parent = parent

    private lateinit var actorManager: ActorManager

    private var currentRotation: AngleRadians = AngleRadians.Zero

    override val body = BoxBody()

    var target: Targetable? = null

    /**
     * Cached at construction from this turret's `gunData.projectileStats.effectiveRangeM()`.
     * Item C unit 4: turrets only fire when target is within this range; outside,
     * they still rotate-toward-target for visual feedback. `ProjectileStats` is an
     * immutable `@Serializable` data class, so the cache is stable for the turret's
     * lifetime.
     *
     * `internal` — read by `Ship.maxTurretEffectiveRangeM()` (same module) so AI
     * modules can derive their orbit-engagement distance from the ship's actual
     * weapon reach rather than a global hardcode (item C unit 6). External callers
     * should go through `Ship.maxTurretEffectiveRangeM()` rather than reading this
     * directly.
     */
    internal val effectiveRangeM: Float = gunData.projectileStats.effectiveRangeM()

    /**
     * The mounted weapon's projectile stats (damage, AP, ammo type, drag), `internal` for the U6
     * target-suitability scorer (`TargetSuitability`) — a ship reads its own turrets' shell profiles
     * to prefer targets each weapon can actually damage. External callers should not read this.
     */
    internal val projectileStats get() = gunData.projectileStats

    /**
     * When false, [update] short-circuits: target is dropped, aim angle is cleared,
     * and the gun stops firing. Set by the parent [Ship] synchronously at the
     * lifecycle transition out of `Active` — avoids the ActorManager child-update
     * ordering race on the frame the Keel dies. See Slice B Unit 3 Approach.
     *
     * Turret doesn't self-check parent state (it only sees the generic [Parent] interface);
     * instead, Ship is the authority and pushes the flag down.
     */
    private var firingEnabled: Boolean = true

    fun setFiringEnabled(enabled: Boolean) {
        firingEnabled = enabled
        if (!enabled) {
            target = null
            currentAimPoint = null
            gun.angleToTarget = null
        }
    }

    /**
     * Last lead-aim point computed in [update]. Null when the turret has no
     * valid target. Read by `DebugVisualiser` to draw a cross + line per
     * turret without re-running the lead solver.
     */
    internal var currentAimPoint: SceneOffset? = null
        private set

    /**
     * Spinal-Weapons U4a (R4): magazine/rearm state of the backing [Gun], surfaced for the attack-run
     * timing predicate (U4) and the AI's premature-rearm command on BREAK. Read via the owning [Ship]
     * for the primary spinal mount; see `Ship.primarySpinalRoundsRemaining`.
     */
    internal val roundsRemaining: Int get() = gun.roundsRemaining
    internal val remainingRearmMs: Int get() = gun.remainingRearmMs
    internal fun beginRearm() = gun.beginPrematureRearm()

    /** Whether the backing weapon module is currently operational (U4: attack runs hold if offline). */
    internal fun isOperational(): Boolean = weaponModuleOperational()

    private val gun: Gun by lazy {
        Gun(
            // Spawn from the turret's mount point itself — the old forward
            // TURRET_HALF_LENGTH nudge aligned the muzzle with the literal turret
            // triangle, which no longer renders. Trajectory separation between a
            // ship's guns now comes from their (fore/aft) mount positions, which
            // sit inside the class collision rectangle (see hullBoundsForClass).
            turretBody = body,
            muzzleOffset = SceneOffset.Zero,
            gunData = gunData,
            teamId = teamId,
            shooterVelocity = { shooter.velocity },
            nextProjectileRandom = nextProjectileRandom,
            // U2: durable shot intent. The intended target is read live at spawn — this turret's
            // current target, when it is a Ship (the only thing carrying a battle-stable id).
            firingShipId = firingShipId,
            intendedTargetId = { (target as? Ship)?.displayName },
            // U12 (R13): this shot's committed expected damage against its intended target, from
            // observable state only (mount world position + target armour class/facet/size/motion).
            // Zero when the reservation ablation is off, so the ledger stays empty and fire control
            // is byte-identical to pre-U12 — the clean baseline U15 ablates against.
            reservedDamage = {
                if (!Phase2AblationConfig.RESERVATIONS_ENABLED) {
                    0f
                } else {
                    (target as? Ship)?.let {
                        TargetSuitability.expectedDeposit(body.position, it, gunData.projectileStats)
                    } ?: 0f
                }
            },
        )
    }

    private val turretPath by lazy {
        Path().apply {
            lineTo(
                body.size.width.raw,
                body.size.height.raw / 2f,
            )
            lineTo(
                0f,
                body.size.height.raw,
            )
            close()
        }
    }

    /** Turret outline colour — light grey, distinct from both team colours. */
    private val turretColor = Color(0.8f, 0.8f, 0.8f, 0.9f)
    private val turretFillColor = Color(0.5f, 0.5f, 0.5f, 0.4f)

    override fun onAdded(kubriko: Kubriko) {
        super.onAdded(kubriko)
        actorManager = kubriko.get()
        body.size = SceneSize(
            (TURRET_HALF_LENGTH * 2).sceneUnit,
            (TURRET_HALF_WIDTH * 2).sceneUnit,
        )
        body.pivot = SceneOffset(0f.sceneUnit, body.size.height / 2f)
    }

    override fun DrawScope.draw() {
        drawPath(turretPath, turretColor, style = Stroke(width = 1.5f))
        drawPath(turretPath, turretFillColor, style = Fill)
    }

    override fun update(deltaTimeInMilliseconds: Int) {
        super.update(deltaTimeInMilliseconds)

        if (!firingEnabled) {
            // Parent ship is drifting or destroyed — do not track, rotate, or fire.
            // We still call super.update above so child-actor position-follow logic runs.
            return
        }

        if (!weaponModuleOperational()) {
            // Weapon module disabled/destroyed (U6) — silence the gun and freeze the aim, but keep
            // the current `target` so a damage-control claw-back (U8) resumes tracking next frame.
            // (Contrast setFiringEnabled, which nulls the target on the one-way lifecycle exit.)
            currentAimPoint = null
            gun.angleToTarget = null
            return
        }

        target?.let {
            if (!it.isValidTarget()) {
                target = null
                currentAimPoint = null
                return@let
            }

            // Lead-aim point accounts for the target's constant-acceleration
            // motion, the shooter's instantaneous motion (bullets inherit it
            // verbatim at spawn), and the projectile's drag-aware time-of-flight.
            // See [LeadAim] for the derivation. Velocity is read instantaneously
            // for both rigs — physics-integrated velocity is already smooth
            // frame-to-frame, so further smoothing only adds lag — but
            // acceleration is smoothed to absorb per-frame AI thrust toggling.
            val aimPoint = LeadAim.computeAimPoint(
                turretPos = body.position,
                shooterVelocity = shooter.velocity,
                targetPos = it.body.position,
                targetVelocity = it.velocity,
                targetAcceleration = it.smoothedAcceleration,
                muzzleSpeed = gunData.projectileStats.speed,
                dragK = gunData.projectileStats.dragK,
                // Same reach the range gate below uses — the solver must not lead
                // beyond where this gun can actually hit, or out-of-range targets
                // blow up the time-of-flight. See [LeadAim] "Reachability cap".
                maxReachM = effectiveRangeM,
            )
            currentAimPoint = aimPoint
            val angleToTarget = body.position.angleTowards(aimPoint)

            // Per-turret effective-range gate. Measured to the *aim point*, not
            // the target — when ships approach or recede the lead point can
            // sit meaningfully closer or further than the target itself. World
            // distance from turret to aim point equals the bullet's required
            // shooter-frame travel (the shooter-frame translation cancels with
            // the lead-aim correction terms — see [LeadAim]'s derivation), so
            // it's directly comparable to [effectiveRangeM].
            val aimDistance = (aimPoint - body.position).length().raw

            if (hasArc) {
                // Spinal-Weapons U1 (R1). Desired turret bearing relative to hull forward, as a
                // signed offset about the mount's default facing; clamp it into the arc so the
                // turret slews only to its nearest reachable bearing. Arc math lives in [TurretArc]
                // — pure, allocation-free, and unit-tested there.
                val desiredOffset = TurretArc.desiredOffset((angleToTarget - body.rotation).raw, defaultFacing)
                val clampedOffset = TurretArc.clampOffset(desiredOffset, minArc!!, maxArc!!)
                val clampedAim = (defaultFacing + clampedOffset).rad
                currentRotation = currentRotation.rotateTowards(
                    clampedAim,
                    rotationSpeed / deltaTimeInMilliseconds
                )

                // Hull-tolerant fire gate (C1): fire when in range AND the desired bearing lies
                // within the arc widened by the target's angular half-extent (+ margin) — an edge
                // shot that still clips the hull beats a held shot. The residual handed to the gun
                // is measured against the *clamped* (best in-arc) bearing, so the Gun's own
                // alignment check only opens fire once the turret has finished slewing to the edge.
                val size = it.body.size
                val halfExtent = TurretArc.angularHalfExtent(size.width.raw, size.height.raw, aimDistance)
                val withinArc = TurretArc.withinHullArc(desiredOffset, minArc, maxArc, halfExtent)
                gun.angleToTarget = if (aimDistance <= effectiveRangeM && withinArc) {
                    clampedAim - currentRotation
                } else {
                    null
                }
            } else {
                // Free-traverse mount — unchanged range-only gate (behaviour-neutral).
                val targetRotation = angleToTarget - body.rotation
                currentRotation = currentRotation.rotateTowards(
                    targetRotation,
                    rotationSpeed / deltaTimeInMilliseconds
                )
                gun.angleToTarget = if (aimDistance <= effectiveRangeM) {
                    angleToTarget - body.rotation - currentRotation
                } else {
                    null
                }
            }
        }

        if (target == null) {
            currentAimPoint = null
            gun.angleToTarget = null
            // Arc mounts return to their default facing (inside the arc); free mounts return to
            // hull-forward (0) exactly as before.
            val restAngle = if (hasArc) defaultFacing.rad else 0.rad
            currentRotation =
                currentRotation.rotateTowards(restAngle, rotationSpeed / deltaTimeInMilliseconds)
        }

        body.rotation += currentRotation
        gun.update(deltaTimeInMilliseconds, actorManager)
    }

    override val drawingOrder: Float = DrawOrder.PLAYER_TURRET
}

/**
 * Pure firing-arc math for [Turret] (Spinal-Weapons U1, R1). Extracted from the engine-coupled
 * `Turret.update` (which needs a Kubriko `ActorManager`) so the geometry can be unit-tested
 * directly, and kept allocation-free — every function returns a primitive — because it runs on the
 * per-tick hot path (`docs/ai_kubriko_constraints.md`). All angles are radians; offsets are signed
 * about the mount's `defaultFacing`, in the turret-relative-to-hull-forward frame.
 */
internal object TurretArc {
    private val PI_F = PI.toFloat()

    /**
     * Slack (radians, ~0.5°) added to the hull-tolerant fire gate so the gate and the traverse
     * clamp agree: a shot clamped to the arc edge still passes the widened-arc test.
     */
    const val GATE_MARGIN_RAD = 0.008726646f

    /** Below this turret→aim distance (scene units) the half-extent math degenerates. */
    private const val CLOSE_RANGE_EPSILON = 0.001f

    /** Normalize an angle (radians) to (−π, π]. */
    fun normalizeToPi(angle: Float): Float {
        var a = angle % (2f * PI_F)
        if (a > PI_F) a -= 2f * PI_F
        if (a <= -PI_F) a += 2f * PI_F
        return a
    }

    /**
     * Signed offset of the desired turret bearing (raw radians, relative to hull forward) from the
     * mount's [defaultFacing], normalized to (−π, π].
     */
    fun desiredOffset(desiredRelRaw: Float, defaultFacing: Float): Float =
        normalizeToPi(desiredRelRaw - defaultFacing)

    /** Clamp an arc offset into `[minArc, maxArc]` — the turret's reachable traverse. */
    fun clampOffset(offset: Float, minArc: Float, maxArc: Float): Float =
        offset.coerceIn(minArc, maxArc)

    /**
     * Whether an aim [offset] falls inside the hull-tolerant fire gate (C1): the strict arc
     * `[minArc, maxArc]` widened on each side by the target's angular [halfExtent] plus
     * [GATE_MARGIN_RAD]. When true the edge shot still clips the target hull, so it is taken.
     */
    fun withinHullArc(offset: Float, minArc: Float, maxArc: Float, halfExtent: Float): Boolean =
        offset >= minArc - halfExtent - GATE_MARGIN_RAD &&
            offset <= maxArc + halfExtent + GATE_MARGIN_RAD

    /**
     * The angular half-extent (radians) a target of bounding size [width]×[height] subtends at
     * [distanceRaw] (scene units). Uses the bounding half-diagonal — a conservative (slightly
     * generous) radius. Degenerate near-zero distance → π (the whole arc counts).
     */
    fun angularHalfExtent(width: Float, height: Float, distanceRaw: Float): Float {
        if (distanceRaw <= CLOSE_RANGE_EPSILON) return PI_F
        val halfSpan = 0.5f * sqrt(width * width + height * height)
        return atan2(halfSpan, distanceRaw)
    }
}
