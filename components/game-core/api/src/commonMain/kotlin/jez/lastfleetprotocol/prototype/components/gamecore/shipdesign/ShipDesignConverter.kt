package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import com.pandulapeter.kubriko.helpers.extensions.cos
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.helpers.extensions.sin
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullBounds
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.hullBoundsForClass
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ShipConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import jez.lastfleetprotocol.prototype.components.gamecore.stats.calculateShipStats

/**
 * Converts a [ShipDesign] to a runtime [ShipConfig].
 *
 * This is a pure function with no side effects. All required data (item definitions,
 * turret gun specs) must be provided as parameters. Failures are returned as
 * descriptive [Result.failure] values, not thrown exceptions.
 *
 * Constraints enforced:
 * - A [ShipDesign.placedKeel] is required (Slice B: exactly-one Keel per ship).
 * - At most one module per [InternalSystemType] (multi-module-per-type rejected in v1).
 * - All module `systemType` strings must map to a known [InternalSystemType] enum value.
 * - All turret `turretConfigId` values must resolve in the provided [turretGuns] map.
 *
 * Callers that process many designs should destructure the returned `Result` rather
 * than calling `.getOrThrow()` — the combat-load path uses a Result-loop so a single
 * failure doesn't abort the whole scene setup. See Slice B plan Unit 4.
 */
fun convertShipDesign(
    design: ShipDesign,
    turretGuns: Map<String, GunData>,
    defaultEvasionModifier: Float = 1.0f,
): Result<ShipConfig> {
    if (design.formatVersion != ShipDesign.CURRENT_VERSION) {
        return Result.failure(
            ShipDesignLoadError.UnsupportedFormat(
                source = "runtime conversion",
                designName = design.name,
                actualVersion = design.formatVersion,
                supportedVersion = ShipDesign.CURRENT_VERSION,
            )
        )
    }

    val itemDefsById = design.itemDefinitions.associateBy { it.id }

    // --- Keel conversion (required) ---
    val placedKeel = design.placedKeel
        ?: return Result.failure(
            IllegalArgumentException(
                "Ship design '${design.name}' has no Keel — every ship requires exactly one"
            )
        )
    val keelItemDef = itemDefsById[placedKeel.itemDefinitionId]
        ?: return Result.failure(
            IllegalArgumentException(
                "Keel '${placedKeel.id}' references unknown item definition '${placedKeel.itemDefinitionId}'"
            )
        )
    val keelAttrs = keelItemDef.attributes as? ItemAttributes.KeelAttributes
        ?: return Result.failure(
            IllegalArgumentException(
                "Item definition '${placedKeel.itemDefinitionId}' is not a keel type"
            )
        )
    keelAttrs.slots.firstDuplicateId()?.let { duplicateSlotId ->
        return Result.failure(
            ShipDesignLoadError.DuplicateSlotId(
                source = "runtime conversion",
                designName = design.name,
                parentPlacedItemId = placedKeel.id,
                itemDefinitionId = placedKeel.itemDefinitionId,
                slotId = duplicateSlotId,
            )
        )
    }

    val hulls = mutableListOf<HullDefinition>()
    val exteriorParts = mutableMapOf<String, ResolvedExteriorPart>()

    // Emit the Keel as a hull piece — it participates in geometry, collision, and drag
    // like any other placed hull piece.
    val transformedKeelVertices = keelItemDef.vertices.map { transformVertex(it, placedKeel) }
    hulls.add(
        HullDefinition(
            vertices = transformedKeelVertices,
            armour = keelAttrs.armour.toArmourStats(),
            mass = keelAttrs.mass,
        )
    )
    exteriorParts[placedKeel.id] = ResolvedExteriorPart(
        placed = placedKeel,
        slots = keelAttrs.slots.associateBy { it.id },
        transformedSlots = keelAttrs.slots.associate { slot ->
            slot.id to slot.vertices.map { transformVertex(it, placedKeel) }
        },
    )

    // --- Additional hull pieces (optional post-Keel) ---
    for (placed in design.placedHulls) {
        val itemDef = itemDefsById[placed.itemDefinitionId]
            ?: return Result.failure(
                IllegalArgumentException(
                    "Hull piece '${placed.id}' references unknown item definition '${placed.itemDefinitionId}'"
                )
            )
        val attrs = itemDef.attributes as? ItemAttributes.HullAttributes
            ?: return Result.failure(
                IllegalArgumentException(
                    "Item definition '${placed.itemDefinitionId}' is not a hull type"
                )
            )
        attrs.slots.firstDuplicateId()?.let { duplicateSlotId ->
            return Result.failure(
                ShipDesignLoadError.DuplicateSlotId(
                    source = "runtime conversion",
                    designName = design.name,
                    parentPlacedItemId = placed.id,
                    itemDefinitionId = placed.itemDefinitionId,
                    slotId = duplicateSlotId,
                )
            )
        }

        val transformedVertices = itemDef.vertices.map { vertex ->
            transformVertex(vertex, placed)
        }

        hulls.add(
            HullDefinition(
                vertices = transformedVertices,
                armour = attrs.armour.toArmourStats(),
                mass = attrs.mass,
            )
        )
        exteriorParts[placed.id] = ResolvedExteriorPart(
            placed = placed,
            slots = attrs.slots.associateBy { it.id },
            transformedSlots = attrs.slots.associate { slot ->
                slot.id to slot.vertices.map { transformVertex(it, placed) }
            },
        )
    }

    // --- Module conversion ---
    val internalSystems = mutableListOf<InternalSystemSpec>()

    // Coordinate-space reconciliation (Phase 3 Unit 4, KTD3 — faithful per-piece polygons): the
    // slot/keel polygons are authored in the old ~100×100 close-in frame. Reconcile every module
    // `bounds` into the canonical ship-geometry frame here — a uniform (real-scaled) map derived
    // from the authored hull extent, fitting the nominal class length and preserving true
    // proportions + fore/aft·port/starboard layout — so a hit point and a bounds-overlap test agree
    // on which module is where. `bounds` is dormant until U7 consumes it, so this is pure
    // infrastructure with no runtime effect yet; switching the live collider + turret mounts into
    // this frame lands in U6/U7 (see KTD3 staging note).
    val toClassFrame = classFrameReconciler(
        authoredGeometry = hulls.flatMap { it.vertices },
        target = hullBoundsForClass(keelAttrs.shipClass),
    )

    // Slice B: Keel is tracked as an internal system (KEEL) with its own HP. Damage
    // routing in Unit 3 promotes it to the side-arc primary.
    internalSystems.add(
        InternalSystemSpec(
            type = InternalSystemType.KEEL,
            maxHp = keelAttrs.maxHp,
            density = keelAttrs.armour.density,
            mass = keelAttrs.mass,
            bounds = transformedKeelVertices.map(toClassFrame),
        )
    )

    val turretConfigs = mutableListOf<TurretConfig>()
    val assignedPowerReactors = mutableListOf<SlotAssignment>()
    val assignedSystemTypes = mutableSetOf<InternalSystemType>()
    val occupiedSlots = mutableSetOf<Pair<String, String>>()

    for (assignment in design.slotAssignments) {
        val slotKey = assignment.parentPlacedItemId to assignment.slotId
        if (!occupiedSlots.add(slotKey)) {
            return Result.failure(
                IllegalArgumentException(
                    "Ship design '${design.name}' assignment '${assignment.id}' duplicates slot '${assignment.slotId}' on parent '${assignment.parentPlacedItemId}'"
                )
            )
        }
        val parent = exteriorParts[assignment.parentPlacedItemId]
            ?: return Result.failure(
                IllegalArgumentException(
                    "Ship design '${design.name}' assignment '${assignment.id}' references missing parentPlacedItemId '${assignment.parentPlacedItemId}'"
                )
            )
        val slot = parent.slots[assignment.slotId]
            ?: return Result.failure(
                IllegalArgumentException(
                    "Ship design '${design.name}' assignment '${assignment.id}' references missing slot '${assignment.slotId}' on parent '${assignment.parentPlacedItemId}'"
                )
            )
        val slotBounds = parent.transformedSlots[assignment.slotId].orEmpty()
        val mountedItemDef = itemDefsById[assignment.mountedItemDefinitionId]
            ?: return Result.failure(
                IllegalArgumentException(
                    "Ship design '${design.name}' assignment '${assignment.id}' slot '${assignment.slotId}' references unknown mounted item '${assignment.mountedItemDefinitionId}'"
                )
            )

        when (assignment.mountedKind) {
            MountedSlotKind.MODULE -> {
                val attrs = mountedItemDef.attributes as? ItemAttributes.ModuleAttributes
                    ?: return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' mounted item '${assignment.mountedItemDefinitionId}' is not a module"
                        )
                    )
                val typeString = attrs.systemType
                if (assignment.systemType != null && assignment.systemType != typeString) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' declares systemType '${assignment.systemType}' but mounted item '${assignment.mountedItemDefinitionId}' is '$typeString'"
                        )
                    )
                }
                val enumType = parseSystemType(typeString) ?: return Result.failure(
                    IllegalArgumentException("Unknown module systemType '$typeString' in ship design '${design.name}' assignment '${assignment.id}'")
                )
                if (!slot.category.accepts(enumType)) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' mounts '$enumType' into incompatible '${slot.category}' slot '${slot.id}'"
                        )
                    )
                }
                if (!assignedSystemTypes.add(enumType)) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' has duplicate modules of type '$enumType' — only one per type is allowed in v1"
                        )
                    )
                }
                if (slot.category == SlotCategory.POWER && enumType == InternalSystemType.REACTOR) {
                    assignedPowerReactors += assignment
                }
                internalSystems.add(
                    InternalSystemSpec(
                        type = enumType,
                        maxHp = attrs.maxHp,
                        density = attrs.density,
                        mass = attrs.mass,
                        slotId = slot.id,
                        parentPlacedItemId = assignment.parentPlacedItemId,
                        bounds = slotBounds.map(toClassFrame),
                    )
                )
            }
            MountedSlotKind.WEAPON -> {
                if (mountedItemDef.attributes !is ItemAttributes.TurretAttributes) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' mounted item '${assignment.mountedItemDefinitionId}' is not a turret"
                        )
                    )
                }
                if (slot.category != SlotCategory.WEAPON) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' mounts a weapon into incompatible '${slot.category}' slot '${slot.id}'"
                        )
                    )
                }
                val turretConfigId = assignment.turretConfigId
                    ?: return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' weapon slot '${slot.id}' has no turretConfigId"
                        )
                    )
                val gunData = turretGuns[turretConfigId]
                    ?: return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' references unknown turretConfigId '$turretConfigId'"
                        )
                    )
                val mountPoint = slot.weaponMount?.mountPoint?.let { transformVertex(it, parent.placed) }
                    ?: centroid(slotBounds)
                turretConfigs.add(
                    TurretConfig(
                        offsetX = mountPoint.x.raw,
                        offsetY = mountPoint.y.raw,
                        pivotX = computeTurretPivotX(mountedItemDef),
                        pivotY = computeTurretPivotY(mountedItemDef),
                        gunData = gunData,
                    )
                )
            }
        }
    }

    if (assignedPowerReactors.size != 1) {
        return Result.failure(
            IllegalArgumentException(
                "Ship design '${design.name}' must assign exactly one POWER slot to a REACTOR; found ${assignedPowerReactors.size}"
            )
        )
    }
    if (assignedPowerReactors.first().parentPlacedItemId != placedKeel.id) {
        return Result.failure(
            IllegalArgumentException(
                "Ship design '${design.name}' POWER/REACTOR assignment '${assignedPowerReactors.first().id}' must be on Keel '${placedKeel.id}'"
            )
        )
    }

    // --- Movement config via shared stats core ---
    val stats = calculateShipStats(
        placedHulls = design.placedHulls,
        placedModules = design.placedModules,
        placedTurrets = design.placedTurrets,
        placedKeel = design.placedKeel,
        slotAssignments = design.slotAssignments,
        resolveItem = { itemDefsById[it] },
    )

    val movementConfig = MovementConfig(
        forwardThrust = stats.forwardThrust,
        lateralThrust = stats.lateralThrust,
        reverseThrust = stats.reverseThrust,
        angularThrust = stats.angularThrust,
        forwardDragCoeff = stats.forwardDragCoeff,
        lateralDragCoeff = stats.lateralDragCoeff,
        reverseDragCoeff = stats.reverseDragCoeff,
    )

    return Result.success(
        ShipConfig(
            hulls = hulls,
            combatStats = CombatStats(evasionModifier = defaultEvasionModifier),
            movementConfig = movementConfig,
            internalSystems = internalSystems,
            turretConfigs = turretConfigs,
            shipClass = keelAttrs.shipClass,
        )
    )
}

/**
 * Bridge the serialized armour profile to the runtime [ArmourStats], carrying the directional
 * facing multipliers through (Phase 3 Unit 5, R4) rather than dropping them.
 */
private fun SerializableArmourStats.toArmourStats() = ArmourStats(
    hardness = hardness,
    density = density,
    frontMultiplier = frontMultiplier,
    sideMultiplier = sideMultiplier,
    rearMultiplier = rearMultiplier,
)

private data class ResolvedExteriorPart(
    val placed: PlacedItem,
    val slots: Map<String, SlotDefinition>,
    val transformedSlots: Map<String, List<SceneOffset>>,
)

/**
 * Build the map from the authored design frame into the canonical ship-geometry frame
 * (Phase 3 Unit 4, KTD3 — amended to faithful per-piece polygons).
 *
 * Both frames share the centre-origin, +X-forward convention, so this is a translation (the
 * authored bounding-box centre → origin) followed by a **uniform** scale that fits the authored
 * length onto [target]'s `lengthM`. Scaling both axes by the same factor keeps the geometry
 * **real-scaled** — true proportions preserved — rather than squashing it into the thin class
 * rectangle (the rectangle is now only the degenerate fallback collider; faithful polygons are
 * canonical, so a future composite concave hull can be reconstructed from its convex sub-pieces).
 * Relative fore/aft and port/starboard placement is preserved either way. A degenerate (zero-)
 * length maps identically rather than dividing by zero; empty geometry is the identity map.
 */
private fun classFrameReconciler(
    authoredGeometry: List<SceneOffset>,
    target: HullBounds,
): (SceneOffset) -> SceneOffset {
    if (authoredGeometry.isEmpty()) return { it }
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (v in authoredGeometry) {
        val x = v.x.raw
        val y = v.y.raw
        if (x < minX) minX = x
        if (x > maxX) maxX = x
        if (y < minY) minY = y
        if (y > maxY) maxY = y
    }
    val centreX = (minX + maxX) / 2f
    val centreY = (minY + maxY) / 2f
    val extentX = maxX - minX
    // Uniform scale from the dominant (length) axis — preserves real proportions (KTD3 amended).
    val scale = if (extentX > 1e-4f) target.lengthM / extentX else 1f
    return { v ->
        SceneOffset(
            ((v.x.raw - centreX) * scale).sceneUnit,
            ((v.y.raw - centreY) * scale).sceneUnit,
        )
    }
}

/**
 * Apply a placed item's transform (mirror, rotation, position) to a vertex.
 */
private fun transformVertex(vertex: SceneOffset, placed: PlacedItem): SceneOffset {
    // 1. Apply mirror
    var x = vertex.x.raw
    var y = vertex.y.raw
    if (placed.mirrorX) x = -x
    if (placed.mirrorY) y = -y

    // 2. Apply rotation
    val cos = placed.rotation.cos
    val sin = placed.rotation.sin
    val rotX = x * cos - y * sin
    val rotY = x * sin + y * cos

    // 3. Apply position offset
    return SceneOffset(
        (rotX + placed.position.x.raw).sceneUnit,
        (rotY + placed.position.y.raw).sceneUnit,
    )
}

/**
 * Compute turret pivot X from item definition vertices (centroid X), or a default.
 */
private fun computeTurretPivotX(itemDef: ItemDefinition?): Float {
    val verts = itemDef?.vertices ?: return DEFAULT_TURRET_PIVOT
    if (verts.isEmpty()) return DEFAULT_TURRET_PIVOT
    return verts.map { it.x.raw }.average().toFloat()
}

private fun computeTurretPivotY(itemDef: ItemDefinition?): Float {
    val verts = itemDef?.vertices ?: return DEFAULT_TURRET_PIVOT
    if (verts.isEmpty()) return DEFAULT_TURRET_PIVOT
    return verts.map { it.y.raw }.average().toFloat()
}

private fun centroid(vertices: List<SceneOffset>): SceneOffset {
    if (vertices.isEmpty()) return SceneOffset.Zero
    val x = vertices.sumOf { it.x.raw.toDouble() }.toFloat() / vertices.size
    val y = vertices.sumOf { it.y.raw.toDouble() }.toFloat() / vertices.size
    return SceneOffset(x.sceneUnit, y.sceneUnit)
}

private fun SlotCategory.accepts(systemType: InternalSystemType): Boolean =
    when (this) {
        SlotCategory.POWER -> systemType == InternalSystemType.REACTOR
        SlotCategory.PROPULSION -> systemType == InternalSystemType.MAIN_ENGINE
        SlotCategory.COMMAND -> systemType == InternalSystemType.BRIDGE
        SlotCategory.WEAPON -> false
    }

private fun parseSystemType(typeString: String): InternalSystemType? =
    try {
        InternalSystemType.valueOf(typeString)
    } catch (_: IllegalArgumentException) {
        null
    }

private const val DEFAULT_TURRET_PIVOT = 16f
