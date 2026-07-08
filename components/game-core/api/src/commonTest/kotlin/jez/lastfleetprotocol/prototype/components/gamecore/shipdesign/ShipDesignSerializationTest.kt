package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ShipDesignSerializationTest {

    private val json = Json { prettyPrint = false }

    @Test
    fun emptyShipDesignRoundTrips() {
        val design = ShipDesign(
            name = "empty",
            itemDefinitions = emptyList(),
            placedHulls = emptyList(),
            placedModules = emptyList(),
            placedTurrets = emptyList(),
        )

        val encoded = json.encodeToString(ShipDesign.serializer(), design)
        val decoded = json.decodeFromString(ShipDesign.serializer(), encoded)

        assertEquals(design.name, decoded.name)
        assertEquals(4, decoded.formatVersion)
        assertTrue(decoded.itemDefinitions.isEmpty())
        assertTrue(decoded.placedHulls.isEmpty())
        assertTrue(decoded.placedModules.isEmpty())
        assertTrue(decoded.placedTurrets.isEmpty())
        // placedKeel defaults to null (design is in PickingKeel state)
        assertEquals(null, decoded.placedKeel)
    }

    @Test
    fun fullShipDesignRoundTrips() {
        val design = ShipDesign(
            name = "test-ship",
            itemDefinitions = listOf(
                ItemDefinition(
                    id = "hull-1",
                    name = "Test Hull",
                    vertices = listOf(
                        SceneOffset(10f.sceneUnit, 0f.sceneUnit),
                        SceneOffset(-5f.sceneUnit, 8f.sceneUnit),
                        SceneOffset(-5f.sceneUnit, (-8f).sceneUnit),
                    ),
                    attributes = ItemAttributes.HullAttributes(
                        armour = SerializableArmourStats(hardness = 1.5f, density = 2.0f),
                        sizeCategory = "medium",
                        mass = 100f,
                    ),
                ),
                ItemDefinition(
                    id = "module-def-1",
                    name = "Reactor",
                    vertices = emptyList(),
                    attributes = ItemAttributes.ModuleAttributes(
                        systemType = "REACTOR",
                        maxHp = 100f,
                        density = 8f,
                        mass = 20f,
                    ),
                ),
                ItemDefinition(
                    id = "turret-def-1",
                    name = "Standard Turret",
                    vertices = emptyList(),
                    attributes = ItemAttributes.TurretAttributes(
                        sizeCategory = "medium",
                        mass = 5f,
                    ),
                ),
            ),
            placedHulls = listOf(
                PlacedHullPiece(
                    id = "placed-hull-1",
                    itemDefinitionId = "hull-1",
                    position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
                    rotation = 0f.rad,
                ),
            ),
            placedModules = listOf(
                PlacedModule(
                    id = "module-1",
                    itemDefinitionId = "module-def-1",
                    systemType = "REACTOR",
                    position = SceneOffset(1f.sceneUnit, 2f.sceneUnit),
                    rotation = 1.5f.rad,
                    parentHullId = "placed-hull-1",
                ),
            ),
            placedTurrets = listOf(
                PlacedTurret(
                    id = "turret-1",
                    itemDefinitionId = "turret-def-1",
                    turretConfigId = "standard",
                    position = SceneOffset(5f.sceneUnit, 0f.sceneUnit),
                    rotation = 0f.rad,
                    parentHullId = "placed-hull-1",
                ),
            ),
        )

        val encoded = json.encodeToString(ShipDesign.serializer(), design)
        val decoded = json.decodeFromString(ShipDesign.serializer(), encoded)

        assertEquals(design.name, decoded.name)
        assertEquals(design.itemDefinitions.size, decoded.itemDefinitions.size)
        assertEquals(design.placedHulls.size, decoded.placedHulls.size)
        assertEquals(design.placedModules.size, decoded.placedModules.size)
        assertEquals(design.placedTurrets.size, decoded.placedTurrets.size)

        assertEquals("hull-1", decoded.itemDefinitions[0].id)
        assertEquals(ItemType.HULL, decoded.itemDefinitions[0].itemType)
        assertEquals("placed-hull-1", decoded.placedHulls[0].id)
        assertEquals("hull-1", decoded.placedHulls[0].itemDefinitionId)
        assertEquals("module-1", decoded.placedModules[0].id)
        assertEquals("placed-hull-1", decoded.placedModules[0].parentHullId)
        assertEquals("turret-1", decoded.placedTurrets[0].id)
        assertEquals("placed-hull-1", decoded.placedTurrets[0].parentHullId)
    }

    @Test
    fun sceneOffsetSerializesAsXY() {
        val piece = PlacedHullPiece(
            id = "test",
            itemDefinitionId = "hull",
            position = SceneOffset(3.5f.sceneUnit, (-7.2f).sceneUnit),
            rotation = 0f.rad,
        )

        val encoded = json.encodeToString(PlacedHullPiece.serializer(), piece)
        val jsonElement = json.parseToJsonElement(encoded).jsonObject
        val positionObj = jsonElement["position"]!!.jsonObject

        assertNotNull(positionObj["x"])
        assertNotNull(positionObj["y"])
        assertEquals(3.5f, positionObj["x"]!!.jsonPrimitive.float)
        assertEquals(-7.2f, positionObj["y"]!!.jsonPrimitive.float)
    }

    @Test
    fun angleRadiansSerializesAsFloat() {
        val piece = PlacedHullPiece(
            id = "test",
            itemDefinitionId = "hull",
            position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
            rotation = 1.5f.rad,
        )

        val encoded = json.encodeToString(PlacedHullPiece.serializer(), piece)
        val jsonElement = json.parseToJsonElement(encoded).jsonObject
        val rotationValue = jsonElement["rotation"]!!.jsonPrimitive.float

        // 1.5 rad is already in [0, 2PI) so normalized should be 1.5
        assertEquals(1.5f, rotationValue)
    }

    @Test
    fun idsMatchAfterRoundTrip() {
        val design = ShipDesign(
            name = "id-test",
            itemDefinitions = listOf(
                ItemDefinition(
                    id = "unique-hull-def-42",
                    name = "Test Hull",
                    vertices = emptyList(),
                    attributes = ItemAttributes.HullAttributes(
                        armour = SerializableArmourStats(hardness = 1f, density = 1f),
                        sizeCategory = "small",
                        mass = 50f,
                    ),
                ),
                ItemDefinition(
                    id = "engine-def-1",
                    name = "Engine",
                    vertices = emptyList(),
                    attributes = ItemAttributes.ModuleAttributes(
                        systemType = "MAIN_ENGINE",
                        maxHp = 80f,
                        density = 4f,
                        mass = 15f,
                        forwardThrust = 1200f,
                    ),
                ),
            ),
            placedHulls = listOf(
                PlacedHullPiece(
                    id = "instance-99",
                    itemDefinitionId = "unique-hull-def-42",
                    position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
                    rotation = 0f.rad,
                ),
            ),
            placedModules = listOf(
                PlacedModule(
                    id = "mod-alpha",
                    itemDefinitionId = "engine-def-1",
                    systemType = "MAIN_ENGINE",
                    position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
                    rotation = 0f.rad,
                    parentHullId = "instance-99",
                ),
            ),
            placedTurrets = emptyList(),
        )

        val encoded = json.encodeToString(ShipDesign.serializer(), design)
        val decoded = json.decodeFromString(ShipDesign.serializer(), encoded)

        assertEquals("unique-hull-def-42", decoded.itemDefinitions[0].id)
        assertEquals("instance-99", decoded.placedHulls[0].id)
        assertEquals("unique-hull-def-42", decoded.placedHulls[0].itemDefinitionId)
        assertEquals("mod-alpha", decoded.placedModules[0].id)
        assertEquals("instance-99", decoded.placedModules[0].parentHullId)
    }

    @Test
    fun hullAttributesRoundTrips() {
        val itemDef = ItemDefinition(
            id = "hull-attrs-test",
            name = "Hull Test",
            vertices = listOf(
                SceneOffset(10f.sceneUnit, 0f.sceneUnit),
                SceneOffset(-5f.sceneUnit, 5f.sceneUnit),
                SceneOffset(-5f.sceneUnit, (-5f).sceneUnit),
            ),
            attributes = ItemAttributes.HullAttributes(
                armour = SerializableArmourStats(hardness = 5f, density = 2f),
                sizeCategory = "heavy",
                mass = 100f,
            ),
        )

        val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
        val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)

        assertEquals(ItemType.HULL, decoded.itemType)
        val attrs = decoded.attributes as ItemAttributes.HullAttributes
        assertEquals(5f, attrs.armour.hardness)
        assertEquals(2f, attrs.armour.density)
        assertEquals("heavy", attrs.sizeCategory)
        assertEquals(100f, attrs.mass)
        // Drag modifiers default to 1.0 when not specified
        assertEquals(1.0f, attrs.forwardDragModifier)
        assertEquals(1.0f, attrs.lateralDragModifier)
        assertEquals(1.0f, attrs.reverseDragModifier)
    }

    @Test
    fun hullDragModifiersRoundTrip() {
        val itemDef = ItemDefinition(
            id = "hull-drag-test",
            name = "Drag Test Hull",
            vertices = emptyList(),
            attributes = ItemAttributes.HullAttributes(
                armour = SerializableArmourStats(hardness = 1f, density = 1f),
                sizeCategory = "medium",
                mass = 50f,
                forwardDragModifier = 0.7f,
                lateralDragModifier = 1.5f,
                reverseDragModifier = 2.0f,
            ),
        )

        val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
        val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)

        val attrs = decoded.attributes as ItemAttributes.HullAttributes
        assertEquals(0.7f, attrs.forwardDragModifier)
        assertEquals(1.5f, attrs.lateralDragModifier)
        assertEquals(2.0f, attrs.reverseDragModifier)
    }

    @Test
    fun moduleAttributesRoundTrips() {
        val itemDef = ItemDefinition(
            id = "module-attrs-test",
            name = "Engine Test",
            vertices = emptyList(),
            attributes = ItemAttributes.ModuleAttributes(
                systemType = "MAIN_ENGINE",
                maxHp = 80f,
                density = 4f,
                mass = 15f,
                forwardThrust = 1200f,
                lateralThrust = 500f,
                reverseThrust = 500f,
                angularThrust = 300f,
            ),
        )

        val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
        val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)

        assertEquals(ItemType.MODULE, decoded.itemType)
        val attrs = decoded.attributes as ItemAttributes.ModuleAttributes
        assertEquals("MAIN_ENGINE", attrs.systemType)
        assertEquals(80f, attrs.maxHp)
        assertEquals(4f, attrs.density)
        assertEquals(15f, attrs.mass)
        assertEquals(1200f, attrs.forwardThrust)
        assertEquals(500f, attrs.lateralThrust)
        assertEquals(500f, attrs.reverseThrust)
        assertEquals(300f, attrs.angularThrust)
    }

    @Test
    fun turretAttributesRoundTrips() {
        val itemDef = ItemDefinition(
            id = "turret-attrs-test",
            name = "Turret Test",
            vertices = emptyList(),
            attributes = ItemAttributes.TurretAttributes(
                sizeCategory = "medium",
                mass = 5f,
                isFixed = true,
                defaultFacing = 1.57f,
                isLimitedRotation = true,
                minAngle = -0.5f,
                maxAngle = 0.5f,
            ),
        )

        val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
        val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)

        assertEquals(ItemType.TURRET, decoded.itemType)
        val attrs = decoded.attributes as ItemAttributes.TurretAttributes
        assertEquals("medium", attrs.sizeCategory)
        assertEquals(true, attrs.isFixed)
        assertEquals(1.57f, attrs.defaultFacing)
        assertEquals(true, attrs.isLimitedRotation)
        assertEquals(-0.5f, attrs.minAngle)
        assertEquals(0.5f, attrs.maxAngle)
    }

    @Test
    fun itemTypeEnumSerializesCorrectly() {
        for (type in ItemType.entries) {
            val itemDef = ItemDefinition(
                id = "type-test-${type.name}",
                name = "Type Test",
                vertices = emptyList(),
                attributes = when (type) {
                    ItemType.HULL -> ItemAttributes.HullAttributes(
                        armour = SerializableArmourStats(hardness = 1f, density = 1f),
                        sizeCategory = "small",
                        mass = 10f,
                    )
                    ItemType.MODULE -> ItemAttributes.ModuleAttributes(
                        systemType = "REACTOR",
                        maxHp = 100f,
                        density = 8f,
                        mass = 20f,
                    )
                    ItemType.TURRET -> ItemAttributes.TurretAttributes(
                        sizeCategory = "light",
                        mass = 3f,
                    )
                    ItemType.KEEL -> ItemAttributes.KeelAttributes(
                        armour = SerializableArmourStats(hardness = 2f, density = 1.5f),
                        sizeCategory = "medium",
                        mass = 40f,
                        maxHp = 120f,
                        lift = 200f,
                        shipClass = "fighter",
                    )
                },
            )

            val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
            val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)
            assertEquals(type, decoded.itemType)
        }
    }

    @Test
    fun keelAttributesRoundTrips() {
        val itemDef = ItemDefinition(
            id = "keel-test",
            name = "Fighter Keel",
            vertices = listOf(
                SceneOffset(10f.sceneUnit, 0f.sceneUnit),
                SceneOffset(-5f.sceneUnit, 8f.sceneUnit),
                SceneOffset(-5f.sceneUnit, (-8f).sceneUnit),
            ),
            attributes = ItemAttributes.KeelAttributes(
                armour = SerializableArmourStats(hardness = 3f, density = 1.8f),
                sizeCategory = "medium",
                mass = 45f,
                forwardDragModifier = 0.8f,
                lateralDragModifier = 1.2f,
                reverseDragModifier = 1.1f,
                maxHp = 150f,
                lift = 250f,
                shipClass = "fighter",
                combatBehaviour = "attack_run",
                combatPosture = "close",
            ),
        )

        val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
        val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)

        assertEquals(ItemType.KEEL, decoded.itemType)
        val attrs = decoded.attributes as ItemAttributes.KeelAttributes
        assertEquals(3f, attrs.armour.hardness)
        assertEquals(1.8f, attrs.armour.density)
        assertEquals("medium", attrs.sizeCategory)
        assertEquals(45f, attrs.mass)
        assertEquals(0.8f, attrs.forwardDragModifier)
        assertEquals(1.2f, attrs.lateralDragModifier)
        assertEquals(1.1f, attrs.reverseDragModifier)
        assertEquals(150f, attrs.maxHp)
        assertEquals(250f, attrs.lift)
        assertEquals("fighter", attrs.shipClass)
        // Spinal-Weapons U4 (C4): authored combat behaviour round-trips.
        assertEquals("attack_run", attrs.combatBehaviour)
        // Spinal-Weapons U5 (R5): authored default posture round-trips.
        assertEquals("close", attrs.combatPosture)
    }

    @Test
    fun keelAttributesDefaultsRoundTrip() {
        // A Keel with only the required fields set — check defaults survive serialization.
        val itemDef = ItemDefinition(
            id = "keel-defaults",
            name = "Default Keel",
            vertices = emptyList(),
            attributes = ItemAttributes.KeelAttributes(
                armour = SerializableArmourStats(hardness = 1f, density = 1f),
                sizeCategory = "small",
                mass = 20f,
            ),
        )

        val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
        val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)

        val attrs = decoded.attributes as ItemAttributes.KeelAttributes
        assertEquals(1.0f, attrs.forwardDragModifier)
        assertEquals(1.0f, attrs.lateralDragModifier)
        assertEquals(1.0f, attrs.reverseDragModifier)
        assertEquals(100f, attrs.maxHp)
        assertEquals(0f, attrs.lift)
        assertEquals("", attrs.shipClass)
        assertEquals("line", attrs.combatBehaviour, "un-authored keels default to the line behaviour")
        assertEquals("standoff", attrs.combatPosture, "un-authored keels default to the standoff posture")
    }

    @Test
    fun keelAttributesWithZeroLiftIsRepresentable() {
        // Unit 1 test scenario: lift = 0 is valid for construction; the flightworthy
        // gate catches it later (Unit 2), not the data model.
        val attrs = ItemAttributes.KeelAttributes(
            armour = SerializableArmourStats(hardness = 1f, density = 1f),
            sizeCategory = "medium",
            mass = 30f,
            lift = 0f,
        )
        val encoded = json.encodeToString(
            ItemAttributes.KeelAttributes.serializer(),
            attrs,
        )
        val decoded = json.decodeFromString(
            ItemAttributes.KeelAttributes.serializer(),
            encoded,
        )
        assertEquals(0f, decoded.lift)
    }

    @Test
    fun placedKeelRoundTrips() {
        val placed = PlacedKeel(
            id = "placed-keel-1",
            itemDefinitionId = "keel-def-1",
            position = SceneOffset(2.5f.sceneUnit, (-1.5f).sceneUnit),
            rotation = 0.75f.rad,
            mirrorX = true,
        )
        val encoded = json.encodeToString(PlacedKeel.serializer(), placed)
        val decoded = json.decodeFromString(PlacedKeel.serializer(), encoded)

        assertEquals("placed-keel-1", decoded.id)
        assertEquals("keel-def-1", decoded.itemDefinitionId)
        assertEquals(2.5f, decoded.position.x.raw)
        assertEquals(-1.5f, decoded.position.y.raw)
        assertEquals(0.75f, decoded.rotation.normalized)
        assertEquals(true, decoded.mirrorX)
        assertEquals(false, decoded.mirrorY)
    }

    @Test
    fun shipDesignWithPlacedKeelRoundTrips() {
        val design = ShipDesign(
            name = "keel-bearing-design",
            itemDefinitions = listOf(
                ItemDefinition(
                    id = "keel-def",
                    name = "Fighter Keel",
                    vertices = emptyList(),
                    attributes = ItemAttributes.KeelAttributes(
                        armour = SerializableArmourStats(hardness = 2f, density = 1.5f),
                        sizeCategory = "medium",
                        mass = 40f,
                        lift = 200f,
                        shipClass = "fighter",
                    ),
                ),
            ),
            placedKeel = PlacedKeel(
                id = "placed-keel",
                itemDefinitionId = "keel-def",
                position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
                rotation = 0f.rad,
            ),
        )

        val encoded = json.encodeToString(ShipDesign.serializer(), design)
        val decoded = json.decodeFromString(ShipDesign.serializer(), encoded)

        assertEquals(4, decoded.formatVersion)
        val placedKeel = decoded.placedKeel
        assertNotNull(placedKeel)
        assertEquals("placed-keel", placedKeel.id)
        assertEquals("keel-def", placedKeel.itemDefinitionId)
        assertEquals(ItemType.KEEL, decoded.itemDefinitions[0].itemType)
    }

    @Test
    fun internalSystemTypeHasKeel() {
        // Slice B added KEEL; Phase 3 / U6 added WEAPON (turrets as damageable modules) → 5 entries.
        assertEquals(5, InternalSystemType.entries.size)
        // Resolvable from string — ShipDesignConverter uses valueOf when emitting
        // InternalSystemSpec for the Keel's HP in Unit 2.
        assertEquals(
            InternalSystemType.KEEL,
            InternalSystemType.valueOf("KEEL"),
        )
    }

    @Test
    fun slotDefinitionRoundTrips() {
        val slot = SlotDefinition(
            id = "hull_0_weapon_0",
            name = "Forward weapon",
            category = SlotCategory.WEAPON,
            vertices = listOf(
                SceneOffset((-5f).sceneUnit, (-5f).sceneUnit),
                SceneOffset(5f.sceneUnit, (-5f).sceneUnit),
                SceneOffset(5f.sceneUnit, 5f.sceneUnit),
                SceneOffset((-5f).sceneUnit, 5f.sceneUnit),
            ),
            weaponMount = WeaponMountDefinition(
                mountPoint = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
                defaultFacing = 1.57f,
                minArc = -0.5f,
                maxArc = 0.5f,
                mountType = MountType.SPINAL,
            ),
        )

        val encoded = json.encodeToString(SlotDefinition.serializer(), slot)
        val decoded = json.decodeFromString(SlotDefinition.serializer(), encoded)

        assertEquals(slot.id, decoded.id)
        assertEquals(SlotCategory.WEAPON, decoded.category)
        assertEquals(4, decoded.vertices.size)
        assertEquals(1.57f, decoded.weaponMount?.defaultFacing)
        assertEquals(-0.5f, decoded.weaponMount?.minArc)
        assertEquals(0.5f, decoded.weaponMount?.maxArc)
        // Spinal-Weapons U3/C4: the mountType discriminator round-trips.
        assertEquals(MountType.SPINAL, decoded.weaponMount?.mountType)
        assertTrue(encoded.contains("\"category\":\"WEAPON\""))
    }

    @Test
    fun weaponMountDefaultsToTurretMountType() {
        // Legacy JSON without a mountType field decodes as a plain turret (default-compatible).
        val legacy = """{"mountPoint":{"x":0.0,"y":0.0}}"""
        val decoded = json.decodeFromString(WeaponMountDefinition.serializer(), legacy)
        assertEquals(MountType.TURRET, decoded.mountType)
    }

    @Test
    fun exteriorAttributesPreserveSlots() {
        val powerSlot = SlotDefinition(
            id = "keel_power",
            name = "Power",
            category = SlotCategory.POWER,
            vertices = listOf(
                SceneOffset((-4f).sceneUnit, (-4f).sceneUnit),
                SceneOffset(4f.sceneUnit, (-4f).sceneUnit),
                SceneOffset(4f.sceneUnit, 4f.sceneUnit),
                SceneOffset((-4f).sceneUnit, 4f.sceneUnit),
            ),
        )
        val itemDef = ItemDefinition(
            id = "keel-with-slot",
            name = "Keel With Slot",
            vertices = emptyList(),
            attributes = ItemAttributes.KeelAttributes(
                armour = SerializableArmourStats(hardness = 1f, density = 1f),
                sizeCategory = "small",
                mass = 20f,
                slots = listOf(powerSlot),
            ),
        )

        val encoded = json.encodeToString(ItemDefinition.serializer(), itemDef)
        val decoded = json.decodeFromString(ItemDefinition.serializer(), encoded)
        val attrs = decoded.attributes as ItemAttributes.KeelAttributes

        assertEquals(1, attrs.slots.size)
        assertEquals("keel_power", attrs.slots.first().id)
        assertEquals(SlotCategory.POWER, attrs.slots.first().category)
    }

    @Test
    fun shipDesignSlotAssignmentsRoundTripByParentId() {
        val assignment = SlotAssignment(
            id = "assign_reactor",
            parentPlacedItemId = "placed-keel",
            slotId = "keel_power",
            mountedItemDefinitionId = "reactor",
            mountedKind = MountedSlotKind.MODULE,
            systemType = "REACTOR",
        )
        val design = ShipDesign(
            name = "slot-assigned",
            placedKeel = PlacedKeel(
                id = "placed-keel",
                itemDefinitionId = "keel-def",
                position = SceneOffset.Zero,
                rotation = 0f.rad,
            ),
            placedHulls = listOf(
                PlacedHullPiece("hull-b", "hull-def", SceneOffset.Zero, 0f.rad),
                PlacedHullPiece("hull-a", "hull-def", SceneOffset.Zero, 0f.rad),
            ),
            slotAssignments = listOf(assignment),
        )

        val decoded = json.decodeFromString(
            ShipDesign.serializer(),
            json.encodeToString(ShipDesign.serializer(), design),
        )

        assertEquals(4, decoded.formatVersion)
        assertEquals("placed-keel", decoded.slotAssignments.single().parentPlacedItemId)
        assertEquals("keel_power", decoded.slotAssignments.single().slotId)
    }
}
