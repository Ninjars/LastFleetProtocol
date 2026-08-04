package jez.lastfleetprotocol.prototype.components.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.pandulapeter.kubriko.KubrikoViewport
import jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.GameResult
import jez.lastfleetprotocol.prototype.ui.common.HandleSideEffect
import jez.lastfleetprotocol.prototype.ui.common.composables.LFIconButton
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import kotlinx.coroutines.isActive
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject
import org.jetbrains.compose.resources.stringResource
import java.util.function.Consumer


typealias GameScreen = @Composable (NavController) -> Unit

@OptIn(ExperimentalComposeUiApi::class)
@Inject
@Composable
fun GameScreen(
    viewModelFactory: () -> GameVM,
    @Assisted navController: NavController,
) {
    val viewModel = viewModel { viewModelFactory() }

    val backNavState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backNavState,
        isBackEnabled = true,
        onBackCompleted = { viewModel.accept(GameIntent.BackPressed) },
    )

    viewModel.HandleSideEffect { effect ->
        when (effect) {
            GameSideEffect.NavigateBack -> navController.popBackStack()
        }
    }

    // Pause when window loses focus
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(windowInfo.isWindowFocused) {
        if (!windowInfo.isWindowFocused) {
            viewModel.onWindowFocusLost()
        }
    }

    val state = viewModel.state.collectAsStateWithLifecycle().value

    // Manual-tick frame loop (Radar View Phase 1 / U6, R15). The game Kubriko uses
    // a ManualTickSource the engine does NOT auto-drive, so we pump a tick every
    // frame while the game is actively playing. The source is already started in
    // GameVM.init (synchronously, before this composition's viewport mounts — see
    // GameVM); this loop only drives tick().
    //
    // We DON'T tick while paused: the engine is only advanced when it should
    // advance. Pause is the single source of truth — focus loss feeds it via
    // onWindowFocusLost → pause(), so we gate on isPaused alone rather than taking
    // a separate dependency on window focus that could drift from the managers.
    // Rendering does NOT depend on ticks — KubrikoViewport redraws the current
    // actor state every Compose frame, so a gated tick simply freezes the plot on
    // its last state (it does NOT go black; the prior "tick through pause or it
    // goes black" claim was incorrect — the only one-time requirement is *starting*
    // the source, done in GameVM.init).
    //
    // The effect is keyed on state.isPaused: when it flips, the effect cancels and
    // relaunches. While paused it returns immediately (no ticking); on resume it
    // relaunches with a fresh lastFrameNanos sentinel (-1), so the first resumed
    // frame computes no delta — resume continues with a normal one-frame cadence,
    // no huge catch-up jump.
    //
    // The per-frame delta is scaled by the sim-rate multiplier, then split into
    // sub-ticks no larger than a normal frame (see [simTickDeltas]) so fast-forward
    // stays a faithful speed-up — handing actors one big 4× delta desyncs
    // lead-aim/turret/bullet integration and makes turrets misfire. Sub-millisecond
    // scaled deltas yield no sub-ticks (tick(0) is a no-op).
    val manualTickSource = viewModel.manualTickSource
    val simSpeed = rememberUpdatedState(state.simSpeedMultiplier)
    LaunchedEffect(manualTickSource, state.isPaused) {
        if (state.isPaused) return@LaunchedEffect
        var lastFrameNanos = -1L
        while (isActive) {
            withFrameNanos { now ->
                if (lastFrameNanos >= 0L) {
                    val deltaMs = (now - lastFrameNanos) / NANOS_PER_MILLI
                    simTickDeltas(deltaMs, simSpeed.value).forEach { manualTickSource.tick(it) }
                }
                lastFrameNanos = now
            }
        }
    }

    GameScreen(
        state = state,
        eventHandler = viewModel,
    )
}

private const val NANOS_PER_MILLI = 1_000_000f

/**
 * Fixed right margin the bottom command bar leaves for the bottom-right [DisplayLayersControl] so
 * the two never overlap. The layers control is a single icon button at 16.dp edge padding; this
 * reserves it plus breathing room. The bar's FlowRow wraps to extra rows on narrow widths within
 * the remaining space, so it never needs horizontal scroll.
 */
private val COMMAND_BAR_RIGHT_MARGIN = 80.dp

@Composable
private fun GameScreen(
    state: GameState,
    eventHandler: Consumer<GameIntent>,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        KubrikoViewport(
            kubriko = state.kubriko,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primary),
        )

        // Debug overlay (Item C unit 8) — gated on DevToolsGate. Sits above the
        // viewport but below the pause / result overlays. Reads pointer state
        // from Kubriko's PointerInputManager rather than installing its own
        // Modifier.pointerInput, so KubrikoViewport's pan/zoom is unaffected.
        if (state.canShowDebugOverlay && !state.isPaused && state.gameResult == null) {
            DebugOverlay(
                viewportManager = state.viewportManager,
                pointerInputManager = state.pointerInputManager,
            )
        }

        // HUD: time controls + menu button (only when not paused and no result).
        // Time controls (Radar View Phase 1 / U6, R15) sit beside the menu icon.
        if (!state.isPaused && state.gameResult == null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(16.dp)
            ) {
                TimeControls(
                    currentSpeed = state.simSpeedMultiplier,
                    onSelectSpeed = { eventHandler.accept(GameIntent.SetSimSpeed(it)) },
                )
                LFIconButton(
                    drawable = LFRes.Drawable.ic_menu,
                    tint = MaterialTheme.colorScheme.inverseOnSurface
                ) {
                    eventHandler.accept(GameIntent.OpenMenuClicked)
                }
            }
        }

        // HUD: display-layers control, bottom-right (Radar View Phase 1 / U4, R8).
        if (!state.isPaused && state.gameResult == null) {
            DisplayLayersControl(
                rangeRingsVisible = state.showRangeRings,
                onToggleRangeRings = { eventHandler.accept(GameIntent.ToggleRangeRingsClicked) },
                turretArcsVisible = state.showTurretArcs,
                onToggleTurretArcs = { eventHandler.accept(GameIntent.ToggleTurretArcsClicked) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(16.dp),
            )
        }

        // Squadron command bar (Phase 2 / Unit 7): bottom edge, clear of the bottom-right
        // DisplayLayersControl. Sibling to the viewport — installs NO full-size pointerInput, so
        // pan/zoom is unaffected (DebugOverlay precedent). Rendered only when a squadron is
        // selected (the bar self-hides on a null selectedRecord). The right padding reserves the
        // DisplayLayersControl margin so the two never overlap; FlowRow inside wraps on narrow
        // widths rather than colliding.
        if (!state.isPaused && state.gameResult == null) {
            SquadronCommandBar(
                commandState = state.commandState,
                onIntent = { eventHandler.accept(it) },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 16.dp, end = COMMAND_BAR_RIGHT_MARGIN, bottom = 16.dp),
            )
        }

        // Doctrine command bar (B4.1): fleet-level "Concentrate" verb, top-left, clear of the bottom
        // squadron bar. Self-hides when the player runs no plan. Sibling to the viewport (no full-size
        // pointerInput → pan/zoom unaffected).
        if (!state.isPaused && state.gameResult == null) {
            DoctrineCommandBar(
                doctrineState = state.doctrineCommandState,
                onIntent = { eventHandler.accept(it) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(16.dp),
            )
        }

        // Division legibility panel (Unit 13, R7): team-relative decision cue + battle log + selected
        // detail, top-right. Self-hides until a division has made a decision. Sibling to the viewport
        // (no full-size pointerInput → pan/zoom unaffected). Styling/placement deferred (Scope Boundaries).
        if (!state.isPaused && state.gameResult == null) {
            DivisionStatusPanel(
                state = state.divisionStatusState,
                onIntent = { eventHandler.accept(it) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(16.dp),
            )
        }

        // Pause menu overlay
        if (state.isPaused) {
            OverlayMenu(
                title = stringResource(LFRes.String.game_paused),
            ) {
                Button(
                    onClick = { eventHandler.accept(GameIntent.ResumeClicked) },
                    modifier = Modifier.fillMaxWidth(0.5f),
                ) {
                    Text(text = stringResource(LFRes.String.button_resume))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { eventHandler.accept(GameIntent.RestartClicked) },
                    modifier = Modifier.fillMaxWidth(0.5f),
                ) {
                    Text(text = stringResource(LFRes.String.button_restart))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { eventHandler.accept(GameIntent.ExitClicked) },
                    modifier = Modifier.fillMaxWidth(0.5f),
                ) {
                    Text(text = stringResource(LFRes.String.button_exit))
                }
            }
        }

        // Game result overlay
        if (state.gameResult != null) {
            OverlayMenu(
                title = when (state.gameResult) {
                    GameResult.VICTORY -> stringResource(LFRes.String.game_victory)
                    GameResult.DEFEAT -> stringResource(LFRes.String.game_defeat)
                    GameResult.NO_DECISION -> stringResource(LFRes.String.game_no_decision)
                    GameResult.DRAW -> stringResource(LFRes.String.game_draw)
                },
            ) {
                Button(
                    onClick = { eventHandler.accept(GameIntent.RestartClicked) },
                ) {
                    Text(text = stringResource(LFRes.String.button_restart))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { eventHandler.accept(GameIntent.ExitClicked) },
                ) {
                    Text(text = stringResource(LFRes.String.button_exit))
                }
            }
        }
    }
}

/**
 * Shared overlay design for pause menu and game result screens.
 * Semi-transparent background with centered content.
 */
@Composable
private fun OverlayMenu(
    title: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
            )
            Spacer(modifier = Modifier.height(24.dp))
            content()
        }
    }
}
