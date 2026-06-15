package jez.lastfleetprotocol.prototype.components.game.managers

import com.pandulapeter.kubriko.Kubriko
import com.pandulapeter.kubriko.audioPlayback.MusicManager
import com.pandulapeter.kubriko.audioPlayback.SoundManager
import com.pandulapeter.kubriko.manager.Manager
import com.pandulapeter.kubriko.manager.StateManager
import jez.lastfleetprotocol.prototype.components.game.audio.BattleSoundAction
import jez.lastfleetprotocol.prototype.components.game.audio.BattleSoundEvent
import jez.lastfleetprotocol.prototype.components.game.audio.BattleSoundInventory
import jez.lastfleetprotocol.prototype.components.game.audio.MusicTrack
import jez.lastfleetprotocol.prototype.components.game.audio.SoundEffect
import jez.lastfleetprotocol.prototype.components.game.audio.battleSoundAction
import jez.lastfleetprotocol.prototype.components.preferences.UserPreferences
import jez.lastfleetprotocol.prototype.di.Singleton
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import lastfleetprotocol.components.design.generated.resources.Res
import me.tatarka.inject.annotations.Inject

private data class AudioState(
    val isFocused: Boolean,
    val isMusicEnabled: Boolean,
    val shouldStopMusic: Boolean,
    val activeMusicTrack: MusicTrack?,
)

@Singleton
@Inject
class AudioManager(
    private val stateManager: StateManager,
    private val userPreferences: UserPreferences,
    private val musicManager: MusicManager,
    private val soundManager: SoundManager,
) : Manager() {
    private val soundsToPlay = mutableSetOf<SoundEffect>()
    private val shouldStopMusic = MutableStateFlow(false)
    private val activeMusicTrack = MutableStateFlow<MusicTrack?>(null)

    @OptIn(FlowPreview::class)
    override fun onInitialize(kubriko: Kubriko) {
        combine(
            stateManager.isFocused.debounce(100),
            userPreferences.isMusicEnabled,
            shouldStopMusic,
            activeMusicTrack,
        ) { isFocused, isMusicEnabled, shouldStopMusic, track ->
            AudioState(isFocused, isMusicEnabled, shouldStopMusic, track)
        }.distinctUntilChanged()
            .onEach { state ->
                if (state.activeMusicTrack == null) return@onEach

                if (state.isMusicEnabled && state.isFocused && !state.shouldStopMusic) {
                    musicManager.play(
                        uri = Res.getUri(state.activeMusicTrack.uri),
                        shouldLoop = true,
                    )
                } else {
                    musicManager.pause(Res.getUri(state.activeMusicTrack.uri))
                }
            }.launchIn(scope)
        stateManager.isFocused
            .filter { it }
            .onEach { shouldStopMusic.update { false } }
            .launchIn(scope)
    }

    override fun onUpdate(deltaTimeInMilliseconds: Int) {
        soundsToPlay.forEach { soundManager.play(Res.getUri(it.uri)) }
        soundsToPlay.clear()
    }

    fun stopMusic() = shouldStopMusic.update { true }

    fun setMusicTrack(track: MusicTrack) {
        // Stop the outgoing track directly. Toggling shouldStopMusic true→false here
        // doesn't work: the conflated StateFlow rarely surfaces the transient `true`,
        // and by the time the combine collector ran, activeMusicTrack would already
        // point at the NEW track — so the old one was never paused and would layer
        // under the new one.
        val previous = activeMusicTrack.value
        if (previous != null && previous != track) {
            musicManager.stop(Res.getUri(previous.uri))
        }
        activeMusicTrack.update { track }
    }

    fun playSoundEffect(effect: SoundEffect) {
        if (userPreferences.areSoundEffectsEnabled.value) {
            soundsToPlay.add(effect)
        }
    }

    /**
     * Route a battle sound event (Radar View Phase 1 / U7, R18) through the same
     * prefs-gated, buffered SFX path. Assigned assets are queued in [soundsToPlay]
     * (a Set — a burst of the same event in one frame collapses to one play);
     * unassigned events are silent and recorded in [BattleSoundInventory] so gaps
     * are inventoriable. SFX-disabled stays silent and records nothing.
     */
    fun playBattleSound(event: BattleSoundEvent) {
        when (val action = battleSoundAction(event.asset, userPreferences.areSoundEffectsEnabled.value)) {
            is BattleSoundAction.Play -> soundsToPlay.add(action.asset)
            BattleSoundAction.NoOpUnassigned -> BattleSoundInventory.record(event)
            BattleSoundAction.Muted -> Unit
        }
    }

    companion object {
        fun getMusicUrisToPreload() = MusicTrack.entries.map { Res.getUri(it.uri) }

        fun getSoundUrisToPreload() = SoundEffect.entries.map { Res.getUri(it.uri) }
    }
}