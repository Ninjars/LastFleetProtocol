package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Unit A2: the pure doctrine geometry — weakest-wing pick, fleet centroid, and the own-relative side
 * read the executor uses to concentrate the hammer. Driven by plain test [Squadron]s (no Kubriko).
 */
class DoctrineGeometryTest {

    private fun squad(id: String, vararg members: FakeSquadronMember) =
        Squadron(squadronId = id, role = "test", members = members.toList(), teamId = "enemy")

    private fun member(id: String, x: Float = 0f, y: Float = 0f) = FakeSquadronMember(id, x, y)

    @Test
    fun weakestOpposingPicksFewestMembersWithStableIdTieBreak() {
        val big = squad("e-big", member("b0"), member("b1"), member("b2"))
        val smallA = squad("e-a", member("a0"))
        val smallB = squad("e-b", member("z0")) // same size as smallA — id breaks the tie

        val weakest = DoctrineGeometry.weakestOpposing(listOf(big, smallB, smallA))

        assertEquals("e-a", weakest?.squadronId, "fewest members, ties broken by squadronId ascending")
    }

    @Test
    fun weakestOpposingSkipsEliminatedAndIsNullWhenNoneLive() {
        val dead = squad("e-dead", member("d0").apply { destroy() })
        assertNull(DoctrineGeometry.weakestOpposing(listOf(dead)), "an all-dead board has no weakest wing")

        val live = squad("e-live", member("l0"), member("l1"))
        assertEquals("e-live", DoctrineGeometry.weakestOpposing(listOf(dead, live))?.squadronId)
    }

    @Test
    fun sideOfReadsLeftRightAcrossTheInterFleetAxis() {
        // Own at origin, enemy straight ahead on +X ⇒ axis = (1,0). A point at +Y is to the "left".
        val own = FakeSquadronMember.sceneOffset(0f, 0f)
        val enemy = FakeSquadronMember.sceneOffset(1000f, 0f)

        val left = DoctrineGeometry.sideOf(FakeSquadronMember.sceneOffset(1000f, 500f), own, enemy)
        val right = DoctrineGeometry.sideOf(FakeSquadronMember.sceneOffset(1000f, -500f), own, enemy)

        // cross(axis, point-own): +Y ⇒ cross>0 ⇒ CounterClockwise; -Y ⇒ CW (mirrors FleetGeometry.sideFor).
        assertEquals(OrbitDirection.CounterClockwise, left)
        assertEquals(OrbitDirection.Clockwise, right)
        assertNull(
            DoctrineGeometry.sideOf(own, own, own),
            "coincident fleet centres are degenerate — no axis, no side",
        )
    }

    @Test
    fun weakWingSideFollowsTheWeakestSquadronsSide() {
        val own = listOf(squad("p", member("p0", 0f, 0f)))
        // Enemy centre is ahead on +X; the weakest wing sits on the +Y (CCW) side.
        val strong = squad("e-strong", member("s0", 1000f, -400f), member("s1", 1000f, -450f))
        val weak = squad("e-weak", member("w0", 1000f, 500f))

        val side = DoctrineGeometry.weakWingSide(weak, own, listOf(strong, weak))

        assertEquals(OrbitDirection.CounterClockwise, side)
        assertNull(DoctrineGeometry.weakWingSide(null, own, listOf(strong, weak)), "no target ⇒ no side")
    }
}
