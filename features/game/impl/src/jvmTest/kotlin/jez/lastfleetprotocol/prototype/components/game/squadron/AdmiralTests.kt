package jez.lastfleetprotocol.prototype.components.game.squadron

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Unit coverage for the two harness-only admirals of the agency-delta ladder (harness plan U6):
 * [PassiveAdmiral] (the floor — issues nothing) and [ScriptedAdmiral] (the deterministic
 * concentrate-on-the-weak-wing heuristic). Driven directly over [FakeSquadronMember]s, no Kubriko.
 * [RandomAdmiral]'s own stream is covered by [RandomAdmiralTests]; here we only check it satisfies
 * the [Admiral.command] adapter.
 */
class AdmiralTests {

    private fun squadron(id: String, count: Int, x: Float = 0f, y: Float = 0f): Squadron {
        val members = (0 until count).map { FakeSquadronMember("$id#$it", x = x + it * 10f, y = y) }
        return Squadron(squadronId = id, role = "line", members = members)
    }

    @Test
    fun `passive admiral issues no orders and never mutates a squadron`() {
        val own = listOf(squadron("player-a", count = 3), squadron("player-b", count = 2))
        val enemy = listOf(squadron("enemy-a", count = 3, x = 5_000f))

        repeat(100) { PassiveAdmiral.command(own, enemy, deltaMs = 100) }

        // Everything stays at the freshly-spawned defaults — the "no orders after spawn" baseline.
        // Since U5 the freshly-spawned posture is *unspecified* (null) — the passive admiral must not
        // impose one, so each ship keeps fighting on its own authored default.
        for (sq in own) {
            assertEquals(StandingOrder.Ready, sq.order, "${sq.squadronId} order changed")
            assertNull(sq.posture, "${sq.squadronId} posture changed (should stay unspecified)")
            assertSame(FocusFire.None, sq.focusFire, "${sq.squadronId} focus changed")
        }
    }

    @Test
    fun `scripted admiral concentrates assault + focus fire on the weakest enemy squadron`() {
        val own = listOf(squadron("player-a", count = 3), squadron("player-b", count = 2))
        // enemy-weak has the fewest members — the target the heuristic must concentrate on.
        val strong = squadron("enemy-strong", count = 4, x = 5_000f)
        val weak = squadron("enemy-weak", count = 1, x = 5_000f, y = 2_000f)
        val enemy = listOf(strong, weak)

        // Pre-armed: one tick past the (zeroed) cadence fires the first decision.
        ScriptedAdmiral().command(own, enemy, deltaMs = ScriptedAdmiral.DEFAULT_CADENCE_MS)

        for (sq in own) {
            assertEquals(StandingOrder.Assault, sq.order, "${sq.squadronId} not pressing")
            assertEquals(ScriptedAdmiral.PRESS_POSTURE, sq.posture, "${sq.squadronId} posture")
            assertEquals(FocusFire.Squadron("enemy-weak"), sq.focusFire, "${sq.squadronId} focus target")
        }
    }

    @Test
    fun `scripted admiral authored-default variant concentrates force but leaves posture unspecified`() {
        // Spinal-Weapons U5 (R5): pressPosture=false still concentrates the assault + focus fire on the
        // weak wing, but imposes NO posture — each ship fights on its authored default doctrine.
        val own = listOf(squadron("player-a", count = 3), squadron("player-b", count = 2))
        val enemy = listOf(squadron("enemy-weak", count = 1, x = 5_000f))

        ScriptedAdmiral(pressPosture = false).command(own, enemy, deltaMs = ScriptedAdmiral.DEFAULT_CADENCE_MS)

        for (sq in own) {
            assertEquals(StandingOrder.Assault, sq.order, "${sq.squadronId} should still press the weak wing")
            assertNull(sq.posture, "${sq.squadronId} posture must stay unspecified (authored-default variant)")
            assertEquals(FocusFire.Squadron("enemy-weak"), sq.focusFire, "${sq.squadronId} focus target")
        }
    }

    @Test
    fun `scripted admiral only re-evaluates on its cadence`() {
        val own = listOf(squadron("player-a", count = 2))
        val enemy = listOf(squadron("enemy-a", count = 1, x = 5_000f))
        val admiral = ScriptedAdmiral(cadenceMs = 3_000)

        // Sub-cadence tick from a fresh admiral (reset the pre-arm by first consuming it): the first
        // call fires (pre-armed), so use a fresh admiral and a tiny step to prove the gate holds.
        val gated = ScriptedAdmiral(cadenceMs = 3_000)
        // Fire the pre-armed decision, then a small step must NOT re-issue (order already Assault, but
        // we assert the internal gate by checking focus does not flip when the weak wing changes).
        gated.command(own, enemy, deltaMs = 3_000)
        val enemy2 = listOf(squadron("enemy-b", count = 1, x = 5_000f))
        gated.command(own, enemy2, deltaMs = 100) // well under cadence → no re-decision
        assertEquals(FocusFire.Squadron("enemy-a"), own[0].focusFire, "re-decided before cadence elapsed")

        // And it does re-decide once the cadence is reached again.
        admiral.command(own, enemy, deltaMs = 3_000)
        admiral.command(own, enemy2, deltaMs = 3_000)
        assertEquals(FocusFire.Squadron("enemy-b"), own[0].focusFire, "did not re-decide after cadence")
    }

    @Test
    fun `scripted admiral issues nothing when the enemy has no live squadron`() {
        val own = listOf(squadron("player-a", count = 2))
        val dead = squadron("enemy-a", count = 1, x = 5_000f).also { it.members.forEach { m -> (m as FakeSquadronMember).destroy() } }

        ScriptedAdmiral().command(own, listOf(dead), deltaMs = ScriptedAdmiral.DEFAULT_CADENCE_MS)

        assertEquals(StandingOrder.Ready, own[0].order, "issued an order with no target")
        assertSame(FocusFire.None, own[0].focusFire, "designated focus with no target")
    }

    @Test
    fun `random admiral satisfies the Admiral adapter`() {
        val own = listOf(squadron("player-a", count = 3))
        val enemy = listOf(squadron("enemy-a", count = 3, x = 5_000f))
        val admiral = RandomAdmiral(random = kotlin.random.Random(1), intervalRangeMs = RandomAdmiral.IntervalRangeMs(1_000, 1_000))

        // The command() adapter maps opposing squadrons → anchors and drives the same stream; over
        // enough frames at a 1s interval it must have issued at least one order.
        repeat(30) { admiral.command(own, enemy, deltaMs = 100) }
        assertTrue(admiral.ordersIssued.isNotEmpty(), "adapter never issued an order")
    }
}
