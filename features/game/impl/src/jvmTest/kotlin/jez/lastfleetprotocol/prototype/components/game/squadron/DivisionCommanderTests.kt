package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Division
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionGoalKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DivisionRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Unit 7 — the runtime [DivisionCommander] goal-state machine (Autonomous Combat Foundation).
 *
 * Kubriko-pure: exercises the commander with plain [Squadron]s built from [FakeSquadronMember]s (no
 * engine, no `Ship`). Covers compilation of opening orders (R2), the opening-order issuance seam
 * (R3), the Active → Complete / Infeasible → Fallback goal-state machine (R4), clean deactivation on
 * division loss, the compilation-time failure modes, and the AE9 structural authority boundary (no
 * cross-division reassignment).
 */
class DivisionCommanderTests {

    // --- Fixtures -------------------------------------------------------------------------------

    private fun squadron(
        id: String,
        activeMembers: Int = 3,
        withdrawing: Boolean = false,
        destroyed: Boolean = false,
    ): Squadron {
        val members = (0 until activeMembers).map { i ->
            FakeSquadronMember("$id#$i").also {
                if (destroyed) it.destroy() else if (withdrawing) it.withdraw()
            }
        }
        return Squadron(squadronId = id, role = "ref", members = members)
    }

    /** A visible enemy (one contact, 3 ships) — keeps a goal from completing. */
    private val enemyPresent = EnemyObservation(listOf(EnemyContact(anchor = null, shipCount = 3)))

    private fun commander(
        goal: DivisionGoalKind,
        role: DivisionRole,
        vararg squadrons: Squadron,
        divisionId: String = "div",
    ) = DivisionCommander(divisionId, goal, role, squadrons.toList(), teamId = "player")

    // --- Compilation (R2) -----------------------------------------------------------------------

    @Test
    fun `compileOpeningOrders builds one commander per division with its own goal role and squadrons`() {
        val line = squadron("line-sq")
        val flank = squadron("flank-sq")
        val plan = Battleplan(
            id = "fa-plan",
            divisions = listOf(
                Division("line", DivisionRole.VAN, listOf("line-sq"), DivisionGoalKind.ENGAGE_LINE),
                Division("flank", DivisionRole.HAMMER, listOf("flank-sq"), DivisionGoalKind.FLANK_AND_ATTACK_REAR),
            ),
        )

        val commanders = DivisionCommander.compileOpeningOrders(
            plan, "player", mapOf("line-sq" to line, "flank-sq" to flank),
        )

        assertEquals(2, commanders.size)
        assertEquals("line", commanders[0].divisionId)
        assertEquals(DivisionGoalKind.ENGAGE_LINE, commanders[0].goal)
        assertEquals("flank", commanders[1].divisionId)
        assertEquals(DivisionGoalKind.FLANK_AND_ATTACK_REAR, commanders[1].goal)
    }

    @Test
    fun `compilation fails when a division references a missing squadron`() {
        val plan = Battleplan(
            id = "fa-plan",
            divisions = listOf(
                Division("line", DivisionRole.VAN, listOf("ghost-sq"), DivisionGoalKind.ENGAGE_LINE),
            ),
        )
        assertFailsWith<IllegalStateException> {
            DivisionCommander.compileOpeningOrders(plan, "player", mapOf("line-sq" to squadron("line-sq")))
        }
    }

    @Test
    fun `compilation fails when a division has no goal in opening-orders mode`() {
        val plan = Battleplan(
            id = "fa-plan",
            divisions = listOf(Division("line", DivisionRole.VAN, listOf("line-sq"), goal = null)),
        )
        assertFailsWith<IllegalStateException> {
            DivisionCommander.compileOpeningOrders(plan, "player", mapOf("line-sq" to squadron("line-sq")))
        }
    }

    // --- Opening-order issuance (R3) -------------------------------------------------------------

    @Test
    fun `engage-line issues Assault, flank-and-attack-rear issues AttackFlank`() {
        val engageSq = squadron("engage")
        commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, engageSq).tick(enemyPresent, 16)
        assertEquals(StandingOrder.Assault, engageSq.order)

        val flankSq = squadron("flank")
        commander(DivisionGoalKind.FLANK_AND_ATTACK_REAR, DivisionRole.HAMMER, flankSq).tick(enemyPresent, 16)
        assertEquals(StandingOrder.AttackFlank, flankSq.order)
    }

    @Test
    fun `opening order is issued once then execution belongs to the squadron`() {
        val sq = squadron("sq")
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, sq)
        dc.tick(enemyPresent, 16)
        assertEquals(StandingOrder.Assault, sq.order)

        // Once the squadron engages, the commander does not re-issue (a new order would break the lock).
        sq.engage("enemy-target", OrbitDirection.Clockwise)
        dc.tick(enemyPresent, 16)
        assertTrue(sq.isEngaged, "commander must not re-issue an order and break the squadron's lock")
        assertEquals(DivisionGoalState.Active, dc.state)
    }

    // --- Goal-state machine (R4) -----------------------------------------------------------------

    @Test
    fun `goal complete transitions through Complete into Fallback and stays there (AE9)`() {
        val sq = squadron("sq")
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, sq) // VAN = aggressive risk

        dc.tick(enemyPresent, 16)
        assertEquals(DivisionGoalState.Active, dc.state)

        // Enemy gone → the goal is achieved.
        dc.tick(EnemyObservation.NONE, 16)
        assertEquals(DivisionGoalState.Complete, dc.state)

        // …then it settles into the local engage-opportunistically fallback (aggressive/measured risk).
        dc.tick(EnemyObservation.NONE, 16)
        val fallback = assertIs<DivisionGoalState.Fallback>(dc.state)
        assertEquals(FallbackPosture.ENGAGE_OPPORTUNISTICALLY, fallback.posture)
        assertEquals(StandingOrder.Ready, sq.order)

        // …and stays there absent a re-tasking admiral (no self-assigned new strategic goal).
        dc.tick(EnemyObservation.NONE, 16)
        assertEquals(fallback, dc.state)
    }

    @Test
    fun `an infeasible goal for a cautious division preserves`() {
        // Survivors remain (Withdrawing) but none can act → no anchor → goal infeasible while an enemy
        // is still present. SCREEN carries the cautious risk posture → Preserve fallback (Withdraw).
        val sq = squadron("sq", withdrawing = true)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.SCREEN, sq)

        dc.tick(enemyPresent, 16)
        assertEquals(DivisionGoalState.Infeasible, dc.state)
        assertEquals(StandingOrder.Withdraw, sq.order)

        dc.tick(enemyPresent, 16)
        val fallback = assertIs<DivisionGoalState.Fallback>(dc.state)
        assertEquals(FallbackPosture.PRESERVE, fallback.posture)
        assertEquals(StandingOrder.Withdraw, sq.order)
    }

    @Test
    fun `a destroyed division deactivates cleanly and issues nothing`() {
        val sq = squadron("sq", destroyed = true)
        val dc = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, sq)

        dc.tick(enemyPresent, 16)
        assertFalse(dc.isActive, "a division with no surviving members must deactivate")
        assertEquals(StandingOrder.Ready, sq.order, "no order is issued to an eliminated squadron")
        assertEquals(DivisionGoalState.Active, dc.state, "state is frozen at deactivation, not advanced")

        // Subsequent ticks are no-ops.
        dc.tick(enemyPresent, 16)
        assertFalse(dc.isActive)
    }

    // --- AE9: no cross-division reassignment -----------------------------------------------------

    @Test
    fun `two divisions run independently - one completes while the other stays under pressure`() {
        val aSq = squadron("a-sq")
        val bSq = squadron("b-sq")
        val a = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, aSq, divisionId = "a")
        val b = commander(DivisionGoalKind.ENGAGE_LINE, DivisionRole.VAN, bSq, divisionId = "b")

        // A's local picture clears; B remains engaged with a live enemy. Each sees only its own picture.
        repeat(3) {
            a.tick(EnemyObservation.NONE, 16)
            b.tick(enemyPresent, 16)
        }

        // A completed → local fallback; B never left its goal.
        assertIs<DivisionGoalState.Fallback>(a.state)
        assertEquals(DivisionGoalState.Active, b.state)

        // Neither reassigned forces: A drives only aSq (fallback), B drives only bSq (still pressing).
        assertEquals(StandingOrder.Ready, aSq.order)
        assertEquals(StandingOrder.Assault, bSq.order)
    }
}
