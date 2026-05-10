package jez.lastfleetprotocol.prototype.components.shipbuilder.ui

import androidx.compose.ui.geometry.Offset
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedKeel
import jez.lastfleetprotocol.prototype.components.shipbuilder.data.PartsCatalog
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.EditorMode
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.SelectedSlot
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderIntent
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderState
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
