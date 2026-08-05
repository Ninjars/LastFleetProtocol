package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Autonomous Combat Foundation / Unit 2 — the deterministic shot-lifecycle registry and the
 * closed-form pre-impact threat signal. These exercise the [ShotLifecycle] API directly (no Kubriko):
 * the "exactly one resolution per shot" invariant, its idempotency guard (which is what stops a
 * double-emit when a target dies mid-flight), the termination flush, and the threat-eval geometry
 * (converging enemy fire scores, friendly / diverging / out-of-horizon fire is culled).
 *
 * The Bullet-level outcome mapping (HitIntended / HitOther / Miss / Expired) and the whole-battle
 * `shotsFired == shotsResolved` invariant are proven end-to-end in `ShotLifecycleInvariantTest`
 * (sim-runner), which drives a real headless battle.
 */
class ShotLifecycleTests {

    private val captured = mutableListOf<BattleEvent>()
    private val sub: (BattleEvent) -> Unit = { captured += it }

    @BeforeTest
    fun setUp() {
        ShotLifecycle.reset()
        captured.clear()
        BattleEvents.subscribeAll(sub)
    }

    @AfterTest
    fun tearDown() {
        BattleEvents.reset() // also resets ShotLifecycle
    }

    private fun off(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)
    private fun fired() = captured.filterIsInstance<ShotFired>()
    private fun resolved() = captured.filterIsInstance<ShotResolved>()

    @Test
    fun fire_emitsShotFired_withDurableIntentAndLaunchGeometry() {
        ShotLifecycle.fire(
            salvoId = 7L,
            firingShipId = "player frigate 1",
            teamId = "player",
            intendedTargetId = "enemy cruiser 2",
            origin = off(10f, 20f),
            velocity = off(100f, 0f),
        )
        val e = fired().single()
        assertEquals(0L, e.shotId, "first shot id is 0")
        assertEquals(7L, e.salvoId)
        assertEquals("player frigate 1", e.firingShipId)
        assertEquals("enemy cruiser 2", e.intendedTargetId)
        assertEquals(10f, e.origin.x.raw)
        assertEquals(100f, e.velocity.x.raw)
        assertEquals(1, ShotLifecycle.inFlightCount)
    }

    @Test
    fun resolve_emitsExactlyOneShotResolved_andRemovesFromRegistry() {
        val shot = ShotLifecycle.fire(0L, "s", "player", "t", off(0f, 0f), off(100f, 0f))
        ShotLifecycle.resolve(shot.shotId, ShotOutcome.HitIntended, "t", off(500f, 0f))

        val e = resolved().single()
        assertEquals(ShotOutcome.HitIntended, e.outcome)
        assertEquals("t", e.struckShipId)
        assertEquals(0, ShotLifecycle.inFlightCount)
    }

    @Test
    fun resolve_isIdempotent_noDoubleEmit_whenShotAlreadyResolved() {
        // The registry guard is what protects "exactly one resolution": a target that dies mid-flight
        // and a round that then reaches the wreck position must never resolve twice.
        val shot = ShotLifecycle.fire(0L, "s", "player", "t", off(0f, 0f), off(100f, 0f))
        ShotLifecycle.resolve(shot.shotId, ShotOutcome.HitOther, "bystander", off(1f, 0f))
        ShotLifecycle.resolve(shot.shotId, ShotOutcome.Expired, null, off(2f, 0f)) // no-op
        ShotLifecycle.resolve(shot.shotId, ShotOutcome.HitIntended, "t", off(3f, 0f)) // no-op

        assertEquals(1, resolved().size, "a resolved shot must not resolve again")
        assertEquals(ShotOutcome.HitOther, resolved().single().outcome)
    }

    @Test
    fun flushExpired_resolvesEveryInFlightShotAsExpired_inShotIdOrder() {
        repeat(3) { ShotLifecycle.fire(it.toLong(), "s", "player", null, off(it.toFloat(), 0f), off(100f, 0f)) }
        captured.clear()

        ShotLifecycle.flushExpired()

        val res = resolved()
        assertEquals(3, res.size)
        assertTrue(res.all { it.outcome == ShotOutcome.Expired })
        assertEquals(listOf(0L, 1L, 2L), res.map { it.shotId }, "flush is deterministic insertion order")
        assertEquals(0, ShotLifecycle.inFlightCount)
    }

    @Test
    fun everyFiredShotResolvesExactlyOnce_overFireHitFlushMix() {
        val a = ShotLifecycle.fire(0L, "s", "player", "e1", off(0f, 0f), off(100f, 0f))
        ShotLifecycle.fire(1L, "s", "player", "e2", off(0f, 0f), off(100f, 0f)) // left in flight
        val c = ShotLifecycle.fire(2L, "s", "player", "e3", off(0f, 0f), off(100f, 0f))
        ShotLifecycle.resolve(a.shotId, ShotOutcome.HitIntended, "e1", off(9f, 0f))
        ShotLifecycle.resolve(c.shotId, ShotOutcome.Miss, null, off(9f, 0f))
        ShotLifecycle.flushExpired() // resolves the one remaining (shot 1) as Expired

        assertEquals(3, fired().size)
        assertEquals(3, resolved().size, "exactly one resolution per fired shot")
        assertEquals(fired().map { it.shotId }.toSet(), resolved().map { it.shotId }.toSet())
    }

    @Test
    fun reset_clearsRegistryAndRewindsIds() {
        ShotLifecycle.fire(5L, "s", "player", null, off(0f, 0f), off(1f, 0f))
        ShotLifecycle.reset()
        assertEquals(0, ShotLifecycle.inFlightCount)
        assertEquals(0L, ShotLifecycle.newSalvoId(), "salvo ids rewind to 0")
        val e = ShotLifecycle.fire(0L, "s", "player", null, off(0f, 0f), off(1f, 0f))
        assertEquals(0L, e.shotId, "shot ids rewind to 0")
    }

    // ---- Pre-impact threat evaluation (observable projectile geometry, RNG-free) --------------

    @Test
    fun evaluateThreat_scoresConvergingEnemyFire_beforeImpact_withBearingTowardShooter() {
        // Enemy shot in flight toward a player ship (500,0) — this is the pre-impact signal: the round
        // has NOT landed yet, but threat is already nonzero. Closest approach lands on the ship in 1s.
        ShotLifecycle.fire(0L, "enemy", "enemy", "player 1", off(400f, 0f), off(100f, 0f))

        val threat = ShotLifecycle.evaluateThreat(teamId = "player", posX = 500f, posY = 0f, radius = 20f)

        assertTrue(threat.isThreatened, "a converging enemy shot must register before impact")
        assertEquals(1, threat.incomingCount)
        assertTrue(threat.magnitude > 0f)
        assertTrue(threat.bearingX < -0.9f, "bearing points toward the incoming fire (−x)")
    }

    @Test
    fun evaluateThreat_ignoresFriendlyFire() {
        ShotLifecycle.fire(0L, "player", "player", "enemy 1", off(400f, 0f), off(100f, 0f))
        val threat = ShotLifecycle.evaluateThreat("player", 500f, 0f, 20f)
        assertEquals(ThreatEvaluation.NONE, threat, "own team's shots are not a threat")
    }

    @Test
    fun evaluateThreat_cullsDivergingAndOutOfHorizonShots() {
        // Moving away (past the ship): bearing cull.
        ShotLifecycle.fire(0L, "enemy", "enemy", null, off(600f, 0f), off(100f, 0f))
        // Converging but far enough that closest approach is beyond the 2s horizon.
        ShotLifecycle.fire(1L, "enemy", "enemy", null, off(-100f, 0f), off(100f, 0f))

        val threat = ShotLifecycle.evaluateThreat("player", 500f, 0f, 20f)
        assertEquals(0, threat.incomingCount, "diverging and out-of-horizon shots are culled")
    }

    @Test
    fun evaluateThreat_cullsShotsThatWillMissBySpatialMargin() {
        // Converging in time but passing far to the side (y offset well beyond radius + margin).
        ShotLifecycle.fire(0L, "enemy", "enemy", null, off(400f, 500f), off(100f, 0f))
        val threat = ShotLifecycle.evaluateThreat("player", 500f, 0f, 20f)
        assertEquals(0, threat.incomingCount, "a shot whose trajectory misses by margin is not a threat")
    }
}
