package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember.Companion.sceneOffset
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit 6 — [RandomAdmiral]. Drives the admiral directly over a fixed seed (no Kubriko harness):
 * it produces orders on [Squadron]s built from [FakeSquadronMember]s, and we assert the emitted
 * order stream (interval cadence, forward-skew distribution, the committed-guard, eliminated-skip,
 * and seed determinism). The squadron tick that *executes* orders is Unit 4 and not exercised here.
 */
class RandomAdmiralTests {

    // ---- helpers -------------------------------------------------------------

    private fun squadron(id: String, x: Float, y: Float, count: Int = 3): Squadron {
        val members = (0 until count).map { FakeSquadronMember("$id#$it", x = x + it * 10f, y = y) }
        return Squadron(squadronId = id, role = "frigate", members = members)
    }

    /** Player reference fleet, far to the +x side (so "forward" for the enemy is +x). */
    private fun playerAnchors(): List<SceneOffset> = listOf(sceneOffset(10_000f, 0f))

    private fun fixedInterval(ms: Int) = RandomAdmiral.IntervalRangeMs(min = ms, max = ms)

    /**
     * Run [frames] frames of [deltaMs] each, recording (frameIndex, squadronId, order) for every
     * order the admiral *issues* (detected by the squadron's order changing after a tick).
     */
    private fun recordStream(
        admiral: RandomAdmiral,
        squadrons: List<Squadron>,
        anchors: List<SceneOffset>,
        frames: Int,
        deltaMs: Int,
    ): List<Triple<Int, String, SquadronOrder>> {
        val before = HashMap(squadrons.associate { it.squadronId to it.order })
        val log = mutableListOf<Triple<Int, String, SquadronOrder>>()
        for (frame in 0 until frames) {
            admiral.tick(squadrons, anchors, deltaMs)
            for (sq in squadrons) {
                val prev = before[sq.squadronId]
                if (sq.order != prev) {
                    log.add(Triple(frame, sq.squadronId, sq.order))
                    before[sq.squadronId] = sq.order
                }
            }
        }
        return log
    }

    // ---- happy path: cadence + each squadron gets orders ---------------------

    @Test
    fun issuesOrdersToEachSquadronWithinTheConfiguredInterval() {
        val sqA = squadron("enemy-a", x = 0f, y = 0f)
        val sqB = squadron("enemy-b", x = 0f, y = 500f)
        // Wide-ish band so draws land between 1000 and 3000 ms.
        val admiral = RandomAdmiral(
            random = Random(42),
            intervalRangeMs = RandomAdmiral.IntervalRangeMs(min = 1_000, max = 3_000),
        )
        // Run 5s of sim at 100ms/frame: every squadron should fire at least once.
        val log = recordStream(admiral, listOf(sqA, sqB), playerAnchors(), frames = 50, deltaMs = 100)

        val firedFor = log.map { it.second }.toSet()
        assertTrue("enemy-a" in firedFor, "squadron A should have received an order")
        assertTrue("enemy-b" in firedFor, "squadron B should have received an order")

        // Each squadron's FIRST order lands within the [1000,3000)ms band → frames [10, 30).
        val firstA = log.first { it.second == "enemy-a" }.first
        val firstB = log.first { it.second == "enemy-b" }.first
        assertTrue(firstA in 10..29, "A first order frame $firstA out of interval band")
        assertTrue(firstB in 10..29, "B first order frame $firstB out of interval band")
    }

    @Test
    fun squadronsStaggerRatherThanFiringOnTheSameFrame() {
        // Several squadrons, fixed interval → ONLY the independent initial draws stagger them.
        val squads = (0 until 5).map { squadron("e$it", x = 0f, y = it * 200f) }
        val admiral = RandomAdmiral(
            random = Random(7),
            intervalRangeMs = RandomAdmiral.IntervalRangeMs(min = 2_000, max = 5_000),
        )
        val log = recordStream(admiral, squads, playerAnchors(), frames = 50, deltaMs = 100)
        val firstFrames = squads.mapNotNull { sq -> log.firstOrNull { it.second == sq.squadronId }?.first }
        assertEquals(5, firstFrames.size, "every squadron should fire at least once")
        // Not all on the same frame (staggered by the per-squadron initial draw).
        assertTrue(firstFrames.toSet().size > 1, "first-order frames should be staggered: $firstFrames")
    }

    // ---- distribution skew ---------------------------------------------------

    @Test
    fun orderDistributionIsSkewedTowardForwardClosingVerbs() {
        // Re-create a fresh squadron each fire so it never sits Committed (which would block the
        // guard and bias the sample). We sample the verbs the admiral PICKS by issuing to a fresh
        // Idle squadron repeatedly via a fixed interval, resetting it to Idle after each fire.
        val admiral = RandomAdmiral(
            random = Random(123),
            intervalRangeMs = fixedInterval(1_000),
        )
        val anchors = playerAnchors()
        val counts = HashMap<String, Int>()
        val n = 600
        repeat(n) {
            val sq = squadron("e", x = 0f, y = 0f)
            // One tick at exactly the interval fires immediately (timer seeded then elapses to 0).
            admiral.tick(listOf(sq), anchors, deltaMs = 1_000)
            val key = sq.order.let { o ->
                when (o) {
                    is SquadronOrder.Advance -> "forward"
                    is SquadronOrder.Reposition -> "forward"
                    SquadronOrder.Engage -> "forward"
                    SquadronOrder.Hold -> "defensive"
                    is SquadronOrder.Withdraw -> "defensive"
                    SquadronOrder.Idle -> "idle"
                }
            }
            counts[key] = (counts[key] ?: 0) + 1
        }
        val forward = counts["forward"] ?: 0
        val defensive = counts["defensive"] ?: 0
        // Aggression weights put forward/closing at 80 vs 20 defensive; assert a clear majority.
        assertTrue(forward > defensive * 2, "expected forward >> defensive, got forward=$forward defensive=$defensive")
        assertTrue(forward.toDouble() / n > 0.6, "forward share should exceed 0.6, got ${forward.toDouble() / n}")
    }

    @Test
    fun pureRandomModeIsNotForwardSkewed() {
        // Ablation lever (U10): PURE_RANDOM picks uniformly over 5 verbs → ~3/5 forward, ~2/5
        // defensive, materially less skewed than the aggression profile's >0.6 forward share at
        // the SAME seed. We assert the two modes produce a measurably different forward share.
        fun forwardShare(mode: RandomAdmiral.Mode): Double {
            val admiral = RandomAdmiral(random = Random(99), intervalRangeMs = fixedInterval(1_000), mode = mode)
            val anchors = playerAnchors()
            var forward = 0
            val n = 600
            repeat(n) {
                val sq = squadron("e", x = 0f, y = 0f)
                admiral.tick(listOf(sq), anchors, deltaMs = 1_000)
                val isForward = when (sq.order) {
                    is SquadronOrder.Advance, is SquadronOrder.Reposition, SquadronOrder.Engage -> true
                    else -> false
                }
                if (isForward) forward++
            }
            return forward.toDouble() / n
        }
        val aggressive = forwardShare(RandomAdmiral.Mode.AGGRESSION_WEIGHTED)
        val pure = forwardShare(RandomAdmiral.Mode.PURE_RANDOM)
        assertTrue(aggressive > pure + 0.1, "aggression ($aggressive) should be clearly more forward than pure ($pure)")
    }

    // ---- committed-guard -----------------------------------------------------

    @Test
    fun doesNotReorderACommittedSquadronUntilItLeavesCommitted() {
        val sq = squadron("e", x = 0f, y = 0f)
        sq.issue(SquadronOrder.Engage)
        assertEquals(SquadronState.Committed, sq.state)

        val admiral = RandomAdmiral(random = Random(5), intervalRangeMs = fixedInterval(500))
        // Drive many frames well past several intervals; the guard must hold Engage.
        repeat(40) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        assertEquals(SquadronOrder.Engage, sq.order, "committed squadron must not be re-ordered")
        assertEquals(SquadronState.Committed, sq.state)
    }

    @Test
    fun reordersACommittedSquadronOncePastTheMaxCommitWindow() {
        // A3: Committed is terminal, so the guard must be bounded. Hold Engage for longer than
        // MAX_COMMITTED_MS and the admiral should issue a fresh order rather than locking forever.
        val sq = squadron("e", x = 0f, y = 0f)
        sq.issue(SquadronOrder.Engage)
        assertEquals(SquadronState.Committed, sq.state)

        val admiral = RandomAdmiral(random = Random(5), intervalRangeMs = fixedInterval(1_000))
        // Within the window (well under MAX_COMMITTED_MS=12000): guard holds, stays Engage.
        repeat(50) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) } // 5_000ms
        assertEquals(SquadronOrder.Engage, sq.order, "within window must NOT be re-ordered")

        // Drive past MAX_COMMITTED_MS (now 5_000ms + 8_000ms = 13_000ms committed total). Note the
        // FakeSquadron stays Committed (admiral does not run tickCompletion), so this is purely the
        // max-commit window firing.
        repeat(80) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) } // +8_000ms
        assertTrue(
            sq.order != SquadronOrder.Engage,
            "committed past the max-commit window must be re-ordered, got ${sq.order}",
        )
    }

    @Test
    fun firesPromptlyOnceASquadronLeavesCommitted() {
        val sq = squadron("e", x = 0f, y = 0f)
        sq.issue(SquadronOrder.Engage)
        val admiral = RandomAdmiral(random = Random(5), intervalRangeMs = fixedInterval(1_000))
        // Let the timer run all the way down while committed (clamped at 0).
        repeat(30) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        assertEquals(SquadronOrder.Engage, sq.order)
        // Un-commit (as the player/withdraw would) → next tick should re-order immediately, not
        // wait a fresh full interval, because the timer was kept ticking at 0.
        sq.issue(SquadronOrder.Hold)
        admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100)
        assertTrue(sq.order != SquadronOrder.Hold, "admiral should re-order promptly after un-commit")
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
        // The admiral does not run tickCompletion (that is the squadron tick's job), so it does not
        // mutate `state`; its contract is purely "issue no orders". Elimination is derived live.
        assertTrue(dead.isEliminated())
        assertEquals(SquadronState.Eliminated, dead.stateRecord().state)
    }

    @Test
    fun aSquadronEliminatedMidStreamStopsReceivingOrders() {
        val sq = squadron("e", x = 0f, y = 0f)
        val admiral = RandomAdmiral(random = Random(3), intervalRangeMs = fixedInterval(1_000))
        // Fire at least once.
        repeat(15) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        // Wipe it out, then keep ticking — the order must freeze (no resurrection).
        sq.members.filterIsInstance<FakeSquadronMember>().forEach { it.destroy() }
        admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100)
        val frozen = sq.order
        repeat(30) { admiral.tick(listOf(sq), playerAnchors(), deltaMs = 100) }
        assertEquals(frozen, sq.order)
    }

    // ---- determinism ---------------------------------------------------------

    @Test
    fun sameSeedProducesIdenticalOrderStream() {
        fun run(): List<Triple<Int, String, SquadronOrder>> {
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

    @Test
    fun forwardOrdersAimTowardThePlayerFleet() {
        // The player fleet sits at +x=10000; a reposition-forward point should be between the
        // enemy anchor (x≈0) and the player, i.e. x in (0, 10000).
        val admiral = RandomAdmiral(random = Random(123), intervalRangeMs = fixedInterval(1_000))
        val anchors = playerAnchors()
        var checked = 0
        repeat(400) {
            val sq = squadron("e", x = 0f, y = 0f)
            admiral.tick(listOf(sq), anchors, deltaMs = 1_000)
            when (val o = sq.order) {
                is SquadronOrder.Reposition -> {
                    assertTrue(o.point.x.raw > 0f && o.point.x.raw < 10_000f, "forward point x=${o.point.x.raw}")
                    checked++
                }
                is SquadronOrder.Advance.ToEnemy -> {
                    assertEquals(10_000f, o.point.x.raw, 1f)
                    checked++
                }
                else -> Unit
            }
        }
        assertTrue(checked > 0, "expected at least some forward movement orders to assert on")
    }
}
