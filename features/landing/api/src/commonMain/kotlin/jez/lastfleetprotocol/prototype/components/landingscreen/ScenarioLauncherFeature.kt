package jez.lastfleetprotocol.prototype.components.landingscreen

import androidx.compose.runtime.Composable
import androidx.navigation.NavController

/**
 * Entry alias for the dev-tools test-scenario launcher (main-menu → "Test Scenarios"). Lives in the
 * landing feature because it's a main-menu concern that needs only `game-core:api` scenario types.
 */
typealias ScenarioLauncherScreenEntry = @Composable (NavController) -> Unit
