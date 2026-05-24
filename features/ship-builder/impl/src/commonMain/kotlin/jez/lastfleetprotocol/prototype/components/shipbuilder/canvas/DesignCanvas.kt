package jez.lastfleetprotocol.prototype.components.shipbuilder.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemAttributes
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedHullPiece
import jez.lastfleetprotocol.prototype.components.shipbuilder.canvas.CanvasState.Companion.DRAG_THRESHOLD
import jez.lastfleetprotocol.prototype.components.shipbuilder.canvas.CanvasState.Companion.SCROLL_ZOOM_FACTOR
import jez.lastfleetprotocol.prototype.components.shipbuilder.geometry.isConvex
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.EditorMode
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderIntent
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderState
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.resolvedSlots

/**
 * Callback for canvas pointer intents. Returns true if the intent was
 * consumed by item interaction (move, rotate, vertex drag), false if
 * the canvas should pan instead.
 */
private typealias CanvasIntentHandler = (ShipBuilderIntent) -> Boolean

@Composable
fun DesignCanvas(
    state: ShipBuilderState,
    onIntent: CanvasIntentHandler,
    onShortcutIntent: (ShipBuilderIntent) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var canvasState by remember { mutableStateOf(CanvasState()) }
    val focusRequester = remember { FocusRequester() }
    val onIntentRef by rememberUpdatedState(onIntent)
    val onShortcutIntentRef by rememberUpdatedState(onShortcutIntent)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (state.editorMode) {
                        is EditorMode.CreatingItem -> when (event.key) {
                            Key.Tab -> {
                                val creating = state.editorMode
                                val direction = if (event.isShiftPressed) -1 else 1
                                if (
                                    creating.selectedVertexIndex != null ||
                                    creating.selectedSlotVertexIndex != null
                                ) {
                                    onIntentRef(
                                        ShipBuilderIntent.CycleCreationVertex(
                                            direction = direction,
                                        )
                                    )
                                } else {
                                    onIntentRef(
                                        ShipBuilderIntent.CycleCreationSlot(
                                            direction = direction,
                                        )
                                    )
                                }
                                true
                            }
                            Key.Backspace,
                            Key.Delete -> {
                                val creating = state.editorMode
                                if (
                                    creating.selectedVertexIndex != null ||
                                    creating.selectedSlotVertexIndex != null
                                ) {
                                    onIntentRef(ShipBuilderIntent.DeleteSelectedCreationVertex)
                                } else {
                                    onIntentRef(ShipBuilderIntent.DeleteSelectedCreationSlot)
                                }
                                true
                            }
                            else -> false
                        }
                        is EditorMode.EditingShip -> when (event.key) {
                            Key.Tab -> {
                                onIntentRef(
                                    ShipBuilderIntent.CycleShipSlot(
                                        direction = if (event.isShiftPressed) -1 else 1,
                                    )
                                )
                                true
                            }
                            Key.Backspace,
                            Key.Delete -> {
                                state.selectedSlot?.let { selected ->
                                    onShortcutIntentRef(
                                        ShipBuilderIntent.ClearSlot(
                                            parentPlacedItemId = selected.parentPlacedItemId,
                                            slotId = selected.slotId,
                                        )
                                    )
                                    true
                                } ?: false
                            }
                            else -> false
                        }
                        is EditorMode.PickingKeel -> false
                    }
                }
            }
            // Scroll-wheel zoom. Uses awaitPointerEventScope to detect scroll
            // events cross-platform (onPointerEvent is Desktop-only).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val change = event.changes.firstOrNull() ?: continue
                            val newZoom =
                                (canvasState.zoom * (1f - change.scrollDelta.y * SCROLL_ZOOM_FACTOR))
                                    .coerceIn(CanvasState.MIN_ZOOM, CanvasState.MAX_ZOOM)
                            canvasState = canvasState.copy(zoom = newZoom)
                            change.consume()
                        }
                    }
                }
            }
            // Touch/mouse gestures: tap, drag, pan, pinch-zoom.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    focusRequester.requestFocus()
                    val downPos = down.position

                    var totalDrag = Offset.Zero
                    var isDragging = false
                    var isMultiTouch = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val activeCount = event.changes.count { !it.changedToUp() }

                        // --- Multi-touch: pinch zoom + pan ---
                        if (activeCount >= 2) {
                            isMultiTouch = true
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val newZoom = (canvasState.zoom * zoom)
                                .coerceIn(CanvasState.MIN_ZOOM, CanvasState.MAX_ZOOM)
                            canvasState = canvasState.copy(
                                offset = canvasState.offset + pan,
                                zoom = newZoom,
                            )
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        if (isMultiTouch) {
                            event.changes.forEach { it.consume() }
                            if (event.changes.all { it.changedToUp() }) break
                            continue
                        }

                        // --- Single pointer ---
                        val change = event.changes.firstOrNull() ?: break
                        if (change.changedToUp()) {
                            change.consume()
                            if (isDragging) {
                                onIntentRef(
                                    ShipBuilderIntent.CanvasDragEnd(
                                        canvasState.screenToWorld(change.position)
                                    )
                                )
                            } else {
                                onIntentRef(
                                    ShipBuilderIntent.CanvasTap(
                                        canvasState.screenToWorld(downPos)
                                    )
                                )
                            }
                            break
                        }

                        val dragDelta = change.positionChange()
                        totalDrag += dragDelta

                        if (!isDragging && totalDrag.getDistance() > DRAG_THRESHOLD) {
                            isDragging = true
                            val consumed = onIntentRef(
                                ShipBuilderIntent.CanvasDragStart(
                                    canvasState.screenToWorld(downPos)
                                )
                            )
                            if (!consumed) {
                                canvasState = canvasState.copy(
                                    offset = canvasState.offset + totalDrag
                                )
                            }
                        }

                        if (isDragging) {
                            change.consume()
                            val consumed = onIntentRef(
                                ShipBuilderIntent.CanvasDragMove(
                                    worldPosition = canvasState.screenToWorld(change.position),
                                    worldDelta = dragDelta / canvasState.zoom,
                                )
                            )
                            if (!consumed) {
                                canvasState = canvasState.copy(
                                    offset = canvasState.offset + dragDelta
                                )
                            }
                        }
                    }
                }
            }
    ) {
        canvasState = canvasState.copy(
            viewportCentre = size.center,
        )
        drawGrid(canvasState)
        val creating = state.editorMode as? EditorMode.CreatingItem
        drawPlacedItems(state, canvasState, alpha = if (creating != null) 0.3f else 1f)
        if (creating != null) {
            drawCreationPolygon(
                vertices = creating.vertices,
                selectedVertexIndex = creating.selectedVertexIndex,
                isConvex = creating.isConvex,
                canvasState = canvasState,
            )
            drawCreationSlots(
                creating = creating,
                canvasState = canvasState,
            )
        }
    }
}

private fun DrawScope.drawCreationSlots(
    creating: EditorMode.CreatingItem,
    canvasState: CanvasState,
) {
    val slots = when (val attributes = creating.attributes) {
        is ItemAttributes.HullAttributes -> attributes.slots
        is ItemAttributes.KeelAttributes -> attributes.slots
        else -> emptyList()
    }
    if (slots.isEmpty()) return

    val parent = PlacedHullPiece(
        id = "creating-item",
        itemDefinitionId = "creating-item",
        position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
        rotation = 0f.rad,
    )

    for (slot in slots) {
        val isSelected = creating.selectedSlotId == slot.id
        drawSlot(
            parent = parent,
            slot = slot,
            isSelected = isSelected,
            isOccupied = false,
            canvasState = canvasState,
            alpha = if (isSelected) 1f else 0.76f,
        )
        if (isSelected) {
            drawCreationPolygon(
                vertices = slot.vertices.map { Offset(it.x.raw, it.y.raw) },
                selectedVertexIndex = creating.selectedSlotVertexIndex,
                isConvex = isConvex(slot.vertices.map { Offset(it.x.raw, it.y.raw) }),
                canvasState = canvasState,
            )
        }
    }
}

private fun DrawScope.drawPlacedItems(
    state: ShipBuilderState,
    canvasState: CanvasState,
    alpha: Float = 1f,
) {
    val selectedId = state.selectedItemId
    state.placedKeel?.let { placed ->
        val keelDef = state.resolveItemDefinition(placed.itemDefinitionId)
        val isSelected = placed.id == selectedId
        drawKeelPiece(
            piece = placed,
            vertices = keelDef?.vertices ?: emptyList(),
            isSelected = isSelected,
            canvasState = canvasState,
            alpha = alpha,
        )
        if (isSelected && alpha >= 1f) {
            val worldPos = Offset(placed.position.x.raw, placed.position.y.raw)
            drawRotateHandle(
                itemWorldPos = worldPos,
                itemRotation = placed.rotation.normalized,
                canvasState = canvasState,
            )
        }
    }

    for (placed in state.placedHulls) {
        val hullDef = state.resolveItemDefinition(placed.itemDefinitionId) ?: continue
        val isSelected = placed.id == selectedId
        drawHullPiece(
            piece = placed,
            vertices = hullDef.vertices,
            isSelected = isSelected,
            canvasState = canvasState,
            alpha = alpha,
        )
        if (isSelected && alpha >= 1f) {
            val worldPos = Offset(placed.position.x.raw, placed.position.y.raw)
            drawRotateHandle(
                itemWorldPos = worldPos,
                itemRotation = placed.rotation.normalized,
                canvasState = canvasState,
            )
        }
    }

    if (alpha >= 1f) {
        val selectedSlot = state.selectedSlot
        for (resolved in state.resolvedSlots()) {
            drawSlot(
                parent = resolved.parent,
                slot = resolved.slot,
                isSelected = selectedSlot?.parentPlacedItemId == resolved.parentPlacedItemId &&
                    selectedSlot.slotId == resolved.slot.id,
                isOccupied = resolved.isOccupied,
                canvasState = canvasState,
            )
        }
    }

    for (placed in state.placedModules) {
        val moduleDef = state.resolveItemDefinition(placed.itemDefinitionId)
        val isSelected = placed.id == selectedId
        drawModule(
            module = placed,
            vertices = moduleDef?.vertices ?: emptyList(),
            isSelected = isSelected,
            isInvalid = placed.id in state.invalidPlacements,
            canvasState = canvasState,
            alpha = alpha,
        )
        if (isSelected && alpha >= 1f) {
            val worldPos = Offset(placed.position.x.raw, placed.position.y.raw)
            drawRotateHandle(
                itemWorldPos = worldPos,
                itemRotation = placed.rotation.normalized,
                canvasState = canvasState,
            )
        }
    }

    for (placed in state.placedTurrets) {
        val turretDef = state.resolveItemDefinition(placed.itemDefinitionId)
        val isSelected = placed.id == selectedId
        drawTurret(
            turret = placed,
            vertices = turretDef?.vertices ?: emptyList(),
            isSelected = isSelected,
            isInvalid = placed.id in state.invalidPlacements,
            canvasState = canvasState,
            alpha = alpha,
        )
        if (isSelected && alpha >= 1f) {
            val worldPos = Offset(placed.position.x.raw, placed.position.y.raw)
            drawRotateHandle(
                itemWorldPos = worldPos,
                itemRotation = placed.rotation.normalized,
                canvasState = canvasState,
            )
        }
    }
}
