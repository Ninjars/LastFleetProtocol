package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ShipDesignVersionGuardTest {

    @Test
    fun currentVersionPassesThrough() {
        val design = ShipDesign(name = "current")

        assertEquals(design, design.requireSupportedVersion("test"))
    }

    @Test
    fun legacyVersionFailsWithReExportInstruction() {
        val error = assertFailsWith<ShipDesignLoadError.UnsupportedFormat> {
            ShipDesign(name = "legacy", formatVersion = 3)
                .requireSupportedVersion("designs/legacy.json")
        }

        assertTrue(error.message?.contains("formatVersion=3") == true)
        assertTrue(error.message?.contains("re-author or re-export") == true)
        assertTrue(error.message?.contains("designs/legacy.json") == true)
    }
}
