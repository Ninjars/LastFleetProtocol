package jez.lastfleetprotocol.prototype.components.game.navigation

import com.pandulapeter.kubriko.actor.body.BoxBody
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.physics.ShipPhysics
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Spinal-Weapons U2 (R2): the optional independent `desiredHeading` channel through
 * [ShipNavigator.navigate]. When supplied it becomes the sole rotation target while thrust keeps
 * solving the position plan; when null, navigation is unchanged.
 *
 * [ShipNavigator] touches no Kubriko managers, so it drives directly off a [BoxBody] + [ShipPhysics]
 * (same approach as the BasicAI tests). The behaviour-neutrality of the null path across a full
 * battle is proven by the U7 `eventDigest` sweeps; here we assert the rotation contract directly.
 */
class ShipNavigatorDesiredHeadingTests {

    private val config = MovementConfig(
        forwardThrust = 1000f,
        lateralThrust = 1000f,
        reverseThrust = 500f,
        angularThrust = 100f,
    )

    /** Signed angular distance (radians) between two headings, in [0, π]. */
    private fun angleBetween(a: AngleRadians, b: AngleRadians): Float {
        val diff = abs(a.normalized - b.normalized)
        return min(diff, 2f * PI.toFloat() - diff)
    }

    private fun drive(
        initialRotation: AngleRadians,
        destination: SceneOffset,
        desiredHeading: AngleRadians?,
        ticks: Int = 200,
    ): BoxBody {
        val body = BoxBody(initialPosition = SceneOffset.Zero, initialRotation = initialRotation)
        val physics = ShipPhysics(mass = 100f)
        val navigator = ShipNavigator()
        repeat(ticks) {
            navigator.navigate(
                movementConfig = config,
                physics = physics,
                body = body,
                combatTarget = null,
                destination = destination,
                deltaMs = 16,
                desiredHeading = desiredHeading,
            )
        }
        return body
    }

    @Test
    fun desiredHeading_heldWhileTranslatingToLateralDestination() {
        // Destination is straight "up" (+y); the ship is told to keep facing forward (+x, = 0).
        val destination = SceneOffset(0f.sceneUnit, 3000f.sceneUnit)
        val held = drive(
            initialRotation = 0f.rad,
            destination = destination,
            desiredHeading = 0f.rad,
        )
        assertTrue(
            angleBetween(held.rotation, 0f.rad) < 0.01f,
            "held heading should stay ~0 but was ${held.rotation.normalized}",
        )
    }

    @Test
    fun nullDesiredHeading_turnsTowardDestinationAsBefore() {
        // Same geometry, no override → the navigator rotates the hull toward the destination
        // direction (pre-existing behaviour), i.e. clearly away from the initial 0 facing.
        val destination = SceneOffset(0f.sceneUnit, 3000f.sceneUnit)
        val free = drive(
            initialRotation = 0f.rad,
            destination = destination,
            desiredHeading = null,
        )
        assertTrue(
            angleBetween(free.rotation, 0f.rad) > 0.5f,
            "free heading should have turned toward the destination but stayed at ${free.rotation.normalized}",
        )
    }

    @Test
    fun desiredHeading_convergesFromAnOffAngle() {
        // Starting nose-forward, asked to hold a 1.0-rad heading while a destination exists.
        val target = 1.0f.rad
        val body = drive(
            initialRotation = 0f.rad,
            destination = SceneOffset(2000f.sceneUnit, 0f.sceneUnit),
            desiredHeading = target,
        )
        assertTrue(
            angleBetween(body.rotation, target) < 0.02f,
            "heading should converge onto 1.0 rad but was ${body.rotation.normalized}",
        )
    }
}
