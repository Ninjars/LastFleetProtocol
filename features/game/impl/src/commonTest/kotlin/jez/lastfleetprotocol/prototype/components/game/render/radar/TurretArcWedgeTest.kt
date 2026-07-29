package jez.lastfleetprotocol.prototype.components.game.render.radar

import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Turret-Arcs U1b: the pure wedge geometry behind the arc/facing debug overlay. The [RadarOverlay]
 * draw itself is engine-coupled (a `DrawScope`), so the geometry is factored into [turretArcWedge]
 * and exercised here directly — mirroring how [TurretArcTests] covers `TurretArc`.
 */
class TurretArcWedgeTest {

    private val tol = 1e-4f
    // A spinal micro-arc: ∓2.5° about the mount's default facing.
    private val minArc = (-2.5f * PI.toFloat() / 180f)
    private val maxArc = (2.5f * PI.toFloat() / 180f)

    @Test
    fun boundedMount_wedgeSpansDefaultFacingPlusArcOffsets() {
        val default = 0.4f
        val wedge = turretArcWedge(
            hullRotationRad = 0f,
            defaultFacing = default,
            minArc = minArc,
            maxArc = maxArc,
            currentRotationRad = 0f,
        )
        assertFalse(wedge.isFree360, "an arc-bounded mount is not free-360")
        assertEquals(default + minArc, wedge.startAngleRad, tol)
        assertEquals(default + maxArc, wedge.endAngleRad, tol)
    }

    @Test
    fun boundedMount_hullRotationLiftsWedgeIntoWorldFrame() {
        val hull = 1.2f
        val default = 0.4f
        val wedge = turretArcWedge(
            hullRotationRad = hull,
            defaultFacing = default,
            minArc = minArc,
            maxArc = maxArc,
            currentRotationRad = 0f,
        )
        assertEquals(hull + default + minArc, wedge.startAngleRad, tol)
        assertEquals(hull + default + maxArc, wedge.endAngleRad, tol)
    }

    @Test
    fun nullArc_isTreatedAsFree360() {
        // Either edge null → free 360°, so the overlay draws a ring instead of a wedge.
        assertTrue(turretArcWedge(0f, 0f, minArc = null, maxArc = maxArc, currentRotationRad = 0f).isFree360)
        assertTrue(turretArcWedge(0f, 0f, minArc = minArc, maxArc = null, currentRotationRad = 0f).isFree360)
        assertTrue(turretArcWedge(0f, 0f, minArc = null, maxArc = null, currentRotationRad = 0f).isFree360)
    }

    @Test
    fun facingTick_tracksCurrentRotationPlusHull() {
        // The facing tick follows the live hull-relative turret rotation, lifted by the hull heading.
        val hull = 0.5f
        val current = 0.3f
        val free = turretArcWedge(hull, defaultFacing = 0f, minArc = null, maxArc = null, currentRotationRad = current)
        assertEquals(hull + current, free.facingAngleRad, tol)

        val bounded = turretArcWedge(hull, defaultFacing = 0.4f, minArc = minArc, maxArc = maxArc, currentRotationRad = current)
        assertEquals(hull + current, bounded.facingAngleRad, tol)
    }
}
