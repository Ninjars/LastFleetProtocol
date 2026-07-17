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
    fun assault_vanConcentratesOnWeakestWing_hammerCommitsOnContact() {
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

        // Beat 1 (approach): only the van is committed — it presses in (Assault) and concentrates fire
        // on the weakest enemy wing; the hammer stages on Ready.
        admiral.command(own, enemy, deltaMs = 1_000)
        assertEquals(StandingOrder.Assault, van.order)
        assertEquals(EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close), van.posture)
        assertEquals(FocusFire.Squadron("e-weak"), van.focusFire, "van concentrates on the fewest-member wing")
        assertEquals(StandingOrder.Ready, hammer.order, "hammer stages until the van fixes the enemy")
        assertEquals(FocusFire.None, hammer.focusFire)

        // The van makes contact (auto-engages on Assault) → the OnContact trigger should now fire.
        van.engage("e-weak", OrbitDirection.CounterClockwise)

        // Beat 2 (commit): the hammer is released — it flanks (AttackFlank) and concentrates fire on the
        // weakest wing, but keeps its OWN lane (no flank-side override), so it never crosses to the
        // opposite wing / through the centre. Concentration is the focus-fire, not the movement side.
        admiral.command(own, enemy, deltaMs = 1_000)
        assertEquals(StandingOrder.AttackFlank, hammer.order, "the hammer commits once the van has fixed the enemy")
        assertEquals(FocusFire.Squadron("e-weak"), hammer.focusFire)
        assertNull(hammer.flankOverride, "the hammer keeps its own lane — movement is lane-aware, not forced across")
        assertEquals(1, phaseEvents.size, "exactly one approach→commit transition")
        assertEquals("approach" to "commit", phaseEvents[0].fromPhaseId to phaseEvents[0].toPhaseId)
    }

    @Test
    fun skirmish_screenHoldsAtFarRangeAndNeverCloses() {
        val screenA = squad("screen-a", Ship.TEAM_PLAYER, member("a0", 0f, -100f))
        val screenB = squad("screen-b", Ship.TEAM_PLAYER, member("b0", 0f, 100f))
        val own = listOf(screenA, screenB)
        val enemy = listOf(strongEnemy(), weakEnemy())

        val admiral = BattleplanAdmiral(
            plan = BattleplanPresets.skirmish(screenSquadrons = listOf("screen-a", "screen-b")),
            teamId = Ship.TEAM_PLAYER,
            cadenceMs = 1_000,
        )
        // Run several beats; a dispersed screen must never advance (Assault/AttackFlank) or concentrate.
        repeat(5) { admiral.command(own, enemy, deltaMs = 1_000) }

        for (screen in own) {
            assertEquals(StandingOrder.Ready, screen.order, "the screen holds station — it never closes")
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
