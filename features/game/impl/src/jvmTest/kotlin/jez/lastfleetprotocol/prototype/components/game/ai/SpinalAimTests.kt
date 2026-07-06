package jez.lastfleetprotocol.prototype.components.game.ai

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U3 (R3, C3): the pure hysteresis behind spinal-aim engagement. Enter at 1.2× the
 * spinal's effective range, hold out to 1.35× — so a ship translating near the boundary keeps one
 * heading source instead of flip-flopping. Range ≤ 0 (no spinal mount) never aims.
 */
class SpinalAimTests {

    private val range = 800f

    @Test
    fun entersOnlyInsideEnterFraction() {
        // Just inside 1.2× → enter; just outside → do not enter.
        assertTrue(SpinalAim.shouldAim(currentlyAiming = false, distance = range * 1.15f, range = range))
        assertFalse(SpinalAim.shouldAim(currentlyAiming = false, distance = range * 1.25f, range = range))
    }

    @Test
    fun hysteresis_holdsAcrossTheBand() {
        val boundaryStraddle = range * 1.3f // between enter (1.2×) and exit (1.35×)
        // Already aiming → keeps aiming across the band.
        assertTrue(SpinalAim.shouldAim(currentlyAiming = true, distance = boundaryStraddle, range = range))
        // Not yet aiming at the same distance → stays out (must first close inside 1.2×).
        assertFalse(SpinalAim.shouldAim(currentlyAiming = false, distance = boundaryStraddle, range = range))
    }

    @Test
    fun exitsBeyondExitFraction() {
        assertFalse(SpinalAim.shouldAim(currentlyAiming = true, distance = range * 1.4f, range = range))
    }

    @Test
    fun noSpinalMount_neverAims() {
        assertFalse(SpinalAim.shouldAim(currentlyAiming = false, distance = 10f, range = 0f))
        assertFalse(SpinalAim.shouldAim(currentlyAiming = true, distance = 10f, range = 0f))
    }
}
