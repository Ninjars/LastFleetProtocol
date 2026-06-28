package jez.lastfleetprotocol.prototype.components.game.render.radar

import jez.lastfleetprotocol.prototype.components.game.systems.DamageState
import jez.lastfleetprotocol.prototype.components.game.systems.SystemStateSnapshot
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 3 (R12): the module-status strip's pure selection + colour logic — impaired-only,
 * severity-ordered, deterministically capped, with an exhaustive colour ramp. The draw itself
 * (screen-space dots) is not unit-tested; this is the testable kernel behind it.
 */
class ModuleStatusStripTest {

    private fun snap(vararg pairs: Pair<InternalSystemType, DamageState>) =
        pairs.map { (type, state) -> SystemStateSnapshot(type, state) }

    @Test
    fun strip_healthyShip_isEmpty() {
        val cells = moduleStatusStrip(
            snap(
                InternalSystemType.REACTOR to DamageState.HEALTHY,
                InternalSystemType.MAIN_ENGINE to DamageState.HEALTHY,
            ),
        )
        assertTrue(cells.isEmpty(), "A healthy ship shows no strip (impaired-only, no clutter)")
    }

    @Test
    fun strip_showsOnlyImpairedModules() {
        val cells = moduleStatusStrip(
            snap(
                InternalSystemType.REACTOR to DamageState.HEALTHY,
                InternalSystemType.MAIN_ENGINE to DamageState.DISABLED,
                InternalSystemType.BRIDGE to DamageState.DESTROYED,
            ),
        )
        assertEquals(
            setOf(InternalSystemType.MAIN_ENGINE, InternalSystemType.BRIDGE),
            cells.map { it.type }.toSet(),
            "Healthy modules are omitted; impaired ones are shown",
        )
    }

    @Test
    fun strip_oneDisabledOneDestroyed_yieldsTwoCells() {
        // Plan happy path: disabled + destroyed -> two cells (red + dark-red).
        val cells = moduleStatusStrip(
            snap(
                InternalSystemType.MAIN_ENGINE to DamageState.DISABLED,
                InternalSystemType.BRIDGE to DamageState.DESTROYED,
            ),
        )
        assertEquals(2, cells.size)
        assertEquals(
            listOf(DamageState.DESTROYED, DamageState.DISABLED),
            cells.map { it.state },
            "Cells are ordered most-severe first",
        )
    }

    @Test
    fun strip_ordersBySeverityThenStableByType() {
        val cells = moduleStatusStrip(
            snap(
                InternalSystemType.KEEL to DamageState.DAMAGED,
                InternalSystemType.REACTOR to DamageState.DESTROYED,
                InternalSystemType.BRIDGE to DamageState.DAMAGED,
                InternalSystemType.MAIN_ENGINE to DamageState.DISABLED,
            ),
        )
        // Severity descending; ties broken by enum ordinal (REACTOR<MAIN_ENGINE<BRIDGE<KEEL).
        assertEquals(
            listOf(
                InternalSystemType.REACTOR to DamageState.DESTROYED,
                InternalSystemType.MAIN_ENGINE to DamageState.DISABLED,
                InternalSystemType.BRIDGE to DamageState.DAMAGED,
                InternalSystemType.KEEL to DamageState.DAMAGED,
            ),
            cells.map { it.type to it.state },
        )
    }

    @Test
    fun strip_overflow_keepsTheMostSevere_deterministically() {
        val many = snap(
            InternalSystemType.REACTOR to DamageState.DAMAGED,
            InternalSystemType.MAIN_ENGINE to DamageState.DAMAGED,
            InternalSystemType.BRIDGE to DamageState.DESTROYED,
            InternalSystemType.KEEL to DamageState.DISABLED,
        )
        val cells = moduleStatusStrip(many, maxCells = 2)

        assertEquals(2, cells.size, "Capped at maxCells")
        assertEquals(
            listOf(DamageState.DESTROYED, DamageState.DISABLED),
            cells.map { it.state },
            "Overflow drops the least severe; the most severe survive",
        )
    }

    // --- Colour ramp: exhaustive over DamageState, hidden when healthy ---

    // --- Repair-progress border reveal (U8): bottom → sides up → top at ~95% ---

    @Test
    fun repairBorder_zeroProgress_drawsNothing() {
        val reveal = repairBorderReveal(0f)
        assertEquals(false, reveal.drawBottom)
        assertEquals(0f, reveal.sideFraction)
        assertEquals(false, reveal.drawTop)
    }

    @Test
    fun repairBorder_lowProgress_isBottomAndPartialSidesOnly() {
        val reveal = repairBorderReveal(0.3f)
        assertTrue(reveal.drawBottom, "bottom edge appears as soon as repair starts")
        assertEquals(0.3f, reveal.sideFraction, "sides extend up by the repair fraction")
        assertTrue(!reveal.drawTop, "top is not closed until near completion")
    }

    @Test
    fun repairBorder_topClosesOnlyNearCompletion() {
        assertTrue(!repairBorderReveal(0.94f).drawTop, "below the threshold the box is still open")
        assertTrue(repairBorderReveal(REPAIR_BORDER_TOP_REVEAL).drawTop, "at the threshold the top closes")
        assertTrue(repairBorderReveal(1f).drawTop, "fully repaired draws the complete box")
    }

    @Test
    fun repairBorder_clampsOutOfRangeProgress() {
        assertEquals(0f, repairBorderReveal(-0.5f).sideFraction)
        assertEquals(1f, repairBorderReveal(1.5f).sideFraction)
        assertTrue(repairBorderReveal(1.5f).drawTop)
    }

    @Test
    fun colour_healthy_hasNoColour() {
        assertNull(
            moduleStatusColor(DamageState.HEALTHY, DefaultBattleTheme),
            "Healthy modules draw nothing",
        )
    }

    @Test
    fun colour_impairedStates_mapToDistinctRamp() {
        val damaged = moduleStatusColor(DamageState.DAMAGED, DefaultBattleTheme)
        val disabled = moduleStatusColor(DamageState.DISABLED, DefaultBattleTheme)
        val destroyed = moduleStatusColor(DamageState.DESTROYED, DefaultBattleTheme)

        assertNotNull(damaged)
        assertNotNull(disabled)
        assertNotNull(destroyed)
        assertEquals(
            3,
            setOf(damaged, disabled, destroyed).size,
            "yellow -> red -> dark-red must be three distinct colours",
        )
    }
}
