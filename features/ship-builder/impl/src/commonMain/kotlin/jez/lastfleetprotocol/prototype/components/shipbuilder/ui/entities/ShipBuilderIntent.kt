package jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities

import androidx.compose.ui.geometry.Offset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemAttributes
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemType

sealed interface ShipBuilderIntent {
    data object Noop : ShipBuilderIntent
    data class AddItem(val itemDefinition: ItemDefinition) : ShipBuilderIntent
    data class SelectSlot(val parentPlacedItemId: String, val slotId: String) : ShipBuilderIntent
    data class AssignModuleToSlot(
        val parentPlacedItemId: String,
        val slotId: String,
        val itemDefinition: ItemDefinition,
    ) : ShipBuilderIntent
    data class AssignWeaponToSlot(
        val parentPlacedItemId: String,
        val slotId: String,
        val itemDefinition: ItemDefinition,
        val turretConfigId: String = itemDefinition.id,
    ) : ShipBuilderIntent
    data class ClearSlot(val parentPlacedItemId: String, val slotId: String) : ShipBuilderIntent

    // Canvas input — raw pointer events from DesignCanvas
    data class CanvasTap(val worldPosition: Offset) : ShipBuilderIntent
    data class CanvasDragStart(val worldPosition: Offset) : ShipBuilderIntent
    data class CanvasDragMove(val worldPosition: Offset, val worldDelta: Offset) : ShipBuilderIntent
    data class CanvasDragEnd(val worldPosition: Offset) : ShipBuilderIntent

    // Transforms (from toolbar buttons)
    data class MirrorItemX(val id: String) : ShipBuilderIntent
    data class MirrorItemY(val id: String) : ShipBuilderIntent
    data class RotateCW(val id: String) : ShipBuilderIntent
    data class RotateCCW(val id: String) : ShipBuilderIntent

    // Stats panel
    data class RenameDesign(val name: String) : ShipBuilderIntent
    data object LoadDesignClicked : ShipBuilderIntent
    data class ConfirmLoad(val name: String) : ShipBuilderIntent
    data object DismissLoadDialog : ShipBuilderIntent
    data object DismissLoadError : ShipBuilderIntent

    // Vertex manipulation (creation mode)
    data class PlaceVertex(val worldPosition: Offset) : ShipBuilderIntent
    data class SelectVertex(val index: Int) : ShipBuilderIntent
    data class MoveVertex(val index: Int, val worldPosition: Offset) : ShipBuilderIntent
    data class CycleCreationSlot(val direction: Int = 1) : ShipBuilderIntent
    data object DeleteSelectedCreationSlot : ShipBuilderIntent
    data class CycleCreationVertex(val direction: Int = 1) : ShipBuilderIntent
    data object DeleteSelectedCreationVertex : ShipBuilderIntent
    data class CycleShipSlot(val direction: Int = 1) : ShipBuilderIntent

    // Creation mode
    data class EnterCreationMode(val itemType: ItemType) : ShipBuilderIntent
    data object ExitCreationMode : ShipBuilderIntent
    data object FinishCreation : ShipBuilderIntent
    data class UpdateCreationName(val name: String) : ShipBuilderIntent
    data class UpdateCreationAttributes(val attributes: ItemAttributes) : ShipBuilderIntent

    // Library item management
    data class DuplicateLibraryItem(val item: ItemDefinition) : ShipBuilderIntent
    data class EditLibraryItem(val item: ItemDefinition) : ShipBuilderIntent
    data class DeleteLibraryItem(val item: ItemDefinition) : ShipBuilderIntent

    // Slice B Unit 5 — mandatory Keel-picker first step
    /** User chose a Keel from the picker. Commits it as [ShipBuilderState.placedKeel] at origin. */
    data class PickKeel(val itemDefinition: ItemDefinition) : ShipBuilderIntent

    /** User abandoned the Keel picker. Pops back to the landing screen; nothing persists. */
    data object CancelKeelPick : ShipBuilderIntent

    // Asset export (Item A)
    /** Promote a custom library [item] to the repo's `default_parts/` directory. */
    data class ExportLibraryItem(val item: ItemDefinition) : ShipBuilderIntent

    /** Promote the current ship design to the repo's `default_ships/` directory. */
    data object ExportCurrentDesign : ShipBuilderIntent
}
