package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.systems.DamageState
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 2 (R13): the console-logger sink is the debug instrument and the foundation for later
 * audio/FX. It narrates module-level moments (system disabled/destroyed) and ship losses; the
 * hit-by-hit projectile outcomes belong to the radar markers, not the story log.
 *
 * A pluggable [sink] keeps the formatting + lifecycle testable without reading stdout.
 */
class CombatEventLoggerTest {

    private val contact = SceneOffset(0f.sceneUnit, 0f.sceneUnit)

    @BeforeTest
    fun setUp() = BattleEvents.reset()

    @AfterTest
    fun tearDown() = BattleEvents.reset()

    private fun disabledEvent(type: InternalSystemType = InternalSystemType.MAIN_ENGINE) =
        ImpactEvent.SystemStateChanged(
            position = contact,
            teamId = "enemy",
            shipName = "enemy frigate 1",
            systemType = type,
            state = DamageState.DISABLED,
        )

    @Test
    fun attachedLogger_receivesAndFormatsSystemStateChange() {
        val lines = mutableListOf<String>()
        val logger = CombatEventLogger(sink = lines::add)
        logger.attach()

        BattleEvents.emit(disabledEvent())

        assertEquals(1, lines.size)
        val line = lines.single()
        assertTrue(line.contains("MAIN_ENGINE"), "line names the system: $line")
        assertTrue(line.contains("DISABLED"), "line names the new state: $line")
        assertTrue(line.contains("frigate"), "line names the ship class: $line")
    }

    @Test
    fun detachedLogger_receivesNothing() {
        val lines = mutableListOf<String>()
        val logger = CombatEventLogger(sink = lines::add)
        logger.attach()
        logger.detach()

        BattleEvents.emit(disabledEvent())

        assertTrue(lines.isEmpty())
        assertEquals(0, BattleEvents.subscriberCount)
    }

    @Test
    fun reset_dropsTheLoggerSubscription() {
        val lines = mutableListOf<String>()
        CombatEventLogger(sink = lines::add).attach()

        BattleEvents.reset()
        BattleEvents.emit(disabledEvent())

        assertTrue(lines.isEmpty(), "reset (clearScene) detaches the logger like any subscriber")
    }

    // --- formatLine: narration moments are logged; projectile-outcome markers are not ---

    @Test
    fun formatLine_systemDestroyed_isNarrated() {
        val line = formatCombatLogLine(
            ImpactEvent.SystemStateChanged(
                position = contact,
                teamId = "player",
                shipName = "player cruiser 1",
                systemType = InternalSystemType.REACTOR,
                state = DamageState.DESTROYED,
            ),
        )
        assertTrue(line != null && line.contains("REACTOR") && line.contains("DESTROYED"), "got: $line")
    }

    @Test
    fun formatLine_shipLost_isNarrated() {
        val line = formatCombatLogLine(
            ImpactEvent.ShipLost(
                position = contact,
                teamId = "enemy",
                shipClass = "frigate",
                cause = DestructionCause.HULL,
            ),
        )
        assertTrue(line != null && line.contains("frigate"), "got: $line")
    }

    @Test
    fun formatLine_sharesShipNameAcrossModuleAndLossLines_forCollation() {
        // The introspection value: every line for one ship leads with the same human-legible id,
        // so a reader/grep can group a ship's module damage with its eventual loss.
        val name = "enemy frigate 2"
        val moduleLine = formatCombatLogLine(
            ImpactEvent.SystemStateChanged(
                position = contact,
                teamId = "enemy",
                shipName = name,
                systemType = InternalSystemType.MAIN_ENGINE,
                state = DamageState.DISABLED,
            ),
        )
        val lossLine = formatCombatLogLine(
            ImpactEvent.ShipLost(
                position = contact,
                teamId = "enemy",
                shipClass = "frigate",
                cause = DestructionCause.HULL,
                shipName = name,
            ),
        )

        assertNotNull(moduleLine)
        assertNotNull(lossLine)
        assertTrue(moduleLine.contains(name), "module line carries the ship id: $moduleLine")
        assertTrue(lossLine.contains(name), "loss line carries the same ship id: $lossLine")
    }

    @Test
    fun formatLine_projectileOutcomes_areNotNarrated() {
        assertNull(formatCombatLogLine(ImpactEvent.Ricochet(contact, "player", "enemy")))
        assertNull(formatCombatLogLine(ImpactEvent.Deflect(contact, "player", "enemy")))
        assertNull(formatCombatLogLine(ImpactEvent.Penetrate(contact, "player", "enemy", damage = 5f)))
    }
}
