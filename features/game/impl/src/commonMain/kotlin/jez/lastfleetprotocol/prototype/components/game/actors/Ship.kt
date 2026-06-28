package jez.lastfleetprotocol.prototype.components.game.actors

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.Actor
import com.pandulapeter.kubriko.actor.body.BoxBody
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.helpers.extensions.cos
import com.pandulapeter.kubriko.helpers.extensions.get
import com.pandulapeter.kubriko.helpers.extensions.length
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.helpers.extensions.sin
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import com.pandulapeter.kubriko.types.SceneSize
import jez.lastfleetprotocol.prototype.components.game.ai.AIModule
import jez.lastfleetprotocol.prototype.components.game.combat.Geometry2D
import jez.lastfleetprotocol.prototype.components.game.systems.ArmourSegment
import jez.lastfleetprotocol.prototype.components.game.systems.ArmourSegments
import jez.lastfleetprotocol.prototype.components.game.navigation.ShipNavigator
import jez.lastfleetprotocol.prototype.components.game.physics.ShipPhysics
import jez.lastfleetprotocol.prototype.components.game.render.literal.NoOpShipRenderer
import jez.lastfleetprotocol.prototype.components.game.render.literal.ShipRenderer
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.hullBoundsForClass
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * A ship in the game world. Can be player-controlled or AI-controlled depending
 * on the [aiModules] provided. Team membership is identified by [teamId], which
 * is propagated to projectiles to prevent friendly fire.
 *
 * Collision detection is handled by [HullCollider] child actors — one per hull
 * piece. Ship itself does not participate in collision; bullets hit hull colliders
 * and route damage back through [shipSystems].
 *
 * Rendered as polygon outlines (hull silhouette + nose marker), not sprites.
 */
class Ship(
    internal val spec: ShipSpec,
    initialPosition: SceneOffset,
    val teamId: String,
    val targetProvider: () -> List<Ship> = { emptyList() },
    val aiModules: List<AIModule> = emptyList(),
    initialVelocity: SceneOffset = SceneOffset.Zero,
    initialRotation: AngleRadians = AngleRadians.Zero,
    private val turretsConfig: List<TurretConfig> = emptyList(),
    val shipSystems: ShipSystems = ShipSystems(emptyList()),
    override val drawingOrder: Float = 0f,
    /**
     * Stable, human-legible identifier for this ship within a battle — e.g. `"enemy frigate 2"`
     * (Phase 3 / U2, R13). Carried on combat events so the console narration can collate every
     * module + loss line for one ship without a UUID. Assigned at spawn with a per-(team, class)
     * ordinal by `GameStateManager.createShip`; the default is a sane fallback for test fixtures
     * that construct ships directly.
     */
    val displayName: String = "$teamId ${spec.shipClass}",
    /**
     * Draws the deterministic per-projectile RNG for this ship's shots (Phase 3 / U7, KTD8) — the
     * battle's shared `CombatRandom.nextProjectileRandom`, threaded down to each [Turret]'s [Gun].
     * `GameStateManager` supplies one battle-scoped source so every shot replays for a fixed seed;
     * the default `{ Random.Default }` keeps test fixtures unseeded.
     */
    private val nextProjectileRandom: () -> Random = { Random.Default },
) : Targetable, Dynamic, Parent {

    /**
     * Three-state lifecycle replacing the Slice A `isDestroyed` flag.
     * See [ShipLifecycle] for transitions and [updateLifecycle] for the state machine.
     */
    var lifecycle: ShipLifecycle = ShipLifecycle.Active
        private set

    /**
     * Drift countdown in milliseconds for the `LiftFailed` window. Populated when
     * the ship transitions `Active → LiftFailed`, decremented each frame, and read
     * by [updateLifecycle] to decide when to move on to `Destroyed(LIFT_FAILURE)`.
     *
     * Kept as a private side-channel (rather than a data class field on
     * `LiftFailed`) so the lifecycle's identity stays stable across the drift
     * window — that's what lets the `next == lifecycle` guard in [updateLifecycle]
     * suppress the per-frame transition hook.
     *
     * `internal` so tests can observe drift progress without poking at reflection.
     */
    internal var driftRemainingMs: Int = 0
        private set

    /**
     * Fires at *every* lifecycle transition. Subscribers branch on [ShipLifecycle]
     * to distinguish observer concerns (match-tally, UI) from terminal concerns
     * (cause-tagged logging, team-list cleanup). Victory fires the instant a Keel
     * is destroyed (entry into `LiftFailed`), even though the ship's actor remains
     * in the scene during drift.
     *
     * Ship itself handles its own actor-manager removal on the `Destroyed`
     * transition — no second callback is needed for that.
     */
    var onLifecycleTransition: ((Ship, ShipLifecycle) -> Unit)? = null

    private lateinit var viewportManager: ViewportManager
    private lateinit var actorManager: ActorManager

    /**
     * Hull colliders — one per hull piece. Created at construction, added as child
     * actors. The collision shape is the simple class rectangle ([hullBoundsForClass]),
     * not the literal keel polygon, which read far too large on the radar plot
     * (Phase 1 checkpoint). The bundled fleet is keel-only, so each ship has one
     * collider; per-hull bounds for multi-hull ships are a Phase 3 concern.
     */
    private val classCollisionVertices: List<SceneOffset> =
        hullBoundsForClass(spec.shipClass).rectangleVertices()

    internal val hullColliders: List<HullCollider> = spec.hulls.map { hull ->
        HullCollider(
            parentShip = this,
            hullDefinition = hull,
            initialPosition = initialPosition,
            collisionVertices = classCollisionVertices,
        )
    }

    /** Heading indicator — small triangle at the forward-most hull vertex. */
    private val headingIndicator: HeadingIndicator = HeadingIndicator(
        parent = this,
        offsetFromParentPivot = computeNoseOffset(),
    )

    internal val turrets: List<Turret> = turretsConfig.map { tc ->
        Turret(
            parent = this,
            offsetFromParentPivot = SceneOffset(Offset(tc.offsetX, tc.offsetY)),
            gunData = tc.gunData,
            teamId = teamId,
            // U6 (R6): link the turret to its damageable WEAPON module so a disabled/destroyed
            // module silences this turret (and only this one).
            weaponModuleOperational = { isWeaponModuleOperational(tc.systemId) },
            nextProjectileRandom = nextProjectileRandom,
        )
    }

    /**
     * Whether the turret backed by [systemId] should be firing (U6, R6): its weapon module must be
     * functional. A blank id (unarmed mount / fixture) or an unresolvable one means no linked
     * module → treated as operational so legacy turrets fire exactly as before.
     */
    private fun isWeaponModuleOperational(systemId: String): Boolean =
        if (systemId.isBlank()) true
        else shipSystems.systemById(systemId)?.isFunctional ?: true

    /**
     * Item C unit 6: largest weapon's effective range across all turrets, in metres.
     * `BasicAI` derives its orbit-engagement distance from this so cruisers approach
     * to within firing range of their longest weapon, not a global hardcode.
     * Returns 0f when the ship has no turrets — caller handles the fallback.
     */
    fun maxTurretEffectiveRangeM(): Float =
        turrets.maxOfOrNull { it.effectiveRangeM } ?: 0f

    override val actors: List<Actor> = hullColliders + turrets + headingIndicator

    override var velocity: SceneOffset
        get() = physics.velocity
        set(value) {
            physics.velocity = value
        }

    /**
     * Smoothed acceleration estimate in scene-units per second². Updated each
     * frame from a single-frame velocity derivative passed through an EMA — the
     * derivative would otherwise track AI thrust toggling at frame resolution,
     * producing wildly oscillating lead points. EMA constant balances reactivity
     * (small ALPHA = lazy follow-on, ignores brief thrust pulses) against noise
     * rejection (large ALPHA = chase every frame's accel sample).
     *
     * Lead-aim reads this via [Targetable.smoothedAcceleration] for the
     * constant-acceleration motion model. The constant-velocity model that
     * preceded it consistently under-led under sustained thrust — at cruiser
     * scale, ~29m of lead-shortfall per `m/s²` of unmodeled accel.
     */
    private var prevVelocity: SceneOffset = initialVelocity
    private var smoothedAccelerationCache: SceneOffset = SceneOffset.Zero

    override val smoothedAcceleration: SceneOffset
        get() = smoothedAccelerationCache

    private fun updateAccelerationEstimate(deltaTimeInMs: Int) {
        if (deltaTimeInMs <= 0) return
        val dtSeconds = deltaTimeInMs * 0.001f
        val v = physics.velocity
        val instAccelX = (v.x.raw - prevVelocity.x.raw) / dtSeconds
        val instAccelY = (v.y.raw - prevVelocity.y.raw) / dtSeconds
        val cacheX = smoothedAccelerationCache.x.raw
        val cacheY = smoothedAccelerationCache.y.raw
        val keep = 1f - ACCELERATION_EMA_ALPHA
        smoothedAccelerationCache = SceneOffset(
            (cacheX * keep + instAccelX * ACCELERATION_EMA_ALPHA).sceneUnit,
            (cacheY * keep + instAccelY * ACCELERATION_EMA_ALPHA).sceneUnit,
        )
        prevVelocity = v
    }

    /** Current movement destination, exposed for debug visualisation. */
    var destination: SceneOffset? = null
        private set

    internal val physics: ShipPhysics = ShipPhysics(
        mass = spec.totalMass,
        initialVelocity = initialVelocity,
    )

    private val navigator: ShipNavigator = ShipNavigator()

    override val body: BoxBody = BoxBody(
        initialPosition = initialPosition,
        initialRotation = initialRotation,
    )

    override val isAlwaysActive: Boolean = true

    /** Team colour for hull fill — cyan-family for player, red-family for enemy. */
    private val teamFillColor: Color
        get() = if (teamId == TEAM_PLAYER) {
            Color(0f, 0.7f, 0.8f, 0.25f) // translucent cyan
        } else {
            Color(0.9f, 0.2f, 0.1f, 0.25f) // translucent red
        }

    private val teamStrokeColor: Color
        get() = if (teamId == TEAM_PLAYER) {
            Color(0f, 0.9f, 1f, 0.9f) // bright cyan
        } else {
            Color(1f, 0.3f, 0.2f, 0.9f) // bright red
        }

    /**
     * Pre-computed hull vertices in local space (relative to body pivot).
     * Each hull is a list of (x, y) pairs for drawing.
     * For single-hull ships (all current defaults) this is one entry.
     */
    private val hullLocalVertices: List<List<Offset>> by lazy {
        val centreOffset = hullBoundsSize.center.raw

        spec.hulls.map { hull ->
            hull.vertices.map { Offset(it.x.raw + centreOffset.x, it.y.raw + centreOffset.y) }
        }
    }

    /** Pre-computed AABB size from all hull vertices, used for body.size */
    private val hullBoundsSize: SceneSize by lazy {
        println("hullBoundsSize")
        val allVerts = spec.hulls.flatMap { hull ->
            hull.vertices.map { Offset(it.x.raw, it.y.raw) }
        }
        if (allVerts.isEmpty()) return@lazy SceneSize(10.sceneUnit, 10.sceneUnit)
        var minX = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var minY = Float.MAX_VALUE
        var maxY = Float.MIN_VALUE
        for (v in allVerts) {
            minX = min(minX, v.x)
            maxX = max(maxX, v.x)
            minY = min(minY, v.y)
            maxY = max(maxY, v.y)
        }
        SceneSize((maxX - minX).sceneUnit, (maxY - minY).sceneUnit)
    }

    /** Hull class taxonomy (fighter/frigate/cruiser/…), surfaced for radar icon dispatch (R5). */
    val shipClass: String get() = spec.shipClass

    /**
     * Renderer seam (Radar View Phase 1 / Unit 1). Unit 3 swapped the parked literal
     * hull prototype ([LiteralShipRenderer]) for [NoOpShipRenderer]: ships no longer
     * draw a literal hull; the screen-space `RadarOverlay` is the game view. The
     * literal renderer stays as parked reference code behind this seam.
     */
    private val renderer: ShipRenderer = NoOpShipRenderer

    override fun DrawScope.draw() {
        // All hull presentation (including the LiftFailed drift desaturation) lives
        // behind the renderer seam, so the bound NoOpShipRenderer costs nothing per
        // frame. Drift visibility on the radar itself is a U5 concern (statusDisabled).
        with(renderer) {
            drawShip(
                hullLocalVertices = hullLocalVertices,
                fillColor = teamFillColor,
                strokeColor = teamStrokeColor,
                isDrifting = lifecycle is ShipLifecycle.LiftFailed,
            )
        }
    }

    override fun onAdded(kubriko: Kubriko) {
        viewportManager = kubriko.get()
        actorManager = kubriko.get()
        body.size = hullBoundsSize
        body.pivot = body.size.center
    }

    override fun update(deltaTimeInMilliseconds: Int) {
        when (val lc = lifecycle) {
            is ShipLifecycle.Active -> {
                // Full control path: AI, navigation, thrust, drag, integration.
                for (ai in aiModules) {
                    ai.update(this, deltaTimeInMilliseconds)
                }
                destination = navigator.navigate(
                    movementConfig = spec.movementConfig,
                    physics = physics,
                    body = body,
                    combatTarget = combatTarget,
                    destination = destination,
                    deltaMs = deltaTimeInMilliseconds,
                )
                val result = physics.integrate(deltaTimeInMilliseconds)
                body.position += result.positionDelta
                // Rotation handled by navigator via turn-rate model (not physics-integrated)
                updateAccelerationEstimate(deltaTimeInMilliseconds)
            }

            is ShipLifecycle.LiftFailed -> {
                // Drift path: no AI, no navigation, no thrust, no turret updates. Drag
                // keeps running so the ship decelerates naturally. Countdown inside
                // updateLifecycle.
                physics.applyDrag(spec.movementConfig, body.rotation)
                val result = physics.integrate(deltaTimeInMilliseconds)
                body.position += result.positionDelta
                updateAccelerationEstimate(deltaTimeInMilliseconds)
            }

            is ShipLifecycle.Destroyed -> Unit // Actor is being / has been removed.
        }

        // Damage control (U8, R10) runs BEFORE loss evaluation (updateLifecycle) so a same-tick
        // claw-back of a disabled critical isn't pre-empted by the loss check (KTD7). Destroyed
        // systems are DC-proof, so this can never reverse a kill — it only restores recoverable
        // systems. Skipped once the ship is itself Destroyed (nothing left to service).
        if (lifecycle !is ShipLifecycle.Destroyed) {
            shipSystems.serviceDamageControl(
                teams = spec.combatStats.damageControlTeams,
                repairPerTeam = spec.combatStats.repairRatePerSecond * deltaTimeInMilliseconds * 0.001f,
            )
        }

        updateLifecycle(deltaTimeInMilliseconds)
    }

    override fun isValidTarget(): Boolean = lifecycle is ShipLifecycle.Active

    /**
     * Resolve the next lifecycle state, fire transition hooks, and tick the drift
     * countdown. Called once per frame at the end of [update].
     *
     * Transition order (reactor-priority):
     * 1. `Active` + reactor destroyed → `Destroyed(HULL)` directly (skips LiftFailed).
     * 2. `Active` + keel destroyed    → `LiftFailed` (drift window begins).
     * 3. `LiftFailed`                 → tick [driftRemainingMs]; when ≤ 0 → `Destroyed(LIFT_FAILURE)`.
     *
     * A same-frame reactor+keel double-kill lands on `Destroyed(HULL)` — no drift.
     * The `LiftFailed` state is a singleton, so within the drift window the `next`
     * value equals `lifecycle` and the transition hook is skipped — the hook only
     * fires once on entry and once on the Destroyed transition.
     */
    fun updateLifecycle(deltaTimeInMilliseconds: Int) {
        val next: ShipLifecycle? = when (lifecycle) {
            is ShipLifecycle.Active -> when {
                shipSystems.isReactorDestroyed() -> ShipLifecycle.Destroyed(DestructionCause.HULL)
                shipSystems.isKeelDestroyed() -> {
                    driftRemainingMs = DRIFT_WINDOW_MS
                    ShipLifecycle.LiftFailed
                }

                else -> null
            }

            is ShipLifecycle.LiftFailed -> {
                driftRemainingMs -= deltaTimeInMilliseconds
                if (driftRemainingMs <= 0) ShipLifecycle.Destroyed(DestructionCause.LIFT_FAILURE)
                else ShipLifecycle.LiftFailed
            }

            is ShipLifecycle.Destroyed -> null
        }

        if (next == null || next == lifecycle) return

        val previous = lifecycle
        lifecycle = next

        // Entering a non-Active state disables turret firing synchronously. This
        // sidesteps the Kubriko ActorManager child-update-ordering race — a turret
        // update scheduled for the same frame as the parent's transition won't see
        // the stale `Active` state.
        if (previous is ShipLifecycle.Active && next !is ShipLifecycle.Active) {
            for (turret in turrets) turret.setFiringEnabled(false)
        }

        try {
            onLifecycleTransition?.invoke(this, next)
        } catch (t: Throwable) {
            // A throwing subscriber must not leave a ghost actor in the scene nor
            // skip match-result cleanup for downstream transitions. Log and fall
            // through to actor removal below.
            println("[ship] onLifecycleTransition threw: $t")
        }

        if (next is ShipLifecycle.Destroyed) {
            // Self-cleanup from the scene. `actorManager` is set in onAdded; unit
            // tests drive the lifecycle directly without a Kubriko harness, so
            // guard the side-effect.
            if (::actorManager.isInitialized) actorManager.remove(this)
        }
    }

    /**
     * Squadron-scoped target constraint (Unit 5, R7/R10). [targetProvider] is bound **once** at
     * construction as a closure over the whole opposing team and is awkward to re-point, so the
     * focus-fire seam is a separate mutable field the squadron tick SETS (only when the focus
     * designation changes — not every frame) and [BasicAI] EVALUATES against each candidate before
     * picking nearest.
     *
     * Defaults to [TargetFilter.All] (identity), so autonomous globally-nearest selection (R10) is
     * the untouched baseline. Focus-fire narrows it to a concrete set of enemy ships; when that set
     * empties (designated target destroyed) the tick resets it back to [TargetFilter.All] →
     * autonomous nearest resumes. Kept allocation-free in the hot loop: the filter holds an
     * immutable reference set and [TargetFilter.allows] is a cheap membership test, so
     * `BasicAI.findNearestValidTarget` allocates nothing per frame.
     */
    var targetFilter: TargetFilter = TargetFilter.All

    /** The ship's current combat target, used for facing between manoeuvres. */
    var combatTarget: Targetable? = null
        private set

    fun setTarget(mobile: Targetable?) {
        combatTarget = mobile
        for (turret in turrets) {
            turret.target = mobile
        }
    }

    fun moveTo(destination: SceneOffset) {
        this.destination = destination
    }

    /** Test whether a scene-space point is inside any of this ship's hull polygons. */
    fun isPointInHull(point: SceneOffset): Boolean =
        hullColliders.any { it.collisionMask.isSceneOffsetInside(point) }

    /**
     * Persistent per-perimeter armour segments in the canonical frame (Phase 3 / U5 + U7): one set
     * built from every hull piece's faithful polygon + its directional armour. Combat (the area
     * burst, AP no-fuse, HE strip) weakens these; the resolver reads the struck segment's current
     * armour. Empty for hull-less / unreconciled fixtures.
     */
    internal val armourSegments: ArmourSegments = ArmourSegments(
        spec.hulls.flatMap { hull ->
            ArmourSegments.fromHullPolygon(hull.canonicalVertices, hull.armour).segments
        },
    )

    /**
     * Map a world-space point into this ship's canonical ship-local frame (U7): translate by the
     * ship centre and apply the inverse hull rotation (+X = forward). The canonical hull polygon,
     * module `bounds`, and [armourSegments] all live in this frame, so a world impact maps straight
     * onto them.
     */
    fun worldToCanonicalLocal(world: SceneOffset): SceneOffset {
        val dx = world.x.raw - body.position.x.raw
        val dy = world.y.raw - body.position.y.raw
        val c = body.rotation.cos
        val s = body.rotation.sin
        // Inverse rotation (rotate by −θ): x' = dx·c + dy·s, y' = −dx·s + dy·c.
        return SceneOffset((dx * c + dy * s).sceneUnit, (-dx * s + dy * c).sceneUnit)
    }

    /**
     * The precise inner-hull gate (U7): true only if [world] lands inside the faithful hull polygon,
     * not merely the broad-phase class rectangle. A projectile that clears the rectangle collider
     * but fails this flies through unaffected — the rectangle's slop never manufactures a hit.
     * Falls back to the rectangle test for unreconciled fixtures (no canonical polygon).
     */
    fun isWorldPointInFaithfulHull(world: SceneOffset): Boolean {
        val local = worldToCanonicalLocal(world)
        val reconciled = spec.hulls.filter { it.canonicalVertices.isNotEmpty() }
        if (reconciled.isEmpty()) return isPointInHull(world)
        return reconciled.any { Geometry2D.pointInPolygon(local.x.raw, local.y.raw, it.canonicalVertices) }
    }

    /**
     * The external armour segment a [world] impact struck — the one whose edge is nearest the
     * contact point in the canonical frame (U7). Feeds the resolver the true struck-facing armour
     * (current, weakened) and its outward normal, replacing the bullet-to-centre normal guess.
     */
    fun struckSegmentFor(world: SceneOffset): ArmourSegment? =
        armourSegments.nearestExternal(worldToCanonicalLocal(world))

    /**
     * Find the forward-most hull vertex (+X in ship-local space) and return it
     * as a SceneOffset from the ship's pivot. Used to position the [HeadingIndicator].
     */
    private fun computeNoseOffset(): SceneOffset {
        val allVertices = spec.hulls.flatMap { it.vertices }
        return if (allVertices.isNotEmpty()) {
            allVertices.maxBy { it.x.raw }
        } else {
            SceneOffset.Zero
        }
    }

    companion object {
        const val TEAM_PLAYER = "player"
        const val TEAM_ENEMY = "enemy"

        /**
         * Drift window after Keel destruction before the ship is removed from the scene.
         * Tuneable in playtest — starting value per Slice B plan's Deferred to Implementation.
         */
        const val DRIFT_WINDOW_MS = 3000

        /**
         * Smoothing factor applied to single-frame acceleration samples to feed
         * [smoothedAcceleration]. 0.05 puts the EMA half-life around 14 frames
         * (~230ms at 60fps). Tuned conservatively because the lead-aim model
         * scales acceleration into aim-point shift via `0.5·a·t²` — at typical
         * cruiser flight times (~5s) a single-frame accel spike of `Δa` shows
         * up as a `12.5·α·Δa` aim wobble, so cutting `α` proportionally
         * reduces visible aim-cross jitter when the navigator transitions
         * between cruise and brake. Real sustained acceleration changes still
         * track within ~250ms — well under typical engagement timescales.
         */
        private const val ACCELERATION_EMA_ALPHA = 0.05f
    }
}

/**
 * The squadron-scoped target constraint a [Ship] applies on top of its [Ship.targetProvider]
 * before picking the nearest valid target (Unit 5, R7/R10). Modelled as a small sealed type so
 * [jez.lastfleetprotocol.prototype.components.game.ai.BasicAI] branches through one cheap
 * membership test and never allocates per frame.
 *
 * The squadron tick SETS this only when the focus-fire designation changes; the per-frame
 * fire-control loop only READS it via [allows].
 */
sealed interface TargetFilter {

    /** Whether [candidate] is an admissible target under this filter. Allocation-free. */
    fun allows(candidate: Ship): Boolean

    /**
     * Identity filter — the autonomous-nearest baseline (R10). The whole opposing team is
     * admissible; focus-fire is not constraining selection.
     */
    data object All : TargetFilter {
        override fun allows(candidate: Ship): Boolean = true
    }

    /**
     * Focus-fire (R7): only the [allowed] enemy ships are admissible; [BasicAI] then picks the
     * nearest *among them* (so a focused enemy squadron naturally re-picks the nearest surviving
     * member each retarget tick). [allowed] is an immutable set captured by the squadron tick when
     * focus changes; resolving an empty set is the tick's signal to reset back to [All]
     * (designated target destroyed → autonomous nearest). [allows] is a hash-set membership test.
     */
    data class OnlyTheseShips(val allowed: Set<Ship>) : TargetFilter {
        override fun allows(candidate: Ship): Boolean = candidate in allowed
    }
}
