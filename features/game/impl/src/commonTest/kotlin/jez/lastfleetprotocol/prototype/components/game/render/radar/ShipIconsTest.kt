package jez.lastfleetprotocol.prototype.components.game.render.radar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ShipIconsTest {

    @Test
    fun knownClasses_mapToDistinctNonFallbackIcons() {
        val fighter = iconFor("fighter")
        val frigate = iconFor("frigate")
        val cruiser = iconFor("cruiser")

        assertNotEquals(ShipIcon.FALLBACK, fighter)
        assertNotEquals(ShipIcon.FALLBACK, frigate)
        assertNotEquals(ShipIcon.FALLBACK, cruiser)

        // All three are distinct from one another.
        assertEquals(3, setOf(fighter, frigate, cruiser).size)
    }

    @Test
    fun mapping_isCaseInsensitive() {
        assertEquals(iconFor("cruiser"), iconFor("CRUISER"))
        assertEquals(iconFor("fighter"), iconFor("Fighter"))
        assertEquals(iconFor("frigate"), iconFor("  FRIGATE  "))
    }

    @Test
    fun blankOrUnknownClass_returnsFallback() {
        assertEquals(ShipIcon.FALLBACK, iconFor(""))
        assertEquals(ShipIcon.FALLBACK, iconFor("   "))
        assertEquals(ShipIcon.FALLBACK, iconFor("unknown_xyz"))
    }

    @Test
    fun everyKnownClass_resolvesToItsExpectedIcon() {
        assertTrue(iconFor("fighter") == ShipIcon.FIGHTER)
        assertTrue(iconFor("frigate") == ShipIcon.FRIGATE)
        assertTrue(iconFor("cruiser") == ShipIcon.CRUISER)
    }
}
