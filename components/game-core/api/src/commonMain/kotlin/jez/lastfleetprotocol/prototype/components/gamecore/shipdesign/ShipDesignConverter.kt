package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import com.pandulapeter.kubriko.helpers.extensions.cos
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.helpers.extensions.sin
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.curveConfigError
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullBounds
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.hullBoundsForClass
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ShipConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.VolatileDestruction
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
 * - Exactly one POWER/REACTOR module, mounted on the Keel.
 * - All module `systemType` strings must map to a known [InternalSystemType] enum value.
 * - All turret `turretConfigId` values must resolve in the provided [turretGuns] map.
 *
 * Phase 3 / U6 (R6) relaxed the old "at most one module per [InternalSystemType]" rule: systems are
 * now instance-keyed, so multiple modules of the same type (dual engines, several weapons) are
 * valid and each becomes an independently damageable system. The rigid slot-category↔type
 * compatibility check went with it; the one structural invariant kept is the single keel-mounted
 * reactor (below). Each emitted [InternalSystemSpec] carries a stable [InternalSystemSpec.id]
 * (the originating slot-assignment / placed-keel id) so weapons and auxiliaries are addressable.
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

    // Reconcile each hull piece's polygon into the canonical frame too (U7): this faithful polygon
    // is the precise inner-hull hit gate and the source geometry for the ship's armour segments.
    for (i in hulls.indices) {
        hulls[i] = hulls[i].copy(canonicalVertices = hulls[i].vertices.map(toClassFrame))
    }

    // Slice B: Keel is tracked as an internal system (KEEL) with its own HP. Damage
    // routing in Unit 3 promotes it to the side-arc primary.
    internalSystems.add(
        InternalSystemSpec(
            id = placedKeel.id,
            type = InternalSystemType.KEEL,
            maxHp = keelAttrs.maxHp,
            density = keelAttrs.armour.density,
            mass = keelAttrs.mass,
            bounds = transformedKeelVertices.map(toClassFrame),
        )
    )

    val turretConfigs = mutableListOf<TurretConfig>()
    val assignedPowerReactors = mutableListOf<SlotAssignment>()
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
                // U6 (R6): systems are instance-keyed, so duplicate module types are valid (each is
                // its own damageable instance) and the rigid slot-category↔type compatibility gate
                // is gone. The single retained structural invariant — exactly one keel-mounted
                // reactor — is enforced below via [assignedPowerReactors].
                if (slot.category == SlotCategory.POWER && enumType == InternalSystemType.REACTOR) {
                    assignedPowerReactors += assignment
                }
                internalSystems.add(
                    InternalSystemSpec(
                        id = assignment.id,
                        type = enumType,
                        maxHp = attrs.maxHp,
                        density = attrs.density,
                        mass = attrs.mass,
                        slotId = slot.id,
                        parentPlacedItemId = assignment.parentPlacedItemId,
                        bounds = slotBounds.map(toClassFrame),
                        repairPriority = attrs.repairPriority,
                        volatile = attrs.volatile?.let { VolatileDestruction(radius = it.radius, strength = it.strength) },
                    )
                )
            }
            MountedSlotKind.WEAPON -> {
                val turretAttrs = mountedItemDef.attributes as? ItemAttributes.TurretAttributes
                    ?: return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' assignment '${assignment.id}' mounted item '${assignment.mountedItemDefinitionId}' is not a turret"
                        )
                    )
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
                // U3 (R12/R15): reject a malformed deviation / over-pen deposit curve at load time
                // rather than dividing by zero (or amplifying a negative spread) mid-battle.
                gunData.projectileStats.curveConfigError()?.let { curveError ->
                    return Result.failure(
                        IllegalArgumentException(
                            "Ship design '${design.name}' gun '$turretConfigId' has an invalid " +
                                "projectile curve: $curveError"
                        )
                    )
                }
                val mountPoint = slot.weaponMount?.mountPoint?.let { transformVertex(it, parent.placed) }
                    ?: centroid(slotBounds)
                // Spinal-Weapons U1 (R1): thread the firing arc through to the runtime turret,
                // transforming the facing (and arc edges) by the same parent placement as the mount
                // point so mirrored slots aim correctly. Null arcs stay null → free 360° traverse.
                val transformedFacing = slot.weaponMount?.let { transformFacing(it.defaultFacing, parent.placed) } ?: 0f
                val (transformedMinArc, transformedMaxArc) = transformArc(slot.weaponMount, parent.placed)
                // U6 (R6): the turret is also a damageable WEAPON module. Emit an InternalSystemSpec
                // sharing the assignment id, with the slot polygon (in the canonical class frame,
                // like every other module) as its bounds, and link the TurretConfig to it via
                // [TurretConfig.systemId] so the owning Ship silences the turret when the module
                // is disabled/destroyed.
                internalSystems.add(
                    InternalSystemSpec(
                        id = assignment.id,
                        type = InternalSystemType.WEAPON,
                        maxHp = turretAttrs.maxHp,
                        density = turretAttrs.density,
                        mass = turretAttrs.mass,
                        slotId = slot.id,
                        parentPlacedItemId = assignment.parentPlacedItemId,
                        bounds = slotBounds.map(toClassFrame),
                        repairPriority = turretAttrs.repairPriority,
                    )
                )
                turretConfigs.add(
                    TurretConfig(
                        offsetX = mountPoint.x.raw,
                        offsetY = mountPoint.y.raw,
                        pivotX = computeTurretPivotX(mountedItemDef),
                        pivotY = computeTurretPivotY(mountedItemDef),
                        gunData = gunData,
                        systemId = assignment.id,
                        defaultFacing = transformedFacing,
                        minArc = transformedMinArc,
                        maxArc = transformedMaxArc,
                        isSpinal = slot.weaponMount?.mountType == MountType.SPINAL,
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
            combatStats = CombatStats(
                // Per-ship evasion (R15) wins when the keel authors it; otherwise the caller's
                // global fallback keeps un-authored designs unchanged.
                evasionModifier = keelAttrs.evasionModifier ?: defaultEvasionModifier,
                damageControlTeams = keelAttrs.damageControlTeams,
                repairRatePerSecond = keelAttrs.repairRatePerSecond,
                // U4 (R10): active-evasion envelope. Null ⇒ 0 ⇒ no jink, so un-authored designs
                // (the whole default roster) keep byte-identical kinematics and the R7 golden holds.
                evasionJinkMagnitude = keelAttrs.evasionJinkMagnitude ?: 0f,
                evasionJinkPeriodMs = keelAttrs.evasionJinkPeriodMs ?: 0f,
            ),
            movementConfig = movementConfig,
            internalSystems = internalSystems,
            turretConfigs = turretConfigs,
            shipClass = keelAttrs.shipClass,
            combatBehaviour = keelAttrs.combatBehaviour,
            combatPosture = keelAttrs.combatPosture,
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

private val PI_F = kotlin.math.PI.toFloat()

/** Normalize an angle (radians) to (−π, π]. */
private fun normalizeToPi(angle: Float): Float {
    var a = angle % (2f * PI_F)
    if (a > PI_F) a -= 2f * PI_F
    if (a <= -PI_F) a += 2f * PI_F
    return a
}

/**
 * Transform a facing angle (radians, item-local frame) by a placed item's mirror + rotation —
 * the same transform [transformVertex] applies to a point, restricted to orientation (translation
 * doesn't affect a direction). A mirror reflects orientation (mirrorX: θ → π−θ, mirrorY: θ → −θ);
 * the placement rotation is then added. Result normalized to (−π, π].
 */
private fun transformFacing(facingRad: Float, placed: PlacedItem): Float {
    var a = facingRad
    if (placed.mirrorX) a = PI_F - a
    if (placed.mirrorY) a = -a
    a += placed.rotation.normalized
    return normalizeToPi(a)
}

/**
 * Transform a mount's arc — [WeaponMountDefinition.minArc]/[maxArc] are signed offsets about
 * `defaultFacing` — through a placement, returning offsets about the *transformed* facing. A mirror
 * reverses arc orientation (edges swap and negate), so we transform each edge as an absolute
 * direction, re-derive its offset from the transformed facing, and re-order min ≤ max. A null mount
 * or either-null arc yields `null to null` → unrestricted traverse.
 */
private fun transformArc(mount: WeaponMountDefinition?, placed: PlacedItem): Pair<Float?, Float?> {
    val minArc = mount?.minArc ?: return null to null
    val maxArc = mount.maxArc ?: return null to null
    val facing = transformFacing(mount.defaultFacing, placed)
    val offLo = normalizeToPi(transformFacing(mount.defaultFacing + minArc, placed) - facing)
    val offHi = normalizeToPi(transformFacing(mount.defaultFacing + maxArc, placed) - facing)
    return minOf(offLo, offHi) to maxOf(offLo, offHi)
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

private fun parseSystemType(typeString: String): InternalSystemType? =
    try {
        InternalSystemType.valueOf(typeString)
    } catch (_: IllegalArgumentException) {
        null
    }

private const val DEFAULT_TURRET_PIVOT = 16f
