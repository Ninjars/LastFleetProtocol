package jez.lastfleetprotocol.prototype.components.shipbuilder.ui

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemAttributes
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemType
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedKeel
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SerializableArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotCategory
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotDefinition
import jez.lastfleetprotocol.prototype.components.shipbuilder.data.PartsCatalog
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.EditorMode
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.SelectedSlot
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderIntent
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShipBuilderInputReducerSlotTest {

    private val reducer = ShipBuilderInputReducer()

    @Test
    fun tappingSlotSelectsSlotInsteadOfParentKeel() {
        val keel = PartsCatalog.keelItems.first()
        val state = ShipBuilderState(
            itemDefinitions = listOf(keel),
            placedKeel = PlacedKeel(
                id = "placed_keel",
                itemDefinitionId = keel.id,
                position = SceneOffset.Zero,
                rotation = 0f.rad,
            ),
            editorMode = EditorMode.EditingShip,
        )

        val result = reducer.reduce(state, ShipBuilderIntent.CanvasTap(Offset.Zero))

        assertTrue(result.consumed)
        assertNull(result.state.selectedItemId)
        assertEquals("placed_keel", result.state.selectedSlot?.parentPlacedItemId)
        assertEquals("keel_power", result.state.selectedSlot?.slotId)
    }

    @Test
    fun tappingEmptyCanvasClearsSlotSelection() {
        val keel = PartsCatalog.keelItems.first()
        val state = ShipBuilderState(
            itemDefinitions = listOf(keel),
            placedKeel = PlacedKeel(
                id = "placed_keel",
                itemDefinitionId = keel.id,
                position = SceneOffset.Zero,
                rotation = 0f.rad,
            ),
            selectedSlot = SelectedSlot(
                parentPlacedItemId = "placed_keel",
                slotId = "keel_power",
            ),
            editorMode = EditorMode.EditingShip,
        )

        val result = reducer.reduce(state, ShipBuilderIntent.CanvasTap(Offset(500f, 500f)))

        assertTrue(result.consumed)
        assertNull(result.state.selectedSlot)
        assertNull(result.state.selectedItemId)
    }

    @Test
    fun cyclingShipSlots_selectsNextSlotAndClearsItemSelection() {
        val keel = PartsCatalog.keelItems.first()
        val state = ShipBuilderState(
            itemDefinitions = listOf(keel),
            placedKeel = PlacedKeel(
                id = "placed_keel",
                itemDefinitionId = keel.id,
                position = SceneOffset.Zero,
                rotation = 0f.rad,
            ),
            selectedItemId = "placed_keel",
            selectedSlot = SelectedSlot(
                parentPlacedItemId = "placed_keel",
                slotId = "keel_power",
            ),
            editorMode = EditorMode.EditingShip,
        )

        val result = reducer.reduce(state, ShipBuilderIntent.CycleShipSlot())

        assertNull(result.state.selectedItemId)
        assertEquals("placed_keel", result.state.selectedSlot?.parentPlacedItemId)
        assertEquals("keel_propulsion", result.state.selectedSlot?.slotId)
    }

    @Test
    fun cyclingShipSlots_wrapsInReverse() {
        val keel = PartsCatalog.keelItems.first()
        val state = ShipBuilderState(
            itemDefinitions = listOf(keel),
            placedKeel = PlacedKeel(
                id = "placed_keel",
                itemDefinitionId = keel.id,
                position = SceneOffset.Zero,
                rotation = 0f.rad,
            ),
            selectedSlot = SelectedSlot(
                parentPlacedItemId = "placed_keel",
                slotId = "keel_power",
            ),
            editorMode = EditorMode.EditingShip,
        )

        val result = reducer.reduce(state, ShipBuilderIntent.CycleShipSlot(direction = -1))

        assertEquals("placed_keel", result.state.selectedSlot?.parentPlacedItemId)
        assertEquals("keel_weapon_1", result.state.selectedSlot?.slotId)
    }

    @Test
    fun tappingSlotWhileCreatingItemSelectsDraftSlot() {
        val state = creatingHullState()

        val result = reducer.reduce(state, ShipBuilderIntent.CanvasTap(Offset.Zero))

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        assertEquals("slot_propulsion_0", creating.selectedSlotId)
        assertNull(creating.selectedVertexIndex)
    }

    @Test
    fun draggingSelectedDraftSlotVertexUpdatesSlotGeometry() {
        val state = creatingHullState().let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(
                editorMode = creating.copy(
                    selectedSlotId = "slot_propulsion_0",
                    selectedSlotVertexIndex = 0,
                )
            )
        }

        val dragStart = reducer.reduce(state, ShipBuilderIntent.CanvasDragStart(Offset((-5f), (-5f))))
        val dragMove = reducer.reduce(
            dragStart.state,
            ShipBuilderIntent.CanvasDragMove(Offset(8f, 8f), Offset(13f, 13f)),
        )
        val dragEnd = reducer.reduce(dragMove.state, ShipBuilderIntent.CanvasDragEnd(Offset(12f, 12f)))

        val creating = assertIs<EditorMode.CreatingItem>(dragEnd.state.editorMode)
        val attributes = assertIs<ItemAttributes.HullAttributes>(creating.attributes)
        val movedVertex = attributes.slots.single().vertices.first()
        assertEquals(10f, movedVertex.x.raw)
        assertEquals(10f, movedVertex.y.raw)
        assertEquals("slot_propulsion_0", creating.selectedSlotId)
        assertEquals(0, creating.selectedSlotVertexIndex)
    }

    @Test
    fun cyclingDraftSlots_selectsNextSlotAndClearsVertexSelection() {
        val state = creatingHullState(slotCount = 2).let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(
                editorMode = creating.copy(
                    selectedSlotId = "slot_propulsion_0",
                    selectedSlotVertexIndex = 2,
                )
            )
        }

        val result = reducer.reduce(state, ShipBuilderIntent.CycleCreationSlot())

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        assertEquals("slot_propulsion_1", creating.selectedSlotId)
        assertNull(creating.selectedVertexIndex)
        assertNull(creating.selectedSlotVertexIndex)
    }

    @Test
    fun cyclingDraftSlots_wrapsInReverse() {
        val state = creatingHullState(slotCount = 2).let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(editorMode = creating.copy(selectedSlotId = "slot_propulsion_0"))
        }

        val result = reducer.reduce(state, ShipBuilderIntent.CycleCreationSlot(direction = -1))

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        assertEquals("slot_propulsion_1", creating.selectedSlotId)
    }

    @Test
    fun deletingSelectedDraftSlot_removesItAndSelectsNextSlot() {
        val state = creatingHullState(slotCount = 2).let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(
                editorMode = creating.copy(
                    selectedSlotId = "slot_propulsion_0",
                    selectedSlotVertexIndex = 1,
                )
            )
        }

        val result = reducer.reduce(state, ShipBuilderIntent.DeleteSelectedCreationSlot)

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        val attributes = assertIs<ItemAttributes.HullAttributes>(creating.attributes)
        assertEquals(listOf("slot_propulsion_1"), attributes.slots.map { it.id })
        assertEquals("slot_propulsion_1", creating.selectedSlotId)
        assertNull(creating.selectedVertexIndex)
        assertNull(creating.selectedSlotVertexIndex)
    }

    @Test
    fun deletingOnlyDraftSlot_clearsSlotSelection() {
        val state = creatingHullState().let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(editorMode = creating.copy(selectedSlotId = "slot_propulsion_0"))
        }

        val result = reducer.reduce(state, ShipBuilderIntent.DeleteSelectedCreationSlot)

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        val attributes = assertIs<ItemAttributes.HullAttributes>(creating.attributes)
        assertTrue(attributes.slots.isEmpty())
        assertNull(creating.selectedSlotId)
    }

    @Test
    fun cyclingSelectedCreationVertex_selectsNextParentVertex() {
        val state = creatingHullState().let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(editorMode = creating.copy(selectedVertexIndex = 0))
        }

        val result = reducer.reduce(state, ShipBuilderIntent.CycleCreationVertex())

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        assertEquals(1, creating.selectedVertexIndex)
        assertNull(creating.selectedSlotId)
        assertNull(creating.selectedSlotVertexIndex)
    }

    @Test
    fun cyclingSelectedCreationVertex_wrapsParentVertexInReverse() {
        val state = creatingHullState().let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(editorMode = creating.copy(selectedVertexIndex = 0))
        }

        val result = reducer.reduce(state, ShipBuilderIntent.CycleCreationVertex(direction = -1))

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        assertEquals(3, creating.selectedVertexIndex)
    }

    @Test
    fun deletingSelectedCreationVertex_removesParentVertexAndSelectsNext() {
        val state = creatingHullState().let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(editorMode = creating.copy(selectedVertexIndex = 1))
        }

        val result = reducer.reduce(state, ShipBuilderIntent.DeleteSelectedCreationVertex)

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        assertEquals(
            listOf(
                Offset((-20f), (-20f)),
                Offset(20f, 20f),
                Offset((-20f), 20f),
            ),
            creating.vertices,
        )
        assertEquals(1, creating.selectedVertexIndex)
        assertNull(creating.selectedSlotId)
    }

    @Test
    fun cyclingSelectedCreationVertex_selectsNextSlotVertex() {
        val state = creatingHullState().let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(
                editorMode = creating.copy(
                    selectedSlotId = "slot_propulsion_0",
                    selectedSlotVertexIndex = 0,
                )
            )
        }

        val result = reducer.reduce(state, ShipBuilderIntent.CycleCreationVertex())

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        assertEquals("slot_propulsion_0", creating.selectedSlotId)
        assertEquals(1, creating.selectedSlotVertexIndex)
        assertNull(creating.selectedVertexIndex)
    }

    @Test
    fun deletingSelectedCreationVertex_removesSlotVertexAndSelectsNext() {
        val state = creatingHullState().let {
            val creating = it.editorMode as EditorMode.CreatingItem
            it.copy(
                editorMode = creating.copy(
                    selectedSlotId = "slot_propulsion_0",
                    selectedSlotVertexIndex = 1,
                )
            )
        }

        val result = reducer.reduce(state, ShipBuilderIntent.DeleteSelectedCreationVertex)

        val creating = assertIs<EditorMode.CreatingItem>(result.state.editorMode)
        val attributes = assertIs<ItemAttributes.HullAttributes>(creating.attributes)
        val slot = attributes.slots.single()
        assertEquals(3, slot.vertices.size)
        assertEquals(5f, slot.vertices[1].x.raw)
        assertEquals(5f, slot.vertices[1].y.raw)
        assertEquals("slot_propulsion_0", creating.selectedSlotId)
        assertEquals(1, creating.selectedSlotVertexIndex)
        assertNull(creating.selectedVertexIndex)
    }

    private fun creatingHullState(slotCount: Int = 1): ShipBuilderState {
        val slots = (0 until slotCount).map { index ->
            SlotDefinition(
                id = "slot_propulsion_$index",
                name = "Propulsion ${index + 1}",
                category = SlotCategory.PROPULSION,
                vertices = listOf(
                    SceneOffset(((-5f) + index * 10f).sceneUnit, (-5f).sceneUnit),
                    SceneOffset((5f + index * 10f).sceneUnit, (-5f).sceneUnit),
                    SceneOffset((5f + index * 10f).sceneUnit, 5f.sceneUnit),
                    SceneOffset(((-5f) + index * 10f).sceneUnit, 5f.sceneUnit),
                ),
            )
        }
        return ShipBuilderState(
            editorMode = EditorMode.CreatingItem(
                itemType = ItemType.HULL,
                vertices = listOf(
                    Offset((-20f), (-20f)),
                    Offset(20f, (-20f)),
                    Offset(20f, 20f),
                    Offset((-20f), 20f),
                ),
                selectedVertexIndex = null,
                attributes = ItemAttributes.HullAttributes(
                    armour = SerializableArmourStats(5f, 2f),
                    sizeCategory = "medium",
                    mass = 50f,
                    slots = slots,
                ),
                isConvex = true,
                name = "Hull",
            ),
        )
    }
}
