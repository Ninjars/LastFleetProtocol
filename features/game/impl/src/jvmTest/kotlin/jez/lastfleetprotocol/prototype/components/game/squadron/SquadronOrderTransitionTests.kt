package jez.lastfleetprotocol.prototype.components.game.squadron

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertIs

/**
 * Order × combat-state transitions for the fleet-relative command model:
 * order issuance, the engage/disengage lock machine, the "new order breaks the lock" rule,
 * Hold/Withdraw never engaging, the orbit-direction latch, and eliminated no-ops.
 */
class SquadronOrderTransitionTests {

    private fun squadron(vararg members: FakeSquadronMember) =
        Squadron(squadronId = "sq", role = "frigate", members = members.toList())

    @Test
    fun issueSetsOrderAndClearsLock() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.engage("e", OrbitDirection.Clockwise)
        assertTrue(sq.isEngaged)
        sq.issue(StandingOrder.Assault)
        assertEquals(StandingOrder.Assault, sq.order)
        assertEquals(CombatState.Unengaged, sq.combatState) // new order breaks the lock.
    }

    @Test
    fun engageOnAutoEngagingOrderLocksOn() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.issue(StandingOrder.Ready)
        sq.engage("enemy-3", OrbitDirection.CounterClockwise)
        val cs = assertIs<CombatState.Engaged>(sq.combatState)
        assertEquals("enemy-3", cs.targetSquadronId)
        assertEquals(OrbitDirection.CounterClockwise, cs.orbitDirection)
    }

    @Test
    fun holdAndWithdrawNeverEngage() {
        val hold = squadron(FakeSquadronMember("s1"))
        hold.issue(StandingOrder.Hold)
        hold.engage("e", OrbitDirection.Clockwise)
        assertFalse(hold.isEngaged)

        val withdraw = squadron(FakeSquadronMember("s2"))
        withdraw.issue(StandingOrder.Withdraw)
        withdraw.engage("e", OrbitDirection.Clockwise)
        assertFalse(withdraw.isEngaged)
    }

    @Test
    fun assaultAndAttackFlankAutoEngage() {
        assertTrue(StandingOrder.Assault.autoEngages)
        assertTrue(StandingOrder.AttackFlank.autoEngages)
        assertTrue(StandingOrder.Ready.autoEngages)
        assertFalse(StandingOrder.Hold.autoEngages)
        assertFalse(StandingOrder.Withdraw.autoEngages)
    }

    @Test
    fun disengageReturnsToUnengagedKeepingOrder() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.issue(StandingOrder.Assault)
        sq.engage("e", OrbitDirection.Clockwise)
        sq.disengage()
        assertEquals(CombatState.Unengaged, sq.combatState)
        assertEquals(StandingOrder.Assault, sq.order) // order resumes.
    }

    @Test
    fun orbitDirectionIsLatchedAtEngageTime() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.engage("e", OrbitDirection.Clockwise)
        val cs = assertIs<CombatState.Engaged>(sq.combatState)
        assertEquals(OrbitDirection.Clockwise, cs.orbitDirection)
    }

    @Test
    fun postureChangePreservesOrderAndCombatState() {
        val sq = squadron(FakeSquadronMember("s1"))
        sq.issue(StandingOrder.Assault)
        sq.engage("e", OrbitDirection.Clockwise)
        sq.setPosture(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close))
        assertEquals(StandingOrder.Assault, sq.order)
        assertTrue(sq.isEngaged)
    }

    @Test
    fun eliminatedSquadronIgnoresOrdersAndEngage() {
        val m = FakeSquadronMember("s1").apply { destroy() }
        val sq = squadron(m)
        assertTrue(sq.isEliminated())
        sq.issue(StandingOrder.Assault)
        assertEquals(StandingOrder.Ready, sq.order) // unchanged
        sq.engage("e", OrbitDirection.Clockwise)
        assertFalse(sq.isEngaged)
    }
}
