package jez.lastfleetprotocol.prototype.di

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.collision.CollisionManager
import com.pandulapeter.kubriko.helpers.ManualTickSource
import com.pandulapeter.kubriko.helpers.TickSource
import com.pandulapeter.kubriko.audioPlayback.MusicManager
import com.pandulapeter.kubriko.audioPlayback.SoundManager
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.persistence.PersistenceManager
import com.pandulapeter.kubriko.pointerInput.PointerInputManager
import com.pandulapeter.kubriko.sprites.SpriteManager
import jez.lastfleetprotocol.prototype.components.game.GameStateHolder
import jez.lastfleetprotocol.prototype.components.game.managers.AudioManager
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager
import jez.lastfleetprotocol.prototype.components.game.managers.LoadingManager
import jez.lastfleetprotocol.prototype.components.game.managers.UiManager
import jez.lastfleetprotocol.prototype.components.game.render.radar.DefaultBattleTheme
import jez.lastfleetprotocol.prototype.components.game.GameScreenEntry
import jez.lastfleetprotocol.prototype.components.game.ui.GameScreen
import jez.lastfleetprotocol.prototype.components.gamecore.GameLoadingStatus
import jez.lastfleetprotocol.prototype.components.gamecore.GameSessionState
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PendingScenario
import jez.lastfleetprotocol.prototype.components.landingscreen.LandingScreenEntry
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioRepository
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.DefaultShipDesignLoader
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemLibraryRepository
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ShipDesignRepository
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.TurretGunLoader
import jez.lastfleetprotocol.prototype.components.scenariobuilder.ScenarioBuilderScreenEntry
import jez.lastfleetprotocol.prototype.components.scenariobuilder.data.FileScenarioRepository
import jez.lastfleetprotocol.prototype.components.scenariobuilder.ui.ScenarioBuilderScreen
import jez.lastfleetprotocol.prototype.components.shipbuilder.ShipBuilderScreenEntry
import jez.lastfleetprotocol.prototype.components.shipbuilder.data.FileItemLibraryRepository
import jez.lastfleetprotocol.prototype.components.shipbuilder.data.FileShipDesignRepository
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.ShipBuilderScreen
import jez.lastfleetprotocol.prototype.components.landingscreen.ui.LandingScreen
import jez.lastfleetprotocol.prototype.components.landingscreen.ScenarioLauncherScreenEntry
import jez.lastfleetprotocol.prototype.components.landingscreen.ui.ScenarioLauncherScreen
import jez.lastfleetprotocol.prototype.components.preferences.SetMusicEnabled
import jez.lastfleetprotocol.prototype.components.preferences.SetSoundEffectsEnabled
import jez.lastfleetprotocol.prototype.components.preferences.UserPreferences
import jez.lastfleetprotocol.prototype.components.preferences.internal.UserPreferencesManager
import jez.lastfleetprotocol.prototype.components.preferences.usecases.SetMusicEnabledUseCase
import jez.lastfleetprotocol.prototype.components.preferences.usecases.SetSoundEffectsEnabledUseCase
import jez.lastfleetprotocol.prototype.components.splashscreen.SplashScreenEntry
import jez.lastfleetprotocol.prototype.components.splashscreen.ui.SplashScreen
import jez.lastfleetprotocol.prototype.di.DependencyName.KUBRIKO_BACKGROUND
import jez.lastfleetprotocol.prototype.di.DependencyName.KUBRIKO_GAME
import jez.lastfleetprotocol.prototype.ui.navigation.LFNavHost
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme
import jez.lastfleetprotocol.prototype.utils.Constants
import jez.lastfleetprotocol.prototype.utils.export.BundleIndex
import jez.lastfleetprotocol.prototype.utils.export.DevToolsGate
import jez.lastfleetprotocol.prototype.utils.export.DevToolsGateImpl
import jez.lastfleetprotocol.prototype.utils.export.RepoExporter
import jez.lastfleetprotocol.prototype.utils.export.RepoExporterImpl
import me.tatarka.inject.annotations.Component
import me.tatarka.inject.annotations.Provides

@Singleton
@Component
abstract class AppComponent(
    private val enableLogging: Boolean,
) {
    abstract val gameStateHolder: GameStateHolder

    abstract val navHost: LFNavHost

    @Provides
    protected fun splashScreenEntry(splashScreen: SplashScreen): SplashScreenEntry = splashScreen

    @Provides
    protected fun landingScreenEntry(landingScreen: LandingScreen): LandingScreenEntry = landingScreen

    @Provides
    protected fun gameScreenEntry(gameScreen: GameScreen): GameScreenEntry = gameScreen

    @Provides
    protected fun shipBuilderScreenEntry(shipBuilderScreen: ShipBuilderScreen): ShipBuilderScreenEntry = shipBuilderScreen

    @Provides
    protected fun scenarioBuilderScreenEntry(scenarioBuilderScreen: ScenarioBuilderScreen): ScenarioBuilderScreenEntry = scenarioBuilderScreen

    @Provides
    protected fun scenarioLauncherScreenEntry(scenarioLauncherScreen: ScenarioLauncherScreen): ScenarioLauncherScreenEntry = scenarioLauncherScreen

    @Provides
    protected fun shipDesignRepository(fileRepo: FileShipDesignRepository): ShipDesignRepository = fileRepo

    @Provides
    protected fun scenarioRepository(fileRepo: FileScenarioRepository): ScenarioRepository = fileRepo

    @Provides
    protected fun itemLibraryRepository(fileRepo: FileItemLibraryRepository): ItemLibraryRepository = fileRepo

    @Singleton
    @Provides
    protected fun defaultShipDesignLoader(): DefaultShipDesignLoader = DefaultShipDesignLoader()

    /**
     * Asset export (Item A): bundled-asset slug index for the bundle-collision guard.
     * For v1 the only bundled directory is `default_ships/` with the four shipped
     * filenames in `DefaultShipDesignLoader.SHIP_FILENAMES`. The id-to-slug mapping is
     * identity (slug == filename stem) since bundled designs use snake_case filenames
     * matching their canonical id.
     */
    @Singleton
    @Provides
    protected fun bundleIndex(): BundleIndex = BundleIndex(
        bySubdir = mapOf(
            "default_ships" to DefaultShipDesignLoader.SHIP_FILENAMES.associateWith { it },
        ),
    )

    @Singleton
    @Provides
    protected fun repoExporter(impl: RepoExporterImpl): RepoExporter = impl

    /**
     * Item B: dev-tool gate. Today wraps `RepoExporter.isAvailable`; future
     * dev tools that don't need repo-write can swap in a different impl
     * without touching consumer-side code.
     */
    @Singleton
    @Provides
    protected fun devToolsGate(impl: DevToolsGateImpl): DevToolsGate = impl

    /**
     * Scenario-builder launch-path seam (Item B). Singleton so the scenario
     * builder writer and `GameVM` reader share the same instance. Consume-
     * on-read semantics live in `PendingScenario.consume()`.
     */
    @Singleton
    @Provides
    protected fun pendingScenario(): PendingScenario = PendingScenario()

    @Singleton
    @Provides
    protected fun turretGunLoader(): TurretGunLoader = TurretGunLoader()

    /**
     * Radar colour + stroke tokens (R3). Bound to [DefaultBattleTheme]; swapping
     * this binding re-skins the entire radar plot with no draw-code change.
     */
    @Singleton
    @Provides
    protected fun battleTheme(): BattleTheme = DefaultBattleTheme

    @Provides
    protected fun gameSessionState(gameStateHolder: GameStateHolder): GameSessionState = gameStateHolder

    @Provides
    protected fun gameLoadingStatus(loadingManager: LoadingManager): GameLoadingStatus = loadingManager

    @Provides
    protected fun userPreferences(userPreferencesManager: UserPreferencesManager): UserPreferences = userPreferencesManager

    @Provides
    protected fun setMusicEnabled(setMusicEnabledUseCase: SetMusicEnabledUseCase): SetMusicEnabled = setMusicEnabledUseCase

    @Provides
    protected fun setSoundEffectsEnabled(setSoundEffectsEnabledUseCase: SetSoundEffectsEnabledUseCase): SetSoundEffectsEnabled = setSoundEffectsEnabledUseCase

    @Singleton
    @Provides
    protected fun stateManager(): StateManager = StateManager.newInstance(
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun persistenceManager(): PersistenceManager = PersistenceManager.newInstance(
        fileName = "lastfleetprotocol_persistence",
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun soundManager(): SoundManager = SoundManager.newInstance(
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun musicManager(): MusicManager = MusicManager.newInstance(
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun spriteManager(): SpriteManager = SpriteManager.newInstance(
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun ActorManager(): ActorManager = ActorManager.newInstance(
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun collisionManager(): CollisionManager = CollisionManager.newInstance(
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun PointerInputManager(): PointerInputManager = PointerInputManager.newInstance(
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    /**
     * Game camera. Item C unit 7: explicit zoom bounds for the cruiser-class
     * battle scale. The 0.05f–20.0f range is wide enough to span roughly
     * 200m–15km visible at typical 1080p+ resolutions; clamping happens
     * inside Kubriko's `multiplyScaleFactor` based on these bounds.
     *
     * Tightening to per-resolution bounds (via `LocalWindowInfo`) is a future
     * polish item — for now wide guard rails prevent pathological values
     * without knowing the runtime window dimensions at construction time.
     */
    @Singleton
    @Provides
    protected fun ViewportManager(): ViewportManager = ViewportManager.newInstance(
        minimumScaleFactor = 0.05f,
        maximumScaleFactor = 20.0f,
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    @Singleton
    @Provides
    protected fun backgroundKubriko(
        stateManager: StateManager,
        musicManager: MusicManager,
        spriteManager: SpriteManager,
        soundManager: SoundManager,
        loadingManager: LoadingManager,
    ): @Named(KUBRIKO_BACKGROUND) Kubriko = Kubriko.newInstance(
        stateManager,
        musicManager,
        spriteManager,
        soundManager,
        loadingManager,
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )

    /**
     * Manual tick source for [KUBRIKO_GAME] (Radar View Phase 1 / U6, R15).
     *
     * The game instance is deliberately NOT driven by Kubriko's viewport frame
     * loop — `InternalViewport` only auto-ticks a `ViewportFrameTickSource`, so a
     * [ManualTickSource] is inert until something pumps it. `GameScreen` calls
     * [ManualTickSource.tick] every frame with a delta scaled by the time-control
     * multiplier, making sim-rate (0.5×/1×/4×) a per-frame delta scale with zero
     * per-actor changes. Pause stays orthogonal — it gates actor updates via
     * `StateManager.isRunning`, so ticking continues through pause and the plot
     * keeps rendering (frozen) instead of going black.
     *
     * Singleton so the provider, the game [Kubriko], and the `GameVM` that drives
     * it all share one instance. The shared `@Singleton` managers below are safe
     * across both Kubriko instances under different tick regimes: `Manager`
     * initialization is idempotent (binds its scope once, to whichever instance
     * inits first — the always-mounted background), and the background instance
     * already double-ticks them today, so swapping the game side to a manual tick
     * changes only the game-side cadence, not the sharing contract.
     */
    @Singleton
    @Provides
    protected fun manualTickSource(): ManualTickSource = TickSource.manual()

    @Singleton
    @Provides
    protected fun gameKubriko(
        stateManager: StateManager,
        persistenceManager: PersistenceManager,
        musicManager: MusicManager,
        spriteManager: SpriteManager,
        soundManager: SoundManager,
        loadingManager: LoadingManager,
        audioManager: AudioManager,
        actorManager: ActorManager,
        collisionManager: CollisionManager,
        uiManager: UiManager,
        gameStateManager: GameStateManager,
        viewportManager: ViewportManager,
        pointerInputManager: PointerInputManager,
        manualTickSource: ManualTickSource,
    ): @Named(KUBRIKO_GAME) Kubriko = Kubriko.newInstance(
        stateManager,
        persistenceManager,
        musicManager,
        spriteManager,
        soundManager,
        audioManager,
        loadingManager,
        // INTRA-FRAME ORDERING (Phase 2 Unit 4): gameStateManager MUST precede actorManager
        // in this list. Kubriko ticks managers in list order (KubrikoImpl.onTick), and the
        // ActorManager drives every Ship.update/BasicAI.update. The squadron tick lives in
        // GameStateManager.onUpdate and must write each member's command/destination BEFORE
        // its Ship.update runs in the same frame — otherwise members act on a one-frame-stale
        // command, which mis-fires the commit seam. Do not reorder these two.
        gameStateManager,
        actorManager,
        collisionManager,
        uiManager,
        viewportManager,
        pointerInputManager,
        tickSource = manualTickSource,
        isLoggingEnabled = enableLogging,
        instanceNameForLogging = Constants.GAME_LOG_TAG,
    )
}

