package jez.lastfleetprotocol.prototype.components.game.harness

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.audioPlayback.MusicManager
import com.pandulapeter.kubriko.audioPlayback.SoundManager
import com.pandulapeter.kubriko.collision.CollisionManager
import com.pandulapeter.kubriko.helpers.TickSource
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import jez.lastfleetprotocol.prototype.components.game.combat.BattleClockConfig
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvent
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.combat.ShotLifecycle
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanExecutionMode
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanAssignment
import jez.lastfleetprotocol.prototype.components.game.managers.AudioManager
import jez.lastfleetprotocol.prototype.components.game.managers.DivisionStatusManager
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.components.game.render.radar.DefaultBattleTheme
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Scenario
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioJson
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.SpawnSlotConfig
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.requireSupportedVersion
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.DefaultShipDesignLoader
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.TurretGunLoader
import jez.lastfleetprotocol.prototype.components.preferences.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield

/**
 * The headless-battle recipe extracted from [HeadlessBattleSpikeTest] (U1's GO artifact), shared so
 * the determinism suite (U2) and the spike drive combat through exactly the same wiring. The recipe
 * and its four non-obvious pieces are documented on the spike; the load-bearing summary:
 *
 *  1. register [AudioManager] (+ Music/Sound) so `Bullet.onAdded` doesn't throw and get swallowed;
 *  2. `ActorManager.newInstance(shouldPutFarAwayActorsToSleep = false)` — no viewport to cull by;
 *  3. route the engine's Main-thread collectors onto [Dispatchers.Unconfined] + drain each tick;
 *  4. run the whole pipeline on ONE Default worker (see `build.gradle.kts`) so engine coroutines
 *     interleave with ticks only at suspension points, in queue order — the property that makes a
 *     fixed seed replay byte-identically.
 *
 * Callers own their `Dispatchers.resetMain()` / [BattleEvents.reset] teardown (`@AfterTest`).
 */
object HeadlessBattleHarness {

    const val TICK_MS = 16

    /**
     * Combat counters plus an [eventDigest] — a 64-bit FNV-1a hex fold over the *ordered,
     * tick-stamped* [ImpactEvent] stream. Two runs with the same `(scenario, masterSeed)` must
     * produce the same digest (R2); the counters are a weaker, human-readable cross-check.
     */
    data class Outcome(
        val result: GameResult?,
        val ticks: Int,
        val impacts: Int,
        val penetrations: Int,
        val shipsLost: Int,
        val playerSurvivors: Int,
        val enemySurvivors: Int,
        val speedup: Double,
        val eventDigest: String,
    )

    /**
     * Run a decoded [scenario] to a decision or [maxTicks]. The scenario's version is re-checked
     * defensively (the decode boundary already enforced it) before its slots are simulated — a
     * harness battle is the *same* composition the game launches from that scenario (R3).
     */
    fun run(
        scenario: Scenario,
        maxTicks: Int,
        masterSeed: Long? = null,
        recorder: BattleRecorder? = null,
        playerAdmiral: AdmiralKind = AdmiralKind.PASSIVE,
        enemyAdmiral: AdmiralKind = AdmiralKind.RANDOM,
        playerBattleplan: Battleplan? = null,
        playerPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        enemyBattleplan: Battleplan? = null,
        enemyPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        battleClock: BattleClockConfig? = null,
    ): Outcome =
        run(
            scenario.requireSupportedVersion(scenario.name).slots,
            maxTicks, masterSeed, recorder, playerAdmiral,
            enemyAdmiral, playerBattleplan, playerPlanMode, enemyBattleplan, enemyPlanMode, battleClock,
        )

    /**
     * Load a [Scenario] from its serialized JSON [content] via the shared [ScenarioJson] codec —
     * the *same* load path the in-game scenario builder uses — and run it. This is the harness's
     * scenario-input entry point (U3): a file on disk drives an identical headless battle.
     *
     * @param source human-readable origin (file name) for version-reject error messages.
     */
    fun runFromJson(
        source: String,
        content: String,
        maxTicks: Int,
        masterSeed: Long? = null,
        recorder: BattleRecorder? = null,
        playerAdmiral: AdmiralKind = AdmiralKind.PASSIVE,
        enemyAdmiral: AdmiralKind = AdmiralKind.RANDOM,
        playerBattleplan: Battleplan? = null,
        playerPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        enemyBattleplan: Battleplan? = null,
        enemyPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        battleClock: BattleClockConfig? = null,
    ): Outcome =
        run(
            ScenarioJson.decode(source, content),
            maxTicks, masterSeed, recorder, playerAdmiral,
            enemyAdmiral, playerBattleplan, playerPlanMode, enemyBattleplan, enemyPlanMode, battleClock,
        )

    /**
     * Run [slots] to a decision or [maxTicks]. When [masterSeed] is supplied the battle is fully
     * reproducible: `(slots, masterSeed)` determines every impact and the enemy order stream.
     */
    fun run(
        slots: List<SpawnSlotConfig>,
        maxTicks: Int,
        masterSeed: Long? = null,
        recorder: BattleRecorder? = null,
        playerAdmiral: AdmiralKind = AdmiralKind.PASSIVE,
        enemyAdmiral: AdmiralKind = AdmiralKind.RANDOM,
        playerBattleplan: Battleplan? = null,
        playerPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        enemyBattleplan: Battleplan? = null,
        enemyPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        battleClock: BattleClockConfig? = null,
    ): Outcome =
        // The tick loop must run ON the (single) Default worker so engine coroutines interleave with
        // it only at suspension points, in queue order.
        runBlocking(Dispatchers.Default) {
            Dispatchers.setMain(Dispatchers.Unconfined)

            // U2: the shot-lifecycle registry is a process singleton (`startScene` does not clear it —
            // only clearScene does, and the harness builds a fresh manager per run). Reset it here so
            // every battle begins with shotId == 0 and a sweep's per-battle JSONL is byte-reproducible
            // regardless of position in the sweep.
            ShotLifecycle.reset()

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
                // Unit 13: read-side legibility manager. The headless harness has no UI, so it just
                // holds an unread instance; the recorder observes DivisionDecision events directly.
                DivisionStatusManager(),
            )
            val tick = TickSource.manual()
            val kubriko = Kubriko.newInstance(
                stateManager,
                // gameStateManager MUST precede actorManager (intra-frame ordering — see AppComponent).
                gameStateManager, actorManager, collisionManager, viewportManager,
                musicManager, soundManager, audioManager,
                tickSource = tick, isLoggingEnabled = false, instanceNameForLogging = "sim-harness",
            )

            var impacts = 0
            var penetrations = 0
            var shipsLost = 0
            var ticks = 0
            // FNV-1a 64-bit fold over the ordered event stream — order + full field content, so any
            // divergence (a reordered impact, a different damage magnitude) changes the digest.
            var digest = FNV_OFFSET_BASIS
            val sub: (ImpactEvent) -> Unit = { e ->
                impacts++
                when (e) {
                    is ImpactEvent.Penetrate -> penetrations++
                    is ImpactEvent.ShipLost -> shipsLost++
                    else -> {}
                }
                // Tick-stamp so the digest also pins WHEN each event lands, not just its content.
                digest = fold(digest, "$ticks|$e")
            }
            BattleEvents.subscribe(sub)
            // U4 recorder consumes the WHOLE event stream (impacts + the sim's explicit order/
            // engagement/position events) — it never reads squadron state directly.
            val recorderSub: ((BattleEvent) -> Unit)? = recorder?.let { rec -> { e -> rec.onBattleEvent(e) } }
            recorderSub?.let { BattleEvents.subscribeAll(it) }

            // Flush the engine's async pipeline before the next tick reads collision state — see the
            // spike's KDoc. Pure yields (no wall-clock delay): dispatch order alone decides, which is
            // what makes same-seed runs deterministic.
            suspend fun drain() {
                repeat(8) { yield() }
            }

            try {
                tick.start()
                gameStateManager.startScene(
                    slots,
                    masterSeed = masterSeed,
                    playerAdmiral = playerAdmiral,
                    enemyAdmiral = enemyAdmiral,
                    // A plan rung drives a side via a BattleplanAdmiral. The Phase-A gate leaves the
                    // enemy passive (enemyBattleplan == null); a head-to-head assigns both sides a plan.
                    battleplans = if (playerBattleplan == null && enemyBattleplan == null) {
                        null
                    } else {
                        BattleplanAssignment(player = playerBattleplan, enemy = enemyBattleplan)
                    },
                    playerPlanMode = playerPlanMode,
                    enemyPlanMode = enemyPlanMode,
                    battleClock = battleClock,
                )
                drain()
                recorder?.onBattleStart(gameStateManager.activePlayerSquadrons, gameStateManager.activeEnemySquadrons)
                val startNanos = System.nanoTime()
                while (gameStateManager.gameResult.value == null && ticks < maxTicks) {
                    ticks++
                    // Stamp before the tick runs so every event it produces (squadron order/engagement
                    // during tickSquadrons, impacts during the drain) carries this tick number.
                    recorder?.currentTick = ticks
                    tick.tick(TICK_MS)
                    drain()
                }
                val wallMs = (System.nanoTime() - startNanos) / 1_000_000.0
                val simMs = ticks.toLong() * TICK_MS
                // U2 termination flush: the loop exits on victory OR tick-budget exhaustion; either way
                // every still-in-flight shot resolves as Expired here — while subscribers (the recorder)
                // are still attached — so "exactly one resolution per shot" holds even on a truncated run.
                ShotLifecycle.flushExpired()
                recorder?.onBattleEnd(
                    result = gameStateManager.gameResult.value,
                    durationTicks = ticks,
                    durationMs = simMs,
                    playerShips = gameStateManager.activePlayerShips,
                    enemyShips = gameStateManager.activeEnemyShips,
                    playerStartMass = gameStateManager.playerStartTotalMass,
                    enemyStartMass = gameStateManager.enemyStartTotalMass,
                    playerSurvivingMass = gameStateManager.playerSurvivingMass,
                    enemySurvivingMass = gameStateManager.enemySurvivingMass,
                )
                Outcome(
                    result = gameStateManager.gameResult.value,
                    ticks = ticks,
                    impacts = impacts,
                    penetrations = penetrations,
                    shipsLost = shipsLost,
                    playerSurvivors = gameStateManager.activePlayerShips.size,
                    enemySurvivors = gameStateManager.activeEnemyShips.size,
                    speedup = if (wallMs > 0) simMs / wallMs else Double.POSITIVE_INFINITY,
                    eventDigest = digest.toULong().toString(16).padStart(16, '0'),
                )
            } finally {
                BattleEvents.unsubscribe(sub)
                recorderSub?.let { BattleEvents.unsubscribeAll(it) }
                kubriko.dispose()
            }
        }

    private const val FNV_OFFSET_BASIS: Long = -3750763034362895579L // 0xCBF29CE484222325
    private const val FNV_PRIME: Long = 0x100000001B3L

    /** FNV-1a fold of [chunk]'s UTF-16 code units into the running [hash]. Deterministic and pure. */
    private fun fold(hash: Long, chunk: String): Long {
        var h = hash
        for (c in chunk) {
            h = (h xor c.code.toLong()) * FNV_PRIME
        }
        // Record separator so concatenation is unambiguous (a|b differs from ab).
        return (h xor 0x1FL) * FNV_PRIME
    }
}
