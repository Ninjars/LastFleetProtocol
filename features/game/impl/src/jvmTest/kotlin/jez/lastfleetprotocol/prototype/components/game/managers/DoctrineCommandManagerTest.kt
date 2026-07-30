package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanPresets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit B4.1: the player's [DoctrineCommandManager] — bind → toggle → R21 cooldown → re-enable. Pure
 * field I/O over a real [BattleplanAdmiral] (no Kubriko); asserts the "Concentrate" verb flips the plan's
 * intervention latch and that the cooldown gates re-toggling until it elapses.
 */
class DoctrineCommandManagerTest {

    private fun assaultAdmiral() = BattleplanAdmiral(
        plan = BattleplanPresets.assault(vanSquadrons = listOf("van"), hammerSquadrons = listOf("hammer")),
        teamId = Ship.TEAM_PLAYER,
    )

    private fun skirmishAdmiral() = BattleplanAdmiral(
        plan = BattleplanPresets.skirmish(screenSquadrons = listOf("screen-a", "screen-b")),
        teamId = Ship.TEAM_PLAYER,
    )

    @Test
    fun noPlan_verbUnavailable() {
        val mgr = DoctrineCommandManager()
        mgr.bind(null)
        assertFalse(mgr.state.value.hasPlan)
        assertFalse(mgr.state.value.canToggle)
        mgr.toggleConcentration() // no-op, does not throw
        assertFalse(mgr.state.value.isConcentrating)
    }

    @Test
    fun nonConcentratingPlan_verbUnavailable() {
        // Skirmish has no enveloping (concentrating) division → the verb is hidden/disabled.
        val mgr = DoctrineCommandManager()
        mgr.bind(skirmishAdmiral())
        assertFalse(mgr.state.value.hasPlan, "a dispersed-screen plan has no mass to concentrate")
    }

    @Test
    fun toggle_flipsInterventionThenCooldownGatesReToggle() {
        val mgr = DoctrineCommandManager()
        mgr.bind(assaultAdmiral())
        assertTrue(mgr.state.value.hasPlan)
        assertFalse(mgr.state.value.isConcentrating, "plans start faithful")
        assertTrue(mgr.state.value.canToggle)

        // Toggle ON → intervening, cooldown armed, verb temporarily disabled.
        mgr.toggleConcentration()
        assertTrue(mgr.state.value.isConcentrating)
        assertEquals(DoctrineCommandManager.COOLDOWN_MS, mgr.state.value.cooldownRemainingMs)
        assertFalse(mgr.state.value.canToggle, "R21 cooldown blocks an immediate re-toggle")

        // A second toggle during the cooldown is a no-op (stays concentrating).
        mgr.toggleConcentration()
        assertTrue(mgr.state.value.isConcentrating)

        // Partial cooldown: still blocked.
        mgr.tick(DoctrineCommandManager.COOLDOWN_MS - 1)
        assertFalse(mgr.state.value.canToggle)

        // Cooldown elapses → verb re-enabled; toggling reverts to faithful.
        mgr.tick(1)
        assertEquals(0, mgr.state.value.cooldownRemainingMs)
        assertTrue(mgr.state.value.canToggle)
        mgr.toggleConcentration()
        assertFalse(mgr.state.value.isConcentrating, "toggling again reverts to faithful execution")
    }

    @Test
    fun rebind_resetsCooldownAndState() {
        val mgr = DoctrineCommandManager()
        mgr.bind(assaultAdmiral())
        mgr.toggleConcentration()
        assertTrue(mgr.state.value.cooldownRemainingMs > 0)

        mgr.bind(assaultAdmiral()) // fresh battle
        assertEquals(0, mgr.state.value.cooldownRemainingMs, "a fresh bind clears the cooldown")
        assertFalse(mgr.state.value.isConcentrating, "a fresh plan starts faithful")
    }
}
