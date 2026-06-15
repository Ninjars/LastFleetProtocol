package jez.lastfleetprotocol.prototype.components.game.audio

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit 7 (R18) coverage for the sound-event framework's pure surface: the
 * impact→sound-event mapping, the prefs-gate / asset-presence routing decision,
 * and the gap inventory. The `AudioManager.playBattleSound` wrapper and the
 * scene-scoped `BattleSoundPlayer` subscription are thin and Kubriko-bound;
 * `playBattleSound` is just `battleSoundAction` + `soundsToPlay`/inventory, both
 * verified here.
 */
class BattleSoundEventsTest {

    @BeforeTest
    fun resetInventory() = BattleSoundInventory.reset()

    @AfterTest
    fun tearDownInventory() = BattleSoundInventory.reset()

    private val pos = SceneOffset.Zero

    // --- soundEventFor: impact → named sound event ---

    @Test
    fun ricochetImpact_mapsToRicochetSound() {
        assertEquals(
            BattleSoundEvent.Ricochet,
            soundEventFor(ImpactEvent.Ricochet(pos, shooterTeamId = "player", struckTeamId = "enemy")),
        )
    }

    @Test
    fun deflectImpact_mapsToDeflectSound() {
        assertEquals(
            BattleSoundEvent.Deflect,
            soundEventFor(ImpactEvent.Deflect(pos, shooterTeamId = "player", struckTeamId = "enemy")),
        )
    }

    @Test
    fun penetrateImpact_mapsToPenetrationSound() {
        assertEquals(
            BattleSoundEvent.Penetration,
            soundEventFor(ImpactEvent.Penetrate(pos, shooterTeamId = "player", struckTeamId = "enemy", damage = 12f)),
        )
    }

    @Test
    fun shipLostImpact_mapsToShipLossSound() {
        assertEquals(
            BattleSoundEvent.ShipLoss,
            soundEventFor(
                ImpactEvent.ShipLost(pos, teamId = "enemy", shipClass = "cruiser", cause = DestructionCause.HULL),
            ),
        )
    }

    // --- battleSoundAction: prefs gate + asset presence ---

    @Test
    fun assignedAsset_sfxEnabled_requestsPlayback() {
        // Use an existing real asset to stand in for a future battle WAV.
        val action = battleSoundAction(asset = SoundEffect.ButtonToggle, sfxEnabled = true)
        assertEquals(BattleSoundAction.Play(SoundEffect.ButtonToggle), action)
    }

    @Test
    fun unassignedAsset_sfxEnabled_isNoOpUnassigned() {
        assertEquals(BattleSoundAction.NoOpUnassigned, battleSoundAction(asset = null, sfxEnabled = true))
    }

    @Test
    fun sfxDisabled_isMuted_evenWithAnAssignedAsset() {
        assertEquals(BattleSoundAction.Muted, battleSoundAction(asset = SoundEffect.ButtonToggle, sfxEnabled = false))
        assertEquals(BattleSoundAction.Muted, battleSoundAction(asset = null, sfxEnabled = false))
    }

    @Test
    fun phase1BattleEvents_haveNoAssetYet() {
        // Documents the "no WAVs yet" state — assigning one is a data-only change.
        assertTrue(
            BattleSoundEvent.entries.all { it.asset == null },
            "Phase 1 ships no battle WAVs; every event should be unassigned",
        )
    }

    // --- BattleSoundInventory: gap recording, burst dedup, reset ---

    @Test
    fun recordingUnassignedEvent_appearsInInventory() {
        BattleSoundInventory.record(BattleSoundEvent.Penetration)
        assertEquals(setOf(BattleSoundEvent.Penetration), BattleSoundInventory.unassigned)
    }

    @Test
    fun burstOfIdenticalEvents_collapsesToOneInventoryEntry() {
        repeat(50) { BattleSoundInventory.record(BattleSoundEvent.ShipLoss) }
        assertEquals(setOf(BattleSoundEvent.ShipLoss), BattleSoundInventory.unassigned)
    }

    @Test
    fun reset_clearsTheInventory() {
        BattleSoundInventory.record(BattleSoundEvent.Ricochet)
        BattleSoundInventory.record(BattleSoundEvent.Deflect)
        assertEquals(2, BattleSoundInventory.unassigned.size)

        BattleSoundInventory.reset()
        assertTrue(BattleSoundInventory.unassigned.isEmpty())
    }
}
