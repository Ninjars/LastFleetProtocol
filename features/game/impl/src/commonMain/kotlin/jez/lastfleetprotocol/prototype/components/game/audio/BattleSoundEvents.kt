package jez.lastfleetprotocol.prototype.components.game.audio

import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.systems.DamageState

/**
 * Named battle sound events (Radar View Phase 1 / U7, R18).
 *
 * Each event maps to an optional [SoundEffect] asset. Phase 1 ships no battle
 * WAVs, so every [asset] is null today: a fired event is a silent no-op recorded
 * in [BattleSoundInventory], which makes the gaps inventoriable. Adding sound for
 * an event is then a data-only change — give it a [SoundEffect] (a WAV under the
 * design module's `files/sounds/`) and it routes through the existing buffered,
 * prefs-gated playback automatically; assigned assets are `SoundEffect` entries
 * already covered by `AudioManager.getSoundUrisToPreload`, so "preload assigned
 * assets only" falls out for free.
 */
enum class BattleSoundEvent(val asset: SoundEffect?) {
    /**
     * A turret salvo was fired. No emission source in Phase 1 (firing is not an
     * [ImpactEvent]); listed so the intended palette is inventoried and a future
     * fire hook has a name to target.
     */
    SalvoFired(asset = null),

    /** Round glanced off armour ([ImpactEvent.Ricochet]). */
    Ricochet(asset = null),

    /** Round struck but failed to penetrate ([ImpactEvent.Deflect]). */
    Deflect(asset = null),

    /** Round penetrated armour ([ImpactEvent.Penetrate]). */
    Penetration(asset = null),

    /** A ship was lost ([ImpactEvent.ShipLost]). */
    ShipLoss(asset = null),

    /** A module was knocked offline ([ImpactEvent.SystemStateChanged] → disabled). Phase 3 / U2. */
    SystemDisabled(asset = null),

    /** A module was destroyed ([ImpactEvent.SystemStateChanged] → destroyed). Phase 3 / U2. */
    SystemDestroyed(asset = null),

    /** A volatile module cooked off ([ImpactEvent.VolatileDetonation]) — a loud internal blast. Phase 3 / U9. */
    VolatileDetonation(asset = null),
}

/** Map a battle [ImpactEvent] to the [BattleSoundEvent] it should request. */
fun soundEventFor(event: ImpactEvent): BattleSoundEvent = when (event) {
    is ImpactEvent.Ricochet -> BattleSoundEvent.Ricochet
    is ImpactEvent.Deflect -> BattleSoundEvent.Deflect
    is ImpactEvent.Penetrate -> BattleSoundEvent.Penetration
    is ImpactEvent.ShipLost -> BattleSoundEvent.ShipLoss
    is ImpactEvent.VolatileDetonation -> BattleSoundEvent.VolatileDetonation
    is ImpactEvent.SystemStateChanged -> when (event.state) {
        DamageState.DESTROYED -> BattleSoundEvent.SystemDestroyed
        // Any non-terminal narration moment (Phase A emits disabled) uses the disabled cue.
        else -> BattleSoundEvent.SystemDisabled
    }
}

/**
 * What playback should do for a battle sound event — the pure decision pulled out
 * of `AudioManager` so the prefs gate / asset-presence routing is unit-testable
 * without a live SoundManager.
 */
sealed interface BattleSoundAction {
    /** Play [asset] through the existing buffered SFX path. */
    data class Play(val asset: SoundEffect) : BattleSoundAction

    /** No asset assigned — silent, but record the gap in [BattleSoundInventory]. */
    data object NoOpUnassigned : BattleSoundAction

    /** SFX disabled in preferences — silent, and not recorded (don't pollute the gap list). */
    data object Muted : BattleSoundAction
}

/**
 * Decide what to do for an event whose asset is [asset], given [sfxEnabled].
 * SFX-disabled short-circuits *before* the unassigned check so a muted session
 * stays quiet and doesn't accumulate inventory noise (R18 error path).
 */
fun battleSoundAction(asset: SoundEffect?, sfxEnabled: Boolean): BattleSoundAction = when {
    !sfxEnabled -> BattleSoundAction.Muted
    asset == null -> BattleSoundAction.NoOpUnassigned
    else -> BattleSoundAction.Play(asset)
}

/**
 * Dev-readable record of battle sound events that fired with no asset assigned
 * (R18). A [Set] so a burst of the same event collapses to one entry (no
 * per-frame spam); first occurrence logs. Reset per scene by [BattleSoundPlayer].
 */
object BattleSoundInventory {

    private val firedWithoutAsset = mutableSetOf<BattleSoundEvent>()

    /** Snapshot of every fired-but-unassigned event since the last [reset]. */
    val unassigned: Set<BattleSoundEvent> get() = firedWithoutAsset.toSet()

    fun record(event: BattleSoundEvent) {
        if (firedWithoutAsset.add(event)) {
            println("[audio] battle sound '$event' fired with no asset assigned (silent)")
        }
    }

    fun reset() = firedWithoutAsset.clear()
}
