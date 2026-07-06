package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import com.pandulapeter.kubriko.types.SceneOffset
import kotlinx.serialization.Serializable

@Serializable
enum class SlotCategory {
    POWER,
    PROPULSION,
    COMMAND,
    WEAPON,
}

@Serializable
data class WeaponMountDefinition(
    @Serializable(with = SceneOffsetSerializer::class) val mountPoint: SceneOffset,
    val defaultFacing: Float = 0f,
    val minArc: Float? = null,
    val maxArc: Float? = null,
    /**
     * Spinal-Weapons C4/U3: the authored mount-behaviour discriminator. `"turret"` (default) is a
     * free/arc-limited traversing mount under normal fire control; `"spinal"` is a hull-aimed fixed
     * mount that drives the ship's combat manoeuvring (spinal-aim in U3, attack runs in U4).
     * Behaviour is authored data, never class-sniffed or arc-width-inferred (C4). Kept a plain
     * string (default-compatible with all existing JSON) and extensible later to
     * missiles/torpedoes; the runtime maps it to [MountType].
     */
    val mountType: String = MountType.TURRET,
)

/** Canonical [WeaponMountDefinition.mountType] values. Plain constants so authored JSON stays terse. */
object MountType {
    const val TURRET = "turret"
    const val SPINAL = "spinal"
}

@Serializable
data class SlotDefinition(
    val id: String,
    val name: String,
    val category: SlotCategory,
    val vertices: List<@Serializable(with = SceneOffsetSerializer::class) SceneOffset>,
    val weaponMount: WeaponMountDefinition? = null,
)

@Serializable
enum class MountedSlotKind {
    MODULE,
    WEAPON,
}

@Serializable
data class SlotAssignment(
    val id: String,
    val parentPlacedItemId: String,
    val slotId: String,
    val mountedItemDefinitionId: String,
    val mountedKind: MountedSlotKind,
    val systemType: String? = null,
    val turretConfigId: String? = null,
)
