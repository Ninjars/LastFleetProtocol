package jez.lastfleetprotocol.prototype.components.shipbuilder.ui

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemAttributes
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotDefinition
import jez.lastfleetprotocol.prototype.components.shipbuilder.canvas.GRID_CELL_SIZE
import jez.lastfleetprotocol.prototype.components.shipbuilder.canvas.snapToGridCentre
import jez.lastfleetprotocol.prototype.components.shipbuilder.canvas.snapToGridCorner
import jez.lastfleetprotocol.prototype.components.shipbuilder.geometry.isConvex
import jez.lastfleetprotocol.prototype.components.shipbuilder.geometry.pointInPolygon
import jez.lastfleetprotocol.prototype.components.shipbuilder.geometry.pointInPlacedItem
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.EditorMode
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.SelectedSlot
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderIntent
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderState
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.resolvedSlots
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val HIT_RADIUS_MODULE = 8f
private const val HIT_RADIUS_TURRET = 6f
private const val ROTATE_HANDLE_DISTANCE = 30f
private const val ROTATE_HANDLE_HIT_RADIUS = 12f
private const val GRID_CELL_SIZE = 10f
private const val VERTEX_HIT_RADIUS = 8f
private const val MAX_VERTICES = 12

/**
 * Result of processing a canvas input intent.
 * @param state The updated state (or the same state if no change).
 * @param consumed True if the intent was consumed by an item interaction
 *   (move, rotate, vertex drag). False means the canvas should pan instead.
 * @param shouldSave True if the change warrants an auto-save.
 */
data class InputResult(
    val state: ShipBuilderState,
    val consumed: Boolean = true,
    val shouldSave: Boolean = false,
)

/**
 * Handles canvas pointer input intents and hit-testing logic.
 * Separated from the VM to keep interaction state (drag mode) and
 * spatial query logic isolated from the broader VM concerns.
 *
 * Tracks drag mode internally — this is transient gesture state,
 * not part of the design model.
 */
class ShipBuilderInputReducer {

    private enum class DragMode { NONE, MOVE_ITEM, ROTATE_ITEM, MOVE_VERTEX, MOVE_SLOT_VERTEX, PAN }

    private var dragMode: DragMode = DragMode.NONE
    private var draggingVertexIndex: Int = -1
    private var draggingSlotId: String? = null

    /**
     * Process a canvas input intent against the current state.
     * Returns the new state and whether the event was consumed (vs pan).
     */
    fun reduce(state: ShipBuilderState, intent: ShipBuilderIntent): InputResult {
        return when (intent) {
            is ShipBuilderIntent.CanvasTap -> handleTap(state, intent.worldPosition)
            is ShipBuilderIntent.CanvasDragStart -> handleDragStart(state, intent.worldPosition)
            is ShipBuilderIntent.CanvasDragMove -> handleDragMove(state, intent)
            is ShipBuilderIntent.CanvasDragEnd -> handleDragEnd(state, intent.worldPosition)
            is ShipBuilderIntent.PlaceVertex -> handlePlaceVertex(state, intent.worldPosition)
            is ShipBuilderIntent.SelectVertex -> handleSelectVertex(state, intent.index)
            is ShipBuilderIntent.MoveVertex -> handleMoveVertex(
                state,
                intent.index,
                intent.worldPosition
            )
            is ShipBuilderIntent.CycleCreationSlot -> handleCycleCreationSlot(state, intent.direction)
            ShipBuilderIntent.DeleteSelectedCreationSlot -> handleDeleteSelectedCreationSlot(state)
            is ShipBuilderIntent.CycleCreationVertex -> handleCycleCreationVertex(state, intent.direction)
            ShipBuilderIntent.DeleteSelectedCreationVertex -> handleDeleteSelectedCreationVertex(state)
            is ShipBuilderIntent.CycleShipSlot -> handleCycleShipSlot(state, intent.direction)

            else -> InputResult(state) // Not a canvas input intent
        }
    }

    /** Returns true if this intent type is handled by the reducer. */
    fun handles(intent: ShipBuilderIntent): Boolean = when (intent) {
        is ShipBuilderIntent.CanvasTap,
        is ShipBuilderIntent.CanvasDragStart,
        is ShipBuilderIntent.CanvasDragMove,
        is ShipBuilderIntent.CanvasDragEnd,
        is ShipBuilderIntent.PlaceVertex,
        is ShipBuilderIntent.SelectVertex,
        is ShipBuilderIntent.MoveVertex,
        is ShipBuilderIntent.CycleCreationSlot,
        ShipBuilderIntent.DeleteSelectedCreationSlot,
        is ShipBuilderIntent.CycleCreationVertex,
        ShipBuilderIntent.DeleteSelectedCreationVertex,
        is ShipBuilderIntent.CycleShipSlot -> true

        else -> false
    }

    // --- Tap ---

    private fun handleTap(state: ShipBuilderState, worldPos: Offset): InputResult {
        val mode = state.editorMode
        if (mode is EditorMode.CreatingItem) {
            val snapped = snapToGridCorner(worldPos, GRID_CELL_SIZE)
            val selectedSlot = mode.selectedSlot()
            if (selectedSlot != null) {
                val nearSlotVertex = findNearVertex(
                    snapped,
                    selectedSlot.vertices.map { Offset(it.x.raw, it.y.raw) },
                    VERTEX_HIT_RADIUS,
                )
                if (nearSlotVertex != null) {
                    return InputResult(
                        state.copy(
                            editorMode = mode.copy(
                                selectedVertexIndex = null,
                                selectedSlotVertexIndex = nearSlotVertex,
                            )
                        )
                    )
                }
            }

            val hitSlot = hitTestCreationSlots(snapped, mode)
            if (hitSlot != null) {
                return InputResult(
                    state.copy(
                        editorMode = mode.copy(
                            selectedVertexIndex = null,
                            selectedSlotId = hitSlot.id,
                            selectedSlotVertexIndex = null,
                        )
                    )
                )
            }

            val nearIdx = findNearVertex(snapped, mode.vertices, VERTEX_HIT_RADIUS)
            return if (nearIdx != null) {
                handleSelectVertex(state, nearIdx)
            } else {
                handlePlaceVertex(state, snapped)
            }
        }
        // Editing mode: slots sit above exterior pieces for selection, but they do not drag.
        val hitSlot = hitTestSlots(worldPos, state)
        if (hitSlot != null) {
            return InputResult(
                state.copy(
                    selectedItemId = null,
                    selectedSlot = hitSlot,
                )
            )
        }

        val hitId = hitTestAllItems(worldPos, state)
        return InputResult(
            state.copy(
                selectedItemId = hitId,
                selectedSlot = null,
            )
        )
    }

    // --- Drag ---

    private fun handleDragStart(state: ShipBuilderState, worldPos: Offset): InputResult {
        val mode = state.editorMode
        if (mode is EditorMode.CreatingItem) {
            val selectedSlot = mode.selectedSlot()
            if (selectedSlot != null) {
                val nearSlotVertex = findNearVertex(
                    worldPos,
                    selectedSlot.vertices.map { Offset(it.x.raw, it.y.raw) },
                    VERTEX_HIT_RADIUS,
                )
                if (nearSlotVertex != null && nearSlotVertex == mode.selectedSlotVertexIndex) {
                    dragMode = DragMode.MOVE_SLOT_VERTEX
                    draggingSlotId = selectedSlot.id
                    draggingVertexIndex = nearSlotVertex
                    return InputResult(state, consumed = true)
                }
            }

            val nearIdx = findNearVertex(worldPos, mode.vertices, VERTEX_HIT_RADIUS)
            if (nearIdx != null && nearIdx == mode.selectedVertexIndex) {
                dragMode = DragMode.MOVE_VERTEX
                draggingVertexIndex = nearIdx
                return InputResult(state, consumed = true)
            }
            dragMode = DragMode.PAN
            return InputResult(state, consumed = false)
        }

        // Editing mode
        val selectedId = state.selectedItemId
        dragMode = if (selectedId != null) {
            val itemPos = getItemWorldPos(selectedId, state)
            if (itemPos != null && isOnRotateHandle(worldPos, itemPos, selectedId, state)) {
                DragMode.ROTATE_ITEM
            } else if (hitTestItem(worldPos, selectedId, state)) {
                DragMode.MOVE_ITEM
            } else {
                DragMode.PAN
            }
        } else {
            DragMode.PAN
        }
        val consumed = dragMode != DragMode.PAN && dragMode != DragMode.NONE
        return InputResult(state, consumed = consumed)
    }

    private fun handleDragMove(
        state: ShipBuilderState,
        intent: ShipBuilderIntent.CanvasDragMove
    ): InputResult {
        return when (dragMode) {
            DragMode.MOVE_VERTEX -> {
                val creating = state.editorMode as? EditorMode.CreatingItem
                    ?: return InputResult(state, consumed = false)
                if (draggingVertexIndex < 0 || draggingVertexIndex >= creating.vertices.size)
                    return InputResult(state, consumed = false)
                val newVertices = creating.vertices.toMutableList().apply {
                    set(draggingVertexIndex, intent.worldPosition)
                }
                InputResult(
                    state.copy(
                        editorMode = creating.copy(
                            vertices = newVertices,
                            isConvex = isConvex(newVertices),
                        )
                    ),
                    consumed = true,
                )
            }

            DragMode.MOVE_SLOT_VERTEX -> {
                val creating = state.editorMode as? EditorMode.CreatingItem
                    ?: return InputResult(state, consumed = false)
                val slotId = draggingSlotId ?: return InputResult(state, consumed = false)
                if (draggingVertexIndex < 0) return InputResult(state, consumed = false)
                InputResult(
                    state.copy(
                        editorMode = creating.updateSlotVertex(
                            slotId = slotId,
                            vertexIndex = draggingVertexIndex,
                            worldPosition = intent.worldPosition,
                        )
                    ),
                    consumed = true,
                )
            }

            DragMode.MOVE_ITEM -> {
                val selectedId = state.selectedItemId
                    ?: return InputResult(state, consumed = false)
                val currentPos = getItemWorldPos(selectedId, state)
                    ?: return InputResult(state, consumed = false)
                val newPos = currentPos + intent.worldDelta
                InputResult(moveItem(state, selectedId, newPos), consumed = true)
            }

            DragMode.ROTATE_ITEM -> {
                val selectedId = state.selectedItemId
                    ?: return InputResult(state, consumed = false)
                val itemPos = getItemWorldPos(selectedId, state)
                    ?: return InputResult(state, consumed = false)
                val angle = atan2(
                    intent.worldPosition.y - itemPos.y,
                    intent.worldPosition.x - itemPos.x,
                )
                InputResult(rotateItem(state, selectedId, angle), consumed = true)
            }

            DragMode.PAN, DragMode.NONE -> InputResult(state, consumed = false)
        }
    }

    private fun handleDragEnd(state: ShipBuilderState, worldPos: Offset): InputResult {
        val result = when (dragMode) {
            DragMode.MOVE_VERTEX -> {
                val creating = state.editorMode as? EditorMode.CreatingItem
                if (creating != null && draggingVertexIndex in creating.vertices.indices) {
                    val snapped = snapToGridCorner(worldPos, GRID_CELL_SIZE)
                    val newVertices = creating.vertices.toMutableList().apply {
                        set(draggingVertexIndex, snapped)
                    }
                    InputResult(
                        state.copy(
                            editorMode = creating.copy(
                                vertices = newVertices,
                                isConvex = isConvex(newVertices),
                            )
                        ),
                        consumed = true,
                    )
                } else {
                    InputResult(state)
                }
            }

            DragMode.MOVE_SLOT_VERTEX -> {
                val creating = state.editorMode as? EditorMode.CreatingItem
                val slotId = draggingSlotId
                if (creating != null && slotId != null) {
                    val snapped = snapToGridCorner(worldPos, GRID_CELL_SIZE)
                    InputResult(
                        state.copy(
                            editorMode = creating.updateSlotVertex(
                                slotId = slotId,
                                vertexIndex = draggingVertexIndex,
                                worldPosition = snapped,
                            )
                        ),
                        consumed = true,
                    )
                } else {
                    InputResult(state)
                }
            }

            DragMode.MOVE_ITEM -> {
                val selectedId = state.selectedItemId
                if (selectedId != null) {
                    val pos = getItemWorldPos(selectedId, state)
                    if (pos != null) {
                        val snapped = snapToGridCentre(pos, GRID_CELL_SIZE)
                        InputResult(moveItem(state, selectedId, snapped), shouldSave = true)
                    } else InputResult(state)
                } else InputResult(state)
            }

            DragMode.ROTATE_ITEM -> InputResult(state, shouldSave = true)

            DragMode.PAN, DragMode.NONE -> InputResult(state, consumed = false)
        }
        dragMode = DragMode.NONE
        draggingVertexIndex = -1
        draggingSlotId = null
        return result
    }

    // --- Vertex manipulation ---

    private fun handlePlaceVertex(state: ShipBuilderState, snappedPos: Offset): InputResult {
        val creating = state.editorMode as? EditorMode.CreatingItem
            ?: return InputResult(state)
        if (creating.vertices.size >= MAX_VERTICES) return InputResult(state)
        val insertIndex = if (creating.selectedVertexIndex != null) {
            creating.selectedVertexIndex + 1
        } else {
            creating.vertices.size
        }
        val newVertices = creating.vertices.toMutableList().apply {
            add(insertIndex, snappedPos)
        }
        return InputResult(
            state.copy(
                editorMode = creating.copy(
                    vertices = newVertices,
                    selectedVertexIndex = insertIndex,
                    selectedSlotId = null,
                    selectedSlotVertexIndex = null,
                    isConvex = isConvex(newVertices),
                )
            )
        )
    }

    private fun handleSelectVertex(state: ShipBuilderState, index: Int): InputResult {
        val creating = state.editorMode as? EditorMode.CreatingItem
            ?: return InputResult(state)
        if (index < 0 || index >= creating.vertices.size) return InputResult(state)
        return InputResult(
            state.copy(
                editorMode = creating.copy(
                    selectedVertexIndex = index,
                    selectedSlotId = null,
                    selectedSlotVertexIndex = null,
                )
            )
        )
    }

    private fun handleMoveVertex(
        state: ShipBuilderState,
        index: Int,
        worldPos: Offset
    ): InputResult {
        val creating = state.editorMode as? EditorMode.CreatingItem
            ?: return InputResult(state)
        if (index < 0 || index >= creating.vertices.size) return InputResult(state)
        val snapped = snapToGridCentre(worldPos, GRID_CELL_SIZE)
        val newVertices = creating.vertices.toMutableList().apply {
            set(index, snapped)
        }
        return InputResult(
            state.copy(
                editorMode = creating.copy(
                    vertices = newVertices,
                    isConvex = isConvex(newVertices),
                )
            )
        )
    }

    private fun handleCycleCreationSlot(
        state: ShipBuilderState,
        direction: Int,
    ): InputResult {
        val creating = state.editorMode as? EditorMode.CreatingItem
            ?: return InputResult(state, consumed = false)
        val slots = creating.slots()
        if (slots.isEmpty()) return InputResult(state, consumed = false)
        val currentIndex = creating.selectedSlotId
            ?.let { selectedId -> slots.indexOfFirst { it.id == selectedId } }
            ?.takeIf { it >= 0 }
            ?: if (direction >= 0) -1 else 0
        val nextIndex = (currentIndex + direction).floorMod(slots.size)
        return InputResult(
            state.copy(
                editorMode = creating.copy(
                    selectedVertexIndex = null,
                    selectedSlotId = slots[nextIndex].id,
                    selectedSlotVertexIndex = null,
                )
            )
        )
    }

    private fun handleDeleteSelectedCreationSlot(state: ShipBuilderState): InputResult {
        val creating = state.editorMode as? EditorMode.CreatingItem
            ?: return InputResult(state, consumed = false)
        val selectedSlotId = creating.selectedSlotId
            ?: return InputResult(state, consumed = false)
        val slots = creating.slots()
        val removedIndex = slots.indexOfFirst { it.id == selectedSlotId }
        if (removedIndex < 0) return InputResult(state, consumed = false)
        val updatedSlots = slots.filterNot { it.id == selectedSlotId }
        val nextSelectedSlotId = updatedSlots.getOrNull(removedIndex.coerceAtMost(updatedSlots.lastIndex))?.id
        return InputResult(
            state.copy(
                editorMode = creating.copy(
                    attributes = creating.attributes.withSlots(updatedSlots),
                    selectedVertexIndex = null,
                    selectedSlotId = nextSelectedSlotId,
                    selectedSlotVertexIndex = null,
                )
            )
        )
    }

    private fun handleCycleCreationVertex(
        state: ShipBuilderState,
        direction: Int,
    ): InputResult {
        val creating = state.editorMode as? EditorMode.CreatingItem
            ?: return InputResult(state, consumed = false)
        val selectedSlot = creating.selectedSlot()
        val selectedSlotVertexIndex = creating.selectedSlotVertexIndex
        if (selectedSlot != null && selectedSlotVertexIndex != null) {
            if (selectedSlot.vertices.isEmpty()) return InputResult(state, consumed = false)
            val nextIndex = (selectedSlotVertexIndex + direction).floorMod(selectedSlot.vertices.size)
            return InputResult(
                state.copy(
                    editorMode = creating.copy(
                        selectedVertexIndex = null,
                        selectedSlotVertexIndex = nextIndex,
                    )
                )
            )
        }

        val selectedVertexIndex = creating.selectedVertexIndex
            ?: return InputResult(state, consumed = false)
        if (creating.vertices.isEmpty()) return InputResult(state, consumed = false)
        val nextIndex = (selectedVertexIndex + direction).floorMod(creating.vertices.size)
        return InputResult(
            state.copy(
                editorMode = creating.copy(
                    selectedVertexIndex = nextIndex,
                    selectedSlotId = null,
                    selectedSlotVertexIndex = null,
                )
            )
        )
    }

    private fun handleDeleteSelectedCreationVertex(state: ShipBuilderState): InputResult {
        val creating = state.editorMode as? EditorMode.CreatingItem
            ?: return InputResult(state, consumed = false)
        val selectedSlot = creating.selectedSlot()
        val selectedSlotVertexIndex = creating.selectedSlotVertexIndex
        if (selectedSlot != null && selectedSlotVertexIndex != null) {
            if (selectedSlotVertexIndex !in selectedSlot.vertices.indices) {
                return InputResult(state, consumed = false)
            }
            val updatedVertices = selectedSlot.vertices.filterIndexed { index, _ ->
                index != selectedSlotVertexIndex
            }
            val nextIndex = updatedVertices
                .getOrNull(selectedSlotVertexIndex.coerceAtMost(updatedVertices.lastIndex))
                ?.let { selectedSlotVertexIndex.coerceAtMost(updatedVertices.lastIndex) }
            return InputResult(
                state.copy(
                    editorMode = creating.copy(
                        attributes = creating.attributes.withSlots(
                            creating.slots().map { slot ->
                                if (slot.id == selectedSlot.id) {
                                    slot.copy(vertices = updatedVertices)
                                } else {
                                    slot
                                }
                            }
                        ),
                        selectedVertexIndex = null,
                        selectedSlotId = selectedSlot.id,
                        selectedSlotVertexIndex = nextIndex,
                    )
                )
            )
        }

        val selectedVertexIndex = creating.selectedVertexIndex
            ?: return InputResult(state, consumed = false)
        if (selectedVertexIndex !in creating.vertices.indices) return InputResult(state, consumed = false)
        val updatedVertices = creating.vertices.filterIndexed { index, _ ->
            index != selectedVertexIndex
        }
        val nextIndex = updatedVertices
            .getOrNull(selectedVertexIndex.coerceAtMost(updatedVertices.lastIndex))
            ?.let { selectedVertexIndex.coerceAtMost(updatedVertices.lastIndex) }
        return InputResult(
            state.copy(
                editorMode = creating.copy(
                    vertices = updatedVertices,
                    selectedVertexIndex = nextIndex,
                    selectedSlotId = null,
                    selectedSlotVertexIndex = null,
                    isConvex = isConvex(updatedVertices),
                )
            )
        )
    }

    private fun handleCycleShipSlot(
        state: ShipBuilderState,
        direction: Int,
    ): InputResult {
        if (state.editorMode !is EditorMode.EditingShip) return InputResult(state, consumed = false)
        val slots = state.resolvedSlots()
        if (slots.isEmpty()) return InputResult(state, consumed = false)
        val currentIndex = state.selectedSlot
            ?.let { selected ->
                slots.indexOfFirst {
                    it.parentPlacedItemId == selected.parentPlacedItemId &&
                        it.slot.id == selected.slotId
                }
            }
            ?.takeIf { it >= 0 }
            ?: if (direction >= 0) -1 else 0
        val nextSlot = slots[(currentIndex + direction).floorMod(slots.size)]
        return InputResult(
            state.copy(
                selectedItemId = null,
                selectedSlot = SelectedSlot(
                    parentPlacedItemId = nextSlot.parentPlacedItemId,
                    slotId = nextSlot.slot.id,
                ),
            )
        )
    }

    // --- Hit testing ---

    /**
     * Hit test all placed items at [worldPos], checking topmost (turrets) first.
     * Returns the ID of the hit item, or null.
     */
    private fun hitTestAllItems(worldPos: Offset, state: ShipBuilderState): String? {
        // Iterate in reverse draw order (topmost first): turrets, modules, hulls
        for (placed in state.allPlacedItems.asReversed()) {
            val def = state.resolveItemDefinition(placed.itemDefinitionId) ?: continue
            if (pointInPlacedItem(worldPos, placed, def.vertices)) return placed.id
        }
        return null
    }

    private fun hitTestSlots(worldPos: Offset, state: ShipBuilderState): SelectedSlot? {
        for (resolved in state.resolvedSlots().asReversed()) {
            if (pointInPlacedItem(worldPos, resolved.parent, resolved.slot.vertices)) {
                return SelectedSlot(
                    parentPlacedItemId = resolved.parentPlacedItemId,
                    slotId = resolved.slot.id,
                )
            }
        }
        return null
    }

    private fun hitTestCreationSlots(
        worldPos: Offset,
        creating: EditorMode.CreatingItem,
    ): SlotDefinition? {
        for (slot in creating.slots().asReversed()) {
            val vertices = slot.vertices.map { Offset(it.x.raw, it.y.raw) }
            if (pointInPolygon(worldPos, vertices)) return slot
        }
        return null
    }

    private fun hitTestItem(worldPos: Offset, itemId: String, state: ShipBuilderState): Boolean {
        val placed = state.allPlacedItems.find { it.id == itemId } ?: return false
        val def = state.resolveItemDefinition(placed.itemDefinitionId) ?: return false
        return pointInPlacedItem(worldPos, placed, def.vertices)
    }

    // --- Spatial queries ---

    private fun getItemWorldPos(itemId: String, state: ShipBuilderState): Offset? {
        val placed = state.allPlacedItems.find { it.id == itemId } ?: return null
        return Offset(placed.position.x.raw, placed.position.y.raw)
    }

    private fun isOnRotateHandle(
        worldPos: Offset,
        itemPos: Offset,
        itemId: String,
        state: ShipBuilderState,
    ): Boolean {
        val placed = state.allPlacedItems.find { it.id == itemId } ?: return false
        val rotation = placed.rotation.normalized
        val handleX = itemPos.x + cos(rotation) * ROTATE_HANDLE_DISTANCE
        val handleY = itemPos.y + sin(rotation) * ROTATE_HANDLE_DISTANCE
        return (worldPos - Offset(handleX, handleY)).getDistance() < ROTATE_HANDLE_HIT_RADIUS
    }

    private fun findNearVertex(
        position: Offset,
        vertices: List<Offset>,
        hitRadius: Float,
    ): Int? {
        var bestIndex: Int? = null
        var bestDist = hitRadius
        for (i in vertices.indices) {
            val dist = (position - vertices[i]).getDistance()
            if (dist < bestDist) {
                bestDist = dist
                bestIndex = i
            }
        }
        return bestIndex
    }

    // --- Item mutation ---

    private fun moveItem(state: ShipBuilderState, id: String, worldPos: Offset): ShipBuilderState {
        val newPos = SceneOffset(worldPos.x.sceneUnit, worldPos.y.sceneUnit)
        return state.copy(
            placedKeel = state.placedKeel?.let { if (it.id == id) it.copy(position = newPos) else it },
            placedHulls = state.placedHulls.map { if (it.id == id) it.copy(position = newPos) else it },
            placedModules = state.placedModules.map { if (it.id == id) it.copy(position = newPos) else it },
            placedTurrets = state.placedTurrets.map { if (it.id == id) it.copy(position = newPos) else it },
        )
    }

    private fun rotateItem(state: ShipBuilderState, id: String, angle: Float): ShipBuilderState {
        val newRotation = angle.rad
        return state.copy(
            placedKeel = state.placedKeel?.let { if (it.id == id) it.copy(rotation = newRotation) else it },
            placedHulls = state.placedHulls.map { if (it.id == id) it.copy(rotation = newRotation) else it },
            placedModules = state.placedModules.map { if (it.id == id) it.copy(rotation = newRotation) else it },
            placedTurrets = state.placedTurrets.map { if (it.id == id) it.copy(rotation = newRotation) else it },
        )
    }

    private fun EditorMode.CreatingItem.slots(): List<SlotDefinition> = when (attributes) {
        is ItemAttributes.HullAttributes -> attributes.slots
        is ItemAttributes.KeelAttributes -> attributes.slots
        else -> emptyList()
    }

    private fun EditorMode.CreatingItem.selectedSlot(): SlotDefinition? =
        selectedSlotId?.let { slotId -> slots().find { it.id == slotId } }

    private fun EditorMode.CreatingItem.updateSlotVertex(
        slotId: String,
        vertexIndex: Int,
        worldPosition: Offset,
    ): EditorMode.CreatingItem {
        val updatedAttributes = when (attributes) {
            is ItemAttributes.HullAttributes -> attributes.copy(
                slots = attributes.slots.updateSlotVertex(slotId, vertexIndex, worldPosition),
            )
            is ItemAttributes.KeelAttributes -> attributes.copy(
                slots = attributes.slots.updateSlotVertex(slotId, vertexIndex, worldPosition),
            )
            else -> attributes
        }
        return copy(
            attributes = updatedAttributes,
            selectedVertexIndex = null,
            selectedSlotId = slotId,
            selectedSlotVertexIndex = vertexIndex,
        )
    }

    private fun ItemAttributes.withSlots(slots: List<SlotDefinition>): ItemAttributes = when (this) {
        is ItemAttributes.HullAttributes -> copy(slots = slots)
        is ItemAttributes.KeelAttributes -> copy(slots = slots)
        else -> this
    }

    private fun List<SlotDefinition>.updateSlotVertex(
        slotId: String,
        vertexIndex: Int,
        worldPosition: Offset,
    ): List<SlotDefinition> = map { slot ->
        if (slot.id != slotId || vertexIndex !in slot.vertices.indices) {
            slot
        } else {
            slot.copy(
                vertices = slot.vertices.toMutableList().apply {
                    set(
                        vertexIndex,
                        SceneOffset(worldPosition.x.sceneUnit, worldPosition.y.sceneUnit),
                    )
                }
            )
        }
    }

    private fun Int.floorMod(modulus: Int): Int =
        ((this % modulus) + modulus) % modulus
}
