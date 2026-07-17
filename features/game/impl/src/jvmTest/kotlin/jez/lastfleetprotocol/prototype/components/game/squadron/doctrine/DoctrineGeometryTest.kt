package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Unit A2: the pure doctrine geometry — the weakest-wing pick the executor concentrates focus-fire on.
 * (Flank *movement* is lane-aware in the squadron tick's own `sideFor`; the doctrine no longer re-derives
 * a flank side, so there is no side/centroid geometry to test here.) Driven by plain test [Squadron]s.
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
}
