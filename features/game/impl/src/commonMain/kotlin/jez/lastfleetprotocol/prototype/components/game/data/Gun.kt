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
    private var reloadCycleMillis: Int = 0
    private var magazine: Int = gunData.magazineCapacity
    private var burstCounter: Int = gunData.shotsPerBurst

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
        val bullet = Bullet(
            initialPosition = turretBody.getRelativePoint(muzzleOffset),
            initialRotation = turretBody.rotation,
            initialVelocity = muzzleVelocity + shooterVelocity(),
            bulletData = BulletData(
                bulletSize = SceneSize(10.sceneUnit, 10.sceneUnit)
            ),
            projectileStats = gunData.projectileStats,
            teamId = teamId,
            collidableTypes = listOf(HullCollider::class),
            random = nextProjectileRandom(),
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

    private fun isMagEmpty() = magazine <= 0

    private fun startBurst() {
        if (angleToTarget == null) {
            condition = Condition.READY
        } else {
            burstCounter = gunData.shotsPerBurst
            condition = Condition.FIRING
        }
    }

    private fun fire(actorManager: ActorManager) {
        if (isMagEmpty()) {
            condition = Condition.EMPTY_MAG
            return
        }
        magazine -= 1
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
        reloadCycleMillis = gunData.reloadMilliseconds
        fireCycleMillis = 0
        condition = Condition.LOADING
    }

    private fun updateReload(deltaTimeInMilliseconds: Int) {
        reloadCycleMillis -= deltaTimeInMilliseconds
        if (reloadCycleMillis <= 0) {
            magazine = gunData.magazineCapacity
            reloadCycleMillis = 0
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
