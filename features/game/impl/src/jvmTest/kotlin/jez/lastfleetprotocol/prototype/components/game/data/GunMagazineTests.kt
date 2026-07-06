package jez.lastfleetprotocol.prototype.components.game.data

import com.pandulapeter.kubriko.actor.body.BoxBody
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U4a (R4): the burst-magazine ammunition model. Most of it ([Gun] already had
 * magazine + auto-reload-to-full) is exercised end-to-end by the harness digest sweeps; here we
 * cover the pure [Magazine] logic — round accounting, full rearm, and the two additions:
 * **premature rearm** with a partially-spent magazine (proportional duration, refill to full) and
 * the AI-visible `roundsRemaining`/`remainingRearm` accessors surfaced on [Gun].
 *
 * The fire/burst *timing* state machine and bullet spawning stay in [Gun] (engine-coupled, so not
 * unit-driven here); the ammunition bookkeeping under test lives in the engine-free [Magazine].
 */
class GunMagazineTests {

    // -- Magazine: round accounting --

    @Test
    fun spend_decrementsToEmptyThenClamps() {
        val mag = Magazine(capacity = 3, rearmMs = 1000)
        assertEquals(3, mag.rounds)
        repeat(3) { mag.spend() }
        assertTrue(mag.isEmpty())
        mag.spend() // no-op past empty
        assertEquals(0, mag.rounds)
    }

    // -- Magazine: full (automatic) rearm --

    @Test
    fun fullRearm_refillsToCapacity() {
        val mag = Magazine(capacity = 10, rearmMs = 2000)
        repeat(10) { mag.spend() }
        mag.beginFullRearm()
        assertEquals(2000, mag.remainingRearmMs)
        assertFalse(mag.tickRearm(1000)) // partway
        assertEquals(1000, mag.remainingRearmMs)
        assertTrue(mag.tickRearm(1000)) // completes on this tick
        assertEquals(10, mag.rounds)
        assertFalse(mag.isRearming)
    }

    // -- Magazine: premature rearm (the U4a addition) --

    @Test
    fun prematureRearm_takesTimeProportionalToRoundsSpent() {
        val mag = Magazine(capacity = 10, rearmMs = 2000)
        repeat(4) { mag.spend() } // 4 of 10 spent → 40%
        mag.beginPrematureRearm()
        assertEquals(800, mag.remainingRearmMs, "40% spent → 40% of the 2000 ms rearm")
    }

    @Test
    fun prematureRearm_refillsToFullKeepingUnspentRounds() {
        val mag = Magazine(capacity = 10, rearmMs = 2000)
        repeat(4) { mag.spend() }
        mag.beginPrematureRearm()
        assertTrue(mag.tickRearm(800))
        assertEquals(10, mag.rounds, "refill always tops back up to capacity")
    }

    @Test
    fun prematureRearm_isNoOpOnFullMagazine() {
        val mag = Magazine(capacity = 10, rearmMs = 2000)
        mag.beginPrematureRearm()
        assertFalse(mag.isRearming, "nothing spent → nothing to rearm")
        assertEquals(10, mag.rounds)
    }

    @Test
    fun prematureRearm_isIdempotentWhileRearming() {
        val mag = Magazine(capacity = 10, rearmMs = 2000)
        repeat(4) { mag.spend() }
        mag.beginPrematureRearm()
        mag.tickRearm(200)
        val remaining = mag.remainingRearmMs // 600
        mag.beginPrematureRearm() // repeated command must not restart/extend
        assertEquals(remaining, mag.remainingRearmMs)
    }

    @Test
    fun degenerateSingleRoundMagazine_spendsThenRearms() {
        // magazineSize 1 = a plain single-shot weapon: fire one, empty, full rearm back to one.
        val mag = Magazine(capacity = 1, rearmMs = 1500)
        mag.spend()
        assertTrue(mag.isEmpty())
        mag.beginFullRearm()
        assertTrue(mag.tickRearm(1500))
        assertEquals(1, mag.rounds)
    }

    // -- Gun: the AI-visible accessors are wired to the magazine (no firing needed) --

    @Test
    fun gun_freshMagazineExposesFullRoundsAndNoRearm() {
        val gun = Gun(
            turretBody = BoxBody(),
            muzzleOffset = SceneOffset.Zero,
            gunData = GunData(
                projectileStats = ProjectileStats(
                    damage = 10f, armourPiercing = 5f, toHitModifier = 0f, speed = 200f, lifetimeMs = 4000,
                ),
                aimTolerance = com.pandulapeter.kubriko.types.AngleRadians.TwoPi / 1440f,
                magazineCapacity = 8,
                reloadMilliseconds = 2000,
                shotsPerBurst = 3,
                burstCycleMilliseconds = 50,
                cycleMilliseconds = 700,
            ),
            teamId = "test",
            shooterVelocity = { SceneOffset.Zero },
        )
        assertEquals(8, gun.roundsRemaining)
        assertEquals(0, gun.remainingRearmMs)
        assertFalse(gun.isRearming)
        gun.beginPrematureRearm() // full magazine → no-op
        assertFalse(gun.isRearming)
        assertEquals(8, gun.roundsRemaining)
    }
}
