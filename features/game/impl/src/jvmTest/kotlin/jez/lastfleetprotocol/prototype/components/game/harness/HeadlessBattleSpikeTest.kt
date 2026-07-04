package jez.lastfleetprotocol.prototype.components.game.harness

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.audioPlayback.MusicManager
import com.pandulapeter.kubriko.audioPlayback.SoundManager
import com.pandulapeter.kubriko.collision.CollisionManager
import com.pandulapeter.kubriko.helpers.TickSource
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.managers.AudioManager
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.game.render.radar.DefaultBattleTheme
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DemoScenarioPreset
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.SpawnSlotConfig
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.DefaultShipDesignLoader
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.TurretGunLoader
import jez.lastfleetprotocol.prototype.components.preferences.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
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
 * The headless recipe has THREE non-obvious pieces (all harness-side wiring — no
 * simulation code forks, R7-clean):
 *
 *  1. **Register [AudioManager] (+ Kubriko Music/SoundManager).** `Bullet.onAdded`
 *     does `kubriko.get<AudioManager>()`; if it is absent that throws INSIDE
 *     ActorManager's `operationChannel` coroutine, whose `catch (_) {}` silently
 *     swallows it — so every bullet is dropped and no hit ever lands. This was the
 *     real cause of the initial "impacts=0". A fake [UserPreferences] with audio
 *     disabled keeps AudioManager from ever touching audio hardware.
 *  2. **`ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false)`** — no
 *     composed viewport ⇒ the default cull judges every actor "far away" and never
 *     ticks it.
 *  3. **Pump the engine's Main-thread flow collectors** (option 1). ActorManager /
 *     CollisionManager expose actor/collidable/detector lists as
 *     `stateIn(scope + Dispatchers.Main, Eager)` over `flowOn(Default)`. Headless
 *     there is no Compose/EDT pump, so without help those `.value` snapshots are
 *     racy/empty and collision never sees the actors. Setting Main to
 *     [Dispatchers.Unconfined] (Eager collectors resume on the emitting Default
 *     thread) + a per-tick yield drain makes the snapshot materialize; with it,
 *     collidables stabilise (e.g. 18/18 hulls in the 9v9) and combat resolves.
 *  4. **Single-thread the whole pipeline** (post-Kubriko-0.5.0). One Default worker
 *     (`kotlinx.coroutines.scheduler.*.pool.size=1`, set on the jvmTest task) plus
 *     running the tick loop ON that worker (`runBlocking(Dispatchers.Default)`) means
 *     engine coroutines interleave with ticks only at suspension points, in queue
 *     order — same-seed runs are tally-identical (R2) instead of ±2-impact jittery,
 *     and dropping the drain's wall-clock `delay(1)` for pure `yield()`s lifts
 *     throughput from ~9x to ~300x real time (R1 ≥50x met).
 *
 * A byte-identical event-stream digest (beyond these tally assertions) remains the
 * formal R2 deliverable in U2.
 */
class HeadlessBattleSpikeTest {

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        BattleEvents.reset()
    }

    private data class BattleOutcome(
        val result: GameResult?,
        val ticks: Int,
        val impacts: Int,
        val penetrations: Int,
        val shipsLost: Int,
        val playerSurvivors: Int,
        val enemySurvivors: Int,
        val speedup: Double,
    )

    private companion object {
        const val TICK_MS = 16
    }

    /**
     * Build the full headless manager set (incl. [AudioManager]), route the engine's
     * Main-thread collectors onto [Dispatchers.Unconfined], run [slots] to a decision or
     * [maxTicks] draining the async pipeline each tick, and return the outcome + combat counters.
     */
    private fun runHeadlessBattle(slots: List<SpawnSlotConfig>, maxTicks: Int): BattleOutcome =
        // The tick loop must run ON the (single, see build.gradle.kts) Default worker: engine
        // coroutines then only interleave with it at suspension points, in queue order.
        runBlocking(Dispatchers.Default) {
        Dispatchers.setMain(Dispatchers.Unconfined)

        val stateManager = StateManager.newInstance(shouldAutoStart = true)
        val actorManager = ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false)
        val collisionManager = CollisionManager.newInstance()
        val viewportManager = ViewportManager.newInstance(minimumScaleFactor = 0.05f, maximumScaleFactor = 20.0f)
        val musicManager = MusicManager.newInstance()
        val soundManager = SoundManager.newInstance()
        val prefs = object : UserPreferences {
            override val areSoundEffectsEnabled: StateFlow<Boolean> = MutableStateFlow(false)
            override val isMusicEnabled: StateFlow<Boolean> = MutableStateFlow(false)
        }
        val audioManager = AudioManager(stateManager, prefs, musicManager, soundManager)
        val gameStateManager = GameStateManager(
            stateManager, actorManager, viewportManager,
            DefaultShipDesignLoader(), TurretGunLoader(), DefaultBattleTheme,
        )
        val tick = TickSource.manual()
        val kubriko = Kubriko.newInstance(
            stateManager,
            // gameStateManager MUST precede actorManager (intra-frame ordering — see AppComponent).
            gameStateManager, actorManager, collisionManager, viewportManager,
            musicManager, soundManager, audioManager,
            tickSource = tick, isLoggingEnabled = false, instanceNameForLogging = "sim-spike",
        )

        var impacts = 0
        var penetrations = 0
        var shipsLost = 0
        val sub: (ImpactEvent) -> Unit = { e ->
            impacts++
            when (e) {
                is ImpactEvent.Penetrate -> penetrations++
                is ImpactEvent.ShipLost -> shipsLost++
                else -> {}
            }
        }
        BattleEvents.subscribe(sub)

        // Flush the engine's async pipeline before the next tick reads collision state: each
        // yield() parks this coroutine behind everything already queued on the single Default
        // worker, so the operationChannel batch, the flowOn(Default) derivations, and the
        // Unconfined Main collectors all settle. Repeats cover multi-hop chains (op → map →
        // stateIn). No wall-clock delay — dispatch order alone decides, which is what makes
        // same-seed runs deterministic (a fixed delay(1) drain on the multi-threaded pool
        // jittered by ±2 impacts under Kubriko 0.5.0).
        suspend fun drain() {
            repeat(8) { yield() }
        }

        try {
            tick.start()
            gameStateManager.startScene(slots)
            drain()
            var ticks = 0
            val startNanos = System.nanoTime()
            while (gameStateManager.gameResult.value == null && ticks < maxTicks) {
                tick.tick(TICK_MS)
                ticks++
                drain()
            }
            val wallMs = (System.nanoTime() - startNanos) / 1_000_000.0
            val simMs = ticks.toLong() * TICK_MS
            BattleOutcome(
                result = gameStateManager.gameResult.value,
                ticks = ticks,
                impacts = impacts,
                penetrations = penetrations,
                shipsLost = shipsLost,
                playerSurvivors = gameStateManager.activePlayerShips.size,
                enemySurvivors = gameStateManager.activeEnemyShips.size,
                speedup = if (wallMs > 0) simMs / wallMs else Double.POSITIVE_INFINITY,
            )
        } finally {
            BattleEvents.unsubscribe(sub)
            kubriko.dispose()
        }
    }

    /**
     * The GO test: the shipped 9v9 demo runs headless AND resolves through combat —
     * bullets land, armour is penetrated, and ships are lost. This exercises the entire
     * engine-coupled path (Ship / Turret / Gun / Bullet / CollisionManager / damage router)
     * with no Compose host.
     */
    @Test
    fun `demo 9v9 runs headless and resolves through real combat`() {
        val o = runHeadlessBattle(DemoScenarioPreset.SLOTS, maxTicks = 12_000)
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
     * (so both start from the same per-battle seed), must agree on the combat tally. Divergence
     * here would flag residual async nondeterminism to chase down in U2.
     */
    @Test
    fun `same-scenario runs agree on the combat tally (determinism smoke)`() {
        val a = runHeadlessBattle(DemoScenarioPreset.SLOTS, maxTicks = 8_000)
        val b = runHeadlessBattle(DemoScenarioPreset.SLOTS, maxTicks = 8_000)
        println("[spike/determinism] a: impacts=${a.impacts} shipsLost=${a.shipsLost} | b: impacts=${b.impacts} shipsLost=${b.shipsLost}")
        assertNotNull(a.result ?: b.result ?: Unit) // both runs completed without throwing
        assertTrue(a.shipsLost > 0 && b.shipsLost > 0, "both runs must produce combat")
        // Tally equality holds under the single-worker recipe (KDoc piece 4); the stronger
        // byte-identical event-stream digest is the U2/R2 deliverable.
        assertEquals(a.impacts to a.shipsLost, b.impacts to b.shipsLost, "same-seed runs diverged")
    }
}
