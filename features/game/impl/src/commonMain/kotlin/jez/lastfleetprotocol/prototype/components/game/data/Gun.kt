package jez.lastfleetprotocol.prototype.components.game.data

import com.pandulapeter.kubriko.actor.body.BoxBody
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import com.pandulapeter.kubriko.types.SceneSize
import jez.lastfleetprotocol.prototype.components.game.actors.Bullet
import jez.lastfleetprotocol.prototype.components.game.actors.BulletData
import jez.lastfleetprotocol.prototype.components.game.actors.HullCollider
import jez.lastfleetprotocol.prototype.components.game.combat.ShotLifecycle
import jez.lastfleetprotocol.prototype.components.game.utils.getRelativePoint
import jez.lastfleetprotocol.prototype.components.game.utils.rotate
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import kotlin.math.abs
import kotlin.random.Random

class Gun(
    private val turretBody: BoxBody,
    private val muzzleOffset: SceneOffset,
    private val gunData: GunData,
    private val teamId: String,
    /**
     * Returns the shooter rig's current world velocity at spawn time. Bullets
     * inherit it so the lead-aim solver in [Turret] (which works in the
     * shooter's frame) stays consistent with the absolute-frame bullet
     * trajectory. Stationary platforms can pass `{ SceneOffset.Zero }`.
     */
    private val shooterVelocity: () -> SceneOffset,
    /**
     * Draws the deterministic per-projectile RNG for each spawned [Bullet] (Phase 3 / U7, KTD8) —
     * the battle's `CombatRandom.nextProjectileRandom`, threaded down from the owning ship. Called
     * exactly once per shot, in spawn order, so a fixed battle seed replays identically. Defaults to
     * `{ Random.Default }` for unseeded fixtures / ambient fire.
     */
    private val nextProjectileRandom: () -> Random = { Random.Default },
    /**
     * Autonomous Combat Foundation / U2: the durable shot intent this gun stamps onto every round it
     * fires. [firingShipId] is the owning ship's battle-stable id; [intendedTargetId] is read live at
     * spawn (the turret's current target id, or null). Threaded down from the owning [Ship] via the
     * [jez.lastfleetprotocol.prototype.components.game.actors.Turret]. Defaults keep unseeded fixtures
     * and ambient mounts free of any recorded intent.
     */
    private val firingShipId: String = "",
    private val intendedTargetId: () -> String? = { null },
    /**
     * Autonomous Combat Foundation / U12 (R13): the discounted expected damage this shot will
     * contribute against its intended target, read live at spawn (the owning [Turret] computes it
     * from observable target state via `TargetSuitability.expectedDeposit`). Recorded in the
     * team-local `FireReservationLedger` at the fire funnel. Defaults to `{ 0f }` — unarmed fixtures,
     * ambient mounts, and the disabled-reservation ablation reserve nothing.
     */
    private val reservedDamage: () -> Float = { 0f },
) {

    enum class Condition {
        READY,
        TARGETING,
        START_BURST,
        FIRING,
        CYCLING,
        EMPTY_MAG,
        LOADING,
    }

    var angleToTarget: AngleRadians? = null
    private var condition: Condition = Condition.READY
    private var fireCycleMillis: Int = 0
    private val magazine = Magazine(gunData.magazineCapacity, gunData.reloadMilliseconds)
    private var burstCounter: Int = gunData.shotsPerBurst

    /**
     * U2: the salvo id shared by every round of the current burst — a "salvo" is one gun burst.
     * Allocated fresh in [startBurst]; `-1` before the first burst (no shots fired yet).
     */
    private var currentSalvoId: Long = -1L

    /**
     * Spinal-Weapons U4a (R4): AI-visible magazine state for the attack-run timing predicate (U4).
     * [roundsRemaining] is the current magazine count; [remainingRearmMs] is the ms left on an
     * in-progress rearm (0 when not rearming). Read-only — the AI observes, it does not mutate here.
     */
    val roundsRemaining: Int get() = magazine.rounds

    val remainingRearmMs: Int get() = if (condition == Condition.LOADING) magazine.remainingRearmMs else 0

    /** True while the magazine is refilling (auto after empty, or a commanded [beginPrematureRearm]). */
    val isRearming: Boolean get() = condition == Condition.LOADING

    /**
     * Spinal-Weapons U4a (R4): begin rearming *now* with a partially-spent magazine — the attack
     * craft rearms on the way out (BREAK) regardless of rounds left. Duration is proportional to the
     * rounds *spent* (a full magazine's worth = [GunData.reloadMilliseconds]); unspent rounds are
     * kept and never block or lengthen the refill, which tops the magazine back up to capacity.
     *
     * No-op when already rearming (idempotent for a per-frame BREAK command) or when the magazine is
     * full (nothing spent). Interrupts an in-progress burst — intended: BREAK abandons the pass.
     */
    fun beginPrematureRearm() {
        if (condition == Condition.LOADING) return
        magazine.beginPrematureRearm()
        if (magazine.isRearming) {
            fireCycleMillis = 0
            condition = Condition.LOADING
        }
    }

    private fun spawnBullet(
        actorManager: ActorManager,
    ) {
        val muzzleVelocity = SceneOffset(
            gunData.projectileStats.speed.sceneUnit,
            0.sceneUnit
        ).rotate(turretBody.rotation)
        // Bullets inherit shooter velocity. Pairs with the shooter-frame
        // lead-aim solver in Turret — without inheritance, the muzzle vector
        // would be a frame mismatch and shots would lag the firing ship.
        val origin = turretBody.getRelativePoint(muzzleOffset)
        val launchVelocity = muzzleVelocity + shooterVelocity()
        // U2: register the shot at the single firing funnel — this emits ShotFired and returns the
        // durable handle the Bullet advances + resolves. Salvo id is the current burst's.
        val shot = ShotLifecycle.fire(
            salvoId = currentSalvoId,
            firingShipId = firingShipId,
            teamId = teamId,
            intendedTargetId = intendedTargetId(),
            origin = origin,
            velocity = launchVelocity,
            reservedDamage = reservedDamage(),
        )
        val bullet = Bullet(
            initialPosition = origin,
            initialRotation = turretBody.rotation,
            initialVelocity = launchVelocity,
            bulletData = BulletData(
                bulletSize = SceneSize(10.sceneUnit, 10.sceneUnit)
            ),
            projectileStats = gunData.projectileStats,
            teamId = teamId,
            collidableTypes = listOf(HullCollider::class),
            random = nextProjectileRandom(),
            shot = shot,
        )
        actorManager.add(bullet)
    }

    fun update(deltaTimeInMilliseconds: Int, actorManager: ActorManager) {
        when (condition) {
            Condition.READY -> if (isMagEmpty()) {
                condition = Condition.EMPTY_MAG
            } else if (angleToTarget != null) {
                condition = Condition.TARGETING
            }

            Condition.TARGETING -> {
                val currentTarget = angleToTarget
                if (isMagEmpty()) {
                    condition = Condition.EMPTY_MAG
                } else if (currentTarget == null) {
                    condition = Condition.READY
                } else if (isAligned()) {
                    condition = Condition.START_BURST
                }
            }

            Condition.START_BURST -> startBurst()
            Condition.FIRING -> fire(actorManager)
            Condition.CYCLING -> cycle(deltaTimeInMilliseconds)
            Condition.EMPTY_MAG -> beginReload()
            Condition.LOADING -> updateReload(deltaTimeInMilliseconds)
        }
    }

    private fun isMagEmpty() = magazine.isEmpty()

    private fun startBurst() {
        if (angleToTarget == null) {
            condition = Condition.READY
        } else {
            burstCounter = gunData.shotsPerBurst
            // U2: a new burst is a new salvo — every round it fires shares this id.
            currentSalvoId = ShotLifecycle.newSalvoId()
            condition = Condition.FIRING
        }
    }

    private fun fire(actorManager: ActorManager) {
        if (isMagEmpty()) {
            condition = Condition.EMPTY_MAG
            return
        }
        magazine.spend()
        burstCounter -= 1
        fireCycleMillis += if (burstCounter > 0) {
            gunData.burstCycleMilliseconds
        } else {
            gunData.cycleMilliseconds
        }
        condition = Condition.CYCLING
        spawnBullet(actorManager)
    }

    private fun cycle(deltaTimeInMilliseconds: Int) {
        if (isMagEmpty()) {
            condition = Condition.EMPTY_MAG
            return
        }
        fireCycleMillis -= deltaTimeInMilliseconds
        if (fireCycleMillis <= 0) {
            condition = if (burstCounter > 0) {
                Condition.FIRING
            } else {
                Condition.START_BURST
            }
        }
    }

    private fun beginReload() {
        magazine.beginFullRearm()
        fireCycleMillis = 0
        condition = Condition.LOADING
    }

    private fun updateReload(deltaTimeInMilliseconds: Int) {
        if (magazine.tickRearm(deltaTimeInMilliseconds)) {
            condition = Condition.READY
        }
    }

    private fun isAligned() =
        angleToTarget?.let {
            val normalized = it.normalized
            val wrappedAround = abs(Math.PI.toFloat() * 2f - normalized)
            normalized.rad < gunData.aimTolerance || wrappedAround.rad < gunData.aimTolerance
        } ?: false
}
