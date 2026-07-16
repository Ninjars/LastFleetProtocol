package jez.lastfleetprotocol.prototype.components.game.squadron.doctrine

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanPresets
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanExecutionMode
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit A2b: the scripted intervention policy that defines `plan-active`, and its semantic divergence
 * from faithful `plan-static` execution — the agency gate's numerator. The pure policy is tested
 * directly; the STATIC↔ACTIVE difference is asserted through a driven [BattleplanAdmiral] on a board
 * whose weakest wing shifts mid-battle.
 */
class ScriptedInterventionPolicyTest {

    @AfterTest
    fun tearDown() = BattleEvents.reset()

    private fun squad(id: String, teamId: String, vararg members: FakeSquadronMember) =
        Squadron(squadronId = id, role = "test", members = members.toList(), teamId = teamId)

    private fun member(id: String, x: Float = 0f, y: Float = 0f) = FakeSquadronMember(id, x, y)

    // ---- The pure policy ----------------------------------------------------------------------

    @Test
    fun reTargetPicksTheCurrentlyWeakestWing() {
        val strong = squad("e-strong", Ship.TEAM_ENEMY, member("s0"), member("s1"), member("s2"))
        val weak = squad("e-weak", Ship.TEAM_ENEMY, member("w0"))
        assertEquals("e-weak", ScriptedInterventionPolicy.reTarget(listOf(strong, weak)))
        assertNull(ScriptedInterventionPolicy.reTarget(emptyList()))
    }

    @Test
    fun shouldForceAdvanceFiresOnceAWingThinsPastTheExploitFraction() {
        fun signals(minFraction: Float) = PlanPhaseMachine.Signals(anyOwnEngaged = false, minEnemyWingFraction = minFraction)
        assertTrue(ScriptedInterventionPolicy.shouldForceAdvance(signals(0.4f)), "below EXPLOIT_FRACTION ⇒ commit early")
        assertFalse(ScriptedInterventionPolicy.shouldForceAdvance(signals(1.0f)), "a full-strength enemy ⇒ hold to the authored trigger")
        assertFalse(ScriptedInterventionPolicy.shouldForceAdvance(signals(ScriptedInterventionPolicy.EXPLOIT_FRACTION)))
    }

    // ---- STATIC vs ACTIVE, driven through the executor ----------------------------------------

    private fun assaultAdmiral(mode: PlanExecutionMode) = BattleplanAdmiral(
        plan = BattleplanPresets.assault(vanSquadrons = listOf("van"), hammerSquadrons = emptyList()),
        teamId = Ship.TEAM_PLAYER,
        mode = mode,
        cadenceMs = 1_000,
    )

    @Test
    fun activeReTargetsWhenTheWeakestWingShifts_staticHoldsItsOriginalPick() {
        // Wing "e-b" starts weakest (1 vs 3). Both modes concentrate the van on "e-b" first.
        fun freshBoard(): Triple<Squadron, Squadron, Squadron> {
            val van = squad("van", Ship.TEAM_PLAYER, member("v0", 0f, 0f))
            val wingA = squad("e-a", Ship.TEAM_ENEMY, member("a0", 1000f, 300f), member("a1", 1000f, 350f), member("a2", 1000f, 400f))
            val wingB = squad("e-b", Ship.TEAM_ENEMY, member("b0", 1000f, -300f))
            return Triple(van, wingA, wingB)
        }

        for (mode in listOf(PlanExecutionMode.STATIC, PlanExecutionMode.ACTIVE)) {
            val (van, wingA, wingB) = freshBoard()
            val admiral = assaultAdmiral(mode)
            admiral.command(listOf(van), listOf(wingA, wingB), deltaMs = 1_000)
            assertEquals(FocusFire.Squadron("e-b"), van.focusFire, "$mode should first concentrate on the weakest wing e-b")

            // The board shifts: wing A is ground down to 1 ship. Both wings now have one member, so the
            // stable id tie-break makes "e-a" the weakest — the weakest wing has genuinely moved.
            wingA.members.drop(1).forEach { (it as FakeSquadronMember).destroy() }
            admiral.command(listOf(van), listOf(wingA, wingB), deltaMs = 1_000)

            when (mode) {
                PlanExecutionMode.ACTIVE ->
                    assertEquals(FocusFire.Squadron("e-a"), van.focusFire, "ACTIVE re-targets onto the newly-weakest wing")
                PlanExecutionMode.STATIC ->
                    assertEquals(FocusFire.Squadron("e-b"), van.focusFire, "STATIC holds its original (still-alive) target")
            }
        }
    }

    @Test
    fun withNoGeometryChangeActiveMatchesStatic() {
        // A stable board where the weakest wing never shifts: both modes must agree (no spurious churn).
        fun run(mode: PlanExecutionMode): FocusFire {
            val van = squad("van", Ship.TEAM_PLAYER, member("v0"))
            val strong = squad("e-strong", Ship.TEAM_ENEMY, member("s0"), member("s1"))
            val weak = squad("e-weak", Ship.TEAM_ENEMY, member("w0"))
            val admiral = assaultAdmiral(mode)
            repeat(3) { admiral.command(listOf(van), listOf(strong, weak), deltaMs = 1_000) }
            return van.focusFire
        }
        assertEquals(run(PlanExecutionMode.STATIC), run(PlanExecutionMode.ACTIVE))
        assertEquals(FocusFire.Squadron("e-weak"), run(PlanExecutionMode.ACTIVE))
    }

    @Test
    fun bothModesAreDeterministicPerBoard() {
        fun run(mode: PlanExecutionMode): OrbitDirection? {
            val van = squad("van", Ship.TEAM_PLAYER, member("v0", 0f, 0f))
            val hammer = squad("hammer", Ship.TEAM_PLAYER, member("h0", 0f, 50f))
            val wingA = squad("e-a", Ship.TEAM_ENEMY, member("a0", 1000f, 300f))
            val wingB = squad("e-b", Ship.TEAM_ENEMY, member("b0", 1000f, -300f), member("b1", 1000f, -350f))
            val admiral = BattleplanAdmiral(
                plan = BattleplanPresets.assault(listOf("van"), listOf("hammer")),
                teamId = Ship.TEAM_PLAYER,
                mode = mode,
                cadenceMs = 1_000,
            )
            repeat(3) { admiral.command(listOf(van, hammer), listOf(wingA, wingB), deltaMs = 1_000) }
            return hammer.flankOverride
        }
        assertEquals(run(PlanExecutionMode.ACTIVE), run(PlanExecutionMode.ACTIVE))
        assertEquals(run(PlanExecutionMode.STATIC), run(PlanExecutionMode.STATIC))
    }
}
