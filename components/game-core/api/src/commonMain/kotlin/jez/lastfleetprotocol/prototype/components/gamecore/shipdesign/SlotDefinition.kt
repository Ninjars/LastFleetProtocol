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
)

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
