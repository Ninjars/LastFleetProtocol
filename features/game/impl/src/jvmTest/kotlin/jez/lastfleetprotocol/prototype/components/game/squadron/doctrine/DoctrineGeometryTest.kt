package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Unit A2 / B3: the pure doctrine geometry — the weakest-wing focus-fire pick, plus the ACTIVE mass lever
 * ([DoctrineGeometry.flankSideTowardWeakest]) that steers the hammer onto the weakest wing's *side*.
 * Driven by plain positioned test [Squadron]s; the flank-side rule must match the squadron tick's `sideFor`.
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

    // --- ACTIVE mass lever: flank side toward the weakest enemy wing (B3) --------------------------
    // Own fleet at origin, enemy fleet at +y (axis = (0,1)). A weak wing at +x is on the Clockwise
    // side, at −x on the CounterClockwise side — matching the tick's `sideFor` (cross<0 → Clockwise).

    private fun own() = squad("own", member("o0", 0f, 0f), member("o1", 0f, 0f))

    @Test
    fun flankSideTowardWeakestPointsRightWhenWeakWingIsOnTheRight() {
        val strongLeft = squad("e-strong", member("s0", -500f, 1000f), member("s1", -500f, 1000f), member("s2", -500f, 1000f))
        val weakRight = squad("e-weak", member("w0", 500f, 1000f))
        assertEquals(
            OrbitDirection.Clockwise,
            DoctrineGeometry.flankSideTowardWeakest(listOf(own()), listOf(strongLeft, weakRight)),
            "weakest wing on the +x side → Clockwise (matches sideFor)",
        )
    }

    @Test
    fun flankSideTowardWeakestPointsLeftWhenWeakWingIsOnTheLeft() {
        val weakLeft = squad("e-weak", member("w0", -500f, 1000f))
        val strongRight = squad("e-strong", member("s0", 500f, 1000f), member("s1", 500f, 1000f), member("s2", 500f, 1000f))
        assertEquals(
            OrbitDirection.CounterClockwise,
            DoctrineGeometry.flankSideTowardWeakest(listOf(own()), listOf(weakLeft, strongRight)),
            "weakest wing on the −x side → CounterClockwise",
        )
    }

    @Test
    fun flankSideTowardWeakestIsNullWhenDegenerate() {
        // No live enemy → nothing to concentrate on.
        assertNull(DoctrineGeometry.flankSideTowardWeakest(listOf(own()), emptyList()))
        // Weakest wing exactly on the inter-fleet axis → no defined side → null (keep Auto).
        val onAxis = squad("e-axis", member("x0", 0f, 1000f))
        val strong = squad("e-strong", member("s0", 0f, 1000f), member("s1", 0f, 1000f))
        assertNull(DoctrineGeometry.flankSideTowardWeakest(listOf(own()), listOf(onAxis, strong)))
    }
}
