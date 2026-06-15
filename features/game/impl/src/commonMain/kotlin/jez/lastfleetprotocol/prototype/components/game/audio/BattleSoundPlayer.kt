package jez.lastfleetprotocol.prototype.components.game.audio

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.actor.Actor
import com.pandulapeter.kubriko.helpers.extensions.get
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.managers.AudioManager

/**
 * Scene-scoped bridge from [BattleEvents] to [AudioManager] (Radar View Phase 1 /
 * U7, R18). Mirrors the `RadarOverlay` subscription lifecycle: it grabs the
 * [AudioManager] and subscribes in [onAdded], unsubscribes in [onRemoved], so it
 * lives and dies with the scene and never accumulates subscriptions across the
 * result → restart cycle (`GameStateManager.clearScene` → `BattleEvents.reset` is
 * the backstop). Keeps sound routing out of combat code — `Bullet` /
 * `GameStateManager` just emit events; this actor turns them into sound requests.
 */
class BattleSoundPlayer : Actor {

    private lateinit var audioManager: AudioManager

    private val onEvent: (ImpactEvent) -> Unit = { event ->
        audioManager.playBattleSound(soundEventFor(event))
    }

    override fun onAdded(kubriko: Kubriko) {
        audioManager = kubriko.get()
        // Fresh gap inventory per scene, so "what fired silently this battle" is
        // a per-match readout.
        BattleSoundInventory.reset()
        BattleEvents.subscribe(onEvent)
    }

    override fun onRemoved() {
        BattleEvents.unsubscribe(onEvent)
    }
}
