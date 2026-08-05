package jez.lastfleetprotocol.prototype.components.game.actors

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.body.BoxBody
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.actor.traits.Visible
import com.pandulapeter.kubriko.collision.Collidable
import com.pandulapeter.kubriko.collision.CollisionDetector
import com.pandulapeter.kubriko.collision.mask.CircleCollisionMask
import com.pandulapeter.kubriko.helpers.extensions.cos
import com.pandulapeter.kubriko.helpers.extensions.get
import com.pandulapeter.kubriko.helpers.extensions.maxDimension
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.helpers.extensions.sin
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import com.pandulapeter.kubriko.types.SceneSize
import jez.lastfleetprotocol.prototype.components.game.combat.AreaBurst
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactOutcome
import jez.lastfleetprotocol.prototype.components.game.combat.InFlightShot
import jez.lastfleetprotocol.prototype.components.game.combat.KineticImpactResolver
import jez.lastfleetprotocol.prototype.components.game.combat.ShotLifecycle
import jez.lastfleetprotocol.prototype.components.game.combat.ShotOutcome
import jez.lastfleetprotocol.prototype.components.game.combat.impactEventFor
import jez.lastfleetprotocol.prototype.components.game.combat.systemStateChangeEvents
import jez.lastfleetprotocol.prototype.components.game.data.DrawOrder
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import jez.lastfleetprotocol.prototype.components.game.managers.AudioManager
import jez.lastfleetprotocol.prototype.components.game.systems.ArmourSegment
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.reflect.KClass

data class BulletData(
    val bulletSize: SceneSize,
)

internal class Bullet(
    initialPosition: SceneOffset,
    initialRotation: AngleRadians,
    initialVelocity: SceneOffset,
    private val bulletData: BulletData,
    val projectileStats: ProjectileStats,
    val teamId: String,
    override val collidableTypes: List<KClass<out Collidable>>,
    /**
     * Deterministic per-projectile RNG (Phase 3 / U7, KTD8). Created once at spawn from the battle's
     * [jez.lastfleetprotocol.prototype.components.game.combat.CombatRandom] so the whole resolution —
     * to-hit, ricochet, AP variance, HE pierce depth — replays identically for a fixed battle seed.
     * Defaults to [Random.Default] for unseeded callers (test fixtures, ambient fire).
     */
    private val random: Random = Random.Default,
    /**
     * Autonomous Combat Foundation / U2: this projectile's durable shot-lifecycle handle from
     * [ShotLifecycle.fire] (firing ship id, salvo id, intended-target id, launch geometry). The
     * projectile advances its live trajectory on the handle each frame so the registry's threat
     * evaluation reads observable world state, and resolves it **exactly once** at impact/expiry.
     * Null for unseeded fixtures / ambient fire that never registered a shot — every lifecycle call
     * is then a safe no-op.
     */
    private val shot: InFlightShot? = null,
) : Visible, Dynamic, CollisionDetector {
    override val isAlwaysActive: Boolean = true
    private var remainingLifetimeMs: Int = projectileStats.lifetimeMs

    /**
     * U2: set when a to-hit roll missed the *intended* target (evasion dodge). At expiry it
     * distinguishes [ShotOutcome.Miss] (was aimed at intended and dodged) from [ShotOutcome.Expired]
     * (ran out without ever engaging its intended target).
     */
    private var missedIntended: Boolean = false

    /**
     * Mutable per-frame velocity. Item C unit 2: decays each frame under drag
     * when [ProjectileStats.dragK] is positive. The constructor parameter
     * [initialVelocity] is the muzzle vector; subsequent frames mutate this var.
     * Readable (write stays private) so the radar overlay can derive blip tails
     * from current velocity (Radar View Phase 1 / U4, R9).
     */
    var velocity: SceneOffset = initialVelocity
        private set

    /** Cached muzzle speed for drag math + currentPenetration scaling. */
    private val muzzleSpeed: Float = sqrt(
        initialVelocity.x.raw * initialVelocity.x.raw +
            initialVelocity.y.raw * initialVelocity.y.raw,
    )

    /**
     * Drag-aware penetration value. Item C unit 2: at the muzzle this equals
     * [ProjectileStats.armourPiercing]; decays linearly with `currentSpeed / muzzleSpeed`.
     * Threaded into [KineticImpactResolver.resolve] at hit time so drag-aware
     * penetration reaches the hit path during C (not just E).
     */
    private var currentPenetration: Float = projectileStats.armourPiercing

    /**
     * Ships this projectile has already rolled to-hit against (Phase 3 / U7). To-hit is rolled **once
     * per ship**: Kubriko re-tests collisions every frame the masks overlap (not just on enter, see
     * `CollisionManagerImpl`), so without this latch a shell lingering inside a hull would re-roll
     * each frame — inflating hit chance and making the seeded RNG draw-count framerate-dependent
     * (breaking KTD8 replay). A shell that misses one ship may still strike *others*; a precise-hull
     * fly-through deliberately does NOT mark the ship (no roll happened), so a ship that later moves
     * onto a still-flying shell can still be struck.
     */
    private val rolledAgainstShips = mutableSetOf<Ship>()
    override val body = BoxBody(
        initialPosition = initialPosition,
        initialRotation = initialRotation,
        initialSize = bulletData.bulletSize,
    )
    private val radius = bulletData.bulletSize.maxDimension / 2f
    override val collisionMask = CircleCollisionMask(
        initialRadius = radius,
        initialPosition = body.position,
    )
    private lateinit var actorManager: ActorManager
    private lateinit var audioManager: AudioManager
    private lateinit var stateManager: StateManager
    private lateinit var viewportManager: ViewportManager

    override val drawingOrder = DrawOrder.BULLET

    override fun onAdded(kubriko: Kubriko) {
        actorManager = kubriko.get()
        audioManager = kubriko.get()
        stateManager = kubriko.get()
        viewportManager = kubriko.get()
    }

    override fun update(deltaTimeInMilliseconds: Int) {
        if (!stateManager.isRunning.value) return

        val dtSeconds = deltaTimeInMilliseconds * 0.001f

        // Item C unit 2 — apply exponential drag when configured. The exp form is
        // numerically stable at any dt (never produces a negative-velocity sign flip
        // that the naive `velocity *= (1 - k * dt)` form would on slow frames).
        if (projectileStats.dragK > 0f) {
            val decay = exp(-projectileStats.dragK * dtSeconds)
            velocity = SceneOffset(
                (velocity.x.raw * decay).sceneUnit,
                (velocity.y.raw * decay).sceneUnit,
            )
        }

        // Compute current speed once; both penetration scaling and the
        // velocity-threshold expiration check read it.
        val currentSpeed = if (muzzleSpeed > 0f) {
            sqrt(velocity.x.raw * velocity.x.raw + velocity.y.raw * velocity.y.raw)
        } else {
            0f
        }

        // currentPenetration tracks the velocity ratio. At the muzzle this equals
        // projectileStats.armourPiercing; decays linearly with speed.
        currentPenetration = if (muzzleSpeed > 0f) {
            projectileStats.armourPiercing * (currentSpeed / muzzleSpeed)
        } else {
            projectileStats.armourPiercing
        }

        // Velocity-threshold expiration is the *primary* mechanism when drag is
        // configured. Guard on both dragK > 0 AND expirationVelocityFraction > 0
        // — if dragK is zero, velocity never decays and the threshold check would
        // never fire anyway, but the explicit guard prevents a config that has
        // expirationVelocityFraction > 0 with dragK = 0 from being silently broken.
        if (projectileStats.dragK > 0f &&
            projectileStats.expirationVelocityFraction > 0f &&
            currentSpeed < projectileStats.expirationVelocityFraction * muzzleSpeed
        ) {
            resolveExpiry()
            actorManager.remove(this)
            return
        }

        // lifetimeMs as the *secondary* safety cap — fires for legacy projectiles
        // (dragK = 0) or as a defensive ceiling for drag-aware ones that never quite
        // reach the velocity threshold.
        remainingLifetimeMs -= deltaTimeInMilliseconds
        if (remainingLifetimeMs <= 0) {
            resolveExpiry()
            actorManager.remove(this)
            return
        }

        body.position += velocity * 0.001f * deltaTimeInMilliseconds
        collisionMask.position = body.position
        // U2: advance the shot-lifecycle handle's live trajectory (observable world state) so the
        // registry's threat evaluation never has to touch the call-scoped ActorManager buffers.
        shot?.updateTrajectory(body.position.x.raw, body.position.y.raw, velocity.x.raw, velocity.y.raw)
    }

    /**
     * U2 resolution funnel for a round that ran out without a terminal hit: [ShotOutcome.Miss] if it
     * had rolled a to-hit miss against its intended target (a dodge), else [ShotOutcome.Expired].
     * Idempotent via [ShotLifecycle.resolve].
     */
    private fun resolveExpiry() {
        shot?.let {
            ShotLifecycle.resolve(
                shotId = it.shotId,
                outcome = if (missedIntended) ShotOutcome.Miss else ShotOutcome.Expired,
                struckShipId = null,
                position = body.position,
            )
        }
    }

    /**
     * U2 resolution funnel for a round whose terminal impact struck [ship] at [contactPoint]:
     * [ShotOutcome.HitIntended] when [ship] is the intended target, else [ShotOutcome.HitOther].
     */
    private fun resolveHit(ship: Ship, contactPoint: SceneOffset) {
        shot?.let {
            ShotLifecycle.resolve(
                shotId = it.shotId,
                outcome = if (ship.displayName == it.intendedTargetId) ShotOutcome.HitIntended else ShotOutcome.HitOther,
                struckShipId = ship.displayName,
                position = contactPoint,
            )
        }
    }

    override fun onCollisionDetected(collidables: List<Collidable>) {
        for (collidable in collidables) {
            val hullCollider = collidable as? HullCollider ?: continue
            val ship = hullCollider.parentShip
            if (ship.teamId == teamId) continue // Skip friendly ships
            if (!ship.isValidTarget()) continue
            // Already rolled (and missed) this ship — don't re-roll on a later overlapping frame.
            if (ship in rolledAgainstShips) continue

            val contactPoint = body.position

            // Precise inner-hull gate (Phase 3 / U7): the class-rectangle collider is only the broad
            // phase. A bullet that cleared the rectangle but misses the faithful hull flies through
            // unaffected — it is NOT consumed, so the rectangle's slop can't manufacture phantom hits.
            if (!ship.isWorldPointInFaithfulHull(contactPoint)) continue

            // The struck facing: its outward normal (ship-local) and current (weakened) armour feed
            // the resolver, replacing the old bullet-to-centre normal guess. Fall back to the hull's
            // base armour + a bullet-to-centre normal for unreconciled fixtures with no segments.
            val struckSegment: ArmourSegment? = ship.struckSegmentFor(contactPoint)
            val surfaceNormal = struckSegment
                ?.let { localNormalToWorld(it.normalX, it.normalY, ship) }
                ?: bulletToCentreNormal(ship)
            val struckArmour = struckSegment?.armour ?: hullCollider.hullDefinition.armour

            // U3 (R12) deviation geometry — all observable world state: range flown from the muzzle
            // (shot launch origin → contact), the target's characteristic size, and the target's
            // speed perpendicular to this shell's travel (the lead-error axis). Range is 0 for
            // unseeded fixtures with no shot handle, which disables deviation there (legacy path).
            val rangeM = shot?.let {
                val dx = contactPoint.x.raw - it.originX
                val dy = contactPoint.y.raw - it.originY
                sqrt(dx * dx + dy * dy)
            } ?: 0f
            val targetCrossSpeed = run {
                val svx = ship.velocity.x.raw
                val svy = ship.velocity.y.raw
                val bvx = velocity.x.raw
                val bvy = velocity.y.raw
                val blen = sqrt(bvx * bvx + bvy * bvy)
                if (blen < 1e-6f) {
                    sqrt(svx * svx + svy * svy)
                } else {
                    val ux = bvx / blen
                    val uy = bvy / blen
                    val along = svx * ux + svy * uy
                    val px = svx - along * ux
                    val py = svy - along * uy
                    sqrt(px * px + py * py)
                }
            }

            // Pass the drag-decayed `currentPenetration` (item C unit 2) so the resolver reflects
            // velocity-at-impact, and the seeded per-projectile `random` (KTD8).
            val outcome = KineticImpactResolver.resolve(
                projectile = projectileStats,
                currentPenetration = currentPenetration,
                velocity = velocity,
                surfaceNormal = surfaceNormal,
                armour = struckArmour,
                combatStats = ship.spec.combatStats,
                rangeM = rangeM,
                targetSizeM = ship.targetSizeM,
                targetCrossSpeed = targetCrossSpeed,
                random = random,
            )

            // Battle event emission (Radar View Phase 1 / U5, R10): mapped via the pure
            // `impactEventFor` (Miss → null). `BattleEvents.emit` isolates each subscriber in its own
            // try/catch, so a bad presentation consumer can never throw back into this combat path.
            impactEventFor(
                outcome = outcome,
                contactPoint = contactPoint,
                shooterTeamId = teamId,
                struckTeamId = ship.teamId,
            )?.let(BattleEvents::emit)

            // Feed the struck ship's incoming-fire tally (the squadron under-fire signal): a round
            // that reached the hull is incoming fire regardless of outcome (even a Miss means the
            // enemy is shooting at you). The bearing toward the shooter is the round's travel
            // direction; the squadron normalises the accumulated bearings into a mean threat vector.
            run {
                val vx = velocity.x.raw
                val vy = velocity.y.raw
                val len = sqrt(vx * vx + vy * vy)
                if (len > 1e-6f) ship.markIncomingFire(teamId, vx / len, vy / len)
                else ship.markIncomingFire(teamId, 0f, 0f)
            }

            when (outcome) {
                is ImpactOutcome.Miss -> {
                    // Rolled and missed: latch this ship out of future frames so it's never re-rolled,
                    // then fly on — the shell may still hit other ships. U2: a miss against the
                    // intended target marks the shot so a later expiry resolves as Miss, not Expired.
                    if (ship.displayName == shot?.intendedTargetId) missedIntended = true
                    rolledAgainstShips.add(ship)
                    continue
                }

                is ImpactOutcome.Ricochet -> {
                    resolveHit(ship, contactPoint)
                    actorManager.remove(this)
                    return
                }

                is ImpactOutcome.NoFuse -> {
                    // Surface chip + persistent facing weakening (R5) — no internal burst.
                    struckSegment?.weaken(outcome.weakenAmount)
                    applyBurst(ship, contactPoint, depth = 0f, radius = 0f, payload = outcome.surfaceDamage, armourPiercing = outcome.armourPiercing, weakenAmount = 0f)
                    resolveHit(ship, contactPoint)
                    actorManager.remove(this)
                    return
                }

                is ImpactOutcome.Overpenetrate -> {
                    // Clean through light armour — a light surface tick.
                    applyBurst(ship, contactPoint, depth = 0f, radius = 0f, payload = outcome.damage, armourPiercing = currentPenetration, weakenAmount = 0f)
                    resolveHit(ship, contactPoint)
                    actorManager.remove(this)
                    return
                }

                is ImpactOutcome.Burst -> {
                    // Always chip the entry facing too (R5); the burst itself weakens what it reaches.
                    struckSegment?.weaken(outcome.weakenAmount)
                    applyBurst(ship, contactPoint, depth = outcome.depth, radius = outcome.radius, payload = outcome.payload, armourPiercing = outcome.armourPiercing, weakenAmount = outcome.weakenAmount)
                    resolveHit(ship, contactPoint)
                    actorManager.remove(this)
                    return
                }
            }
        }
    }

    /**
     * Place an [AreaBurst] in the struck ship's canonical frame: the contact point advanced [depth]
     * metres inward along the projectile's travel direction. Snapshots system state either side of the
     * burst and emits the worsening module transitions (Phase 3 Unit 2, R13) through `BattleEvents`.
     */
    private fun applyBurst(
        ship: Ship,
        contactPoint: SceneOffset,
        depth: Float,
        radius: Float,
        payload: Float,
        armourPiercing: Float,
        weakenAmount: Float,
    ) {
        val canonicalContact = ship.worldToCanonicalLocal(contactPoint)
        val (dirX, dirY) = canonicalTravelDirection(ship)
        val spec = AreaBurst.Spec(
            centerX = canonicalContact.x.raw + dirX * depth,
            centerY = canonicalContact.y.raw + dirY * depth,
            radius = radius,
            payload = payload,
            armourPiercing = armourPiercing,
            weakenAmount = weakenAmount,
        )
        val before = ship.shipSystems.stateSnapshot()
        AreaBurst.apply(spec, ship.shipSystems, ship.armourSegments)
        systemStateChangeEvents(
            before = before,
            after = ship.shipSystems.stateSnapshot(),
            position = contactPoint,
            teamId = ship.teamId,
            shipName = ship.displayName,
        ).forEach(BattleEvents::emit)
    }

    /** Rotate a ship-local outward normal into world space by the ship's current rotation. */
    private fun localNormalToWorld(nx: Float, ny: Float, ship: Ship): SceneOffset {
        val c = ship.body.rotation.cos
        val s = ship.body.rotation.sin
        return SceneOffset((nx * c - ny * s).sceneUnit, (nx * s + ny * c).sceneUnit)
    }

    /** The projectile's unit travel direction expressed in the ship's canonical (local) frame. */
    private fun canonicalTravelDirection(ship: Ship): Pair<Float, Float> {
        val vx = velocity.x.raw
        val vy = velocity.y.raw
        val len = sqrt(vx * vx + vy * vy)
        if (len < 1e-6f) return 0f to 0f
        val c = ship.body.rotation.cos
        val s = ship.body.rotation.sin
        // Inverse ship rotation (rotate by −θ): x' = vx·c + vy·s, y' = −vx·s + vy·c.
        val ux = vx / len
        val uy = vy / len
        return (ux * c + uy * s) to (-ux * s + uy * c)
    }

    /**
     * Fallback contact normal — direction from bullet to ship centre (outward). Used only for
     * unreconciled fixtures that expose no armour segments; reconciled ships use the struck facing's
     * true normal.
     */
    private fun bulletToCentreNormal(ship: Ship): SceneOffset {
        val dx = body.position.x.raw - ship.body.position.x.raw
        val dy = body.position.y.raw - ship.body.position.y.raw
        val dist = sqrt(dx * dx + dy * dy)
        return if (dist > 1e-6f) {
            SceneOffset((dx / dist).sceneUnit, (dy / dist).sceneUnit)
        } else {
            SceneOffset(0f.sceneUnit, (-1f).sceneUnit)
        }
    }

    override fun DrawScope.draw() {
        drawCircle(
            color = Color.Yellow,
            radius = radius.raw,
            center = Offset(radius.raw, radius.raw),
        )
    }
}