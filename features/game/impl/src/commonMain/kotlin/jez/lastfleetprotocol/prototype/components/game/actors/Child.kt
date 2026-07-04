package jez.lastfleetprotocol.prototype.components.game.actors

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.traits.Dynamic
import com.pandulapeter.kubriko.actor.traits.Visible
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.utils.getRelativePoint

/**
 * Used to allow actors to position themselves relative to a parent BoxBody.
 *
 * Ensure the Child is added to the ActorManager after the parent so its body
 * parameter updates are updated correctly.
 *
 * Ensure extending classes call super.onAdded() and super.update().
 */
abstract class Child(
    private val parent: Parent,
    private val offsetFromParentPivot: SceneOffset,
) : Visible, Dynamic {

    /**
     * Keep child actors simulated even when their parent ship drifts off-screen
     * (or the camera zooms in past them). Turrets fire from [update], so without
     * this the engine's off-viewport culling silently stops offscreen ships from
     * shooting. Matches [Ship], [HullCollider], and [Bullet], which all opt in.
     */
    override val isAlwaysActive: Boolean = true

    override fun onAdded(kubriko: Kubriko) {
        body.position = parent.body.getRelativePoint(offsetFromParentPivot)
        body.rotation = parent.body.rotation
        body.scale = parent.body.scale
    }

    override fun update(deltaTimeInMilliseconds: Int) {
        body.position = parent.body.getRelativePoint(offsetFromParentPivot)
        body.rotation = parent.body.rotation
        body.scale = parent.body.scale
    }
}