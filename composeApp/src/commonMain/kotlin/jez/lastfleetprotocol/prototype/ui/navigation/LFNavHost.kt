package jez.lastfleetprotocol.prototype.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import jez.lastfleetprotocol.prototype.components.game.GameScreenEntry
import jez.lastfleetprotocol.prototype.components.landingscreen.LandingScreenEntry
import jez.lastfleetprotocol.prototype.components.landingscreen.ScenarioLauncherScreenEntry
import jez.lastfleetprotocol.prototype.components.scenariobuilder.ScenarioBuilderScreenEntry
import jez.lastfleetprotocol.prototype.components.shipbuilder.ShipBuilderScreenEntry
import jez.lastfleetprotocol.prototype.components.splashscreen.SplashScreenEntry
import me.tatarka.inject.annotations.Inject

typealias LFNavHost = @Composable () -> Unit

@Inject
@Composable
fun LFNavHost(
    splashScreen: SplashScreenEntry,
    landingScreen: LandingScreenEntry,
    gameScreen: GameScreenEntry,
    shipBuilderScreen: ShipBuilderScreenEntry,
    scenarioBuilderScreen: ScenarioBuilderScreenEntry,
    scenarioLauncherScreen: ScenarioLauncherScreenEntry,
) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = LFNavDestination.SPLASH,
    ) {
        composable(LFNavDestination.SPLASH) {
            splashScreen(navController)
        }
        composable(LFNavDestination.LANDING) {
            landingScreen(navController)
        }
        composable(LFNavDestination.GAME) {
            gameScreen(navController)
        }
        composable(LFNavDestination.SHIP_BUILDER) {
            shipBuilderScreen(navController)
        }
        composable(LFNavDestination.SCENARIO_BUILDER) {
            scenarioBuilderScreen(navController)
        }
        composable(LFNavDestination.SCENARIO_LAUNCHER) {
            scenarioLauncherScreen(navController)
        }
        composable(LFNavDestination.SETTINGS) {}
    }
}