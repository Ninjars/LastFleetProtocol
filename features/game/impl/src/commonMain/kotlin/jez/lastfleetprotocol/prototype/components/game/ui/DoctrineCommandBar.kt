package jez.lastfleetprotocol.prototype.components.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import jez.lastfleetprotocol.prototype.components.game.managers.DoctrineCommandUiState
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import org.jetbrains.compose.resources.stringResource

/**
 * The player's **doctrine command bar** (Unit B4.1) — the fleet-level plan-relative verb layered on top
 * of the per-squadron [SquadronCommandBar]. Rendered **only while the player runs a concentrating plan**
 * (`hasPlan`); otherwise it self-hides. Carries one verb — **Concentrate** — that toggles the plan's
 * execution between faithful and the mass-concentration intervention the B3 re-gate validated (send the
 * hammer onto the weakest enemy wing). The button disables-with-reason during the R21 cooldown, showing
 * the remaining seconds, so the throttle is legible rather than a dead button.
 *
 * **MVI:** reads [DoctrineCommandUiState], dispatches [GameIntent.ToggleDoctrineConcentration] — no logic.
 * **Pointer-input contract:** wrap-content, no full-size `pointerInput`, so viewport pan/zoom is unaffected.
 */
@Composable
fun DoctrineCommandBar(
    doctrineState: DoctrineCommandUiState,
    onIntent: (GameIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!doctrineState.hasPlan) return // player runs no plan → no doctrine bar.

    val actionLabel = stringResource(
        if (doctrineState.isConcentrating) LFRes.String.command_doctrine_faithful
        else LFRes.String.command_doctrine_concentrate,
    )
    val cooldownSeconds = (doctrineState.cooldownRemainingMs + 999) / 1000
    val buttonLabel = if (cooldownSeconds > 0) {
        stringResource(LFRes.String.command_doctrine_cooldown_format, actionLabel, cooldownSeconds)
    } else {
        actionLabel
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(LFRes.String.command_doctrine_label),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val onClick = { onIntent(GameIntent.ToggleDoctrineConcentration) }
        // Bright (filled) while intervening, tonal otherwise; disabled during the R21 cooldown.
        if (doctrineState.isConcentrating) {
            Button(onClick = onClick, enabled = doctrineState.canToggle) { Text(buttonLabel) }
        } else {
            FilledTonalButton(onClick = onClick, enabled = doctrineState.canToggle) { Text(buttonLabel) }
        }
    }
}
