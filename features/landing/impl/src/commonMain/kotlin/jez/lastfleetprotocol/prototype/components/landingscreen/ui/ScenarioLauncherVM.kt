package jez.lastfleetprotocol.prototype.components.landingscreen.ui

import androidx.lifecycle.viewModelScope
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PendingScenario
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioCatalog
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioChoice
import jez.lastfleetprotocol.prototype.ui.common.ViewModelContract
import jez.lastfleetprotocol.prototype.utils.stateInWhileSubscribed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject

/**
 * How the launcher's admiral selector maps to a concrete [AdmiralKind] at launch. [AUTO] defers to
 * the chosen scenario's recommended pairing ([ScenarioChoice.defaultPlayerAdmiral] /
 * `defaultEnemyAdmiral`) — e.g. the attack-run and spinal matchups recommend a non-passive player so
 * their `Committed`-only behaviours actually run. Overriding to an explicit kind lets the viewer
 * watch a specific admiral behaviour on either side.
 */
enum class AdmiralSelection {
    AUTO, PASSIVE, RANDOM, SCRIPTED;

    fun resolve(default: AdmiralKind): AdmiralKind = when (this) {
        AUTO -> default
        PASSIVE -> AdmiralKind.PASSIVE
        RANDOM -> AdmiralKind.RANDOM
        SCRIPTED -> AdmiralKind.SCRIPTED
    }
}

sealed interface ScenarioLauncherIntent {
    data class SelectPlayerAdmiral(val selection: AdmiralSelection) : ScenarioLauncherIntent
    data class SelectEnemyAdmiral(val selection: AdmiralSelection) : ScenarioLauncherIntent
    data class LaunchClicked(val choice: ScenarioChoice) : ScenarioLauncherIntent
    data object BackClicked : ScenarioLauncherIntent
}

data class ScenarioLauncherState(
    val choices: List<ScenarioChoice>,
    val playerAdmiral: AdmiralSelection,
    val enemyAdmiral: AdmiralSelection,
)

sealed interface ScenarioLauncherSideEffect {
    data object LaunchGame : ScenarioLauncherSideEffect
    data object NavigateBack : ScenarioLauncherSideEffect
}

/**
 * Dev-tools test-scenario launcher (main-menu → "Test Scenarios"). Lists the [ScenarioCatalog]
 * matchups and, on launch, writes the chosen scenario's slots + the resolved player/enemy
 * [AdmiralKind] into the shared [PendingScenario] one-shot, then asks the screen to navigate to
 * the game — exactly the seam the scenario builder already uses, so the live battle runs the same
 * spawn path (and same scenario) the headless sweeps do.
 */
@Inject
class ScenarioLauncherVM(
    private val pendingScenario: PendingScenario,
) : ViewModelContract<ScenarioLauncherIntent, ScenarioLauncherState, ScenarioLauncherSideEffect>() {

    private val playerAdmiral = MutableStateFlow(AdmiralSelection.AUTO)
    private val enemyAdmiral = MutableStateFlow(AdmiralSelection.AUTO)

    override val state: StateFlow<ScenarioLauncherState> = combine(
        playerAdmiral,
        enemyAdmiral,
    ) { player, enemy ->
        ScenarioLauncherState(
            choices = ScenarioCatalog.PICKABLE,
            playerAdmiral = player,
            enemyAdmiral = enemy,
        )
    }.stateInWhileSubscribed(
        viewModelScope,
        ScenarioLauncherState(
            choices = ScenarioCatalog.PICKABLE,
            playerAdmiral = AdmiralSelection.AUTO,
            enemyAdmiral = AdmiralSelection.AUTO,
        ),
    )

    override fun accept(intent: ScenarioLauncherIntent) {
        when (intent) {
            is ScenarioLauncherIntent.SelectPlayerAdmiral -> playerAdmiral.value = intent.selection
            is ScenarioLauncherIntent.SelectEnemyAdmiral -> enemyAdmiral.value = intent.selection
            is ScenarioLauncherIntent.LaunchClicked -> launch(intent.choice)
            ScenarioLauncherIntent.BackClicked ->
                viewModelScope.launch { sendSideEffect(ScenarioLauncherSideEffect.NavigateBack) }
        }
    }

    private fun launch(choice: ScenarioChoice) {
        // Consume-on-read transport: set the pending scenario + resolved admirals, then let the
        // screen navigate to the game, whose GameVM.init reads and clears this holder.
        pendingScenario.slots = choice.scenario.slots
        pendingScenario.playerAdmiral = playerAdmiral.value.resolve(choice.defaultPlayerAdmiral)
        pendingScenario.enemyAdmiral = enemyAdmiral.value.resolve(choice.defaultEnemyAdmiral)
        viewModelScope.launch { sendSideEffect(ScenarioLauncherSideEffect.LaunchGame) }
    }
}
