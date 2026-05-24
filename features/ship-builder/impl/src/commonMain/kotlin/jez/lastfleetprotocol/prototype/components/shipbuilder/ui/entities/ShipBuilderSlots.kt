package jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities

import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemAttributes
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedItem
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotAssignment
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotDefinition

data class ResolvedShipSlot(
    val parent: PlacedItem,
    val slot: SlotDefinition,
    val assignment: SlotAssignment?,
) {
    val parentPlacedItemId: String get() = parent.id
    val isOccupied: Boolean get() = assignment != null
}

fun ShipBuilderState.resolvedSlots(): List<ResolvedShipSlot> {
    val slots = mutableListOf<ResolvedShipSlot>()
    placedKeel?.let { keel ->
        val attrs = resolveItemDefinition(keel.itemDefinitionId)?.attributes as? ItemAttributes.KeelAttributes
        attrs?.slots?.forEach { slot ->
            slots += ResolvedShipSlot(
                parent = keel,
                slot = slot,
                assignment = slotAssignmentFor(keel.id, slot.id),
            )
        }
    }
    for (hull in placedHulls) {
        val attrs = resolveItemDefinition(hull.itemDefinitionId)?.attributes as? ItemAttributes.HullAttributes
        attrs?.slots?.forEach { slot ->
            slots += ResolvedShipSlot(
                parent = hull,
                slot = slot,
                assignment = slotAssignmentFor(hull.id, slot.id),
            )
        }
    }
    return slots
}

fun ShipBuilderState.findResolvedSlot(parentPlacedItemId: String, slotId: String): ResolvedShipSlot? =
    resolvedSlots().firstOrNull {
        it.parentPlacedItemId == parentPlacedItemId && it.slot.id == slotId
    }

fun ShipBuilderState.slotAssignmentFor(parentPlacedItemId: String, slotId: String): SlotAssignment? =
    slotAssignments.firstOrNull {
        it.parentPlacedItemId == parentPlacedItemId && it.slotId == slotId
    }
