package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatBehaviour
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig

/**
 * Shared fixtures for the [BasicAI] characterization + control-inversion tests.
 *
 * Builds *real* [Ship] instances (not [jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember]
 * fakes) because the behaviour under test is exactly the calls `BasicAI.update` makes on a
 * `Ship` — `moveTo`, `setTarget`, `targetProvider`, `maxTurretEffectiveRangeM`,
 * `shipSystems.hasFireControl()`. `BasicAI.update(ship, deltaMs)` touches none of `Ship`'s
 * `lateinit` Kubriko managers, so ships can be driven without a Kubriko harness (same approach
 * as `ShipLifecycleTest`, which drives `updateLifecycle` directly).
 *
 * The destination passed to `moveTo` and the target passed to `setTarget` are observed via the
 * public `ship.destination` / `ship.combatTarget` properties.
 */
object BasicAITestShips {

    /** A standard armed gun so [Ship.maxTurretEffectiveRangeM] is non-zero (turret-derived orbit). */
    val standardGun: GunData = GunData(
        projectileStats = ProjectileStats(
            damage = 15f, armourPiercing = 6f, toHitModifier = 0.15f,
            speed = 200f, lifetimeMs = 4000,
        ),
        aimTolerance = AngleRadians.TwoPi / 1440f,
        magazineCapacity = 100,
        reloadMilliseconds = 2000,
        shotsPerBurst = 3,
        burstCycleMilliseconds = 100,
        cycleMilliseconds = 700,
    )

    /** Intact reactor/engine/bridge/keel ⇒ `hasFireControl()` and `canMove()` both true. */
    fun makeSystems(): ShipSystems = ShipSystems(
        listOf(
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 10f, mass = 20f),
            InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 80f, density = 4f, mass = 15f),
            InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 60f, density = 3f, mass = 10f),
            InternalSystemSpec(InternalSystemType.KEEL, maxHp = 120f, density = 8f, mass = 40f),
        ),
    )

    private fun makeSpec(
        defaultCombatPosture: EngagementPosture = EngagementPosture.Default,
    ): ShipSpec = ShipSpec(
        totalMass = 100f,
        movementConfig = MovementConfig(
            forwardThrust = 0f,
            lateralThrust = 0f,
            reverseThrust = 0f,
            angularThrust = 0f,
        ),
        combatStats = CombatStats(evasionModifier = 1f),
        hulls = emptyList(),
        defaultCombatPosture = defaultCombatPosture,
    )

    /**
     * An armed ship at [position] on [teamId] that targets [targetProvider]. One standard turret,
     * so `maxTurretEffectiveRangeM()` is non-zero and the orbit range is turret-derived (not the
     * fallback). [systems] is shared so a test can damage the bridge/reactor to disable fire-control.
     */
    fun armedShip(
        position: SceneOffset = SceneOffset.Zero,
        teamId: String = Ship.TEAM_PLAYER,
        systems: ShipSystems = makeSystems(),
        defaultCombatPosture: EngagementPosture = EngagementPosture.Default,
        targetProvider: () -> List<Ship> = { emptyList() },
    ): Ship = Ship(
        spec = makeSpec(defaultCombatPosture),
        initialPosition = position,
        teamId = teamId,
        targetProvider = targetProvider,
        shipSystems = systems,
        turretsConfig = listOf(
            TurretConfig(offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = standardGun),
        ),
    )

    /**
     * A ship whose single mount is a *spinal* weapon (U3): fixed ∓2.5° micro-arc, `isSpinal = true`,
     * so `primarySpinalEffectiveRangeM()` is non-zero and `BasicAI` drives spinal-aim. Same
     * [standardGun] as [armedShip], so its effective range (800m) matches for range-envelope maths.
     */
    fun spinalShip(
        position: SceneOffset = SceneOffset.Zero,
        teamId: String = Ship.TEAM_PLAYER,
        systems: ShipSystems = makeSystems(),
        targetProvider: () -> List<Ship> = { emptyList() },
    ): Ship = Ship(
        spec = makeSpec(),
        initialPosition = position,
        teamId = teamId,
        targetProvider = targetProvider,
        shipSystems = systems,
        turretsConfig = listOf(
            TurretConfig(
                offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f,
                gunData = standardGun,
                defaultFacing = 0f, minArc = -0.0436f, maxArc = 0.0436f,
                isSpinal = true,
            ),
        ),
    )

    /**
     * A light spinal craft (`combatBehaviour = "attack_run"`, U4) with one spinal mount and a real
     * turn rate (non-zero angularThrust/mass) so the attack-run turn-in predicate is exercisable.
     */
    fun attackRunShip(
        position: SceneOffset = SceneOffset.Zero,
        teamId: String = Ship.TEAM_PLAYER,
        systems: ShipSystems = makeSystems(),
        targetProvider: () -> List<Ship> = { emptyList() },
    ): Ship = Ship(
        spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(
                forwardThrust = 1000f,
                lateralThrust = 500f,
                reverseThrust = 500f,
                angularThrust = 100f, // turnRate = 100/100 * 250 = 250 °/s
            ),
            combatStats = CombatStats(evasionModifier = 1f),
            hulls = emptyList(),
            combatBehaviour = CombatBehaviour.ATTACK_RUN,
        ),
        initialPosition = position,
        teamId = teamId,
        targetProvider = targetProvider,
        shipSystems = systems,
        turretsConfig = listOf(
            TurretConfig(
                offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f,
                gunData = standardGun,
                defaultFacing = 0f, minArc = -0.0436f, maxArc = 0.0436f,
                isSpinal = true,
            ),
        ),
    )

    /** Convenience: a scene point from raw metres. */
    fun point(x: Float, y: Float): SceneOffset = SceneOffset(x.sceneUnit, y.sceneUnit)
}
