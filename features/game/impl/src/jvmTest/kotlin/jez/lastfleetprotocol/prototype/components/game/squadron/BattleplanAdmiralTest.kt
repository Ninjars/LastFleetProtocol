package jez.lastfleetprotocol.prototype.components.game.squadron

import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvent
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.OrderIssued
import jez.lastfleetprotocol.prototype.components.game.combat.PlanPhaseChanged
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanPresets
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit A2: the [BattleplanAdmiral] executor. Drives real (fake-membered) [Squadron]s through the
 * Assault and Skirmish plans and asserts it compiles roles/phases into the Phase-2 order surface, that
 * the concentration lever lands on the weakest wing, that the cadence is throttled, and that the order
 * stream is deterministic per board.
 */
class BattleplanAdmiralTest {

    @AfterTest
    fun tearDown() = BattleEvents.reset()

    private fun squad(id: String, teamId: String, vararg members: FakeSquadronMember) =
        Squadron(squadronId = id, role = "test", members = members.toList(), teamId = teamId)

    private fun member(id: String, x: Float = 0f, y: Float = 0f) = FakeSquadronMember(id, x, y)

    // Enemy board: a 3-ship strong wing on -Y, a 1-ship weak wing on +Y (CCW side).
    private fun strongEnemy() = squad("e-strong", Ship.TEAM_ENEMY, member("s0", 1000f, -400f), member("s1", 1000f, -450f), member("s2", 1000f, -500f))
    private fun weakEnemy() = squad("e-weak", Ship.TEAM_ENEMY, member("w0", 1000f, 500f))

    @Test
    fun assault_bothDivisionsAdvanceAndConcentrateFromTheStart() {
        val van = squad("van", Ship.TEAM_PLAYER, member("v0", 0f, 0f))
        val hammer = squad("hammer", Ship.TEAM_PLAYER, member("h0", 0f, 50f))
        val own = listOf(van, hammer)
        val enemy = listOf(strongEnemy(), weakEnemy())
        val phaseEvents = mutableListOf<PlanPhaseChanged>()
        BattleEvents.subscribeAll { if (it is PlanPhaseChanged) phaseEvents += it }

        val admiral = BattleplanAdmiral(
            plan = BattleplanPresets.assault(vanSquadrons = listOf("van"), hammerSquadrons = listOf("hammer")),
            teamId = Ship.TEAM_PLAYER,
            cadenceMs = 1_000,
        )

        // Single active phase: the whole fleet moves from the first beat — no idle reserve. The van
        // presses the centre (Assault, Chase/Close); the hammer flanks on its OWN lane (AttackFlank,
        // Orbit/Effective, no flank-side override) and both concentrate fire on the weakest wing.
        admiral.command(own, enemy, deltaMs = 1_000)

        assertEquals(StandingOrder.Assault, van.order)
        assertEquals(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close), van.posture)
        assertEquals(FocusFire.Squadron("e-weak"), van.focusFire, "van concentrates on the fewest-member wing")
        assertEquals(StandingOrder.AttackFlank, hammer.order, "the hammer flanks from the start — no held reserve")
        assertEquals(EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Effective), hammer.posture)
        assertEquals(FocusFire.Squadron("e-weak"), hammer.focusFire)
        assertNull(hammer.flankOverride, "the hammer keeps its own lane — movement is lane-aware, not forced across")
        assertTrue(phaseEvents.isEmpty(), "single-phase plan — no phase transition")
    }

    @Test
    fun manualIntervening_concentratesHammerMassOnTheWeakWing_thenRevertsWhenOff() {
        // B4.1: a STATIC player plan executes faithfully until the human toggles Concentrate, at which
        // point it drives the same mass-concentration lever the ACTIVE gate rung used (hammer flanks the
        // weakest wing's side). Toggling back reverts to lane-aware faithful execution.
        val van = squad("van", Ship.TEAM_PLAYER, member("v0", 0f, 0f))
        val hammer = squad("hammer", Ship.TEAM_PLAYER, member("h0", 0f, 50f))
        val own = listOf(van, hammer)
        val enemy = listOf(strongEnemy(), weakEnemy()) // weak wing on +Y (CCW side)
        val admiral = BattleplanAdmiral(
            plan = BattleplanPresets.assault(vanSquadrons = listOf("van"), hammerSquadrons = listOf("hammer")),
            teamId = Ship.TEAM_PLAYER,
            cadenceMs = 1_000, // STATIC (faithful) by default
        )
        assertTrue(admiral.hasConcentratingRole, "Assault fields an enveloping division")

        // Faithful: the hammer keeps its own lane (no mass override).
        admiral.command(own, enemy, deltaMs = 1_000)
        assertFalse(admiral.isIntervening)
        assertNull(hammer.flankOverride, "faithful execution is lane-aware")

        // Human toggles Concentrate → the hammer commits mass onto the weak (+Y/CCW) wing.
        admiral.setManualIntervening(true)
        admiral.command(own, enemy, deltaMs = 1_000)
        assertTrue(admiral.isIntervening)
        assertEquals(OrbitDirection.CounterClockwise, hammer.flankOverride, "mass concentrates on the weak wing's side")
        assertEquals(FocusFire.Squadron("e-weak"), hammer.focusFire)

        // Toggle back to faithful → the mass override is dropped.
        admiral.setManualIntervening(false)
        admiral.command(own, enemy, deltaMs = 1_000)
        assertFalse(admiral.isIntervening)
        assertNull(hammer.flankOverride, "reverting to faithful drops the mass override")
    }

    @Test
    fun skirmish_screenAdvancesAndSkirmishesAtFarRange() {
        val screenA = squad("screen-a", Ship.TEAM_PLAYER, member("a0", 0f, -100f))
        val screenB = squad("screen-b", Ship.TEAM_PLAYER, member("b0", 0f, 100f))
        val own = listOf(screenA, screenB)
        val enemy = listOf(strongEnemy(), weakEnemy())

        val admiral = BattleplanAdmiral(
            plan = BattleplanPresets.skirmish(screenSquadrons = listOf("screen-a", "screen-b")),
            teamId = Ship.TEAM_PLAYER,
            cadenceMs = 1_000,
        )
        repeat(5) { admiral.command(own, enemy, deltaMs = 1_000) }

        for (screen in own) {
            // The screen advances via the flanks (lane-aware) and fights at Far range — it no longer
            // halts at spawn (which, unengaged at range, did nothing).
            assertEquals(StandingOrder.AttackFlank, screen.order, "the screen advances via the flanks, not a halt")
            assertEquals(EngagementPosture(MovementBehaviour.Orbit, EngagementRange.Far), screen.posture)
            assertEquals(FocusFire.None, screen.focusFire, "a dispersed screen does not concentrate fire")
        }
    }

    @Test
    fun cadenceThrottlesDecisionsToOnePerInterval() {
        val van = squad("van", Ship.TEAM_PLAYER, member("v0"))
        val own = listOf(van)
        val enemy = listOf(strongEnemy(), weakEnemy())
        var orderIssues = 0
        BattleEvents.subscribeAll { if (it is OrderIssued) orderIssues++ }

        val admiral = BattleplanAdmiral(
            plan = BattleplanPresets.assault(vanSquadrons = listOf("van"), hammerSquadrons = emptyList()),
            teamId = Ship.TEAM_PLAYER,
            cadenceMs = 1_000,
        )

        // Pre-armed: the first (small) tick crosses the cadence and issues the van's Assault once...
        admiral.command(own, enemy, deltaMs = 16)
        // ...then a burst of sub-cadence ticks must issue nothing more (throttle).
        repeat(20) { admiral.command(own, enemy, deltaMs = 16) }

        assertEquals(1, orderIssues, "at most one order-set per cadence interval (16ms×21 < 1000ms)")
    }

    @Test
    fun orderStreamIsDeterministicPerBoard() {
        fun run(): List<String> {
            val log = mutableListOf<String>()
            val sub: (BattleEvent) -> Unit = { e ->
                when (e) {
                    is OrderIssued -> log += "order:${e.squadronId}:${e.order}"
                    is PlanPhaseChanged -> log += "phase:${e.fromPhaseId}->${e.toPhaseId}"
                    else -> Unit
                }
            }
            BattleEvents.subscribeAll(sub)
            val van = squad("van", Ship.TEAM_PLAYER, member("v0", 0f, 0f))
            val hammer = squad("hammer", Ship.TEAM_PLAYER, member("h0", 0f, 50f))
            val own = listOf(van, hammer)
            val enemy = listOf(strongEnemy(), weakEnemy())
            val admiral = BattleplanAdmiral(
                plan = BattleplanPresets.assault(listOf("van"), listOf("hammer")),
                teamId = Ship.TEAM_PLAYER,
                cadenceMs = 1_000,
            )
            admiral.command(own, enemy, deltaMs = 1_000)
            van.engage("e-weak", OrbitDirection.CounterClockwise)
            admiral.command(own, enemy, deltaMs = 1_000)
            BattleEvents.unsubscribeAll(sub)
            return log
        }

        val first = run()
        val second = run()
        assertEquals(first, second, "same plan + same board ⇒ byte-identical order stream (no RNG)")
        assertTrue(first.isNotEmpty(), "the run should actually emit orders")
    }
}
