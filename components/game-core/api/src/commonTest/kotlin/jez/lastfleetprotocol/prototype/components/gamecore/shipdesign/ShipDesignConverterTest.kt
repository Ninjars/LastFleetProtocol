package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShipDesignConverterTest {

    private val triangleVertices = listOf(
        SceneOffset(10f.sceneUnit, 0f.sceneUnit),
        SceneOffset((-5f).sceneUnit, 5f.sceneUnit),
        SceneOffset((-5f).sceneUnit, (-5f).sceneUnit),
    )

    private val testGunData = GunData(
        projectileStats = ProjectileStats(
            damage = 15f, armourPiercing = 6f, toHitModifier = 0.15f,
            speed = 200f, lifetimeMs = 4000,
        ),
        aimTolerance = (AngleRadians.TwoPi / 1440f),
        magazineCapacity = 100,
        reloadMilliseconds = 2000,
        shotsPerBurst = 3,
        burstCycleMilliseconds = 100,
        cycleMilliseconds = 700,
    )

    private val turretGuns = mapOf("standard_turret" to testGunData)

    private fun makeHullDef(
        id: String = "hull_def_1",
        slots: List<SlotDefinition> = listOf(
            rectSlot("hull_engine", SlotCategory.PROPULSION, 10f, 0f),
            rectSlot("hull_weapon", SlotCategory.WEAPON, 20f, 0f),
        ),
    ) = ItemDefinition(
        id = id,
        name = "Test Hull",
        vertices = triangleVertices,
        attributes = ItemAttributes.HullAttributes(
            armour = SerializableArmourStats(hardness = 5f, density = 2f),
            sizeCategory = "medium",
            mass = 50f,
            slots = slots,
        ),
    )

    private fun makeKeelDef(
        id: String = "keel_def_1",
        lift: Float = 500f,
        maxHp: Float = 150f,
        shipClass: String = "fighter",
        slots: List<SlotDefinition> = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f)),
    ) = ItemDefinition(
        id = id,
        name = "Test Keel",
        vertices = triangleVertices,
        attributes = ItemAttributes.KeelAttributes(
            armour = SerializableArmourStats(hardness = 3f, density = 1.5f),
            sizeCategory = "medium",
            mass = 40f,
            maxHp = maxHp,
            lift = lift,
            shipClass = shipClass,
            slots = slots,
        ),
    )

    private fun makeEngineDef(id: String = "engine_def_1") = ItemDefinition(
        id = id,
        name = "Main Engine",
        vertices = emptyList(),
        attributes = ItemAttributes.ModuleAttributes(
            systemType = "MAIN_ENGINE",
            maxHp = 80f, density = 4f, mass = 15f,
            forwardThrust = 1200f, lateralThrust = 500f,
            reverseThrust = 500f, angularThrust = 300f,
        ),
    )

    private fun makeReactorDef(id: String = "reactor_def_1") = ItemDefinition(
        id = id,
        name = "Reactor",
        vertices = emptyList(),
        attributes = ItemAttributes.ModuleAttributes(
            systemType = "REACTOR",
            maxHp = 100f, density = 8f, mass = 20f,
        ),
    )

    private fun makeTurretDef(id: String = "turret_def_1") = ItemDefinition(
        id = id,
        name = "Standard Turret",
        vertices = triangleVertices,
        attributes = ItemAttributes.TurretAttributes(
            sizeCategory = "Medium", mass = 5f,
        ),
    )

    private fun defaultPlacedKeel() = PlacedKeel(
        id = "pk1",
        itemDefinitionId = "keel_def_1",
        position = SceneOffset.Zero,
        rotation = 0f.rad,
    )

    private fun rectSlot(
        id: String,
        category: SlotCategory,
        centerX: Float,
        centerY: Float,
        halfSize: Float = 5f,
        weaponMount: WeaponMountDefinition? = null,
    ) = SlotDefinition(
        id = id,
        name = id,
        category = category,
        vertices = listOf(
            SceneOffset((centerX - halfSize).sceneUnit, (centerY - halfSize).sceneUnit),
            SceneOffset((centerX + halfSize).sceneUnit, (centerY - halfSize).sceneUnit),
            SceneOffset((centerX + halfSize).sceneUnit, (centerY + halfSize).sceneUnit),
            SceneOffset((centerX - halfSize).sceneUnit, (centerY + halfSize).sceneUnit),
        ),
        weaponMount = weaponMount,
    )

    private fun minimalDesign(
        keel: PlacedKeel? = defaultPlacedKeel(),
        hulls: List<PlacedHullPiece> = listOf(
            PlacedHullPiece("ph1", "hull_def_1", SceneOffset.Zero, 0f.rad)
        ),
        modules: List<PlacedModule> = listOf(
            PlacedModule("pm1", "reactor_def_1", "REACTOR", SceneOffset.Zero, 0f.rad, parentHullId = "ph1"),
            PlacedModule("pm2", "engine_def_1", "MAIN_ENGINE", SceneOffset.Zero, 0f.rad, parentHullId = "ph1"),
        ),
        turrets: List<PlacedTurret> = listOf(
            PlacedTurret("pt1", "turret_def_1", "standard_turret", SceneOffset.Zero, 0f.rad, parentHullId = "ph1"),
        ),
        itemDefs: List<ItemDefinition> = listOf(
            makeHullDef(), makeKeelDef(), makeReactorDef(), makeEngineDef(), makeTurretDef(),
        ),
        slotAssignments: List<SlotAssignment>? = null,
    ): ShipDesign {
        val defaultAssignments = buildList {
            val keelId = keel?.id
            if (keelId != null) {
                add(
                    SlotAssignment(
                        id = "assign_reactor",
                        parentPlacedItemId = keelId,
                        slotId = "keel_power",
                        mountedItemDefinitionId = "reactor_def_1",
                        mountedKind = MountedSlotKind.MODULE,
                        systemType = "REACTOR",
                    )
                )
            }
            val firstHull = hulls.firstOrNull()
            if (firstHull != null) {
                add(
                    SlotAssignment(
                        id = "assign_engine",
                        parentPlacedItemId = firstHull.id,
                        slotId = "hull_engine",
                        mountedItemDefinitionId = "engine_def_1",
                        mountedKind = MountedSlotKind.MODULE,
                        systemType = "MAIN_ENGINE",
                    )
                )
                add(
                    SlotAssignment(
                        id = "assign_weapon",
                        parentPlacedItemId = firstHull.id,
                        slotId = "hull_weapon",
                        mountedItemDefinitionId = "turret_def_1",
                        mountedKind = MountedSlotKind.WEAPON,
                        turretConfigId = "standard_turret",
                    )
                )
            }
        }
        return ShipDesign(
            name = "Test Ship",
            itemDefinitions = itemDefs,
            placedKeel = keel,
            placedHulls = hulls,
            placedModules = modules,
            placedTurrets = turrets,
            slotAssignments = slotAssignments ?: defaultAssignments,
        )
    }

    @Test
    fun happyPath_minimalDesign_convertsSuccessfully() {
        val result = convertShipDesign(minimalDesign(), turretGuns)
        assertTrue(result.isSuccess, "Conversion should succeed: ${result.exceptionOrNull()}")
        val config = result.getOrThrow()

        // Hulls list now includes the Keel + 1 regular hull piece
        assertEquals(2, config.hulls.size)
        // Internal systems now include KEEL + the 2 modules + the weapon module (U6: turrets are
        // damageable WEAPON systems).
        assertEquals(4, config.internalSystems.size)
        assertEquals(1, config.turretConfigs.size)
        assertTrue(config.movementConfig.forwardThrust > 0f)
        assertTrue(config.totalMass > 0f)
        // Keel shipClass must reach ShipConfig — it defaults to "" on the config, so
        // a dropped propagation line still compiles and silently falls back to the
        // generic radar icon (R5).
        assertEquals("fighter", config.shipClass)
    }

    @Test
    fun damageControl_fieldsFlowFromAttributesToRuntime() {
        // Keel carries the ship-level DC dial; modules carry repair priority (Phase 3 / U8, R10).
        val keel = ItemDefinition(
            id = "keel_def_1",
            name = "Test Keel",
            vertices = triangleVertices,
            attributes = ItemAttributes.KeelAttributes(
                armour = SerializableArmourStats(hardness = 3f, density = 1.5f),
                sizeCategory = "medium",
                mass = 40f,
                maxHp = 150f,
                lift = 500f,
                shipClass = "fighter",
                damageControlTeams = 3,
                repairRatePerSecond = 7.5f,
                slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f)),
            ),
        )
        val reactor = ItemDefinition(
            id = "reactor_def_1",
            name = "Reactor",
            vertices = emptyList(),
            attributes = ItemAttributes.ModuleAttributes(
                systemType = "REACTOR", maxHp = 100f, density = 8f, mass = 20f,
                repairPriority = 100,
            ),
        )
        val design = minimalDesign(
            itemDefs = listOf(makeHullDef(), keel, reactor, makeEngineDef(), makeTurretDef()),
        )

        val config = convertShipDesign(design, turretGuns).getOrThrow()

        assertEquals(3, config.combatStats.damageControlTeams, "DC team count reaches CombatStats")
        assertEquals(7.5f, config.combatStats.repairRatePerSecond, "DC repair rate reaches CombatStats")
        val reactorSpec = config.internalSystems.first { it.type == InternalSystemType.REACTOR }
        assertEquals(100, reactorSpec.repairPriority, "module repair priority reaches the spec")
    }

    @Test
    fun happyPath_multiHull_preservesBothHulls() {
        val design = minimalDesign(
            hulls = listOf(
                PlacedHullPiece("ph1", "hull_def_1", SceneOffset.Zero, 0f.rad),
                PlacedHullPiece("ph2", "hull_def_1", SceneOffset(20f.sceneUnit, 0f.sceneUnit), 0f.rad),
            ),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        // Keel + 2 hull pieces = 3 hulls
        assertEquals(3, config.hulls.size)
    }

    @Test
    fun happyPath_hullTransformApplied() {
        val design = minimalDesign(
            hulls = listOf(
                PlacedHullPiece(
                    id = "ph1",
                    itemDefinitionId = "hull_def_1",
                    position = SceneOffset(10f.sceneUnit, 20f.sceneUnit),
                    rotation = 0f.rad,
                ),
            ),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        // The hull piece is hulls[1] — hulls[0] is the Keel.
        val hull = config.hulls[1]

        // First vertex (10, 0) + position offset (10, 20) = (20, 20)
        assertEquals(20f, hull.vertices.first().x.raw, 0.01f)
        assertEquals(20f, hull.vertices.first().y.raw, 0.01f)
    }

    @Test
    fun happyPath_hullRotationTransform() {
        val design = minimalDesign(
            hulls = listOf(
                PlacedHullPiece(
                    id = "ph1",
                    itemDefinitionId = "hull_def_1",
                    position = SceneOffset.Zero,
                    rotation = (PI.toFloat() / 2f).rad,
                ),
            ),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        val noseVertex = config.hulls[1].vertices.first() // hulls[0] is the Keel

        assertEquals(0f, noseVertex.x.raw, 0.1f)
        assertEquals(10f, noseVertex.y.raw, 0.1f)
    }

    @Test
    fun happyPath_movementConfigMatchesStatsCore() {
        val config = convertShipDesign(minimalDesign(), turretGuns).getOrThrow()

        assertEquals(1200f, config.movementConfig.forwardThrust)
        assertEquals(500f, config.movementConfig.lateralThrust)
        assertEquals(500f, config.movementConfig.reverseThrust)
        assertEquals(300f, config.movementConfig.angularThrust)
    }

    @Test
    fun happyPath_turretOffsetFromWeaponSlotMount() {
        val weaponSlot = rectSlot(
            id = "hull_weapon",
            category = SlotCategory.WEAPON,
            centerX = 20f,
            centerY = 0f,
            weaponMount = WeaponMountDefinition(
                mountPoint = SceneOffset(0f.sceneUnit, (-45f).sceneUnit),
            ),
        )
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef(slots = listOf(rectSlot("hull_engine", SlotCategory.PROPULSION, 10f, 0f), weaponSlot)),
                makeKeelDef(),
                makeReactorDef(),
                makeEngineDef(),
                makeTurretDef(),
            ),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        assertEquals(0f, config.turretConfigs.first().offsetX)
        assertEquals(-45f, config.turretConfigs.first().offsetY)
    }

    @Test
    fun errorPath_noKeel_fails() {
        // Slice B: placedKeel is required. A design with no Keel produces Result.failure.
        val result = convertShipDesign(minimalDesign(keel = null), turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("no Keel") == true)
    }

    @Test
    fun errorPath_noKeelDefinition_fails() {
        // PlacedKeel references a missing itemDefinitionId.
        val design = minimalDesign(
            keel = PlacedKeel("pk1", "MISSING_KEEL_ID", SceneOffset.Zero, 0f.rad),
        )
        val result = convertShipDesign(design, turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("MISSING_KEEL_ID") == true)
    }

    @Test
    fun errorPath_keelPointsAtNonKeelDefinition_fails() {
        // The PlacedKeel's itemDefinitionId resolves to a HullAttributes, not KeelAttributes.
        val design = minimalDesign(
            keel = PlacedKeel("pk1", "hull_def_1", SceneOffset.Zero, 0f.rad),
        )
        val result = convertShipDesign(design, turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("not a keel type") == true)
    }

    @Test
    fun errorPath_unknownSystemType_fails() {
        val plasmaSlot = rectSlot("plasma_slot", SlotCategory.PROPULSION, 0f, 0f)
        val unknownDef = ItemDefinition(
            id = "plasma_def", name = "Plasma Core", vertices = emptyList(),
            attributes = ItemAttributes.ModuleAttributes(
                systemType = "PLASMA_CORE", maxHp = 100f, density = 8f, mass = 20f,
            ),
        )
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef(slots = listOf(plasmaSlot)),
                makeKeelDef(),
                makeReactorDef(),
                unknownDef,
            ),
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_plasma", "ph1", "plasma_slot", "plasma_def", MountedSlotKind.MODULE, "PLASMA_CORE"),
            ),
        )
        val result = convertShipDesign(design, turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("PLASMA_CORE") == true)
    }

    @Test
    fun multiInstance_duplicateModuleType_succeeds_asDistinctInstances() {
        // U6 (R6): systems are instance-keyed, so two engines are two independent damageable
        // modules — the old "one module per type" rejection is gone. Each carries its assignment id.
        val hull = makeHullDef(
            slots = listOf(
                rectSlot("hull_engine", SlotCategory.PROPULSION, 10f, 0f),
                rectSlot("hull_engine_2", SlotCategory.PROPULSION, -10f, 0f),
            ),
        )
        val design = minimalDesign(
            itemDefs = listOf(hull, makeKeelDef(), makeReactorDef(), makeEngineDef(), makeTurretDef()),
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_engine", "ph1", "hull_engine", "engine_def_1", MountedSlotKind.MODULE, "MAIN_ENGINE"),
                SlotAssignment("assign_engine_2", "ph1", "hull_engine_2", "engine_def_1", MountedSlotKind.MODULE, "MAIN_ENGINE"),
            ),
        )

        val config = convertShipDesign(design, turretGuns).getOrThrow()

        val engines = config.internalSystems.filter { it.type == InternalSystemType.MAIN_ENGINE }
        assertEquals(2, engines.size, "both engines are tracked as distinct instances")
        assertEquals(
            setOf("assign_engine", "assign_engine_2"),
            engines.map { it.id }.toSet(),
            "each engine instance carries its originating assignment id",
        )
    }

    @Test
    fun errorPath_multipleReactors_fails_onExactlyOneInvariant() {
        // The one structural invariant kept through U6: exactly one keel-mounted reactor.
        val secondPowerSlot = rectSlot("keel_power_2", SlotCategory.POWER, 10f, 0f)
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef(),
                makeKeelDef(slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f), secondPowerSlot)),
                makeReactorDef(),
                makeEngineDef(),
                makeTurretDef(),
            ),
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_reactor_2", "pk1", "keel_power_2", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
            ),
        )
        val result = convertShipDesign(design, turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("exactly one") == true)
    }

    @Test
    fun errorPath_unknownTurretGunId_fails() {
        val design = minimalDesign(
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_weapon", "ph1", "hull_weapon", "turret_def_1", MountedSlotKind.WEAPON, turretConfigId = "nonexistent_gun"),
            ),
        )
        val result = convertShipDesign(design, turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("nonexistent_gun") == true)
    }

    @Test
    fun errorPath_unknownHullItemDefinitionId_fails() {
        val design = minimalDesign(
            hulls = listOf(
                PlacedHullPiece("ph1", "MISSING_ID", SceneOffset.Zero, 0f.rad),
            ),
        )
        val result = convertShipDesign(design, turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("MISSING_ID") == true)
    }

    @Test
    fun errorPath_v4DesignWithoutSlotAssignments_fails() {
        val design = minimalDesign(slotAssignments = emptyList())
        val result = convertShipDesign(design, turretGuns)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("POWER") == true)
        assertTrue(result.exceptionOrNull()?.message?.contains("REACTOR") == true)
    }

    @Test
    fun edgeCase_zeroRegularHulls_succeeds() {
        val design = minimalDesign(
            hulls = emptyList(),
            itemDefs = listOf(makeKeelDef(), makeReactorDef()),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        assertEquals(1, config.hulls.size) // just the Keel
    }

    @Test
    fun edgeCase_defaultEvasionModifier() {
        val config = convertShipDesign(minimalDesign(), turretGuns, defaultEvasionModifier = 0.5f).getOrThrow()
        assertEquals(0.5f, config.combatStats.evasionModifier)
    }

    @Test
    fun happyPath_keelEmitsInternalSystemSpec() {
        val config = convertShipDesign(minimalDesign(), turretGuns).getOrThrow()
        val keelSpec = config.internalSystems.firstOrNull { it.type == InternalSystemType.KEEL }
        assertNotNull(keelSpec, "Converter must emit a KEEL InternalSystemSpec")
        // maxHp reads from the authored KeelAttributes.maxHp
        assertEquals(150f, keelSpec.maxHp)
        assertEquals(40f, keelSpec.mass)
    }

    @Test
    fun happyPath_keelAppearsAsFirstHull() {
        // The converter emits the Keel as hulls[0] so runtime code (HullCollider,
        // rendering) treats it as a hull piece.
        val config = convertShipDesign(minimalDesign(), turretGuns).getOrThrow()
        // The Keel triangle vertices should be present at hulls[0].
        assertEquals(3, config.hulls[0].vertices.size)
        assertEquals(10f, config.hulls[0].vertices[0].x.raw, 0.01f)
    }

    @Test
    fun happyPath_keelContributesToDrag() {
        // A Keel's drag modifier affects the final drag coefficient — swapping a Keel
        // with high modifiers for one with low modifiers lowers terminal velocity.
        val lowDragKeel = ItemDefinition(
            id = "keel_low_drag",
            name = "Low drag Keel",
            vertices = triangleVertices,
            attributes = ItemAttributes.KeelAttributes(
                armour = SerializableArmourStats(hardness = 3f, density = 1.5f),
                sizeCategory = "medium",
                mass = 40f,
                forwardDragModifier = 0.5f,
                lift = 500f,
                maxHp = 150f,
                shipClass = "fighter",
                slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f)),
            ),
        )
        val highDragKeel = ItemDefinition(
            id = "keel_high_drag",
            name = "High drag Keel",
            vertices = triangleVertices,
            attributes = ItemAttributes.KeelAttributes(
                armour = SerializableArmourStats(hardness = 3f, density = 1.5f),
                sizeCategory = "medium",
                mass = 40f,
                forwardDragModifier = 2.0f,
                lift = 500f,
                maxHp = 150f,
                shipClass = "fighter",
                slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f)),
            ),
        )

        val lowConfig = convertShipDesign(
            minimalDesign(
                keel = PlacedKeel("pk", "keel_low_drag", SceneOffset.Zero, 0f.rad),
                itemDefs = listOf(makeHullDef(), lowDragKeel, makeReactorDef(), makeEngineDef(), makeTurretDef()),
            ),
            turretGuns,
        ).getOrThrow()
        val highConfig = convertShipDesign(
            minimalDesign(
                keel = PlacedKeel("pk", "keel_high_drag", SceneOffset.Zero, 0f.rad),
                itemDefs = listOf(makeHullDef(), highDragKeel, makeReactorDef(), makeEngineDef(), makeTurretDef()),
            ),
            turretGuns,
        ).getOrThrow()

        assertTrue(
            lowConfig.movementConfig.forwardDragCoeff < highConfig.movementConfig.forwardDragCoeff,
            "Keel with lower forward drag modifier should produce lower drag coefficient: " +
                "low=${lowConfig.movementConfig.forwardDragCoeff} vs high=${highConfig.movementConfig.forwardDragCoeff}"
        )
    }

    @Test
    fun edgeCase_minimalKeelOnlyShip_converts() {
        // The smallest representable v4 ship still needs a Keel POWER slot and Reactor assignment.
        val powerSlot = rectSlot("tiny_power", SlotCategory.POWER, 0f, 0f)
        val tinyKeel = ItemDefinition(
            id = "tiny_keel",
            name = "Tiny Keel",
            vertices = triangleVertices,
            attributes = ItemAttributes.KeelAttributes(
                armour = SerializableArmourStats(hardness = 1f, density = 1f),
                sizeCategory = "small",
                mass = 0.5f,
                lift = 1f,
                maxHp = 10f,
                slots = listOf(powerSlot),
            ),
        )
        val design = ShipDesign(
            name = "Minimal",
            itemDefinitions = listOf(tinyKeel, makeReactorDef()),
            placedKeel = PlacedKeel("pk", "tiny_keel", SceneOffset.Zero, 0f.rad),
            placedHulls = emptyList(),
            placedModules = emptyList(),
            placedTurrets = emptyList(),
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk", "tiny_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
            ),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        assertEquals(1, config.hulls.size)
        assertEquals(2, config.internalSystems.size)
        assertEquals(InternalSystemType.KEEL, config.internalSystems.first().type)
    }

    @Test
    fun roundTripConversionAfterSerialization() {
        // Cover Unit 2's integration: a ShipDesign constructed from a serialization
        // round-trip still converts cleanly.
        val design = minimalDesign()
        val encoded = kotlinx.serialization.json.Json.encodeToString(ShipDesign.serializer(), design)
        val decoded = kotlinx.serialization.json.Json.decodeFromString(ShipDesign.serializer(), encoded)
        val config = convertShipDesign(decoded, turretGuns).getOrThrow()

        // KEEL is slotted into internalSystems from the round-tripped design
        assertNotNull(config.internalSystems.firstOrNull { it.type == InternalSystemType.KEEL })
    }

    @Test
    fun happyPath_slotAssignments_emitSystemBoundsAndTurretMount() {
        val powerSlot = rectSlot("keel_power", SlotCategory.POWER, 0f, 0f)
        val engineSlot = rectSlot("hull_engine", SlotCategory.PROPULSION, 10f, 0f)
        val commandSlot = rectSlot("hull_command", SlotCategory.COMMAND, 0f, 10f)
        val weaponSlot = rectSlot(
            id = "hull_weapon",
            category = SlotCategory.WEAPON,
            centerX = 20f,
            centerY = 0f,
            weaponMount = WeaponMountDefinition(
                mountPoint = SceneOffset(25f.sceneUnit, 0f.sceneUnit),
                defaultFacing = 0f,
                minArc = -0.5f,
                maxArc = 0.5f,
            ),
        )
        val hullWithSlots = makeHullDef().copy(
            attributes = (makeHullDef().attributes as ItemAttributes.HullAttributes).copy(
                slots = listOf(engineSlot, commandSlot, weaponSlot),
            ),
        )
        val design = minimalDesign(
            itemDefs = listOf(
                hullWithSlots,
                makeKeelDef(slots = listOf(powerSlot)),
                makeReactorDef(),
                makeEngineDef(),
                ItemDefinition(
                    id = "bridge_def_1",
                    name = "Bridge",
                    vertices = emptyList(),
                    attributes = ItemAttributes.ModuleAttributes(
                        systemType = "BRIDGE",
                        maxHp = 60f,
                        density = 3f,
                        mass = 10f,
                    ),
                ),
                makeTurretDef(),
            ),
            modules = emptyList(),
            turrets = emptyList(),
        ).copy(
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_engine", "ph1", "hull_engine", "engine_def_1", MountedSlotKind.MODULE, "MAIN_ENGINE"),
                SlotAssignment("assign_bridge", "ph1", "hull_command", "bridge_def_1", MountedSlotKind.MODULE, "BRIDGE"),
                SlotAssignment("assign_weapon", "ph1", "hull_weapon", "turret_def_1", MountedSlotKind.WEAPON, turretConfigId = "standard_turret"),
            ),
        )

        val config = convertShipDesign(design, turretGuns).getOrThrow()

        // KEEL + reactor + engine + bridge + the weapon module (U6).
        assertEquals(5, config.internalSystems.size)
        val reactor = config.internalSystems.first { it.type == InternalSystemType.REACTOR }
        assertEquals("keel_power", reactor.slotId)
        assertEquals("pk1", reactor.parentPlacedItemId)
        assertEquals("assign_reactor", reactor.id)
        assertEquals(4, reactor.bounds.size)
        val engine = config.internalSystems.first { it.type == InternalSystemType.MAIN_ENGINE }
        assertEquals("hull_engine", engine.slotId)
        assertEquals(1200f, config.movementConfig.forwardThrust)
        // U6: the weapon is a WEAPON system sharing the assignment id, carrying slot bounds, and the
        // TurretConfig links back to it via systemId.
        val weapon = config.internalSystems.first { it.type == InternalSystemType.WEAPON }
        assertEquals("assign_weapon", weapon.id)
        assertEquals("hull_weapon", weapon.slotId)
        assertEquals(4, weapon.bounds.size)
        assertEquals(1, config.turretConfigs.size)
        assertEquals("assign_weapon", config.turretConfigs.first().systemId)
        assertEquals(25f, config.turretConfigs.first().offsetX, 0.01f)
        assertEquals(0f, config.turretConfigs.first().offsetY, 0.01f)
        // Spinal-Weapons U1 (R1): the authored arc threads through to the runtime TurretConfig.
        // No mirror / no rotation on this hull placement → values pass through unchanged.
        assertEquals(0f, config.turretConfigs.first().defaultFacing, 0.001f)
        assertEquals(-0.5f, config.turretConfigs.first().minArc!!, 0.001f)
        assertEquals(0.5f, config.turretConfigs.first().maxArc!!, 0.001f)
    }

    @Test
    fun mirroredSlot_transformsFacingAndSwapsArcEdges() {
        // Spinal-Weapons U1 (R1): a mirrored hull placement must reorient the mount's facing and
        // arc the same way the mount point is transformed, or a mirrored weapon aims the wrong way.
        // Use an *asymmetric* arc so the mirror's negate-and-swap is observable.
        val powerSlot = rectSlot("keel_power", SlotCategory.POWER, 0f, 0f)
        val engineSlot = rectSlot("hull_engine", SlotCategory.PROPULSION, 10f, 0f)
        val weaponSlot = rectSlot(
            id = "hull_weapon",
            category = SlotCategory.WEAPON,
            centerX = 20f,
            centerY = 0f,
            weaponMount = WeaponMountDefinition(
                mountPoint = SceneOffset(25f.sceneUnit, 0f.sceneUnit),
                defaultFacing = 0f,
                minArc = -0.2f,
                maxArc = 0.5f,
            ),
        )
        val hullWithSlots = makeHullDef().copy(
            attributes = (makeHullDef().attributes as ItemAttributes.HullAttributes).copy(
                slots = listOf(engineSlot, weaponSlot),
            ),
        )
        val design = minimalDesign(
            hulls = listOf(PlacedHullPiece("ph1", "hull_def_1", SceneOffset.Zero, 0f.rad, mirrorX = true)),
            itemDefs = listOf(hullWithSlots, makeKeelDef(slots = listOf(powerSlot)), makeReactorDef(), makeEngineDef(), makeTurretDef()),
        )

        val turret = convertShipDesign(design, turretGuns).getOrThrow().turretConfigs.first()

        // mirrorX (x→−x) reflects a forward facing (0) to π; the arc edges swap and negate:
        // [−0.2, 0.5] → [−0.5, 0.2].
        assertEquals(kotlin.math.PI.toFloat(), turret.defaultFacing, 0.001f)
        assertEquals(-0.5f, turret.minArc!!, 0.001f)
        assertEquals(0.2f, turret.maxArc!!, 0.001f)
        // The mount point mirrors too — proving facing and position share one transform.
        assertEquals(-25f, turret.offsetX, 0.01f)
    }

    // --- Unit 4: coordinate-space reconciliation into the class-rectangle frame (KTD3) ---

    /**
     * A keel POWER slot whose polygon is exactly the authored hull bounding box
     * (`triangleVertices` spans x∈[-5,10], y∈[-5,5]). After reconciliation this must map to the
     * class rectangle's own corners — proving module `bounds` and the collision frame agree.
     */
    private fun hullSpanningKeel() = makeKeelDef(
        slots = listOf(
            SlotDefinition(
                id = "keel_power",
                name = "keel_power",
                category = SlotCategory.POWER,
                vertices = listOf(
                    SceneOffset(10f.sceneUnit, (-5f).sceneUnit),
                    SceneOffset(10f.sceneUnit, 5f.sceneUnit),
                    SceneOffset((-5f).sceneUnit, 5f.sceneUnit),
                    SceneOffset((-5f).sceneUnit, (-5f).sceneUnit),
                ),
            ),
        ),
    )

    private fun List<SceneOffset>.extentX() = maxOf { it.x.raw } - minOf { it.x.raw }
    private fun List<SceneOffset>.extentY() = maxOf { it.y.raw } - minOf { it.y.raw }

    @Test
    fun u4_reconcile_fitsClassLength_uniformly_preservingAspectRatio() {
        // The authored hull bbox is x∈[-5,10] (extent 15), y∈[-5,5] (extent 10); aspect 10/15.
        // A keel slot spanning that bbox must reconcile to the class LENGTH (fighter 25) with the
        // SAME uniform scale on both axes — real-scaled geometry, not an anisotropic squash into
        // the thin 25×5 rectangle.
        val design = minimalDesign(
            itemDefs = listOf(makeHullDef(), hullSpanningKeel(), makeReactorDef(), makeEngineDef(), makeTurretDef()),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        val bounds = config.internalSystems.first { it.type == InternalSystemType.REACTOR }.bounds

        assertEquals(25f, bounds.extentX(), 0.01f, "length fits the fighter class length")
        // Uniform scale ⇒ aspect ratio of the authored bbox (10/15) is preserved, NOT flattened to
        // the rectangle's 5/25.
        assertEquals(10f / 15f, bounds.extentY() / bounds.extentX(), 0.001f, "aspect preserved (uniform)")
    }

    @Test
    fun u4_reconcile_centresHullOnOrigin() {
        val design = minimalDesign(
            itemDefs = listOf(makeHullDef(), hullSpanningKeel(), makeReactorDef(), makeEngineDef(), makeTurretDef()),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        val bounds = config.internalSystems.first { it.type == InternalSystemType.REACTOR }.bounds

        assertEquals(0f, bounds.map { it.x.raw }.average().toFloat(), 0.01f, "hull-spanning bounds centre on origin X")
        assertEquals(0f, bounds.map { it.y.raw }.average().toFloat(), 0.01f, "hull-spanning bounds centre on origin Y")
    }

    @Test
    fun u4_reconciledBounds_preserveForeAftOrdering() {
        // The engine slot is authored forward of the keel-mounted reactor; reconciliation must keep
        // that relative placement (centroid ordering along +X forward).
        val config = convertShipDesign(minimalDesign(), turretGuns).getOrThrow()
        val reactorCx = config.internalSystems.first { it.type == InternalSystemType.REACTOR }
            .bounds.map { it.x.raw }.average()
        val engineCx = config.internalSystems.first { it.type == InternalSystemType.MAIN_ENGINE }
            .bounds.map { it.x.raw }.average()

        assertTrue(engineCx > reactorCx, "engine ($engineCx) must stay forward of reactor ($reactorCx)")
    }

    @Test
    fun u4_largerShipClass_scalesByLength_uniformly() {
        // Same authored geometry, a cruiser keel: the length fits the cruiser nominal length (200),
        // and the uniform scale still preserves the authored aspect — the frame is per-class but
        // never anisotropic.
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef(),
                hullSpanningKeel().let { keel ->
                    keel.copy(attributes = (keel.attributes as ItemAttributes.KeelAttributes).copy(shipClass = "cruiser"))
                },
                makeReactorDef(), makeEngineDef(), makeTurretDef(),
            ),
        )
        val config = convertShipDesign(design, turretGuns).getOrThrow()
        val bounds = config.internalSystems.first { it.type == InternalSystemType.REACTOR }.bounds

        assertEquals(200f, bounds.extentX(), 0.01f, "length fits the cruiser class length")
        assertEquals(10f / 15f, bounds.extentY() / bounds.extentX(), 0.001f, "aspect still preserved (uniform)")
    }

    @Test
    fun errorPath_slotAssignmentMissingPowerReactor_fails() {
        val weaponSlot = rectSlot("weapon", SlotCategory.WEAPON, 0f, 0f)
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef().copy(
                    attributes = (makeHullDef().attributes as ItemAttributes.HullAttributes).copy(slots = listOf(weaponSlot)),
                ),
                makeKeelDef(slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f))),
                makeTurretDef(),
            ),
            modules = emptyList(),
            turrets = emptyList(),
        ).copy(
            slotAssignments = listOf(
                SlotAssignment("assign_weapon", "ph1", "weapon", "turret_def_1", MountedSlotKind.WEAPON, turretConfigId = "standard_turret"),
            ),
        )

        val result = convertShipDesign(design, turretGuns)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("POWER") == true)
        assertTrue(result.exceptionOrNull()?.message?.contains("REACTOR") == true)
    }

    @Test
    fun errorPath_slotAssignmentMissingParentAndSlotIdsAreActionable() {
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef(),
                makeKeelDef(slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f))),
                makeReactorDef(),
            ),
            modules = emptyList(),
            turrets = emptyList(),
        ).copy(
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "missing-parent", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
            ),
        )

        val result = convertShipDesign(design, turretGuns)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("assign_reactor") == true)
        assertTrue(result.exceptionOrNull()?.message?.contains("missing-parent") == true)
    }

    @Test
    fun errorPath_weaponAssignmentWithoutTurretGunIdFails() {
        val weaponSlot = rectSlot("weapon", SlotCategory.WEAPON, 0f, 0f)
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef().copy(
                    attributes = (makeHullDef().attributes as ItemAttributes.HullAttributes).copy(slots = listOf(weaponSlot)),
                ),
                makeKeelDef(slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f))),
                makeReactorDef(),
                makeTurretDef(),
            ),
            modules = emptyList(),
            turrets = emptyList(),
        ).copy(
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_weapon", "ph1", "weapon", "turret_def_1", MountedSlotKind.WEAPON),
            ),
        )

        val result = convertShipDesign(design, turretGuns)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("turretConfigId") == true)
    }

    @Test
    fun errorPath_weaponAssignmentMountedItemMustBeTurret() {
        val weaponSlot = rectSlot("weapon", SlotCategory.WEAPON, 0f, 0f)
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef(slots = listOf(weaponSlot)),
                makeKeelDef(slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f))),
                makeReactorDef(),
                makeEngineDef(),
            ),
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_weapon", "ph1", "weapon", "engine_def_1", MountedSlotKind.WEAPON, turretConfigId = "standard_turret"),
            ),
        )

        val result = convertShipDesign(design, turretGuns)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("assign_weapon") == true)
        assertTrue(result.exceptionOrNull()?.message?.contains("not a turret") == true)
    }

    @Test
    fun errorPath_duplicateSlotAssignmentFails() {
        val design = minimalDesign(
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_engine", "ph1", "hull_engine", "engine_def_1", MountedSlotKind.MODULE, "MAIN_ENGINE"),
                SlotAssignment("assign_engine_duplicate", "ph1", "hull_engine", "engine_def_1", MountedSlotKind.MODULE, "MAIN_ENGINE"),
            ),
        )

        val result = convertShipDesign(design, turretGuns)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("assign_engine_duplicate") == true)
        assertTrue(result.exceptionOrNull()?.message?.contains("duplicates slot") == true)
    }

    @Test
    fun errorPath_duplicateSlotIdFailsBeforeSlotMapCollapse() {
        val duplicatePowerSlot = rectSlot("keel_power", SlotCategory.POWER, 10f, 0f)
        val design = minimalDesign(
            itemDefs = listOf(
                makeHullDef(),
                makeKeelDef(slots = listOf(rectSlot("keel_power", SlotCategory.POWER, 0f, 0f), duplicatePowerSlot)),
                makeReactorDef(),
                makeEngineDef(),
                makeTurretDef(),
            ),
        )

        val result = convertShipDesign(design, turretGuns)

        assertTrue(result.isFailure)
        val error = assertIs<ShipDesignLoadError.DuplicateSlotId>(result.exceptionOrNull())
        assertEquals("keel_power", error.slotId)
        assertEquals("pk1", error.parentPlacedItemId)
    }

    @Test
    fun errorPath_assignmentSystemTypeMustMatchMountedModule() {
        val design = minimalDesign(
            slotAssignments = listOf(
                SlotAssignment("assign_reactor", "pk1", "keel_power", "reactor_def_1", MountedSlotKind.MODULE, "REACTOR"),
                SlotAssignment("assign_engine", "ph1", "hull_engine", "reactor_def_1", MountedSlotKind.MODULE, "MAIN_ENGINE"),
            ),
        )

        val result = convertShipDesign(design, turretGuns)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("assign_engine") == true)
        assertTrue(result.exceptionOrNull()?.message?.contains("declares systemType") == true)
    }
}
