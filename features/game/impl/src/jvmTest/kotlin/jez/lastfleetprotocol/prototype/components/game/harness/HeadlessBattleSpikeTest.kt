package jez.lastfleetprotocol.prototype.components.game.harness

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.collision.Collidable
import com.pandulapeter.kubriko.collision.CollisionDetector
import com.pandulapeter.kubriko.collision.CollisionManager
import com.pandulapeter.kubriko.helpers.TickSource
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.game.render.radar.DefaultBattleTheme
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DemoScenarioPreset
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.SpawnSlotConfig
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.DefaultShipDesignLoader
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.TurretGunLoader
import kotlinx.coroutines.runBlocking
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * U1 — Headless AI-vs-AI battle spike (go/no-go for the sim harness plan,
 * docs/plans/2026-07-04-001). Proves the one real unknown: do the engine-coupled
 * actors (Ship / Turret / Bullet) and the collision→damage path run under a real
 * [Kubriko] instance with NO Compose host, NO viewport, NO SpriteManager — driven
 * only by a [com.pandulapeter.kubriko.helpers.ManualTickSource].
 *
 * VERDICT (Kubriko 0.1.2): **BLOCKED at fallback-ladder rung (c)** — see the spike note
 * docs/playtest-notes/2026-07-04-headless-sim-harness-u1-spike.md. The engine boots and
 * ticks headless, fast, and ships move/target — but the collision/damage core does not
 * resolve because actor visibility is mediated by wall-clock-paced Main-thread flows.
 *
 * What WORKS headless (proven by [`demo 9v9 runs headless...`], green):
 *  - Minimal manager set: StateManager, GameStateManager, ActorManager, CollisionManager,
 *    ViewportManager (+ auto-added MetadataManager). Sprite/Audio/Music/Sound/Loading/Ui/
 *    Pointer/Persistence all droppable.
 *  - Two headless-only WIRING flags (construction params, not sim-code forks — R7):
 *      1. ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false) — no composed
 *         viewport ⇒ the default cull judges every actor "far away" and never ticks it.
 *      2. tickSource.start() before ticking — runs KubrikoImpl.initializeInternal()
 *         (manager onAdded/scope) and flips isRunning so tick() actually emits.
 *  - tick() → onTick → managers.onUpdate runs SYNCHRONOUSLY on the caller thread.
 *  - Ships spawn, move, navigate, close; fire-control acquires targets (9/9); the battle
 *    resolves (10-min NO_DECISION stalemate timeout fires). Speed ~200–1000x real time.
 *
 * The BLOCKER (reproduced by the two @Ignore'd duel tests):
 *  - ActorManager/CollisionManager expose their actor/collidable/detector lists as
 *    `asStateFlowOnMainThread` = stateIn(scope + Dispatchers.Main, Eager) flows, several
 *    `.debounce`d, upstream `flowOn(Dispatchers.Default)`. Outside the Compose/Swing-EDT
 *    render pump these collectors run only partially/racily: even static ships' colliders
 *    flicker in and out of the `.value` snapshots (maxCollidables varies 1/2/8 run-to-run),
 *    and short-lived bullet CollisionDetectors NEVER enter the snapshot (maxDetectors=0).
 *  - CollisionManager.onUpdate reads those `.value` snapshots, so it never tests a bullet
 *    against a hull ⇒ zero impacts ⇒ no combat outcome. Pacing the loop to real time does
 *    NOT fix it (paced duel: still impacts=0), so it is not a "sim too fast" problem — the
 *    actor set is simply not deterministically visible without the UI frame pump.
 *  - Implication (R2): even if coaxed to populate, this pipeline is non-deterministic.
 *    A fix must make actor/collision visibility synchronous (e.g. a headless dispatcher
 *    pumped deterministically per tick, or a Kubriko patch swapping asStateFlowOnMainThread
 *    for the scope-based asStateFlow the engine already has). Reassess before U2+.
 */
class HeadlessBattleSpikeTest {

    private companion object {
        const val TICK_MS = 16

        /** ~640s sim (just past the 10-min MAX_BATTLE_DURATION_MS cap) — a healthy demo must resolve. */
        const val DEMO_MAX_TICKS = 40_000

        /** ~60s sim — ample for a point-blank duel to draw first blood. */
        const val DUEL_MAX_TICKS = 4_000
    }

    private data class BattleOutcome(
        val result: GameResult?,
        val ticks: Int,
        val impacts: Int,
        val penetrations: Int,
        val shipsLost: Int,
        val maxActors: Int,
        val speedup: Double,
        val ticksPerSec: Double,
        val playerSurvivors: Int,
        val enemySurvivors: Int,
    )

    /**
     * Build the minimal headless manager set, run [slots] to a decision or [maxTicks],
     * and return machine-readable outcome + combat counters (via a [BattleEvents] subscriber).
     */
    private fun runHeadlessBattle(slots: List<SpawnSlotConfig>, maxTicks: Int, pacingDelayMs: Long = 0): BattleOutcome = runBlocking {
        val stateManager = StateManager.newInstance(shouldAutoStart = true)
        val actorManager = ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false)
        val collisionManager = CollisionManager.newInstance()
        val viewportManager = ViewportManager.newInstance(minimumScaleFactor = 0.05f, maximumScaleFactor = 20.0f)
        val gameStateManager = GameStateManager(
            stateManager = stateManager,
            actorManager = actorManager,
            viewportManager = viewportManager,
            shipDesignLoader = DefaultShipDesignLoader(),
            turretGunLoader = TurretGunLoader(),
            battleTheme = DefaultBattleTheme,
        )
        val manualTickSource = TickSource.manual()
        val kubriko = Kubriko.newInstance(
            stateManager,
            // gameStateManager MUST precede actorManager (intra-frame ordering the squadron
            // commit seam depends on — see AppComponent.gameKubriko).
            gameStateManager,
            actorManager,
            collisionManager,
            viewportManager,
            tickSource = manualTickSource,
            isLoggingEnabled = false,
            instanceNameForLogging = "sim-spike",
        )

        var impacts = 0
        var penetrations = 0
        var shipsLost = 0
        val subscriber: (ImpactEvent) -> Unit = { event ->
            impacts++
            when (event) {
                is ImpactEvent.Penetrate -> penetrations++
                is ImpactEvent.ShipLost -> shipsLost++
                else -> {}
            }
        }
        BattleEvents.subscribe(subscriber)
        try {
            manualTickSource.start()
            gameStateManager.startScene(slots)
            var maxActors = actorManager.allActors.value.size
            var maxDetectors = 0
            var maxCollidables = 0
            var ticks = 0
            val startNanos = System.nanoTime()
            while (gameStateManager.gameResult.value == null && ticks < maxTicks) {
                manualTickSource.tick(TICK_MS)
                ticks++
                if (pacingDelayMs > 0) kotlinx.coroutines.delay(pacingDelayMs)
                if (ticks % 50 == 0) {
                    val all = actorManager.allActors.value
                    maxActors = maxOf(maxActors, all.size)
                    maxDetectors = maxOf(maxDetectors, all.count { it is CollisionDetector })
                    maxCollidables = maxOf(maxCollidables, all.count { it is Collidable })
                }
            }
            println("[spike/probe] maxDetectors=$maxDetectors maxCollidables=$maxCollidables")
            val wallMs = (System.nanoTime() - startNanos) / 1_000_000.0
            val simMs = ticks.toLong() * TICK_MS
            BattleOutcome(
                result = gameStateManager.gameResult.value,
                ticks = ticks,
                impacts = impacts,
                penetrations = penetrations,
                shipsLost = shipsLost,
                maxActors = maxActors,
                speedup = if (wallMs > 0) simMs / wallMs else Double.POSITIVE_INFINITY,
                ticksPerSec = if (wallMs > 0) ticks / (wallMs / 1000.0) else Double.POSITIVE_INFINITY,
                playerSurvivors = gameStateManager.activePlayerShips.size,
                enemySurvivors = gameStateManager.activeEnemyShips.size,
            )
        } finally {
            BattleEvents.unsubscribe(subscriber)
            kubriko.dispose()
        }
    }

    /**
     * Engine go/no-go: the shipped 9v9 demo runs headless, ticks fast, and resolves.
     * NOTE: this scenario produces little/no combat headless — the enemy RandomAdmiral's
     * squadrons pass ballistically (they close to within turret range but never *hold*
     * there), and the player side has no admiral to commit it (by design). That is a
     * scenario/agency property, not an engine failure — [`duel`] proves the damage path.
     */
    @Test
    fun `demo 9v9 runs headless, resolves within budget, and hits R1 speed`() {
        val o = runHeadlessBattle(DemoScenarioPreset.SLOTS, DEMO_MAX_TICKS)
        println(
            "[spike/demo] result=${o.result} ticks=${o.ticks} impacts=${o.impacts} shipsLost=${o.shipsLost} " +
                "survivors=${o.playerSurvivors}v${o.enemySurvivors} speedup=%.1fx ticks/s=%.0f".format(o.speedup, o.ticksPerSec),
        )
        assertNotNull(o.result, "demo battle did not resolve within $DEMO_MAX_TICKS ticks (engine hang)")
        assertTrue(o.ticks > 0, "no ticks processed")
        assertTrue(o.speedup >= 50.0, "below R1 budget: ${o.speedup}x < 50x")
    }

    /**
     * Damage-path go/no-go (fallback-ladder rung c): two heavy ships spawned point-blank
     * (~700 units apart, well inside the ~1750 m turret range) and facing each other. With
     * both already in range from tick 0, state-independent fire-control must acquire, turrets
     * must align + fire, bullets must fly, collide, route damage, and eventually sink a ship —
     * ALL under the headless engine. First blood here proves the full combat core runs without
     * a Compose host.
     */
    @Test
    @Ignore("U1 BLOCKER (rung c): reproduces the collision-core failure headless — bullets never " +
        "enter the Main-collected collidable/detector snapshots, so impacts stay 0. Un-ignore to reproduce.")
    fun `point-blank duel fires, collides, and draws blood headless`() {
        fun at(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)
        val slots = listOf(
            SpawnSlotConfig(
                designName = "enemy_heavy",
                position = at(-350f, 0f),
                teamId = "player",
                withAI = true,
                drawOrder = 10f,
                squadronId = "player-duel",
                squadronRole = "cruiser",
            ),
            SpawnSlotConfig(
                designName = "enemy_heavy",
                position = at(350f, 0f),
                teamId = "enemy",
                withAI = true,
                drawOrder = 20f,
                rotationDegrees = 180f,
                squadronId = "enemy-duel",
                squadronRole = "cruiser",
            ),
        )
        val o = runHeadlessBattle(slots, DUEL_MAX_TICKS)
        println(
            "[spike/duel] result=${o.result} ticks=${o.ticks} impacts=${o.impacts} penetrations=${o.penetrations} " +
                "shipsLost=${o.shipsLost} maxActors=${o.maxActors} speedup=%.1fx".format(o.speedup),
        )
        assertTrue(o.impacts > 0, "bullets spawned but never registered an impact — collision/damage path broken headless")
    }

    /**
     * DIAGNOSTIC (not a gate): the same point-blank duel, but the loop is paced (a real
     * delay per tick) so the wall-clock-paced Kubriko flow pipeline (Dispatchers.Main
     * stateIn collectors + debounce) has time to materialize short-lived bullets into the
     * `.value` snapshots CollisionManager reads. If this draws blood while the un-paced
     * [`point-blank duel`] does not, the blocker is confirmed: the collision core is coupled
     * to wall-clock-paced Main-thread flow collection and cannot resolve fast headless batches.
     */
    @Test
    @Ignore("U1 DIAGNOSTIC: proves pacing the loop to real time does NOT fix the collision blocker " +
        "(still impacts=0) — it is not a 'sim too fast' problem. Un-ignore to reproduce.")
    fun `DIAGNOSTIC paced duel materializes bullets and draws blood`() {
        fun at(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)
        val slots = listOf(
            SpawnSlotConfig("enemy_heavy", at(-350f, 0f), "player", true, 10f, squadronId = "player-duel", squadronRole = "cruiser"),
            SpawnSlotConfig("enemy_heavy", at(350f, 0f), "enemy", true, 20f, rotationDegrees = 180f, squadronId = "enemy-duel", squadronRole = "cruiser"),
        )
        val o = runHeadlessBattle(slots, DUEL_MAX_TICKS, pacingDelayMs = 4)
        println(
            "[spike/paced-duel] result=${o.result} ticks=${o.ticks} impacts=${o.impacts} penetrations=${o.penetrations} " +
                "shipsLost=${o.shipsLost} maxActors=${o.maxActors} speedup=%.1fx".format(o.speedup),
        )
    }
}
