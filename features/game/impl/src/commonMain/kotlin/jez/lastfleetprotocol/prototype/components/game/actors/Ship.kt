package jez.lastfleetprotocol.prototype.components.game.actors

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.Actor
import com.pandulapeter.kubriko.actor.body.BoxBody
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.helpers.extensions.angleTowards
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
import jez.lastfleetprotocol.prototype.components.game.ai.EvasionBehaviour
import jez.lastfleetprotocol.prototype.components.game.combat.AreaBurst
import jez.lastfleetprotocol.prototype.components.game.combat.LeadAim
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.Geometry2D
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.combat.ShotLifecycle
import jez.lastfleetprotocol.prototype.components.game.combat.ThreatEvaluation
import jez.lastfleetprotocol.prototype.components.game.combat.systemStateChangeEvents
import jez.lastfleetprotocol.prototype.components.game.systems.ArmourSegment
import jez.lastfleetprotocol.prototype.components.game.systems.ArmourSegments
import jez.lastfleetprotocol.prototype.components.game.navigation.ShipNavigator
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.navigation.ShipTurnRate
import jez.lastfleetprotocol.prototype.components.game.physics.ShipPhysics
import jez.lastfleetprotocol.prototype.components.game.render.literal.NoOpShipRenderer
import jez.lastfleetprotocol.prototype.components.game.render.literal.ShipRenderer
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.effectiveRangeM
import jez.lastfleetprotocol.prototype.components.gamecore.data.hullBoundsForClass
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * One ship's tally of incoming fire accumulated between squadron-tick drains ([Ship.drainIncomingFire]).
 * Plain, additive data: [hitCount] rounds arrived, and [bearingSumX]/[bearingSumY] is the sum of the
 * per-round unit bearings pointing from the ship toward each shooter (normalise for a mean threat
 * direction). Feeds the squadron's under-fire signal.
 */
data class IncomingFireSample(
    val hitCount: Int,
    val bearingSumX: Float,
    val bearingSumY: Float,
    val shooterTeamId: String,
)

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
    /**
     * Autonomous Combat Foundation / U4 (R10): this ship's **active-evasion jink phase** in radians,
     * seeded per-ship via `BattleSeeds.Consumer.EVASION` so squadron-mates weave out of unison while
     * replay stays byte-identical. Consumed only when the ship authors a non-zero evasion envelope
     * (`spec.combatStats.evasionJinkMagnitude`); the default `0f` keeps un-authored designs — and
     * every test fixture — on the exact pre-U4 steering path.
     */
    private val evasionPhase: Float = 0f,
) : Targetable, Dynamic, Parent {

    /**
     * Three-state lifecycle replacing the Slice A `isDestroyed` flag.
     * See [ShipLifecycle] for transitions and [updateLifecycle] for the state machine.
     */
    var lifecycle: ShipLifecycle = ShipLifecycle.Active
        private set

    /**
     * Drift countdown in milliseconds for the `Withdrawing` window. Populated when
     * the ship transitions `Active → Withdrawing`, decremented each frame, and read
     * by [updateLifecycle] to decide when to move on to `Destroyed(WITHDRAWN)`. A
     * recovery (`Withdrawing → Active`) leaves it stale; the next withdrawal re-seeds
     * it on entry, so a ship that recovers and later re-withdraws gets a fresh window.
     *
     * Kept as a private side-channel (rather than a data class field on
     * `Withdrawing`) so the lifecycle's identity stays stable across the drift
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
     * (cause-tagged logging, team-list cleanup). A `Withdrawing` ship still counts
     * as contesting in the match tally (it drifts on the plot); only its removal /
     * destruction, or a recovery back to `Active`, changes the tally.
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
            // Spinal-Weapons U1 (R1): the mount's firing arc (radians, hull-relative). Null arcs =
            // free 360° traverse (default fleet), so turrets stay behaviour-identical.
            defaultFacing = tc.defaultFacing,
            minArc = tc.minArc,
            maxArc = tc.maxArc,
            // U2: stamp this ship's id onto the shots the turret fires (durable shot intent).
            firingShipId = displayName,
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

    /**
     * The ship's *primary* spinal weapon (Spinal-Weapons U3, R3/C4): the authored `mountType`
     * `"spinal"` mount with the greatest effective range, ties broken by slot order (the stable
     * first-maximal from `maxByOrNull`). Null for line ships with no spinal mount. Cached at
     * construction — the turret roster is fixed for the ship's life.
     */
    private val primarySpinal: PrimarySpinal? = turrets
        .mapIndexedNotNull { i, turret ->
            val tc = turretsConfig[i]
            if (tc.isSpinal) PrimarySpinal(turret, tc.gunData, turret.effectiveRangeM) else null
        }
        .maxByOrNull { it.effectiveRangeM }

    /** Effective range (m) of the [primarySpinal], or 0 for a ship with no spinal mount. */
    fun primarySpinalEffectiveRangeM(): Float = primarySpinal?.effectiveRangeM ?: 0f

    /**
     * U3 (R3): the lead-aim solution bearing for the [primarySpinal] against the current
     * [combatTarget] — the heading the hull must hold to bring the fixed spinal onto target.
     * Null when the ship has no spinal, no valid target, or (implicitly) no firing solution.
     * Uses the same [LeadAim] solver the turrets fire with, so the hull aims where the shot lands.
     */
    fun primarySpinalAimBearing(): AngleRadians? {
        val spinal = primarySpinal ?: return null
        val target = combatTarget ?: return null
        if (!target.isValidTarget()) return null
        val aimPoint = LeadAim.computeAimPoint(
            turretPos = body.position,
            shooterVelocity = velocity,
            targetPos = target.body.position,
            targetVelocity = target.velocity,
            targetAcceleration = target.smoothedAcceleration,
            muzzleSpeed = spinal.gunData.projectileStats.speed,
            dragK = spinal.gunData.projectileStats.dragK,
            maxReachM = spinal.effectiveRangeM,
        )
        return body.position.angleTowards(aimPoint)
    }

    /**
     * Spinal-Weapons U4a (R4): primary-spinal magazine/rearm state for the attack-run timing
     * predicate (U4). [primarySpinalRoundsRemaining] = rounds left (0 if no spinal);
     * [primarySpinalRemainingRearmMs] = ms left on an in-progress rearm (0 if not rearming / none).
     * [beginPrimarySpinalRearm] commands a premature rearm on the primary spinal (no-op if none).
     */
    fun primarySpinalRoundsRemaining(): Int = primarySpinal?.turret?.roundsRemaining ?: 0

    fun primarySpinalRemainingRearmMs(): Int = primarySpinal?.turret?.remainingRearmMs ?: 0

    fun beginPrimarySpinalRearm() {
        primarySpinal?.turret?.beginRearm()
    }

    /** True iff the ship has a primary spinal mount and its weapon module is operational (U4). */
    fun isPrimarySpinalOnline(): Boolean = primarySpinal?.turret?.isOperational() == true

    /** Authored combat behaviour ("line" / "attack_run"), Spinal-Weapons U4 (C4). */
    val combatBehaviour: String get() = spec.combatBehaviour

    /**
     * Authored **default engagement posture** (Spinal-Weapons U5, R5) — this ship's ammunition-doctrine
     * fallback, used by the AI when no admiral posture is in force (bottom of the precedence chain
     * *manual order > plan directive > authored default*).
     */
    val defaultCombatPosture: EngagementPosture get() = spec.defaultCombatPosture

    /**
     * Effective turn rate (degrees/second) under the shared [ShipTurnRate] model — the same rate the
     * navigator rotates at. The attack-run AI (U4) uses it to budget alignment time in its turn-in
     * predicate. Re-derived each call because Phase-3 damage changes mass mid-battle.
     */
    fun turnRateDegPerSec(): Float = ShipTurnRate.degreesPerSecond(spec.movementConfig, physics.mass)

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

    /**
     * Characteristic target size in scene units (≈ metres): the largest hull dimension. Fed to the
     * kinetic resolver's range-dependent deviation curve (Autonomous Combat Foundation / U3, R12) —
     * a large hull is geometrically easier to hit than a small one at the same range.
     */
    internal val targetSizeM: Float
        get() = max(hullBoundsSize.width.raw, hullBoundsSize.height.raw)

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
        // All hull presentation (including the Withdrawing drift desaturation) lives
        // behind the renderer seam, so the bound NoOpShipRenderer costs nothing per
        // frame. Drift visibility on the radar itself is a U5 concern (statusDisabled).
        with(renderer) {
            drawShip(
                hullLocalVertices = hullLocalVertices,
                fillColor = teamFillColor,
                strokeColor = teamStrokeColor,
                isDrifting = lifecycle is ShipLifecycle.Withdrawing,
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
                // U2: refresh the pre-impact incoming-threat signal, then (U4, R10) apply bounded
                // active evasion as a LATERAL offset within the AI-set movement intent. The steer
                // target may be nudged sideways; `destination` — the true intent — is never replaced.
                evaluateIncomingThreat(deltaTimeInMilliseconds)
                val steerTarget = evasiveSteerTarget(destination, deltaTimeInMilliseconds)
                val navResult = navigator.navigate(
                    movementConfig = spec.movementConfig,
                    physics = physics,
                    body = body,
                    combatTarget = combatTarget,
                    destination = steerTarget,
                    deltaMs = deltaTimeInMilliseconds,
                    desiredHeading = desiredHeading,
                )
                // Preserve the true movement intent: only adopt the navigator's return (which clears
                // the destination on arrival) when no jink offset displaced the steer target — i.e.
                // the exact pre-U4 path for every non-evading ship (steer target unchanged). A live
                // jink yields a structurally different offset point, so the true destination is kept.
                destination = if (steerTarget == destination) navResult else destination
                val result = physics.integrate(deltaTimeInMilliseconds)
                body.position += result.positionDelta
                // Rotation handled by navigator via turn-rate model (not physics-integrated)
                updateAccelerationEstimate(deltaTimeInMilliseconds)
            }

            is ShipLifecycle.Withdrawing -> {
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
            // Volatile cook-off fuses (U9, R8) run AFTER DC (a destroyed volatile module is DC-proof,
            // so DC never un-primes a fuse) and BEFORE loss evaluation, so a cascade that destroys a
            // critical this frame is seen by updateLifecycle the same frame (cascade → kill).
            serviceVolatileFuses(deltaTimeInMilliseconds)
        }

        updateLifecycle(deltaTimeInMilliseconds)
    }

    // A Withdrawing ship is combat-ineffective but still a valid *target* — it can be finished off
    // for a permanent kill (R9). Destroyed is never targetable. Consumed by Bullet, BasicAI, Turret,
    // and the squadron contact/focus scans, so all of them treat withdrawal consistently.
    override fun isValidTarget(): Boolean =
        lifecycle is ShipLifecycle.Active || lifecycle is ShipLifecycle.Withdrawing

    /**
     * The capability verdict for the ship's current systems (Phase 3 / U9, R9) — the two-texture loss
     * model, independent of the current lifecycle state so both entry and recovery read it:
     *
     * - **`Destroyed(HULL)`** — a hard-critical system (reactor / main-engine / keel) is destroyed.
     *   The permanent, unrecoverable kill; a volatile cascade that destroys one lands here too. This
     *   *replaces* the old per-type reactor/keel instakills with a uniform rule.
     * - **`Withdrawing`** — the ship can't fight but isn't dead: its bridge is offline (uncommandable),
     *   or its *disabled* (recoverable) hard-criticals outnumber its damage-control teams (can't
     *   sustain). A destroyed bridge is DC-proof, so that ship never recovers and exits on the timer;
     *   a merely-disabled cause can be clawed back to `Active`.
     * - **`Active`** — fully combat-capable (or hurt within tolerance).
     *
     * Bridge is deliberately *not* a hard-critical: losing it withdraws a ship rather than blowing it
     * up (design decision, U9). Hard-critical destruction takes precedence over withdrawal.
     */
    private fun capabilityVerdict(): ShipLifecycle = when {
        shipSystems.destroyedHardCriticalCount() >= PERMANENT_KILL_DESTROYED_CRITICALS ->
            ShipLifecycle.Destroyed(DestructionCause.HULL)

        shipSystems.isBridgeOffline() ||
            shipSystems.disabledHardCriticalCount() > spec.combatStats.damageControlTeams ->
            ShipLifecycle.Withdrawing

        else -> ShipLifecycle.Active
    }

    /**
     * Resolve the next lifecycle state, fire transition hooks, and tick the drift countdown. Called
     * once per frame at the end of [update], after damage control and volatile-fuse servicing so the
     * verdict reflects same-tick claw-backs and cascades.
     *
     * Two-texture loss (U9, R9), driven by [capabilityVerdict]:
     * - `Active` → `Destroyed(HULL)` (hard-critical destroyed) or `Withdrawing` (uncommandable /
     *   can't sustain; seeds the drift window). A pristine verdict leaves it `Active` (no-op).
     * - `Withdrawing` → `Destroyed(HULL)` (finished off / cascade) | `Active` (damage control clawed
     *   it back — recovery) | tick [driftRemainingMs], and `Destroyed(WITHDRAWN)` when it reaches 0.
     *
     * `Active`/`Withdrawing` are singletons, so a no-change frame has `next == lifecycle` and the
     * transition hook is skipped — the hook fires only on genuine transitions (into Withdrawing, back
     * to Active on recovery, and on Destroyed).
     */
    fun updateLifecycle(deltaTimeInMilliseconds: Int) {
        val next: ShipLifecycle? = when (lifecycle) {
            is ShipLifecycle.Active -> when (val verdict = capabilityVerdict()) {
                is ShipLifecycle.Destroyed -> verdict
                ShipLifecycle.Withdrawing -> {
                    driftRemainingMs = DRIFT_WINDOW_MS // seed the drift window on entry.
                    ShipLifecycle.Withdrawing
                }
                // Fully capable → no change.
                else -> null
            }

            is ShipLifecycle.Withdrawing -> when (capabilityVerdict()) {
                // A hard-critical went down while withdrawing — finished off / cascade tipped it over.
                is ShipLifecycle.Destroyed -> ShipLifecycle.Destroyed(DestructionCause.HULL)
                // Damage control clawed the offending systems back within capacity — recover.
                ShipLifecycle.Active -> ShipLifecycle.Active
                // Still combat-ineffective: run the drift timer to withdrawal.
                else -> {
                    driftRemainingMs -= deltaTimeInMilliseconds
                    if (driftRemainingMs <= 0) ShipLifecycle.Destroyed(DestructionCause.WITHDRAWN)
                    else ShipLifecycle.Withdrawing
                }
            }

            is ShipLifecycle.Destroyed -> null
        }

        if (next == null || next == lifecycle) return

        val previous = lifecycle
        lifecycle = next

        // Turret firing follows the Active pivot synchronously (sidesteps the Kubriko child-update
        // ordering race): disabled the instant the ship leaves Active, re-enabled the instant damage
        // control brings it back (recovery). A turret re-enabled with a null target simply idles until
        // the ship's AI/command re-assigns one next frame.
        if (previous is ShipLifecycle.Active && next !is ShipLifecycle.Active) {
            for (turret in turrets) turret.setFiringEnabled(false)
        } else if (previous !is ShipLifecycle.Active && next is ShipLifecycle.Active) {
            for (turret in turrets) turret.setFiringEnabled(true)
        }

        // A ship that dies with a primed-but-not-yet-cooked-off volatile module still shows the
        // explosion at the kill frame (U9, R8) — its own update() will stop once it self-removes below.
        if (next is ShipLifecycle.Destroyed) emitVolatileBoomOnDeath()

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
     * Fuses in flight for volatile modules that have been destroyed but not yet cooked off (U9, R8):
     * module id → remaining fuse in ms. A short presentation delay so the explosion reads as a
     * consequence of the destruction, not simultaneous with it. Empty on the common path (no volatile
     * module destroyed), so servicing is a cheap early-out.
     */
    private val volatileFuses = mutableMapOf<String, Int>()

    /**
     * Volatile cook-off servicing (U9, R8) — run each frame from [update] between damage control and
     * loss evaluation. Lights a fuse for every newly-destroyed volatile module, ticks the lit fuses,
     * and detonates the ones that reach zero. A detonation ([detonateVolatile]) fires an intra-ship
     * [AreaBurst] which may destroy neighbouring volatile modules — those are picked up on the next
     * frame's scan, so a cascade unfolds burst-by-burst. The per-module `hasFiredVolatileBurst` latch
     * guarantees each module cooks off exactly once across frames and bursts.
     *
     * `internal` so tests can drive the fuse in isolation (mirroring [update]'s DC → fuses → loss
     * ordering) without the physics/navigation machinery.
     */
    internal fun serviceVolatileFuses(deltaTimeInMilliseconds: Int) {
        for (system in shipSystems.allSystems) {
            if (system.volatile != null && system.isDestroyed &&
                !system.hasFiredVolatileBurst && system.id !in volatileFuses
            ) {
                volatileFuses[system.id] = VOLATILE_FUSE_MS
            }
        }
        if (volatileFuses.isEmpty()) return
        // Iterate a key snapshot so detonation-time removals don't mutate under the loop.
        for (id in volatileFuses.keys.toList()) {
            val remaining = (volatileFuses[id] ?: continue) - deltaTimeInMilliseconds
            if (remaining <= 0) {
                volatileFuses.remove(id)
                detonateVolatile(id)
            } else {
                volatileFuses[id] = remaining
            }
        }
    }

    /**
     * Detonate one volatile module's cook-off (U9, R8): place an [AreaBurst] at the module's bounds
     * centroid in the canonical frame, latch it fired, emit the explosion VFX + any module-loss
     * narration the blast caused. The blast uses a near-zero armour-piercing so the density term never
     * shields an interior module (`density ≥ armourPiercing ⇒ full payload`) — it is already inside
     * the hull. No-op if the module is gone or carries no bounds.
     */
    private fun detonateVolatile(moduleId: String) {
        val system = shipSystems.systemById(moduleId) ?: return
        val v = system.volatile ?: return
        system.markVolatileFired()
        val centroid = boundsCentroid(system.spec.bounds) ?: return
        val before = shipSystems.stateSnapshot()
        AreaBurst.apply(
            AreaBurst.Spec(
                centerX = centroid.first,
                centerY = centroid.second,
                radius = v.radius,
                payload = v.strength,
                armourPiercing = VOLATILE_BURST_ARMOUR_PIERCING,
                weakenAmount = 0f,
            ),
            shipSystems,
            armourSegments,
        )
        val world = canonicalLocalToWorld(centroid.first, centroid.second)
        BattleEvents.emit(
            ImpactEvent.VolatileDetonation(
                position = world,
                teamId = teamId,
                radius = v.radius,
                shipName = displayName,
            ),
        )
        systemStateChangeEvents(
            before = before,
            after = shipSystems.stateSnapshot(),
            position = world,
            teamId = teamId,
            shipName = displayName,
        ).forEach(BattleEvents::emit)
    }

    /**
     * On the ship's own destruction, fire the explosion VFX for any volatile module that is destroyed
     * but hasn't cooked off yet (U9, R8) — so a reactor/magazine kill still *looks* like it blew up
     * even though the ship (and its `update`) is about to leave the scene. Visual only: the intra-ship
     * burst damage is moot on a ship that is being removed.
     */
    private fun emitVolatileBoomOnDeath() {
        for (system in shipSystems.allSystems) {
            val v = system.volatile ?: continue
            if (!system.isDestroyed || system.hasFiredVolatileBurst) continue
            system.markVolatileFired()
            volatileFuses.remove(system.id)
            val centroid = boundsCentroid(system.spec.bounds) ?: continue
            BattleEvents.emit(
                ImpactEvent.VolatileDetonation(
                    position = canonicalLocalToWorld(centroid.first, centroid.second),
                    teamId = teamId,
                    radius = v.radius,
                    shipName = displayName,
                ),
            )
        }
    }

    /** Centroid (mean vertex) of a canonical-frame polygon, or `null` for an empty polygon. */
    private fun boundsCentroid(bounds: List<SceneOffset>): Pair<Float, Float>? {
        if (bounds.isEmpty()) return null
        var sx = 0f
        var sy = 0f
        for (p in bounds) {
            sx += p.x.raw
            sy += p.y.raw
        }
        return (sx / bounds.size) to (sy / bounds.size)
    }

    /**
     * Inverse of [worldToCanonicalLocal]: map a canonical ship-local point back into world space —
     * rotate by the ship's heading, then translate by its centre. Used to anchor the volatile-burst
     * VFX marker (which lives in world space) at the module's location.
     */
    private fun canonicalLocalToWorld(localX: Float, localY: Float): SceneOffset {
        val c = body.rotation.cos
        val s = body.rotation.sin
        // Rotate by +θ then translate: worldX = x·c − y·s + posX, worldY = x·s + y·c + posY.
        return SceneOffset(
            (localX * c - localY * s + body.position.x.raw).sceneUnit,
            (localX * s + localY * c + body.position.y.raw).sceneUnit,
        )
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

    /**
     * The heading the AI wants the hull to hold independent of travel (Spinal-Weapons U2/U3, R2/R3):
     * set by [AIModule.update] each frame *before* [update] runs navigation, consumed by
     * [ShipNavigator.navigate] as its sole rotation target while thrust still solves position.
     * Null (a line ship, or a spinal ship outside its aim envelope) → normal heading derivation.
     */
    var desiredHeading: AngleRadians? = null
        private set

    fun setDesiredHeading(heading: AngleRadians?) {
        desiredHeading = heading
    }

    // ---- Incoming-fire accumulator (squadron under-fire signal) --------------
    // Transient per-ship tally of rounds that have arrived since the squadron layer last drained it.
    // Additive within a frame (several bullets on one frame all add), read + reset once per frame by
    // the squadron tick — so it is independent of actor-update ordering and adds no wall-clock/RNG.
    private var incomingHitCount: Int = 0
    private var incomingBearingSumX: Float = 0f
    private var incomingBearingSumY: Float = 0f
    private var incomingShooterTeamId: String = ""

    // ---- Pre-impact incoming-threat signal (Autonomous Combat Foundation / U2) ---------------
    // The complement to the impact-triggered under-fire signal above: a closed-form read of live
    // enemy projectile trajectories converging on this ship BEFORE they land, recomputed on a fixed
    // cadence (docs: prefer closed-form over per-tick loops). Exposed alongside — not replacing —
    // the impact-triggered squadron under-fire state. Unit 4 (evasion) and Unit 5 (threat-facing)
    // consume [incomingThreat]; nothing in Foundation A's tick path reads it yet, so caching it is
    // inert to the deterministic battle record (no RNG, no movement, no events).
    private var threatEvalAccumMs: Int = ShotLifecycle.THREAT_EVAL_CADENCE_MS // eval on the first Active tick
    private var cachedIncomingThreat: ThreatEvaluation = ThreatEvaluation.NONE

    /** The latest pre-impact incoming-threat readout (recomputed every [ShotLifecycle.THREAT_EVAL_CADENCE_MS]). */
    val incomingThreat: ThreatEvaluation get() = cachedIncomingThreat

    // ---- Active-evasion state (Autonomous Combat Foundation / U4, R10) --------------------------
    // Per-ship jink state carried across frames by the pure [EvasionBehaviour] policy (eased level +
    // sinusoid clock). Only advances for a ship that authored a non-zero evasion envelope; a ship
    // with a zero envelope never calls the policy, so this stays at rest and the steering path is
    // byte-identical to pre-U4.
    private var evasionState: EvasionBehaviour.State = EvasionBehaviour.State.ZERO

    /**
     * Record that a round from [shooterTeamId] arrived at this ship, travelling in world-space unit
     * direction ([travelDirX], [travelDirY]). Called from `Bullet` at impact resolution (any outcome
     * — a landed round is incoming fire whether or not it penetrated). The **bearing toward the
     * shooter** is the opposite of the round's travel direction, so we accumulate `-travelDir`; the
     * squadron normalises the sum into a mean threat bearing.
     */
    /**
     * U2: recompute the pre-impact incoming-threat signal on the fixed [ShotLifecycle.THREAT_EVAL_CADENCE_MS]
     * cadence. Closed-form over the in-flight registry (observable projectile geometry), RNG-free, and
     * caches the result — nothing consumes it in Foundation A yet, so it never perturbs the battle.
     */
    private fun evaluateIncomingThreat(deltaTimeInMilliseconds: Int) {
        threatEvalAccumMs += deltaTimeInMilliseconds
        if (threatEvalAccumMs < ShotLifecycle.THREAT_EVAL_CADENCE_MS) return
        threatEvalAccumMs = 0
        val halfDiagonal = 0.5f * sqrt(
            body.size.width.raw * body.size.width.raw + body.size.height.raw * body.size.height.raw,
        )
        cachedIncomingThreat = ShotLifecycle.evaluateThreat(
            teamId = teamId,
            posX = body.position.x.raw,
            posY = body.position.y.raw,
            radius = halfDiagonal,
        )
    }

    /**
     * U4 (R10): the steer target the navigator should aim at this frame — the AI-set [dest] plus a
     * **bounded lateral jink** when this ship authors an evasion envelope and is under pre-impact
     * threat. Returns [dest] *unchanged (same reference)* when the ship never jinks (zero envelope),
     * has no destination, or is degenerate — the caller keys the true-intent-preservation branch off
     * that identity, so a non-evading ship is bit-for-bit on the pre-U4 path.
     *
     * The offset from [EvasionBehaviour] is perpendicular to the travel direction, so it shifts the
     * approach cross-track without ever reversing progress toward [dest] (the movement intent, which
     * is never replaced).
     */
    private fun evasiveSteerTarget(dest: SceneOffset?, deltaMs: Int): SceneOffset? {
        val magnitude = spec.combatStats.evasionJinkMagnitude
        if (magnitude <= 0f || dest == null) return dest
        val toDest = dest - body.position
        val len = toDest.length().raw
        if (len < 1e-3f) return dest
        val dirX = toDest.x.raw / len
        val dirY = toDest.y.raw / len
        val offset = EvasionBehaviour.step(
            threat = cachedIncomingThreat,
            bounds = EvasionBehaviour.EvasionBounds(magnitude, spec.combatStats.evasionJinkPeriodMs),
            phase = evasionPhase,
            travelDirX = dirX,
            travelDirY = dirY,
            prev = evasionState,
            deltaMs = deltaMs,
        )
        evasionState = offset.state
        if (offset.x == 0f && offset.y == 0f) return dest
        return SceneOffset((dest.x.raw + offset.x).sceneUnit, (dest.y.raw + offset.y).sceneUnit)
    }

    fun markIncomingFire(shooterTeamId: String, travelDirX: Float, travelDirY: Float) {
        incomingHitCount++
        incomingBearingSumX -= travelDirX
        incomingBearingSumY -= travelDirY
        incomingShooterTeamId = shooterTeamId
    }

    /**
     * Drain and reset the accumulated incoming fire since the last call, or `null` if none arrived.
     * The squadron layer calls this once per frame per member and aggregates the samples into the
     * squadron's [jez.lastfleetprotocol.prototype.components.game.squadron.UnderFire] state.
     */
    fun drainIncomingFire(): IncomingFireSample? {
        if (incomingHitCount == 0) return null
        val sample = IncomingFireSample(
            hitCount = incomingHitCount,
            bearingSumX = incomingBearingSumX,
            bearingSumY = incomingBearingSumY,
            shooterTeamId = incomingShooterTeamId,
        )
        incomingHitCount = 0
        incomingBearingSumX = 0f
        incomingBearingSumY = 0f
        incomingShooterTeamId = ""
        return sample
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
     * The ship's representative belt armour (U6, R6): the highest-hardness authored hull armour —
     * the belt a shell must defeat. Cached at construction (hull roster is fixed). Null for hull-less
     * fixtures, which the suitability scorer reads as "no armour" (everything fuses).
     */
    private val beltArmour: ArmourStats? = spec.hulls.maxByOrNull { it.armour.hardness }?.armour

    /**
     * U5 (R11): this ship's directional armour as a pure [EvasionBehaviour]-style
     * [jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.ArmourProfile], from
     * [beltArmour]'s authored facet multipliers. Null for hull-less fixtures (no belt) — such a ship
     * never threat-faces. Cached (the hull roster is fixed for the ship's life).
     */
    internal val threatFacingArmour: jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.ArmourProfile? =
        beltArmour?.let {
            jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.ArmourProfile(
                it.frontMultiplier, it.sideMultiplier, it.rearMultiplier,
            )
        }

    /**
     * U5 (R11): the ship's firing arcs in the hull-relative frame, for threat-facing's arc-coverage
     * term. Each turret's authored `[defaultFacing + minOffset, defaultFacing + maxOffset]` becomes a
     * [jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.Arc] (centre + half-width); a
     * free 360° mount (null offsets) becomes a full arc. Cached (turret roster is fixed at spawn).
     */
    internal val firingArcs: List<jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.Arc> =
        turrets.map { t ->
            val minO = t.arcMinOffset
            val maxO = t.arcMaxOffset
            if (minO == null || maxO == null) {
                jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.Arc(
                    t.arcDefaultFacing, kotlin.math.PI.toFloat(),
                )
            } else {
                jez.lastfleetprotocol.prototype.components.game.ai.ThreatFacing.Arc(
                    centerRad = t.arcDefaultFacing + (minO + maxO) * 0.5f,
                    halfWidthRad = (maxO - minO) * 0.5f,
                )
            }
        }

    /**
     * U5 (R11/R17): a closed-form proxy for top forward speed — the quadratic-drag terminal velocity
     * `sqrt(forwardThrust / forwardDragCoeff)` (the same law as the battle-start planner /
     * `ShipMotionModel`). Frictionless designs (drag ≤ 0) return [Float.MAX_VALUE] (uncapped), so a
     * fleet with no authored drag has no speed differential and the speed-gated U5 behaviours stay
     * inert. Decides "can I outrun my attackers?" (threat-facing) and "are we faster than our target?"
     * (attack geometry) from observable, authored config only (R7b).
     */
    val topSpeedProxy: Float
        get() {
            val mc = spec.movementConfig
            return when {
                mc.forwardDragCoeff <= 0f -> Float.MAX_VALUE
                mc.forwardThrust <= 0f -> 0f
                else -> sqrt(mc.forwardThrust / mc.forwardDragCoeff)
            }
        }

    /** This ship's evasion contribution to an incoming shell's miss chance (U6 scorer reads a target's). */
    internal val evasionModifier: Float get() = spec.combatStats.evasionModifier

    /**
     * This ship's **nominal (class) durability** (U12, R13) — its total system max HP, an observable
     * class property (not the privileged live-damage state). The fire-reservation finishing margin
     * reads a *target's* value to decide when committed fire already assures its destruction.
     */
    internal val nominalDurability: Float get() = shipSystems.nominalDurability()

    /**
     * The target's **expected facing armour** as seen from [source] (U6, R6): the [beltArmour]
     * resolved for the facing a shot fired from [source] would strike. Uses authored base armour,
     * not the live weakened segments — a stable, pre-fire estimate for turret target selection, so
     * an AP hunter prefers the softer flank/rear and a PDC avoids belts it cannot fuse. Hull-less
     * fixtures return zero armour (hardness/density 0 ⇒ everything penetrates).
     */
    internal fun expectedArmourToward(source: SceneOffset): ArmourStats {
        val belt = beltArmour ?: return ZERO_ARMOUR
        // In the canonical ship-local frame the ship centre is the origin, so the source's mapped
        // position is exactly the outward normal of the facing pointing at it (forNormal normalises).
        val local = worldToCanonicalLocal(source)
        return belt.forNormal(local.x.raw, local.y.raw)
    }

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
         * Drift window a `Withdrawing` ship stays on the plot before it is removed (leaves combat).
         * Recovery back to `Active` (damage control claws it back) can happen any time inside this
         * window. Tuneable in playtest — starting value; U11 tunes.
         */
        const val DRIFT_WINDOW_MS = 3000

        /**
         * How many destroyed hard-critical systems (reactor / main-engine / keel) constitute a
         * permanent kill (U9, R9). `1` per design: destroying *any* one hard-critical is catastrophic
         * and unrecoverable. A named constant (not an inline `>= 1`) so U11 can retune the lethality of
         * a single deep hit without hunting through the loss logic.
         */
        const val PERMANENT_KILL_DESTROYED_CRITICALS = 1

        /**
         * Presentation fuse (ms) between a volatile module being destroyed and its cook-off explosion
         * (U9, R8). Short — long enough to read the destruction as the *cause* of the blast, not
         * simultaneous with it. ~1/3 s starting value; tuneable in playtest.
         */
        const val VOLATILE_FUSE_MS = 333

        /**
         * Armour-piercing value used for a volatile cook-off's internal blast (U9, R8). Near-zero so
         * the area-burst density term never shields an interior module (`density ≥ armourPiercing ⇒
         * full payload`) — the blast originates *inside* the hull, past the armour. Positive (the burst
         * ignores a non-positive AP).
         */
        const val VOLATILE_BURST_ARMOUR_PIERCING = 0.0001f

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

        /** Facing armour for a hull-less fixture (U6): no armour ⇒ every shell fuses. */
        private val ZERO_ARMOUR = ArmourStats(hardness = 0f, density = 0f)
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

/**
 * The resolved primary spinal weapon for a [Ship] (Spinal-Weapons U3): its gun data (for the
 * lead-aim solve) and cached effective range (for the spinal-aim envelope). Constructed once per
 * ship; not on any hot path.
 */
private class PrimarySpinal(
    val turret: Turret,
    val gunData: GunData,
    val effectiveRangeM: Float,
)
