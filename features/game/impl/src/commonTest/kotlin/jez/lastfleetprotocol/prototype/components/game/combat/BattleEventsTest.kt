package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Covers the U5 battle-event contract: the pure `ImpactOutcome` → [ImpactEvent]
 * mapping called by `Bullet` at its resolution branch (each outcome emits exactly
 * one matching event with the contact position; Miss emits nothing), and the
 * [BattleEvents] emission point's scene-scoped subscription lifecycle (multiple
 * subscribers, detach, reset-on-restart, throwing-consumer isolation).
 *
 * Marker TTL behaviour lives in `ImpactMarkerTrackerTest` (the aging logic is
 * extracted into a pure class, mirroring `TrailTracker`); the ShipLost emission +
 * victory-bookkeeping interplay is in `GameStateManagerTest`, where the lifecycle
 * harness already lives.
 */
class BattleEventsTest {

    private val contact = SceneOffset(12f.sceneUnit, (-3f).sceneUnit)

    @BeforeTest
    fun setUp() = BattleEvents.reset()

    @AfterTest
    fun tearDown() = BattleEvents.reset()

    // --- ImpactOutcome → ImpactEvent mapping (Bullet's emission site contract) ---

    @Test
    fun ricochetOutcome_mapsToRicochetEventAtContactPosition() {
        val event = impactEventFor(ImpactOutcome.Ricochet, contact, "player", "enemy")
        assertEquals(
            ImpactEvent.Ricochet(position = contact, shooterTeamId = "player", struckTeamId = "enemy"),
            event,
        )
    }

    @Test
    fun deflectOutcome_mapsToDeflectEventAtContactPosition() {
        val event = impactEventFor(ImpactOutcome.Deflect, contact, "enemy", "player")
        assertEquals(
            ImpactEvent.Deflect(position = contact, shooterTeamId = "enemy", struckTeamId = "player"),
            event,
        )
    }

    @Test
    fun penetrateOutcome_mapsToPenetrateEventCarryingDamageMagnitude() {
        val outcome = ImpactOutcome.Penetrate(damage = 42f, armourPiercing = 7f)
        val event = impactEventFor(outcome, contact, "player", "enemy")
        assertEquals(
            ImpactEvent.Penetrate(
                position = contact,
                shooterTeamId = "player",
                struckTeamId = "enemy",
                damage = 42f,
            ),
            event,
        )
    }

    @Test
    fun missOutcome_mapsToNothing() {
        // Origin decision: Miss emits no event (near-miss treatment deferred).
        assertNull(impactEventFor(ImpactOutcome.Miss, contact, "player", "enemy"))
    }

    // --- Emission point: subscribe / emit / unsubscribe ---

    @Test
    fun emitDeliversToEverySubscriber() {
        // U7 subscribes a sound framework alongside the radar — multi-subscriber
        // dispatch is part of the contract, not a nicety.
        val first = mutableListOf<ImpactEvent>()
        val second = mutableListOf<ImpactEvent>()
        BattleEvents.subscribe { first += it }
        BattleEvents.subscribe { second += it }

        val event = ImpactEvent.Deflect(contact, "player", "enemy")
        BattleEvents.emit(event)

        assertEquals(listOf<ImpactEvent>(event), first)
        assertEquals(listOf<ImpactEvent>(event), second)
    }

    @Test
    fun unsubscribedConsumerReceivesNothing() {
        val received = mutableListOf<ImpactEvent>()
        val subscriber: (ImpactEvent) -> Unit = { received += it }
        BattleEvents.subscribe(subscriber)
        BattleEvents.unsubscribe(subscriber)

        BattleEvents.emit(ImpactEvent.Ricochet(contact, "player", "enemy"))

        assertTrue(received.isEmpty())
        assertEquals(0, BattleEvents.subscriberCount)
    }

    // --- Error isolation: emission must never throw into combat code ---

    @Test
    fun throwingSubscriberDoesNotPropagate_andOthersStillReceive() {
        val received = mutableListOf<ImpactEvent>()
        BattleEvents.subscribe { throw IllegalStateException("bad presentation consumer") }
        BattleEvents.subscribe { received += it }

        val event = ImpactEvent.Penetrate(contact, "player", "enemy", damage = 1f)
        // Must not throw back into the (combat-code) caller.
        BattleEvents.emit(event)

        assertEquals(listOf<ImpactEvent>(event), received)
    }

    // --- Scene-scoped lifecycle: result → restart accumulates no stale subscribers ---

    @Test
    fun resetThenResubscribe_leavesExactlyOneSubscription() {
        // Simulates the result → restart cycle: scene 1's overlay subscribes,
        // clearScene resets the emission point, scene 2's overlay subscribes.
        // The scene-2 subscriber must receive each event exactly once.
        val staleScene = mutableListOf<ImpactEvent>()
        BattleEvents.subscribe { staleScene += it }

        BattleEvents.reset() // clearScene
        assertEquals(0, BattleEvents.subscriberCount)

        val freshScene = mutableListOf<ImpactEvent>()
        BattleEvents.subscribe { freshScene += it }
        assertEquals(1, BattleEvents.subscriberCount)

        val event = ImpactEvent.Ricochet(contact, "enemy", "player")
        BattleEvents.emit(event)

        assertTrue(staleScene.isEmpty(), "pre-restart subscriber must be gone after reset")
        assertEquals(listOf<ImpactEvent>(event), freshScene, "delivered exactly once — no duplicates")
    }
}
