package jez.lastfleetprotocol.prototype.components.shipbuilder.ui.composables

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemAttributes
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemType
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotCategory
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.WeaponMountDefinition
import jez.lastfleetprotocol.prototype.components.shipbuilder.geometry.calculatePolygonArea
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.EditorMode
import jez.lastfleetprotocol.prototype.ui.resources.LFRes
import org.jetbrains.compose.resources.stringResource

/**
 * Validation for a creating-item's attributes. Builder UI invariants —
 * stricter than the data model, which accepts defaults like 0 drag.
 */
fun ItemAttributes.isValidForSave(): Boolean = when (this) {
    is ItemAttributes.HullAttributes ->
        forwardDragModifier > 0f && lateralDragModifier > 0f && reverseDragModifier > 0f &&
            slots.isValidSlotSet(allowPower = false)
    is ItemAttributes.KeelAttributes ->
        forwardDragModifier > 0f && lateralDragModifier > 0f && reverseDragModifier > 0f &&
            lift > 0f && maxHp > 0f &&
            slots.isValidSlotSet(allowPower = true) &&
            slots.any { it.category == SlotCategory.POWER }
    else -> true
}

/**
 * Type-specific attribute editor for items being created.
 * Renders different fields based on the item type (Hull, Module, Turret).
 */
@Composable
fun ItemAttributesPanel(
    creatingItem: EditorMode.CreatingItem,
    onNameChanged: (String) -> Unit,
    onAttributesChanged: (ItemAttributes) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
    ) {
        Text(
            text = stringResource(LFRes.String.builder_item_attributes),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        OutlinedTextField(
            value = creatingItem.name,
            onValueChange = onNameChanged,
            label = { Text(stringResource(LFRes.String.builder_item_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Area display (shared across all types)
        val area = calculatePolygonArea(creatingItem.vertices)
        AttributeReadOnlyRow(
            label = stringResource(LFRes.String.builder_area),
            value = "%.1f".format(area),
        )

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        when (creatingItem.itemType) {
            ItemType.HULL -> HullAttributesContent(
                attributes = creatingItem.attributes as ItemAttributes.HullAttributes,
                onAttributesChanged = onAttributesChanged,
            )

            ItemType.MODULE -> ModuleAttributesContent(
                attributes = creatingItem.attributes as ItemAttributes.ModuleAttributes,
                onAttributesChanged = onAttributesChanged,
                onNameChanged = onNameChanged,
                currentName = creatingItem.name,
            )

            ItemType.TURRET -> TurretAttributesContent(
                attributes = creatingItem.attributes as ItemAttributes.TurretAttributes,
                area = area,
                onAttributesChanged = onAttributesChanged,
            )

            ItemType.KEEL -> KeelAttributesContent(
                attributes = creatingItem.attributes as ItemAttributes.KeelAttributes,
                onAttributesChanged = onAttributesChanged,
            )
        }
    }
}

// --- Hull ---

@Composable
private fun HullAttributesContent(
    attributes: ItemAttributes.HullAttributes,
    onAttributesChanged: (ItemAttributes) -> Unit,
) {
    NumericField(
        label = stringResource(LFRes.String.builder_armour_hardness),
        value = attributes.armour.hardness,
        onValueChange = {
            onAttributesChanged(attributes.copy(armour = attributes.armour.copy(hardness = it)))
        },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_armour_density),
        value = attributes.armour.density,
        onValueChange = {
            onAttributesChanged(attributes.copy(armour = attributes.armour.copy(density = it)))
        },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_mass),
        value = attributes.mass,
        onValueChange = { onAttributesChanged(attributes.copy(mass = it)) },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_drag_forward),
        value = attributes.forwardDragModifier,
        onValueChange = { onAttributesChanged(attributes.copy(forwardDragModifier = it)) },
        isError = attributes.forwardDragModifier <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_drag_lateral),
        value = attributes.lateralDragModifier,
        onValueChange = { onAttributesChanged(attributes.copy(lateralDragModifier = it)) },
        isError = attributes.lateralDragModifier <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_drag_reverse),
        value = attributes.reverseDragModifier,
        onValueChange = { onAttributesChanged(attributes.copy(reverseDragModifier = it)) },
        isError = attributes.reverseDragModifier <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    AttributeReadOnlyRow(
        label = stringResource(LFRes.String.builder_size_category),
        value = attributes.sizeCategory,
    )

    ExteriorSlotsContent(
        slots = attributes.slots,
        allowPower = false,
        onSlotsChanged = { onAttributesChanged(attributes.copy(slots = it)) },
    )
}

// --- Keel ---

@Composable
private fun KeelAttributesContent(
    attributes: ItemAttributes.KeelAttributes,
    onAttributesChanged: (ItemAttributes) -> Unit,
) {
    // Slice B Unit 7: mirrors HullAttributesContent (shared ExternalPartAttributes
    // fields) and adds Keel-specific lift + shipClass + maxHp.
    NumericField(
        label = stringResource(LFRes.String.builder_armour_hardness),
        value = attributes.armour.hardness,
        onValueChange = {
            onAttributesChanged(attributes.copy(armour = attributes.armour.copy(hardness = it)))
        },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_armour_density),
        value = attributes.armour.density,
        onValueChange = {
            onAttributesChanged(attributes.copy(armour = attributes.armour.copy(density = it)))
        },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_mass),
        value = attributes.mass,
        onValueChange = { onAttributesChanged(attributes.copy(mass = it)) },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_drag_forward),
        value = attributes.forwardDragModifier,
        onValueChange = { onAttributesChanged(attributes.copy(forwardDragModifier = it)) },
        isError = attributes.forwardDragModifier <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_drag_lateral),
        value = attributes.lateralDragModifier,
        onValueChange = { onAttributesChanged(attributes.copy(lateralDragModifier = it)) },
        isError = attributes.lateralDragModifier <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_drag_reverse),
        value = attributes.reverseDragModifier,
        onValueChange = { onAttributesChanged(attributes.copy(reverseDragModifier = it)) },
        isError = attributes.reverseDragModifier <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    // Keel-specific: lift > 0 is required (a Keel with no lift makes every ship
    // unflightworthy). maxHp > 0 is required (a Keel with no HP is insta-destroyed).
    NumericField(
        label = stringResource(LFRes.String.builder_lift),
        value = attributes.lift,
        onValueChange = { onAttributesChanged(attributes.copy(lift = it)) },
        isError = attributes.lift <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_max_hp),
        value = attributes.maxHp,
        onValueChange = { onAttributesChanged(attributes.copy(maxHp = it)) },
        isError = attributes.maxHp <= 0f,
    )

    Spacer(modifier = Modifier.height(4.dp))

    OutlinedTextField(
        value = attributes.shipClass,
        onValueChange = { onAttributesChanged(attributes.copy(shipClass = it)) },
        label = { Text(stringResource(LFRes.String.builder_ship_class)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    Spacer(modifier = Modifier.height(4.dp))

    AttributeReadOnlyRow(
        label = stringResource(LFRes.String.builder_size_category),
        value = attributes.sizeCategory,
    )

    ExteriorSlotsContent(
        slots = attributes.slots,
        allowPower = true,
        onSlotsChanged = { onAttributesChanged(attributes.copy(slots = it)) },
    )
}

@Composable
private fun ExteriorSlotsContent(
    slots: List<SlotDefinition>,
    allowPower: Boolean,
    onSlotsChanged: (List<SlotDefinition>) -> Unit,
) {
    Spacer(modifier = Modifier.height(8.dp))
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Text(
        text = "Slots",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(4.dp))

    val categories = if (allowPower) {
        listOf(SlotCategory.POWER, SlotCategory.PROPULSION, SlotCategory.COMMAND, SlotCategory.WEAPON)
    } else {
        listOf(SlotCategory.PROPULSION, SlotCategory.COMMAND, SlotCategory.WEAPON)
    }

    for (category in categories) {
        TextButton(
            onClick = { onSlotsChanged(slots + defaultSlot(category, slots)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Add ${category.displayName}")
        }
    }

    if (slots.isEmpty()) {
        Text(
            text = "No slots",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }

    for ((index, slot) in slots.withIndex()) {
        SlotEditor(
            slot = slot,
            allowPower = allowPower,
            duplicateId = slots.count { it.id == slot.id } > 1,
            onSlotChanged = { updated -> onSlotsChanged(slots.updatedAt(index, updated)) },
            onRemove = { onSlotsChanged(slots.filterIndexed { slotIndex, _ -> slotIndex != index }) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlotEditor(
    slot: SlotDefinition,
    allowPower: Boolean,
    duplicateId: Boolean,
    onSlotChanged: (SlotDefinition) -> Unit,
    onRemove: () -> Unit,
) {
    Spacer(modifier = Modifier.height(8.dp))
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "${slot.category.displayName} slot",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRemove) {
                Text("Remove")
            }
        }

        OutlinedTextField(
            value = slot.id,
            onValueChange = { onSlotChanged(slot.copy(id = it)) },
            label = { Text("Slot id") },
            singleLine = true,
            isError = slot.id.isBlank() || duplicateId,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(4.dp))

        OutlinedTextField(
            value = slot.name,
            onValueChange = { onSlotChanged(slot.copy(name = it)) },
            label = { Text("Slot name") },
            singleLine = true,
            isError = slot.name.isBlank(),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(4.dp))

        SlotCategoryDropdown(
            category = slot.category,
            allowPower = allowPower,
            onCategoryChanged = { category ->
                onSlotChanged(
                    slot.copy(
                        category = category,
                        weaponMount = when {
                            category == SlotCategory.WEAPON && slot.weaponMount == null ->
                                defaultWeaponMount(slot)
                            category == SlotCategory.WEAPON -> slot.weaponMount
                            else -> null
                        },
                    )
                )
            },
        )

        Text(
            text = "${slot.vertices.size} vertices",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )

        AnimatedVisibility(visible = slot.category == SlotCategory.WEAPON) {
            WeaponMountContent(
                weaponMount = slot.weaponMount ?: defaultWeaponMount(slot),
                onWeaponMountChanged = { onSlotChanged(slot.copy(weaponMount = it)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlotCategoryDropdown(
    category: SlotCategory,
    allowPower: Boolean,
    onCategoryChanged: (SlotCategory) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val allowedCategories = if (allowPower) {
        listOf(SlotCategory.POWER, SlotCategory.PROPULSION, SlotCategory.COMMAND, SlotCategory.WEAPON)
    } else {
        listOf(SlotCategory.PROPULSION, SlotCategory.COMMAND, SlotCategory.WEAPON)
    }
    val categories = if (category in allowedCategories) allowedCategories else listOf(category) + allowedCategories

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = category.displayName,
            onValueChange = {},
            readOnly = true,
            label = { Text("Slot category") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            for (candidate in categories) {
                DropdownMenuItem(
                    text = { Text(candidate.displayName) },
                    onClick = {
                        expanded = false
                        onCategoryChanged(candidate)
                    },
                )
            }
        }
    }
}

@Composable
private fun WeaponMountContent(
    weaponMount: WeaponMountDefinition,
    onWeaponMountChanged: (WeaponMountDefinition) -> Unit,
) {
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = "Weapon mount",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(4.dp))

    Row(modifier = Modifier.fillMaxWidth()) {
        NumericField(
            label = "Mount X",
            value = weaponMount.mountPoint.x.raw,
            onValueChange = {
                onWeaponMountChanged(
                    weaponMount.copy(mountPoint = SceneOffset(it.sceneUnit, weaponMount.mountPoint.y))
                )
            },
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.weight(0.05f))
        NumericField(
            label = "Mount Y",
            value = weaponMount.mountPoint.y.raw,
            onValueChange = {
                onWeaponMountChanged(
                    weaponMount.copy(mountPoint = SceneOffset(weaponMount.mountPoint.x, it.sceneUnit))
                )
            },
            modifier = Modifier.weight(1f),
        )
    }

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = "Default facing",
        value = Math.toDegrees(weaponMount.defaultFacing.toDouble()).toFloat(),
        onValueChange = {
            onWeaponMountChanged(
                weaponMount.copy(defaultFacing = Math.toRadians(it.toDouble()).toFloat())
            )
        },
    )

    Spacer(modifier = Modifier.height(4.dp))

    Row(modifier = Modifier.fillMaxWidth()) {
        NullableAngleField(
            label = "Min arc",
            value = weaponMount.minArc,
            onValueChange = { onWeaponMountChanged(weaponMount.copy(minArc = it)) },
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.weight(0.05f))
        NullableAngleField(
            label = "Max arc",
            value = weaponMount.maxArc,
            onValueChange = { onWeaponMountChanged(weaponMount.copy(maxArc = it)) },
            modifier = Modifier.weight(1f),
        )
    }
}

private val SlotCategory.displayName: String
    get() = when (this) {
        SlotCategory.POWER -> "Power"
        SlotCategory.PROPULSION -> "Propulsion"
        SlotCategory.COMMAND -> "Command"
        SlotCategory.WEAPON -> "Weapon"
    }

private fun defaultSlot(
    category: SlotCategory,
    existing: List<SlotDefinition>,
): SlotDefinition {
    val typePrefix = when (category) {
        SlotCategory.POWER -> "power"
        SlotCategory.PROPULSION -> "propulsion"
        SlotCategory.COMMAND -> "command"
        SlotCategory.WEAPON -> "weapon"
    }
    val index = generateSequence(0) { it + 1 }
        .first { candidate -> existing.none { it.id == "slot_${typePrefix}_$candidate" } }
    val centerY = (existing.size - 1) * 14f
    val halfSize = if (category == SlotCategory.WEAPON) 6f else 7f
    val vertices = rectangleVertices(centerX = 0f, centerY = centerY, halfSize = halfSize)

    return SlotDefinition(
        id = "slot_${typePrefix}_$index",
        name = "${category.displayName} ${index + 1}",
        category = category,
        vertices = vertices,
        weaponMount = if (category == SlotCategory.WEAPON) {
            WeaponMountDefinition(
                mountPoint = SceneOffset(0f.sceneUnit, centerY.sceneUnit),
                defaultFacing = 0f,
            )
        } else {
            null
        },
    )
}

private fun rectangleVertices(
    centerX: Float,
    centerY: Float,
    halfSize: Float,
): List<SceneOffset> = listOf(
    SceneOffset((centerX - halfSize).sceneUnit, (centerY - halfSize).sceneUnit),
    SceneOffset((centerX + halfSize).sceneUnit, (centerY - halfSize).sceneUnit),
    SceneOffset((centerX + halfSize).sceneUnit, (centerY + halfSize).sceneUnit),
    SceneOffset((centerX - halfSize).sceneUnit, (centerY + halfSize).sceneUnit),
)

private fun defaultWeaponMount(slot: SlotDefinition): WeaponMountDefinition {
    val centerX = slot.vertices.map { it.x.raw }.average().toFloat()
    val centerY = slot.vertices.map { it.y.raw }.average().toFloat()
    return WeaponMountDefinition(
        mountPoint = SceneOffset(centerX.sceneUnit, centerY.sceneUnit),
        defaultFacing = 0f,
    )
}

private fun List<SlotDefinition>.updatedAt(
    index: Int,
    slot: SlotDefinition,
): List<SlotDefinition> = mapIndexed { slotIndex, existing ->
    if (slotIndex == index) slot else existing
}

private fun List<SlotDefinition>.isValidSlotSet(allowPower: Boolean): Boolean {
    val ids = map { it.id }
    return ids.size == ids.toSet().size &&
        all { slot ->
            slot.id.isNotBlank() &&
                slot.name.isNotBlank() &&
                slot.vertices.size >= 3 &&
                (allowPower || slot.category != SlotCategory.POWER) &&
                (slot.category != SlotCategory.WEAPON || slot.weaponMount != null)
        }
}

// --- Module ---

private val MODULE_TYPES = listOf("REACTOR", "MAIN_ENGINE", "BRIDGE")
private val MODULE_TYPE_DISPLAY = mapOf(
    "REACTOR" to "Reactor",
    "MAIN_ENGINE" to "Main Engine",
    "BRIDGE" to "Bridge",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModuleAttributesContent(
    attributes: ItemAttributes.ModuleAttributes,
    onAttributesChanged: (ItemAttributes) -> Unit,
    onNameChanged: (String) -> Unit,
    currentName: String,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentDisplayName = MODULE_TYPE_DISPLAY[attributes.systemType] ?: attributes.systemType

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = currentDisplayName,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(LFRes.String.builder_module_type)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            for (type in MODULE_TYPES) {
                val displayName = MODULE_TYPE_DISPLAY[type] ?: type
                DropdownMenuItem(
                    text = { Text(displayName) },
                    onClick = {
                        expanded = false
                        val oldDisplayName = MODULE_TYPE_DISPLAY[attributes.systemType]
                            ?: attributes.systemType
                        val newAttrs = when (type) {
                            "MAIN_ENGINE" -> attributes.copy(
                                systemType = type,
                                forwardThrust = if (attributes.systemType == "MAIN_ENGINE") attributes.forwardThrust else 1200f,
                                lateralThrust = if (attributes.systemType == "MAIN_ENGINE") attributes.lateralThrust else 500f,
                                reverseThrust = if (attributes.systemType == "MAIN_ENGINE") attributes.reverseThrust else 500f,
                                angularThrust = if (attributes.systemType == "MAIN_ENGINE") attributes.angularThrust else 300f,
                            )

                            else -> attributes.copy(
                                systemType = type,
                                forwardThrust = 0f,
                                lateralThrust = 0f,
                                reverseThrust = 0f,
                                angularThrust = 0f,
                            )
                        }
                        onAttributesChanged(newAttrs)
                        // Update name if it still matches the old type name
                        if (currentName == oldDisplayName || currentName == "Custom Module") {
                            onNameChanged(displayName)
                        }
                    },
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_max_hp),
        value = attributes.maxHp,
        onValueChange = { onAttributesChanged(attributes.copy(maxHp = it)) },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_density),
        value = attributes.density,
        onValueChange = { onAttributesChanged(attributes.copy(density = it)) },
    )

    Spacer(modifier = Modifier.height(4.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_mass),
        value = attributes.mass,
        onValueChange = { onAttributesChanged(attributes.copy(mass = it)) },
    )

    // Thrust fields for MAIN_ENGINE
    AnimatedVisibility(visible = attributes.systemType == "MAIN_ENGINE") {
        Column {
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = stringResource(LFRes.String.builder_thrust),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(4.dp))

            NumericField(
                label = stringResource(LFRes.String.builder_forward_thrust),
                value = attributes.forwardThrust,
                onValueChange = { onAttributesChanged(attributes.copy(forwardThrust = it)) },
            )

            Spacer(modifier = Modifier.height(4.dp))

            NumericField(
                label = stringResource(LFRes.String.builder_lateral_thrust),
                value = attributes.lateralThrust,
                onValueChange = { onAttributesChanged(attributes.copy(lateralThrust = it)) },
            )

            Spacer(modifier = Modifier.height(4.dp))

            NumericField(
                label = stringResource(LFRes.String.builder_reverse_thrust),
                value = attributes.reverseThrust,
                onValueChange = { onAttributesChanged(attributes.copy(reverseThrust = it)) },
            )

            Spacer(modifier = Modifier.height(4.dp))

            NumericField(
                label = stringResource(LFRes.String.builder_angular_thrust),
                value = attributes.angularThrust,
                onValueChange = { onAttributesChanged(attributes.copy(angularThrust = it)) },
            )
        }
    }
}

// --- Turret ---

private fun sizeFromArea(area: Float): String = when {
    area < 200f -> "Small"
    area < 500f -> "Medium"
    else -> "Large"
}

@Composable
private fun TurretAttributesContent(
    attributes: ItemAttributes.TurretAttributes,
    area: Float,
    onAttributesChanged: (ItemAttributes) -> Unit,
) {
    AttributeReadOnlyRow(
        label = stringResource(LFRes.String.builder_size_category),
        value = sizeFromArea(area),
    )

    Spacer(modifier = Modifier.height(8.dp))

    NumericField(
        label = stringResource(LFRes.String.builder_mass),
        value = attributes.mass,
        onValueChange = { onAttributesChanged(attributes.copy(mass = it)) },
    )

    Spacer(modifier = Modifier.height(8.dp))

    // Fixed vs Rotating toggle
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Text(
            text = if (attributes.isFixed) {
                stringResource(LFRes.String.builder_fixed)
            } else {
                stringResource(LFRes.String.builder_rotating)
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = !attributes.isFixed,
            onCheckedChange = { rotating ->
                onAttributesChanged(attributes.copy(isFixed = !rotating))
            },
        )
    }

    // Fields visible only when rotating
    AnimatedVisibility(visible = !attributes.isFixed) {
        Column {
            NumericField(
                label = stringResource(LFRes.String.builder_default_facing),
                value = Math.toDegrees(attributes.defaultFacing.toDouble()).toFloat(),
                onValueChange = {
                    onAttributesChanged(
                        attributes.copy(defaultFacing = Math.toRadians(it.toDouble()).toFloat())
                    )
                },
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Limited rotation toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(LFRes.String.builder_limited_rotation),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = attributes.isLimitedRotation,
                    onCheckedChange = {
                        onAttributesChanged(attributes.copy(isLimitedRotation = it))
                    },
                )
            }

            // Min/max angle fields
            AnimatedVisibility(visible = attributes.isLimitedRotation) {
                Column {
                    NumericField(
                        label = stringResource(LFRes.String.builder_min_angle),
                        value = Math.toDegrees(attributes.minAngle.toDouble()).toFloat(),
                        onValueChange = {
                            onAttributesChanged(
                                attributes.copy(minAngle = Math.toRadians(it.toDouble()).toFloat())
                            )
                        },
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    NumericField(
                        label = stringResource(LFRes.String.builder_max_angle),
                        value = Math.toDegrees(attributes.maxAngle.toDouble()).toFloat(),
                        onValueChange = {
                            onAttributesChanged(
                                attributes.copy(maxAngle = Math.toRadians(it.toDouble()).toFloat())
                            )
                        },
                    )
                }
            }
        }
    }
}

// --- Shared components ---

@Composable
private fun NumericField(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    var textValue by remember(value) { mutableStateOf("%.1f".format(value)) }

    OutlinedTextField(
        value = textValue,
        onValueChange = { newText ->
            textValue = newText
            newText.toFloatOrNull()?.let { onValueChange(it) }
        },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun NullableAngleField(
    label: String,
    value: Float?,
    onValueChange: (Float?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var textValue by remember(value) {
        mutableStateOf(value?.let { "%.1f".format(Math.toDegrees(it.toDouble()).toFloat()) } ?: "")
    }

    OutlinedTextField(
        value = textValue,
        onValueChange = { newText ->
            textValue = newText
            if (newText.isBlank()) {
                onValueChange(null)
            } else {
                newText.toFloatOrNull()?.let {
                    onValueChange(Math.toRadians(it.toDouble()).toFloat())
                }
            }
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun AttributeReadOnlyRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
