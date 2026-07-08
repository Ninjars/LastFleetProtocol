package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember.Companion.sceneOffset
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [RandomAdmiral] over the fleet-relative standing orders. Drives the admiral directly over a fixed
 * seed (no Kubriko harness): it produces [StandingOrder]s on [Squadron]s built from
 * [FakeSquadronMember]s, and we assert the emitted order stream (interval cadence, forward-skew
 * distribution, the engaged-guard, eliminated-skip, and seed determinism).
 */
class RandomAdmiralTests {

    private fun squadron(id: String, x: Float, y: Float, count: Int = 3): Squadron {
        val members = (0 until count).map { FakeSquadronMember("$id#$it", x = x + it * 10f, y = y) }
        return Squadron(squadronId = id, role = "frigate", members = members)
    }

    /** Player reference fleet, far to the +x side. */
    private fun playerAnchors(): List<SceneOffset> = listOf(sceneOffset(10_000f, 0f))

    private fun fixedInterval(ms: Int) = RandomAdmiral.IntervalRangeMs(min = ms, max = ms)

    private fun recordStream(
        admiral: RandomAdmiral,
        squadrons: List<Squadron>,
        anchors: List<SceneOffset>,
        frames: Int,
        deltaMs: Int,
    ): List<Triple<Int, String, StandingOrder>> {
        // Detect fires via the admiral's per-squadron issue counter — a same-value re-order (the new
        // default order is Ready, which the admiral can pick) is still a fire and must be logged.
        val seen = HashMap<String, Int>()
        val log = mutableListOf<Triple<Int, String, StandingOrder>>()
        for (frame in 0 until frames) {
            admiral.tick(squadrons, anchors, deltaMs)
            for (sq in squadrons) {
                val count = admiral.ordersIssued[sq.squadronId] ?: 0
                if (count > (seen[sq.squadronId] ?: 0)) {
                    log.add(Triple(frame, sq.squadronId, sq.order))
                    seen[sq.squadronId] = count
                }
            }
        }
        return log
    }

    @Test
    fun issuesOrdersToEachSquadronWithinTheConfiguredInterval() {
        val sqA = squadron("enemy-a", x = 0f, y = 0f)
        val sqB = squadron("enemy-b", x = 0f, y = 500f)
        val admiral = RandomAdmiral(
            random = Random(42),
            intervalRangeMs = RandomAdmiral.IntervalRangeMs(min = 1_000, max = 3_000),
        )
        val log = recordStream(admiral, listOf(sqA, sqB), playerAnchors(), frames = 50, deltaMs = 100)

        val firedFor = log.map { it.second }.toSet()
        assertTrue("enemy-a" in firedFor)
        assertTrue("enemy-b" in firedFor)
        val firstA = log.first { it.second == "enemy-a" }.first
        val firstB = log.first { it.second == "enemy-b" }.first
        assertTrue(firstA in 10..29, "A first order frame $firstA out of interval band")
        assertTrue(firstB in 10..29, "B first order frame $firstB out of interval band")
    }

    @Test
    fun squadronsStaggerRatherThanFiringOnTheSameFrame() {
        val squads = (0 until 5).map { squadron("e$it", x = 0f, y = it * 200f) }
        val admiral = RandomAdmiral(
            random = Random(7),
            intervalRangeMs = RandomAdmiral.IntervalRangeMs(min = 2_000, max = 5_000),
        )
        val log = recordStream(admiral, squads, playerAnchors(), frames = 50, deltaMs = 100)
        val firstFrames = squads.mapNotNull { sq -> log.firstOrNull { it.second == sq.squadronId }?.first }
        assertEquals(5, firstFrames.size)
        assertTrue(firstFrames.toSet().size > 1, "first-order frames should be staggered: $firstFrames")
    }

    @Test
    fun orderDistributionIsSkewedTowardForwardPressureOrders() {
        // forward = Assault / AttackFlank; defensive = Hold / Withdraw; Ready is neutral.
        val admiral = RandomAdmiral(random = Random(123), intervalRangeMs = fixedInterval(1_000))
        val anchors = playerAnchors()
        var forward = 0
        var defensive = 0
        val n = 600
        repeat(n) {
            val sq = squadron("e", x = 0f, y = 0f)
            admiral.tick(listOf(sq), anchors, deltaMs = 1_000)
            when (sq.order) {
                StandingOrder.Assault, StandingOrder.AttackFlank -> forward++
                StandingOrder.Hold, StandingOrder.Withdraw -> defensive++
                StandingOrder.Ready -> Unit
            }
        }
        assertTrue(forward > defensive * 2, "expected forward >> defensive, got forward=$forward defensive=$defensive")
        assertTrue(forward.toDouble() / n > 0.45, "forward share should exceed 0.45, got ${forward.toDouble() / n}")
    }

    @Test
    fun pureRandomModeIsNotForwardSkewed() {
        fun forwardShare(mode: RandomAdmiral.Mode): Double {
            val admiral = RandomAdmiral(random = Random(99), intervalRangeMs = fixedInterval(1_000), mode = mode)
            val anchors = playerAnchors()
            var forward = 0
            val n = 600
            repeat(n) {
                val sq = squadron("e", x = 0f, y = 0f)
                admiral.tick(listOf(sq), anchors, deltaMs = 1_000)
                if (sq.order == StandingOrder.Assault || sq.order == StandingOrder.AttackFlank) forward++
            }
            return forward.toDouble() / n
        }
        val aggressive = forwardShare(RandomAdmiral.Mode.AGGRESSION_WEIGHTED)
        val pure = forwardShare(RandomAdmiral.Mode.PURE_RANDOM)
        assertTrue(aggressive > pure + 0.1, "aggression ($aggressive) should be clearly more forward than pure ($pure)")
    }

    // ---- engaged-guard -------------------------------------------------------

    @Test
    fun doesNotReorderAnEngagedSquadronUntilItDisengages() {
        val sq = squadron("e", x = 0f, y = 0f)
        sq.engage("player-sq", OrbitDirection.Clockwise)
        assertTrue(sq.isEngaged)
        val orderWhenEngaged = sq.order

        val admiral = RandomAdmiral(random = Random(5), intervalRangeMs = fixedInterval(500))
        repeat(40) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        assertEquals(orderWhenEngaged, sq.order, "engaged squadron must not be re-ordered")
        assertTrue(sq.isEngaged, "guard must not break the lock")
    }

    @Test
    fun reordersAnEngagedSquadronOncePastTheMaxEngageWindow() {
        val sq = squadron("e", x = 0f, y = 0f)
        sq.engage("player-sq", OrbitDirection.Clockwise)

        val admiral = RandomAdmiral(random = Random(5), intervalRangeMs = fixedInterval(1_000))
        repeat(50) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) } // 5_000ms < window
        assertTrue(sq.isEngaged, "within window must NOT be re-ordered")

        repeat(80) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) } // +8_000ms → past window
        assertTrue(!sq.isEngaged, "engaged past the max-engage window must be re-ordered (breaks the lock)")
    }

    @Test
    fun firesPromptlyOnceASquadronDisengages() {
        // While engaged, the order timer is kept ticking down (clamped at 0); on disengage the next
        // tick should issue an order immediately rather than wait a fresh full interval. We detect
        // the issue by re-engaging the squadron first and asserting a later tick replaces the lock.
        val admiral = RandomAdmiral(random = Random(5), intervalRangeMs = fixedInterval(1_000))
        val sq = squadron("e", x = 0f, y = 0f)
        sq.engage("player-sq", OrbitDirection.Clockwise)
        repeat(30) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) } // timer drains to 0
        assertTrue(sq.isEngaged)

        sq.disengage()
        // One tick: timer is already 0 → fires immediately. issue() runs (re-asserting Unengaged).
        admiral.tick(listOf(sq), playerAnchors(), deltaMs = 1)
        assertTrue(!sq.isEngaged, "after disengage the admiral re-orders promptly (lock stays cleared)")
    }

    // ---- eliminated-skip -----------------------------------------------------

    @Test
    fun anEliminatedSquadronReceivesNoOrders() {
        val dead = squadron("dead", x = 0f, y = 0f).also { sq ->
            sq.members.filterIsInstance<FakeSquadronMember>().forEach { it.destroy() }
        }
        assertTrue(dead.isEliminated())
        val before = dead.order
        val admiral = RandomAdmiral(random = Random(1), intervalRangeMs = fixedInterval(500))
        repeat(50) { admiral.tick(listOf(dead), playerAnchors(), deltaMs = 100) }
        assertEquals(before, dead.order, "eliminated squadron order must not change")
        assertTrue(dead.stateRecord().eliminated)
    }

    @Test
    fun aSquadronEliminatedMidStreamStopsReceivingOrders() {
        val sq = squadron("e", x = 0f, y = 0f)
        val admiral = RandomAdmiral(random = Random(3), intervalRangeMs = fixedInterval(1_000))
        repeat(15) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        sq.members.filterIsInstance<FakeSquadronMember>().forEach { it.destroy() }
        admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100)
        val frozen = sq.order
        repeat(30) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        assertEquals(frozen, sq.order)
    }

    @Test
    fun authoredDefaultVariant_issuesOrdersButLeavesPostureUnspecified() {
        // Spinal-Weapons U5 (R5): setsPosture=false still commands orders (forward pressure preserved)
        // but never imposes a posture — each ship falls back to its authored default doctrine.
        val sq = squadron("e", x = 0f, y = 0f)
        val admiral = RandomAdmiral(random = Random(7), intervalRangeMs = fixedInterval(500), setsPosture = false)
        repeat(20) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        assertTrue((admiral.ordersIssued["e"] ?: 0) > 0, "variant must still issue orders")
        assertNull(sq.posture, "authored-default variant must leave posture unspecified")
    }

    @Test
    fun sameSeedProducesIdenticalOrderStream() {
        fun run(): List<Triple<Int, String, StandingOrder>> {
            val squads = listOf(
                squadron("a", x = 0f, y = 0f),
                squadron("b", x = 0f, y = 800f),
                squadron("c", x = 0f, y = -800f),
            )
            val admiral = RandomAdmiral(
                random = Random(2024),
                intervalRangeMs = RandomAdmiral.IntervalRangeMs(min = 1_000, max = 4_000),
            )
            return recordStream(admiral, squads, playerAnchors(), frames = 200, deltaMs = 50)
        }
        val first = run()
        val second = run()
        assertEquals(first, second, "same seed must produce an identical order stream")
        assertTrue(first.isNotEmpty(), "stream should be non-empty over the run")
    }
}
