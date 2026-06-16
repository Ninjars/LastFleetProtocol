package jez.lastfleetprotocol.prototype.components.game.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Top-right sim-rate controls for the spectator harness (Radar View Phase 1 /
 * U6, R15). Three selectable chips — 0.5× / 1× / 4× — that scale the engine
 * tick only (fictional ship/projectile speeds are untouched, per R15). The
 * active rate is highlighted; the chips sit beside the menu icon.
 *
 * Plain MVI: the hosting screen passes the current multiplier from `GameState`
 * and dispatches `GameIntent.SetSimSpeed`. Pause is a separate concern handled
 * via the menu overlay / `StateManager.isRunning`.
 */
@Composable
fun TimeControls(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        val activeColor = MaterialTheme.colorScheme.inverseOnSurface
        SIM_SPEED_OPTIONS.forEach { multiplier ->
            val selected = currentSpeed == multiplier
            Surface(
                onClick = { onSelectSpeed(multiplier) },
                shape = MaterialTheme.shapes.small,
                color = if (selected) activeColor else activeColor.copy(alpha = UNSELECTED_CHIP_ALPHA),
                contentColor = MaterialTheme.colorScheme.inverseSurface.copy(
                    alpha = if (selected) 1f else UNSELECTED_LABEL_ALPHA,
                ),
            ) {
                Text(
                    text = stringResource(labelFor(multiplier)),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private fun labelFor(multiplier: Float): StringResource = when (multiplier) {
    SLOW_MULTIPLIER -> LFRes.String.game_speed_half
    FAST_MULTIPLIER -> LFRes.String.game_speed_fast
    else -> LFRes.String.game_speed_normal
}

private const val SLOW_MULTIPLIER = 0.5f
private const val FAST_MULTIPLIER = 4f

/** Selectable sim-rate multipliers, slowest → fastest. */
val SIM_SPEED_OPTIONS: List<Float> = listOf(SLOW_MULTIPLIER, 1f, FAST_MULTIPLIER)

private const val UNSELECTED_CHIP_ALPHA = 0.25f
private const val UNSELECTED_LABEL_ALPHA = 0.7f
