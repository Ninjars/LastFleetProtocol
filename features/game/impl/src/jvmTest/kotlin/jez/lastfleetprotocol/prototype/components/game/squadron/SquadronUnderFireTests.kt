package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvent
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.UnderFireChanged
import jez.lastfleetprotocol.prototype.components.game.managers.FleetGeometry
import jez.lastfleetprotocol.prototype.components.game.managers.FlankUnit
import jez.lastfleetprotocol.prototype.components.game.managers.movementTargetFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The squadron **under-fire** signal (decay state machine + [UnderFireChanged] telemetry) and the
 * Ready **auto-close reflex** it drives through [movementTargetFor]. Pure/deterministic — no Kubriko
 * harness (the signal is fed a plain [Squadron.IncomingFire] aggregate; the reflex is exercised on
 * the pure movement-target function).
 */
class SquadronUnderFireTests {

    private fun squadron() = Squadron(
        squadronId = "sq-a",
        role = "frigate",
        members = listOf(FakeSquadronMember("s1", x = 0f, y = 0f)),
    )

    private fun fire(hits: Int = 1, dirX: Float = 1f, dirY: Float = 0f, shooter: String = "enemy") =
        Squadron.IncomingFire(hitCount = hits, bearingSumX = dirX, bearingSumY = dirY, shooterTeamId = shooter)

    private fun point(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)

    // --- Signal state machine -------------------------------------------------

    @Test
    fun newSquadronIsNotUnderFire() {
        assertEquals(UnderFire.None, squadron().underFire)
        assertFalse(squadron().underFire.isTaking)
    }

    @Test
    fun incomingFireEntersTaking_withNormalisedThreatBearing() {
        val sq = squadron()
        // Accumulated bearing sum (3,4) ⇒ unit (0.6, 0.8); msSinceLastHit resets to 0 on a hit.
        sq.updateUnderFire(deltaMs = 16, incoming = fire(hits = 2, dirX = 3f, dirY = 4f))
        val taking = sq.underFire as? UnderFire.Taking ?: fail("expected Taking")
        assertEquals(0, taking.msSinceLastHit)
        assertEquals(0.6f, taking.threatDirX, 1e-4f)
        assertEquals(0.8f, taking.threatDirY, 1e-4f)
        assertEquals("enemy", taking.shooterTeamId)
    }

    @Test
    fun cancellingBearingsStillTaking_withZeroDirection() {
        val sq = squadron()
        // Fire from opposite sides cancels to ~0 ⇒ still under fire, but no usable bearing.
        sq.updateUnderFire(16, fire(hits = 2, dirX = 0f, dirY = 0f))
        val taking = sq.underFire as? UnderFire.Taking ?: fail("expected Taking")
        assertEquals(0f, taking.threatDirX, 1e-4f)
        assertEquals(0f, taking.threatDirY, 1e-4f)
    }

    @Test
    fun quietFramesAgeTheWindowThenDecayToNone() {
        val sq = squadron()
        sq.updateUnderFire(0, fire())
        assertTrue(sq.underFire.isTaking)

        // Age up but stay within the window.
        sq.updateUnderFire(UNDER_FIRE_WINDOW_MS - 1, incoming = null)
        val aged = sq.underFire as? UnderFire.Taking ?: fail("still within window ⇒ Taking")
        assertEquals(UNDER_FIRE_WINDOW_MS - 1, aged.msSinceLastHit)

        // One more tick crosses the window ⇒ decays to None.
        sq.updateUnderFire(1, incoming = null)
        assertEquals(UnderFire.None, sq.underFire)
    }

    @Test
    fun freshFireRefreshesTheWindow() {
        val sq = squadron()
        sq.updateUnderFire(0, fire())
        sq.updateUnderFire(UNDER_FIRE_WINDOW_MS - 1, incoming = null) // nearly decayed
        sq.updateUnderFire(16, fire()) // fresh round refreshes
        assertEquals(0, (sq.underFire as UnderFire.Taking).msSinceLastHit)
    }

    // --- Transition telemetry (UnderFireChanged) ------------------------------

    @Test
    fun emitsUnderFireChangedOnlyOnTheFlip() {
        val events = mutableListOf<UnderFireChanged>()
        val sub: (BattleEvent) -> Unit = { if (it is UnderFireChanged) events += it }
        BattleEvents.subscribeAll(sub)
        try {
            val sq = squadron()
            sq.updateUnderFire(0, fire())            // None → Taking : emit (true)
            sq.updateUnderFire(16, fire())           // sustained     : no emit
            sq.updateUnderFire(16, incoming = null)  // still in window: no emit
            sq.updateUnderFire(UNDER_FIRE_WINDOW_MS, incoming = null) // Taking → None : emit (false)

            assertEquals(2, events.size, "one entry event + one exit event")
            assertEquals(true, events[0].underFire)
            assertEquals("sq-a", events[0].squadronId)
            assertFalse(events[1].underFire)
        } finally {
            BattleEvents.unsubscribeAll(sub)
        }
    }

    // --- Ready auto-close reflex (movementTargetFor) --------------------------

    private val geometry = FleetGeometry(
        ownCenter = point(0f, 0f),
        enemyCenter = point(5000f, 0f),
        enemyUnits = listOf(FlankUnit(point(5000f, 0f), rangeM = 2000f, weight = 1f)),
    )

    @Test
    fun readyHaltsWhenNotUnderFire() {
        val target = movementTargetFor(
            StandingOrder.Ready, point(0f, 0f), geometry,
            nearestEnemyAnchor = point(4800f, 0f), underFire = false,
        )
        assertNull(target, "a Ready squadron not under fire holds position")
    }

    @Test
    fun readyClosesOnNearestEnemyWhenUnderFire() {
        val nearest = point(4800f, 0f)
        val target = movementTargetFor(
            StandingOrder.Ready, point(0f, 0f), geometry,
            nearestEnemyAnchor = nearest, underFire = true,
        )!!
        assertEquals(nearest.x.raw, target.x.raw, 0.001f)
        assertEquals(nearest.y.raw, target.y.raw, 0.001f)
    }

    @Test
    fun readyUnderFireFallsBackToEnemyCentreWithNoNearestAnchor() {
        val target = movementTargetFor(
            StandingOrder.Ready, point(0f, 0f), geometry,
            nearestEnemyAnchor = null, underFire = true,
        )!!
        assertEquals(5000f, target.x.raw, 0.001f)
    }

    @Test
    fun holdNeverClosesEvenUnderFire() {
        // Hold is the deliberate "hold regardless" order — the reflex must NOT fire under it.
        val target = movementTargetFor(
            StandingOrder.Hold, point(0f, 0f), geometry,
            nearestEnemyAnchor = point(4800f, 0f), underFire = true,
        )
        assertNull(target, "Hold stays a hard halt under fire")
    }
}
