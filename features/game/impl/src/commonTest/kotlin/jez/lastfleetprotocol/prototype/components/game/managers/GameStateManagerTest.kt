package jez.lastfleetprotocol.prototype.components.game.managers

import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.combat.BattleClockConfig
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.game.render.radar.DefaultBattleTheme
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.DefaultShipDesignLoader
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.TurretGunLoader
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Covers the [GameStateManager.onShipLifecycleTransition] hook branching under the Phase 3 / U9
 * two-texture loss model:
 *
 *  - A `Withdrawing` ship still **contests** — a side is defeated only once it has no `Active` *and*
 *    no `Withdrawing` ships. A cripple limping off the plot must NOT instant-decide the match.
 *  - A hard-critical kill (`Destroyed(HULL)`) resolves the match immediately (no drift).
 *  - Terminal cleanup / `ShipLost` fire on [ShipLifecycle.Destroyed]; the match result fires once.
 *  - P1-#3 regression: the hook must not pause the loop, so a last drifting ship completes its drift.
 *
 * The `startDemoScene` spawn-slot loop is not exercised here — it needs a live Kubriko actor manager.
 */
class GameStateManagerTest {

    @BeforeTest
    fun resetBattleEvents() = BattleEvents.reset()

    @AfterTest
    fun tearDownBattleEvents() = BattleEvents.reset()

    // --- Fixtures ---

    private fun makeSystems() = ShipSystems(
        listOf(
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 10f, mass = 20f),
            InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 80f, density = 4f, mass = 15f),
            InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 60f, density = 3f, mass = 10f),
            InternalSystemSpec(InternalSystemType.KEEL, maxHp = 120f, density = 8f, mass = 40f),
        )
    )

    private fun makeSpec() = ShipSpec(
        totalMass = 100f,
        movementConfig = MovementConfig(
            forwardThrust = 0f,
            lateralThrust = 0f,
            reverseThrust = 0f,
            angularThrust = 0f,
        ),
        combatStats = CombatStats(evasionModifier = 1f),
        hulls = emptyList(),
    )

    private fun makeShip(teamId: String, systems: ShipSystems = makeSystems()): Ship = Ship(
        spec = makeSpec(),
        initialPosition = SceneOffset.Zero,
        teamId = teamId,
        shipSystems = systems,
    )

    private fun newManager(): GameStateManager = GameStateManager(
        stateManager = StateManager.newInstance(shouldAutoStart = false),
        actorManager = ActorManager.newInstance(),
        viewportManager = ViewportManager.newInstance(),
        shipDesignLoader = DefaultShipDesignLoader(),
        turretGunLoader = TurretGunLoader(),
        battleTheme = DefaultBattleTheme,
        divisionStatusManager = DivisionStatusManager(),
    )

    /** Drive `systemType`'s HP to zero on `systems`. */
    private fun destroy(systems: ShipSystems, systemType: InternalSystemType) {
        systems.systemsOfType(systemType).first().takeDamage(1_000_000f)
    }

    // --- Withdrawing counts as contesting (the U9 fix) ---

    @Test
    fun enemyEntersWithdrawing_doesNotFireVictoryWhileContesting() {
        // Bridge destroyed → Withdrawing. Under U9 the enemy is still on the plot (contesting), so
        // the match must NOT be decided the instant its last ship leaves Active.
        val manager = newManager()
        var result: GameResult? = null
        manager.onGameResult = { result = it }

        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.BRIDGE)
        enemy.updateLifecycle(16)

        assertIs<ShipLifecycle.Withdrawing>(enemy.lifecycle)
        assertNull(manager.gameResult.value, "a still-contesting Withdrawing enemy must not win the match")
        assertNull(result)
    }

    @Test
    fun enemyWithdrawsThenTimesOut_firesVictoryOnRemoval() {
        val manager = newManager()
        val resultsReceived = mutableListOf<GameResult>()
        manager.onGameResult = { resultsReceived += it }

        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.BRIDGE)
        enemy.updateLifecycle(16) // → Withdrawing, no result yet.
        assertNull(manager.gameResult.value)

        enemy.updateLifecycle(Ship.DRIFT_WINDOW_MS + 100) // → Destroyed(WITHDRAWN), enemy removed.
        assertEquals(GameResult.VICTORY, manager.gameResult.value)
        assertEquals(listOf(GameResult.VICTORY), resultsReceived, "result fires exactly once, on removal")
    }

    // --- Hard-critical kills resolve the match immediately ---

    @Test
    fun enemyReactorKill_firesVictoryImmediately() {
        val manager = newManager()
        val resultsReceived = mutableListOf<GameResult>()
        manager.onGameResult = { resultsReceived += it }

        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.REACTOR)
        enemy.updateLifecycle(16)

        assertEquals(GameResult.VICTORY, manager.gameResult.value)
        assertEquals(listOf(GameResult.VICTORY), resultsReceived)
    }

    @Test
    fun enemyKeelKill_firesVictoryImmediately() {
        // U9: keel is a hard-critical, so destroying it is a direct kill (not the old drift path).
        val manager = newManager()
        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.KEEL)
        enemy.updateLifecycle(16)

        assertEquals(GameResult.VICTORY, manager.gameResult.value)
        assertFalse(enemy in manager.activeEnemyShips)
    }

    @Test
    fun playerReactorKill_firesDefeatImmediately() {
        val manager = newManager()
        val resultsReceived = mutableListOf<GameResult>()
        manager.onGameResult = { resultsReceived += it }

        val playerSystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER, playerSystems)
        val enemy = makeShip(Ship.TEAM_ENEMY)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(playerSystems, InternalSystemType.REACTOR)
        player.updateLifecycle(16)

        assertEquals(GameResult.DEFEAT, manager.gameResult.value)
        assertEquals(listOf(GameResult.DEFEAT), resultsReceived)
    }

    // --- Match-tally gating: no double-fire ---

    @Test
    fun terminalWithdrawn_doesNotRefireGameResult() {
        val manager = newManager()
        val resultsReceived = mutableListOf<GameResult>()
        manager.onGameResult = { resultsReceived += it }

        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.BRIDGE)
        enemy.updateLifecycle(16) // → Withdrawing (no result)
        enemy.updateLifecycle(Ship.DRIFT_WINDOW_MS + 100) // → Destroyed(WITHDRAWN), VICTORY once

        assertEquals(GameResult.VICTORY, manager.gameResult.value)
        assertEquals(
            listOf(GameResult.VICTORY),
            resultsReceived,
            "onGameResult must fire exactly once across the Withdrawing → Destroyed chain",
        )
    }

    @Test
    fun bothTeamsHaveActiveShips_noResultFires() {
        val manager = newManager()
        var result: GameResult? = null
        manager.onGameResult = { result = it }

        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        player.updateLifecycle(16)
        enemy.updateLifecycle(16)

        assertNull(manager.gameResult.value)
        assertNull(result)
    }

    // --- Terminal cleanup on Destroyed ---

    @Test
    fun reactorKilled_shipRemovedFromTeamListOnDestroyed() {
        val manager = newManager()
        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        assertTrue(enemy in manager.activeEnemyShips)

        destroy(enemySystems, InternalSystemType.REACTOR)
        enemy.updateLifecycle(16)

        assertFalse(enemy in manager.activeEnemyShips, "ship removed from its team list on Destroyed")
        assertTrue(player in manager.activePlayerShips, "other team's list untouched")
    }

    @Test
    fun withdrawingShip_remainsInTeamListUntilDestroyed() {
        // While withdrawing the ship is still on the plot; cleanup fires only at terminal Destroyed.
        val manager = newManager()
        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.BRIDGE)
        enemy.updateLifecycle(16) // → Withdrawing

        assertTrue(
            enemy in manager.activeEnemyShips,
            "a Withdrawing ship must remain in the team list during drift",
        )

        enemy.updateLifecycle(Ship.DRIFT_WINDOW_MS + 100)
        assertFalse(enemy in manager.activeEnemyShips)
    }

    // --- P1-#3 regression: drift must keep animating after result fires ---

    @Test
    fun lastEnemyWithdraws_driftsToDestroyed_withoutFreeze() {
        // A withdrawing last enemy keeps the match undecided until it drifts out; the drift completes
        // to Destroyed (the hook never touches ship state / pauses the loop — P1-#3 invariant).
        val manager = newManager()
        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.BRIDGE)
        enemy.updateLifecycle(16) // → Withdrawing; still contesting, no result.
        assertNull(manager.gameResult.value)
        assertIs<ShipLifecycle.Withdrawing>(enemy.lifecycle)

        enemy.updateLifecycle(Ship.DRIFT_WINDOW_MS + 100)
        assertIs<ShipLifecycle.Destroyed>(enemy.lifecycle)
        assertEquals(GameResult.VICTORY, manager.gameResult.value)
    }

    // --- ShipLost battle event from inside the lifecycle hook ---

    @Test
    fun reactorKill_emitsShipLost_andVictoryBookkeepingStillFires() {
        val manager = newManager()
        val resultsReceived = mutableListOf<GameResult>()
        manager.onGameResult = { resultsReceived += it }
        val events = mutableListOf<ImpactEvent>()
        BattleEvents.subscribe { events += it }

        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.REACTOR)
        enemy.updateLifecycle(16) // → Destroyed(HULL)

        assertEquals(GameResult.VICTORY, manager.gameResult.value)
        assertEquals(listOf(GameResult.VICTORY), resultsReceived)
        assertFalse(enemy in manager.activeEnemyShips)

        assertEquals(
            listOf<ImpactEvent>(
                ImpactEvent.ShipLost(
                    position = enemy.body.position,
                    teamId = Ship.TEAM_ENEMY,
                    shipClass = enemy.shipClass,
                    cause = DestructionCause.HULL,
                ),
            ),
            events,
        )
    }

    @Test
    fun withdrawingEntry_emitsNoShipLost_untilTerminalDestroyed() {
        // The loss marker marks the moment the icon leaves the plot — terminal Destroyed(WITHDRAWN) —
        // not the start of the drift window (R11 statusDisabled decoration territory).
        val manager = newManager()
        val events = mutableListOf<ImpactEvent>()
        BattleEvents.subscribe { events += it }

        val enemySystems = makeSystems()
        val player = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY, enemySystems)
        manager.registerShipForTest(player)
        manager.registerShipForTest(enemy)

        destroy(enemySystems, InternalSystemType.BRIDGE)
        enemy.updateLifecycle(16) // → Withdrawing; no result, no loss event yet.
        assertNull(manager.gameResult.value)
        assertTrue(events.isEmpty(), "drift entry must not emit ShipLost")

        enemy.updateLifecycle(Ship.DRIFT_WINDOW_MS + 100) // → Destroyed(WITHDRAWN)
        assertEquals(
            listOf<ImpactEvent>(
                ImpactEvent.ShipLost(
                    position = enemy.body.position,
                    teamId = Ship.TEAM_ENEMY,
                    shipClass = enemy.shipClass,
                    cause = DestructionCause.WITHDRAWN,
                ),
            ),
            events,
        )
    }

    @Test
    fun clearScene_resetsBattleEventSubscribers() {
        val manager = newManager()
        BattleEvents.subscribe { }
        BattleEvents.subscribe { }
        assertEquals(2, BattleEvents.subscriberCount)

        try {
            manager.clearScene()
        } catch (expected: IllegalStateException) {
            // ActorManager not attached to a Kubriko instance in unit tests.
        }

        assertEquals(0, BattleEvents.subscriberCount)
    }

    // --- Survival of multi-ship team compositions ---

    @Test
    fun onePlayerShipLost_otherPlayerStillActive_noDefeatFires() {
        val manager = newManager()
        var result: GameResult? = null
        manager.onGameResult = { result = it }

        val player1Systems = makeSystems()
        val player1 = makeShip(Ship.TEAM_PLAYER, player1Systems)
        val player2 = makeShip(Ship.TEAM_PLAYER)
        val enemy = makeShip(Ship.TEAM_ENEMY)
        manager.registerShipForTest(player1)
        manager.registerShipForTest(player2)
        manager.registerShipForTest(enemy)

        destroy(player1Systems, InternalSystemType.REACTOR)
        player1.updateLifecycle(16) // → Destroyed; player1 removed.

        assertNull(manager.gameResult.value)
        assertNull(result)
        assertFalse(player1 in manager.activePlayerShips)
        assertTrue(player2 in manager.activePlayerShips)
    }

    @Test
    fun oneEnemyWithdrawing_anotherActive_noVictoryFires() {
        // A withdrawing enemy alongside an active enemy: the side clearly still contests.
        val manager = newManager()
        var result: GameResult? = null
        manager.onGameResult = { result = it }

        val enemy1Systems = makeSystems()
        val enemy1 = makeShip(Ship.TEAM_ENEMY, enemy1Systems)
        val enemy2 = makeShip(Ship.TEAM_ENEMY)
        val player = makeShip(Ship.TEAM_PLAYER)
        manager.registerShipForTest(enemy1)
        manager.registerShipForTest(enemy2)
        manager.registerShipForTest(player)

        destroy(enemy1Systems, InternalSystemType.BRIDGE)
        enemy1.updateLifecycle(16) // → Withdrawing

        assertNull(manager.gameResult.value)
        assertNull(result)
    }

    // --- Turret-arc debug display layer (U1b): toggle round-trips through the manager StateFlow ---

    @Test
    fun turretArcsLayer_defaultsOff_andRoundTripsThroughStateFlow() {
        // GameVM's ToggleTurretArcsClicked flips this flag via setTurretArcsVisible; the manager owns
        // the value (the RadarOverlay reads it directly). Default OFF keeps the default layers — and
        // all goldens — byte-identical.
        val manager = newManager()
        assertFalse(manager.showTurretArcs.value, "arc debug layer must default off")

        manager.setTurretArcsVisible(true)
        assertTrue(manager.showTurretArcs.value)

        manager.setTurretArcsVisible(false)
        assertFalse(manager.showTurretArcs.value)

        // Sibling range-ring layer is unaffected by the arc toggle.
        assertTrue(manager.showRangeRings.value, "range rings still default on, independent of arcs")
    }

    // --- R20 battle clock + proportional-attrition adjudication (A4) ---

    @Test
    fun clockOff_stillTimesOutToNoDecision() {
        // Regression: with no BattleClockConfig the historical stalemate timeout is unchanged (R7).
        val manager = newManager()
        manager.registerShipForTest(makeShip(Ship.TEAM_PLAYER))
        manager.registerShipForTest(makeShip(Ship.TEAM_ENEMY))

        manager.advanceBattleClockForTest(manager.maxBattleDurationMsForTest.toInt())

        assertEquals(GameResult.NO_DECISION, manager.gameResult.value)
    }

    @Test
    fun clockOn_adjudicatesVictoryOnGreaterAttrition() {
        // Two ships a side (start mass 200 each). The player destroys one enemy (50% of enemy mass) and
        // loses none; at the cap the clock adjudicates VICTORY on proportional attrition.
        val manager = newManager()
        val enemyAliveSystems = makeSystems()
        val enemyKilledSystems = makeSystems()
        manager.registerShipForTest(makeShip(Ship.TEAM_PLAYER))
        manager.registerShipForTest(makeShip(Ship.TEAM_PLAYER))
        manager.registerShipForTest(makeShip(Ship.TEAM_ENEMY, enemyAliveSystems))
        val enemyKilled = makeShip(Ship.TEAM_ENEMY, enemyKilledSystems)
        manager.registerShipForTest(enemyKilled)
        manager.configureBattleClockForTest(BattleClockConfig(capMs = 1_000, drawBandFraction = 0.1f))

        destroy(enemyKilledSystems, InternalSystemType.REACTOR)
        enemyKilled.updateLifecycle(16) // → Destroyed; enemy still contests (one alive), no elimination result.
        assertNull(manager.gameResult.value)

        manager.advanceBattleClockForTest(1_000)

        assertEquals(GameResult.VICTORY, manager.gameResult.value)
    }

    @Test
    fun clockOn_drawsWhenBothSidesLoseEqualFraction() {
        // Each side loses one of two ships (50% each) → scores tie within the band → DRAW.
        val manager = newManager()
        val playerKilledSystems = makeSystems()
        val enemyKilledSystems = makeSystems()
        manager.registerShipForTest(makeShip(Ship.TEAM_PLAYER))
        val playerKilled = makeShip(Ship.TEAM_PLAYER, playerKilledSystems)
        manager.registerShipForTest(playerKilled)
        manager.registerShipForTest(makeShip(Ship.TEAM_ENEMY))
        val enemyKilled = makeShip(Ship.TEAM_ENEMY, enemyKilledSystems)
        manager.registerShipForTest(enemyKilled)
        manager.configureBattleClockForTest(BattleClockConfig(capMs = 1_000, drawBandFraction = 0.1f))

        destroy(playerKilledSystems, InternalSystemType.REACTOR)
        playerKilled.updateLifecycle(16)
        destroy(enemyKilledSystems, InternalSystemType.REACTOR)
        enemyKilled.updateLifecycle(16)
        assertNull(manager.gameResult.value)

        manager.advanceBattleClockForTest(1_000)

        assertEquals(GameResult.DRAW, manager.gameResult.value)
    }
}
