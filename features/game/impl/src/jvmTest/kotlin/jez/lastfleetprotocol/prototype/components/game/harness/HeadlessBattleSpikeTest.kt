package jez.lastfleetprotocol.prototype.components.game.harness

import com.pandulapeter.kubriko.Kubriko
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DemoScenarioPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * U1 — Headless AI-vs-AI battle spike (go/no-go for the sim harness plan,
 * docs/plans/2026-07-04-001). **VERDICT: GO.** A full AI-vs-AI battle runs to a
 * combat-decided result under a real [Kubriko] with no Compose host, driven by a
 * [com.pandulapeter.kubriko.helpers.ManualTickSource] — ships move, turrets fire,
 * bullets collide, armour routes damage, ships sink. Write-up:
 * docs/playtest-notes/2026-07-04-headless-sim-harness-u1-spike.md.
 *
 * The headless recipe (now shared via [HeadlessBattleHarness]) has FOUR non-obvious
 * pieces (all harness-side wiring — no simulation code forks, R7-clean):
 *
 *  1. **Register [jez.lastfleetprotocol.prototype.components.game.managers.AudioManager]
 *     (+ Kubriko Music/SoundManager).** `Bullet.onAdded` does `kubriko.get<AudioManager>()`;
 *     if it is absent that throws INSIDE ActorManager's `operationChannel` coroutine, whose
 *     `catch (_) {}` silently swallows it — so every bullet is dropped and no hit ever lands.
 *     This was the real cause of the initial "impacts=0". A fake `UserPreferences` with audio
 *     disabled keeps AudioManager from ever touching audio hardware.
 *  2. **`ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false)`** — no
 *     composed viewport ⇒ the default cull judges every actor "far away" and never
 *     ticks it.
 *  3. **Pump the engine's Main-thread flow collectors.** ActorManager /
 *     CollisionManager expose actor/collidable/detector lists as
 *     `stateIn(scope + Dispatchers.Main, Eager)` over `flowOn(Default)`. Headless
 *     there is no Compose/EDT pump, so setting Main to [Dispatchers.Unconfined] + a
 *     per-tick yield drain makes the snapshot materialize; with it, collidables
 *     stabilise (e.g. 18/18 hulls in the 9v9) and combat resolves.
 *  4. **Single-thread the whole pipeline** (post-Kubriko-0.5.0). One Default worker
 *     (`kotlinx.coroutines.scheduler.*.pool.size=1`, set on the jvmTest task) plus
 *     running the tick loop ON that worker (`runBlocking(Dispatchers.Default)`) means
 *     engine coroutines interleave with ticks only at suspension points, in queue
 *     order — same-seed runs are tally-identical (R2) instead of ±2-impact jittery,
 *     and dropping the drain's wall-clock `delay(1)` for pure `yield()`s lifts
 *     throughput from ~9x to ~300x real time (R1 ≥50x met).
 *
 * U2 builds the master-seed + byte-identical event-stream digest on this recipe —
 * see [MasterSeedDeterminismTest].
 */
class HeadlessBattleSpikeTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    /**
     * The GO test: the shipped 9v9 demo runs headless AND resolves through combat —
     * bullets land, armour is penetrated, and ships are lost. This exercises the entire
     * engine-coupled path (Ship / Turret / Gun / Bullet / CollisionManager / damage router)
     * with no Compose host.
     */
    @Test
    fun `demo 9v9 runs headless and resolves through real combat`() {
        val o = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, maxTicks = 12_000)
        println(
            "[spike/demo] result=${o.result} ticks=${o.ticks} impacts=${o.impacts} penetrations=${o.penetrations} " +
                "shipsLost=${o.shipsLost} survivors=${o.playerSurvivors}v${o.enemySurvivors} speedup=%.1fx".format(o.speedup),
        )
        assertTrue(o.impacts > 0, "no impacts registered — the collision/damage path did not run headless")
        assertTrue(o.penetrations > 0, "bullets hit but never penetrated armour — damage router did not run")
        assertTrue(o.shipsLost > 0, "combat ran but no ship was lost in ${o.ticks} ticks")
    }

    /**
     * R2 determinism smoke-test: two runs of the same scenario, each with a fresh manager set
     * (so both start from the same per-battle seed), must agree on the combat tally. The stronger
     * byte-identical event-stream digest is [MasterSeedDeterminismTest].
     */
    @Test
    fun `same-scenario runs agree on the combat tally (determinism smoke)`() {
        val a = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, maxTicks = 8_000)
        val b = HeadlessBattleHarness.run(DemoScenarioPreset.SLOTS, maxTicks = 8_000)
        println("[spike/determinism] a: impacts=${a.impacts} shipsLost=${a.shipsLost} | b: impacts=${b.impacts} shipsLost=${b.shipsLost}")
        assertNotNull(a.result ?: b.result ?: Unit) // both runs completed without throwing
        assertTrue(a.shipsLost > 0 && b.shipsLost > 0, "both runs must produce combat")
        assertEquals(a.impacts to a.shipsLost, b.impacts to b.shipsLost, "same-seed runs diverged")
    }
}
