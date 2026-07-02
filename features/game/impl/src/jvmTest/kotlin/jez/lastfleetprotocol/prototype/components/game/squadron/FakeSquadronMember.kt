package jez.lastfleetprotocol.prototype.components.game.squadron

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle

/**
 * Lightweight mutable [SquadronMember] for state-machine unit tests — avoids constructing
 * a heavy [jez.lastfleetprotocol.prototype.components.game.actors.Ship] (ShipSpec + hulls +
 * physics). Lifecycle and position are freely settable so tests can simulate movement and
 * death without a Kubriko harness.
 */
class FakeSquadronMember(
    override val id: String,
    x: Float = 0f,
    y: Float = 0f,
    override var lifecycle: ShipLifecycle = ShipLifecycle.Active,
) : SquadronMember {

    override var position: SceneOffset = sceneOffset(x, y)

    fun moveTo(x: Float, y: Float) {
        position = sceneOffset(x, y)
    }

    fun withdraw() {
        lifecycle = ShipLifecycle.Withdrawing
    }

    fun destroy() {
        lifecycle = ShipLifecycle.Destroyed(DestructionCause.HULL)
    }

    companion object {
        fun sceneOffset(x: Float, y: Float): SceneOffset = SceneOffset(Offset(x, y))
    }
}
