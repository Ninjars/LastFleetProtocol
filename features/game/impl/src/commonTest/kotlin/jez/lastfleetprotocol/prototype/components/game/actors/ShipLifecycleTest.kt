package jez.lastfleetprotocol.prototype.components.game.actors

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Phase 3 / U9 — verifies the two-texture [ShipLifecycle] state machine: hard-critical destruction
 * (reactor / main-engine / keel) is a permanent `Destroyed(HULL)` kill; a bridge going offline or
 * disabled hard-criticals beyond damage-control capacity trip a recoverable `Withdrawing`; damage
 * control can claw a ship back to `Active`; and the drift timer removes an unrecovered cripple as
 * `Destroyed(WITHDRAWN)`. These drive [Ship.updateLifecycle] directly; side effects that require a
 * Kubriko harness (actor removal, draw scope) are not exercised here.
 */
class ShipLifecycleTest {

    private fun capturingHooks(): Pair<MutableList<ShipLifecycle>, MutableList<DestructionCause>> {
        val transitions = mutableListOf<ShipLifecycle>()
        val destructions = mutableListOf<DestructionCause>()
        return transitions to destructions
    }

    private fun wireShip(
        ship: Ship,
        transitions: MutableList<ShipLifecycle>,
        destructions: MutableList<DestructionCause>,
    ) {
        ship.onLifecycleTransition = { _, next ->
            transitions += next
            if (next is ShipLifecycle.Destroyed) destructions += next.cause
        }
    }

    // --- Test fixtures ---

    private fun makeSystems() = ShipSystems(
        listOf(
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 10f, mass = 20f),
            InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 80f, density = 4f, mass = 15f),
            InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 60f, density = 3f, mass = 10f),
            InternalSystemSpec(InternalSystemType.KEEL, maxHp = 120f, density = 8f, mass = 40f),
        )
    )

    private fun makeSpec(damageControlTeams: Int = 1) = ShipSpec(
        totalMass = 100f,
        movementConfig = MovementConfig(
            forwardThrust = 0f,
            lateralThrust = 0f,
            reverseThrust = 0f,
            angularThrust = 0f,
        ),
        combatStats = CombatStats(evasionModifier = 1f, damageControlTeams = damageControlTeams),
        hulls = emptyList(),
    )

    private fun makeShip(
        systems: ShipSystems = makeSystems(),
        damageControlTeams: Int = 1,
    ) = Ship(
        spec = makeSpec(damageControlTeams),
        initialPosition = SceneOffset.Zero,
        teamId = Ship.TEAM_ENEMY,
        shipSystems = systems,
    )

    /** Destroy a system instance outright (HP → 0). */
    private fun ShipSystems.destroy(type: InternalSystemType) {
        systemsOfType(type).first().takeDamage(1_000_000f)
    }

    /** Damage a system exactly to disabled-but-not-destroyed (HP at the disable threshold floor). */
    private fun ShipSystems.disable(type: InternalSystemType) {
        val sys = systemsOfType(type).first()
        // Disabled when currentHp <= maxHp - disableThreshold (= maxHp/3). Leave a sliver above zero.
        val target = sys.spec.maxHp - sys.spec.disableThreshold
        sys.takeDamage(sys.currentHp - (target - 1f))
        check(sys.isDisabled && !sys.isDestroyed) { "expected $type disabled, not destroyed" }
    }

    // --- Initial state ---

    @Test
    fun newShip_startsActiveAndIsValidTarget() {
        val ship = makeShip()
        assertIs<ShipLifecycle.Active>(ship.lifecycle)
        assertTrue(ship.isValidTarget())
    }

    @Test
    fun shipWithIntactSystems_staysActiveOnUpdate() {
        val ship = makeShip()
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Active>(ship.lifecycle)
    }

    // --- Hard-critical destruction → permanent Destroyed(HULL) ---

    @Test
    fun reactorDestroyed_transitionsToDestroyedHull() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        val (transitions, destructions) = capturingHooks()
        wireShip(ship, transitions, destructions)

        systems.destroy(InternalSystemType.REACTOR)
        ship.updateLifecycle(16)

        assertEquals(DestructionCause.HULL, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
        assertEquals(1, transitions.size)
        assertEquals(listOf(DestructionCause.HULL), destructions)
        assertFalse(ship.isValidTarget())
    }

    @Test
    fun mainEngineDestroyed_transitionsToDestroyedHull() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        systems.destroy(InternalSystemType.MAIN_ENGINE)
        ship.updateLifecycle(16)
        assertEquals(DestructionCause.HULL, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
    }

    @Test
    fun keelDestroyed_transitionsToDestroyedHull_notWithdrawing() {
        // U9 change: keel is now a hard-critical → destroying it is a permanent kill, not the old
        // drift-into-LiftFailed path.
        val systems = makeSystems()
        val ship = makeShip(systems)
        systems.destroy(InternalSystemType.KEEL)
        ship.updateLifecycle(16)
        assertEquals(DestructionCause.HULL, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
    }

    // --- Bridge offline → Withdrawing (targetable, uncommandable) ---

    @Test
    fun bridgeDestroyed_transitionsToWithdrawing_stillValidTarget() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        val (transitions, destructions) = capturingHooks()
        wireShip(ship, transitions, destructions)

        systems.destroy(InternalSystemType.BRIDGE)
        ship.updateLifecycle(16)

        assertIs<ShipLifecycle.Withdrawing>(ship.lifecycle)
        assertEquals(Ship.DRIFT_WINDOW_MS, ship.driftRemainingMs)
        assertEquals(1, transitions.size)
        assertIs<ShipLifecycle.Withdrawing>(transitions.first())
        assertTrue(destructions.isEmpty(), "no terminal cleanup at Withdrawing entry")
        assertTrue(ship.isValidTarget(), "a Withdrawing ship can still be finished off")
    }

    @Test
    fun withdrawing_countdownDecrementsPerFrame() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        systems.destroy(InternalSystemType.BRIDGE)
        ship.updateLifecycle(16) // Active → Withdrawing, drift seeded.
        assertEquals(Ship.DRIFT_WINDOW_MS, ship.driftRemainingMs)

        ship.updateLifecycle(1000)
        assertEquals(Ship.DRIFT_WINDOW_MS - 1000, ship.driftRemainingMs)

        ship.updateLifecycle(500)
        assertEquals(Ship.DRIFT_WINDOW_MS - 1500, ship.driftRemainingMs)
    }

    @Test
    fun withdrawing_hookFiresOnceAcrossManyFrames() {
        // Withdrawing is a data object, so `next == lifecycle` holds during the countdown and the hook
        // fires only on entry (a destroyed bridge is DC-proof, so this cripple never recovers).
        val systems = makeSystems()
        val ship = makeShip(systems)
        val (transitions, destructions) = capturingHooks()
        wireShip(ship, transitions, destructions)

        systems.destroy(InternalSystemType.BRIDGE)
        ship.updateLifecycle(16) // → Withdrawing (1 transition)
        repeat(100) { ship.updateLifecycle(16) } // still inside the drift window

        assertEquals(1, transitions.size, "hook fires only on entry, not per drift frame")
        assertIs<ShipLifecycle.Withdrawing>(ship.lifecycle)
    }

    @Test
    fun withdrawing_countdownReachesZero_transitionsToDestroyedWithdrawn() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        val (transitions, destructions) = capturingHooks()
        wireShip(ship, transitions, destructions)

        systems.destroy(InternalSystemType.BRIDGE)
        ship.updateLifecycle(16) // Active → Withdrawing
        ship.updateLifecycle(Ship.DRIFT_WINDOW_MS + 100) // past the window

        assertEquals(DestructionCause.WITHDRAWN, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
        assertEquals(2, transitions.size)
        assertIs<ShipLifecycle.Withdrawing>(transitions[0])
        assertIs<ShipLifecycle.Destroyed>(transitions[1])
        assertEquals(listOf(DestructionCause.WITHDRAWN), destructions)
    }

    @Test
    fun disabledHardCriticalsBeyondCapacity_transitionToWithdrawing() {
        // Two disabled hard-criticals with a single DC team (capacity 1) can't be sustained → withdraw.
        val systems = makeSystems()
        val ship = makeShip(systems, damageControlTeams = 1)
        systems.disable(InternalSystemType.MAIN_ENGINE)
        systems.disable(InternalSystemType.KEEL)
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Withdrawing>(ship.lifecycle)
    }

    @Test
    fun oneDisabledHardCritical_withinCapacity_staysActive() {
        // A single disabled hard-critical is within a 1-team DC hold capacity → the ship fights on.
        val systems = makeSystems()
        val ship = makeShip(systems, damageControlTeams = 1)
        systems.disable(InternalSystemType.MAIN_ENGINE)
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Active>(ship.lifecycle)
    }

    // --- Recovery: damage control claws a disabled bridge back → Active ---

    @Test
    fun withdrawing_recoversToActive_whenDisabledSystemsRepaired() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        val (transitions, destructions) = capturingHooks()
        wireShip(ship, transitions, destructions)

        systems.disable(InternalSystemType.BRIDGE) // recoverable — disabled, not destroyed
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Withdrawing>(ship.lifecycle)

        // Claw the bridge back above the disable threshold, then re-evaluate.
        systems.systemsOfType(InternalSystemType.BRIDGE).first().repair(1_000f)
        ship.updateLifecycle(16)

        assertIs<ShipLifecycle.Active>(ship.lifecycle)
        assertEquals(2, transitions.size, "one transition into Withdrawing, one back to Active")
        assertIs<ShipLifecycle.Withdrawing>(transitions[0])
        assertIs<ShipLifecycle.Active>(transitions[1])
        assertTrue(destructions.isEmpty(), "recovery is not a destruction")
    }

    // --- Finishing a withdrawing ship: a destroyed hard-critical kills it ---

    @Test
    fun withdrawing_finishedOff_transitionsToDestroyedHull() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        systems.destroy(InternalSystemType.BRIDGE)
        ship.updateLifecycle(16) // → Withdrawing
        assertIs<ShipLifecycle.Withdrawing>(ship.lifecycle)

        systems.destroy(InternalSystemType.REACTOR) // finishing blow
        ship.updateLifecycle(16)
        assertEquals(DestructionCause.HULL, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
    }

    // --- Hard-critical precedence over withdrawal on the same frame ---

    @Test
    fun sameFrameBridgeOfflineAndReactorDestroyed_resolvesAsDestroyedHull() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        val (transitions, destructions) = capturingHooks()
        wireShip(ship, transitions, destructions)

        systems.destroy(InternalSystemType.BRIDGE)
        systems.destroy(InternalSystemType.REACTOR)
        ship.updateLifecycle(16)

        assertEquals(DestructionCause.HULL, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
        assertEquals(1, transitions.size, "no transient Withdrawing — kill wins directly")
        assertEquals(listOf(DestructionCause.HULL), destructions)
    }

    // --- Hook idempotence / null-safety ---

    @Test
    fun alreadyDestroyedShip_updateLifecycleIsNoOp() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        val (transitions, destructions) = capturingHooks()
        wireShip(ship, transitions, destructions)

        systems.destroy(InternalSystemType.REACTOR)
        ship.updateLifecycle(16) // → Destroyed(HULL)
        ship.updateLifecycle(16)
        ship.updateLifecycle(16)

        assertEquals(1, transitions.size)
        assertEquals(1, destructions.size)
    }

    @Test
    fun noTransition_hookNotInvoked() {
        val ship = makeShip()
        var transitionCount = 0
        ship.onLifecycleTransition = { _, _ -> transitionCount++ }
        repeat(10) { ship.updateLifecycle(16) }
        assertEquals(0, transitionCount)
    }

    @Test
    fun nullHook_updateLifecycleSilentlySucceeds() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        systems.destroy(InternalSystemType.REACTOR)
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Destroyed>(ship.lifecycle)
    }

    @Test
    fun onLifecycleTransition_receivesNewState() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        var observed: ShipLifecycle? = null
        ship.onLifecycleTransition = { s, next ->
            observed = next
            assertEquals(s.lifecycle, next)
        }
        systems.destroy(InternalSystemType.BRIDGE)
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Withdrawing>(observed)
    }

    // --- isValidTarget across states ---

    @Test
    fun isValidTarget_returnsTrueDuringWithdrawing() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        assertTrue(ship.isValidTarget())
        systems.destroy(InternalSystemType.BRIDGE)
        ship.updateLifecycle(16)
        assertTrue(ship.isValidTarget(), "a Withdrawing ship is still a valid target")
    }

    @Test
    fun isValidTarget_returnsFalseAfterDestroyed() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        systems.destroy(InternalSystemType.REACTOR)
        ship.updateLifecycle(16)
        assertFalse(ship.isValidTarget())
    }

    @Test
    fun partialSystemDamage_doesNotTransition() {
        val systems = makeSystems()
        val ship = makeShip(systems)
        systems.systemsOfType(InternalSystemType.REACTOR).first().takeDamage(30f)
        systems.systemsOfType(InternalSystemType.KEEL).first().takeDamage(30f)
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Active>(ship.lifecycle)
    }
}
