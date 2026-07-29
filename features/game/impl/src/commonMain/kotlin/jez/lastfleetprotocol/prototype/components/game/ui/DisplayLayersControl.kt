package jez.lastfleetprotocol.prototype.components.game.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import jez.lastfleetprotocol.prototype.ui.common.composables.LFIconButton
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import org.jetbrains.compose.resources.stringResource

/**
 * Bottom-right display-layers control for the radar plot (Radar View Phase 1 /
 * U4, R8). Phase 1 holds a single toggle — turret-range rings. "Extensible" is a
 * layout convention, not an abstraction: later layers add another [LFIconButton]
 * to the row, nothing more.
 *
 * Toggle state is plain MVI: the hosting screen passes the current value from
 * `GameState` and dispatches `GameIntent.ToggleRangeRingsClicked`; an inactive
 * layer reads as a dimmed icon.
 */
@Composable
fun DisplayLayersControl(
    rangeRingsVisible: Boolean,
    onToggleRangeRings: () -> Unit,
    turretArcsVisible: Boolean,
    onToggleTurretArcs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier,
    ) {
        val activeTint = MaterialTheme.colorScheme.inverseOnSurface
        LFIconButton(
            drawable = LFRes.Drawable.ic_range_rings,
            contentDescription = stringResource(LFRes.String.desc_toggle_range_rings),
            tint = if (rangeRingsVisible) {
                activeTint
            } else {
                activeTint.copy(alpha = INACTIVE_LAYER_ALPHA)
            },
        ) {
            onToggleRangeRings()
        }
        // Turret firing-arc debug layer (Turret-Arcs U1b) — a second toggle in the same row.
        LFIconButton(
            drawable = LFRes.Drawable.ic_turret_arcs,
            contentDescription = stringResource(LFRes.String.desc_toggle_turret_arcs),
            tint = if (turretArcsVisible) {
                activeTint
            } else {
                activeTint.copy(alpha = INACTIVE_LAYER_ALPHA)
            },
        ) {
            onToggleTurretArcs()
        }
    }
}

/** Icon alpha for a toggled-off display layer. */
private const val INACTIVE_LAYER_ALPHA = 0.35f
