package jez.lastfleetprotocol.prototype.components.shipbuilder.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.viewModelScope
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.helpers.extensions.toOffset
import com.pandulapeter.kubriko.types.Scale
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemAttributes
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemLibraryRepository
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ItemType
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedHullPiece
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedKeel
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedModule
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.PlacedTurret
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SerializableArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ShipDesign
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ShipDesignLoadError
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.ShipDesignRepository
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.MountedSlotKind
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotAssignment
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotCategory
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SlotDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.WeaponMountDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.asShipDesignLoadError
import jez.lastfleetprotocol.prototype.components.shipbuilder.canvas.GRID_CELL_SIZE
import jez.lastfleetprotocol.prototype.components.shipbuilder.canvas.snapToGridCentre
import jez.lastfleetprotocol.prototype.components.shipbuilder.geometry.pointInPlacedItem
import jez.lastfleetprotocol.prototype.components.shipbuilder.stats.calculateStats
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.EditorMode
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ResolvedShipSlot
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.SelectedSlot
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderIntent
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderSideEffect
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.ShipBuilderState
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.findResolvedSlot
import jez.lastfleetprotocol.prototype.components.shipbuilder.ui.entities.resolvedSlots
import jez.lastfleetprotocol.prototype.ui.common.ViewModelContract
import jez.lastfleetprotocol.prototype.utils.export.ExportResult
import jez.lastfleetprotocol.prototype.utils.export.ExportSourceKind
import jez.lastfleetprotocol.prototype.utils.export.ExportSubject
import jez.lastfleetprotocol.prototype.utils.export.RepoExporter
import jez.lastfleetprotocol.prototype.utils.export.toSlug
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.tatarka.inject.annotations.Inject
import kotlin.math.PI

@Inject
class ShipBuilderVM(
    private val repository: ShipDesignRepository,
    private val itemLibrary: ItemLibraryRepository,
    private val repoExporter: RepoExporter,
) : ViewModelContract<ShipBuilderIntent, ShipBuilderState, ShipBuilderSideEffect>() {

    private val _state = MutableStateFlow(ShipBuilderState())
    override val state: StateFlow<ShipBuilderState> = _state

    private var nextId = 0
    private val inputReducer = ShipBuilderInputReducer()

    /**
     * JSON for export serialization. Mirrors `FileShipDesignRepository`'s configuration
     * (`prettyPrint = true`, `ignoreUnknownKeys = true`) so committed assets read back
     * symmetrically through the same loaders.
     */
    private val exportJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    init {
        nextId = repository.listAll().size
        val initialName = "Untitled Ship ${nextId++}"
        val library = try {
            itemLibrary.loadAll()
        } catch (e: Exception) {
            println("Failed to load item library: $e")
            emptyList()
        }
        // Slice B Unit 5: fresh designs start in PickingKeel. Any loaded design
        // with a non-null placedKeel will override this in the ConfirmLoad handler.
        // Asset export (Item A): seed canExport from the repo-export gate. The gate is
        // fixed at construction (system property + filesystem state), so a one-shot
        // read is sufficient.
        _state.update {
            it.copy(
                designName = initialName,
                libraryItems = library,
                editorMode = EditorMode.PickingKeel,
                canExport = repoExporter.isAvailable,
            )
        }
        // Do NOT autoSave here — PickingKeel is pre-commit and has no design state
        // worth persisting. A save happens after the user picks a Keel.
    }

    /**
     * Handle a canvas input intent. Returns true if consumed (item interaction),
     * false if the canvas should pan instead.
     */
    fun handleCanvasIntent(intent: ShipBuilderIntent): Boolean {
        val result = inputReducer.reduce(_state.value, intent)
        _state.value = result.state
        if (result.shouldSave) autoSave()
        return result.consumed
    }

    override fun accept(intent: ShipBuilderIntent) {
        // Canvas input intents route through the reducer.
        if (inputReducer.handles(intent)) {
            handleCanvasIntent(intent)
            return
        }

        when (intent) {
            is ShipBuilderIntent.Noop -> Unit
            is ShipBuilderIntent.CycleCreationSlot,
            ShipBuilderIntent.DeleteSelectedCreationSlot,
            is ShipBuilderIntent.CycleCreationVertex,
            ShipBuilderIntent.DeleteSelectedCreationVertex,
            is ShipBuilderIntent.CycleShipSlot -> Unit

            is ShipBuilderIntent.AddItem -> {
                when (val attributes = intent.itemDefinition.attributes) {
                    is ItemAttributes.HullAttributes -> addHullItem(intent.itemDefinition)
                    is ItemAttributes.ModuleAttributes -> addModuleItem(
                        intent.itemDefinition,
                        attributes
                    )

                    is ItemAttributes.TurretAttributes -> addTurretItem(intent.itemDefinition)

                    is ItemAttributes.KeelAttributes -> {
                        // Keels are placed via the mandatory PickingKeel picker, not
                        // via AddItem from the parts panel. The Parts panel's Keel
                        // category is rendered disabled post-commit; this branch
                        // guards against any call site that bypasses the UI.
                        println("[builder] ignored AddItem for Keel — placement goes through PickingKeel")
                    }
                }
                autoSave()
            }

            is ShipBuilderIntent.SelectSlot -> {
                _state.update {
                    it.copy(
                        selectedItemId = null,
                        selectedSlot = SelectedSlot(
                            intent.parentPlacedItemId,
                            intent.slotId,
                        ),
                    )
                }
            }

            is ShipBuilderIntent.AssignModuleToSlot -> {
                _state.update { current ->
                    recalculate(
                        assignModuleToSlot(
                            current,
                            intent.parentPlacedItemId,
                            intent.slotId,
                            intent.itemDefinition,
                        )
                    )
                }
                autoSave()
            }

            is ShipBuilderIntent.AssignWeaponToSlot -> {
                _state.update { current ->
                    recalculate(
                        assignWeaponToSlot(
                            current,
                            intent.parentPlacedItemId,
                            intent.slotId,
                            intent.itemDefinition,
                            intent.turretConfigId,
                        )
                    )
                }
                autoSave()
            }

            is ShipBuilderIntent.ClearSlot -> {
                _state.update { current ->
                    recalculate(
                        current.copy(
                            slotAssignments = current.slotAssignments.filterNot {
                                it.parentPlacedItemId == intent.parentPlacedItemId && it.slotId == intent.slotId
                            },
                        )
                    )
                }
                autoSave()
            }

            is ShipBuilderIntent.RotateCW -> {
                _state.update { recalculate(rotateItemBy(it, intent.id, (PI / 2).toFloat())) }
                autoSave()
            }

            is ShipBuilderIntent.RotateCCW -> {
                _state.update { recalculate(rotateItemBy(it, intent.id, -(PI / 2).toFloat())) }
                autoSave()
            }

            is ShipBuilderIntent.MirrorItemX -> {
                _state.update { recalculate(mirrorItem(it, intent.id, mirrorX = true)) }
                autoSave()
            }

            is ShipBuilderIntent.MirrorItemY -> {
                _state.update { recalculate(mirrorItem(it, intent.id, mirrorX = false)) }
                autoSave()
            }

            is ShipBuilderIntent.RenameDesign -> {
                _state.update { it.copy(designName = intent.name) }
                autoSave()
            }

            is ShipBuilderIntent.LoadDesignClicked -> {
                viewModelScope.launch {
                    val designs = try {
                        repository.listAll()
                    } catch (e: Exception) {
                        println("Failed to load designs: $e")
                        emptyList()
                    }
                    _state.update { it.copy(showLoadDialog = true, savedDesigns = designs) }
                }
            }

            is ShipBuilderIntent.ConfirmLoad -> {
                viewModelScope.launch {
                    try {
                        repository.save(_state.value.toShipDesign())
                    } catch (e: Exception) {
                        println("Failed to save: $e")
                    }

                    val loadSource = "designs/${intent.name}.json"
                    val loadResult = runCatching {
                        repository.load(intent.name)
                    }.fold(
                        onSuccess = { loaded ->
                            if (loaded == null) {
                                null to ShipDesignLoadError.MissingDesign(source = loadSource)
                            } else {
                                loaded to null
                            }
                        },
                        onFailure = { error ->
                            println("Failed to load: $error")
                            null to error.asShipDesignLoadError(source = loadSource)
                        },
                    )
                    val loaded = loadResult.first
                    val loadError = loadResult.second

                    if (loaded != null) {
                        // Slice B Unit 5: loaded design drops straight into EditingShip
                        // when it carries a Keel, or routes through PickingKeel recovery
                        // when it doesn't (pre-v3 design, user cancelled, corrupt save).
                        val resumeMode = if (loaded.placedKeel != null) {
                            EditorMode.EditingShip
                        } else {
                            EditorMode.PickingKeel
                        }
                        _state.update {
                            recalculate(
                                it.copy(
                                    designName = loaded.name,
                                    itemDefinitions = loaded.itemDefinitions,
                                    placedKeel = loaded.placedKeel,
                                    placedHulls = loaded.placedHulls,
                                    placedModules = loaded.placedModules,
                                    placedTurrets = loaded.placedTurrets,
                                    slotAssignments = loaded.slotAssignments,
                                    selectedItemId = null,
                                    selectedSlot = null,
                                    showLoadDialog = false,
                                    loadError = null,
                                    savedDesigns = emptyList(),
                                    editorMode = resumeMode,
                                )
                            )
                        }
                    } else {
                        _state.update { it.copy(showLoadDialog = false, loadError = loadError) }
                    }
                }
            }

            is ShipBuilderIntent.DismissLoadDialog -> {
                _state.update { it.copy(showLoadDialog = false, savedDesigns = emptyList()) }
            }

            is ShipBuilderIntent.DismissLoadError -> {
                _state.update { it.copy(loadError = null) }
            }

            is ShipBuilderIntent.EnterCreationMode -> {
                _state.update {
                    it.copy(
                        selectedItemId = null,
                        editorMode = EditorMode.CreatingItem(
                            itemType = intent.itemType,
                            vertices = emptyList(),
                            selectedVertexIndex = null,
                            selectedSlotId = null,
                            selectedSlotVertexIndex = null,
                            attributes = defaultAttributesFor(intent.itemType),
                            isConvex = true,
                            name = defaultNameFor(intent.itemType),
                        ),
                    )
                }
            }

            is ShipBuilderIntent.ExitCreationMode -> {
                _state.update { it.copy(editorMode = EditorMode.EditingShip) }
            }

            is ShipBuilderIntent.FinishCreation -> finishCreation()

            is ShipBuilderIntent.UpdateCreationName -> {
                _state.update { current ->
                    val creating = current.editorMode as? EditorMode.CreatingItem
                        ?: return@update current
                    current.copy(editorMode = creating.copy(name = intent.name))
                }
            }

            is ShipBuilderIntent.UpdateCreationAttributes -> {
                _state.update { current ->
                    val creating = current.editorMode as? EditorMode.CreatingItem
                        ?: return@update current
                    current.copy(editorMode = creating.copy(attributes = intent.attributes))
                }
            }

            is ShipBuilderIntent.DuplicateLibraryItem -> {
                val copy = intent.item.copy(
                    id = generateId("itemdef"),
                    name = "${intent.item.name} (copy)",
                )
                persistLibraryItem(copy)
                _state.update { it.copy(libraryItems = it.libraryItems + copy) }
            }

            is ShipBuilderIntent.DeleteLibraryItem -> {
                deleteLibraryItem(intent.item)
                _state.update { it.copy(libraryItems = it.libraryItems - intent.item) }
            }

            is ShipBuilderIntent.PickKeel -> {
                // Slice B Unit 5: commit the selected Keel at origin and transition
                // to EditingShip. Also snapshot the Keel's ItemDefinition into the
                // design's itemDefinitions so the converter can resolve it at combat-
                // load time even if the library or PartsCatalog entry later changes.
                if (_state.value.editorMode !is EditorMode.PickingKeel) {
                    println("[builder] ignored PickKeel outside PickingKeel mode")
                    return
                }
                val placed = PlacedKeel(
                    id = generateId("keel"),
                    itemDefinitionId = intent.itemDefinition.id,
                    position = SceneOffset(0f.sceneUnit, 0f.sceneUnit),
                    rotation = 0f.rad,
                )
                _state.update { current ->
                    recalculate(
                        current.copy(
                            placedKeel = placed,
                            itemDefinitions = (current.itemDefinitions + intent.itemDefinition)
                                .distinctBy { it.id },
                            editorMode = EditorMode.EditingShip,
                        )
                    )
                }
                autoSave()
            }

            is ShipBuilderIntent.CancelKeelPick -> {
                // Pre-commit: no design state to discard. Navigate back to landing;
                // the side-effect channel fires the existing NavigateBack event.
                if (_state.value.editorMode !is EditorMode.PickingKeel) {
                    println("[builder] ignored CancelKeelPick outside PickingKeel mode")
                    return
                }
                viewModelScope.launch { sendSideEffect(ShipBuilderSideEffect.NavigateBack) }
            }

            is ShipBuilderIntent.ExportLibraryItem -> {
                handleExport(
                    content = exportJson.encodeToString(intent.item),
                    targetSubdir = "default_parts",
                    nameForSlug = intent.item.name,
                    subject = ExportSubject(intent.item.id, ExportSourceKind.ItemDefinition),
                )
            }

            is ShipBuilderIntent.ExportCurrentDesign -> {
                val current = _state.value
                val validationError = current.exportValidationError()
                if (validationError != null) {
                    viewModelScope.launch {
                        sendSideEffect(ShipBuilderSideEffect.ShowToast(validationError))
                    }
                    return
                }
                val design = current.toShipDesign()
                handleExport(
                    content = exportJson.encodeToString(design),
                    targetSubdir = "default_ships",
                    nameForSlug = design.name,
                    // Designs don't carry a stable id distinct from the name, so use
                    // the name itself as the identity. Bundle-collision guard relies
                    // on this for the "same logical design re-exporting itself" case.
                    subject = ExportSubject(design.name, ExportSourceKind.ShipDesign),
                )
            }

            is ShipBuilderIntent.EditLibraryItem -> {
                // Vertices in the library are stored relative to the item's pivot. The
                // creation flow's coordinate space is centred at world origin, which
                // matches the pivot, so we can use the stored vertices directly.
                val item = intent.item
                val scale = Scale(Size(1f, 1f))
                val vertices = item.vertices.map {
                    (it + snappedOrigin).toOffset(scale)
                }
                _state.update {
                    it.copy(
                        selectedItemId = null,
                        editorMode = EditorMode.CreatingItem(
                            itemType = item.itemType,
                            vertices = vertices,
                            selectedVertexIndex = vertices.lastIndex.takeIf { idx -> idx >= 0 },
                            selectedSlotId = null,
                            selectedSlotVertexIndex = null,
                            attributes = item.attributes.offsetSlotsBy(snappedOrigin),
                            isConvex = jez.lastfleetprotocol.prototype.components.shipbuilder.geometry.isConvex(
                                vertices
                            ),
                            name = item.name,
                            editingItemId = item.id,
                        ),
                    )
                }
            }

            // Canvas intents handled by inputReducer — exhaustive when requires these branches.
            is ShipBuilderIntent.CanvasTap,
            is ShipBuilderIntent.CanvasDragStart,
            is ShipBuilderIntent.CanvasDragMove,
            is ShipBuilderIntent.CanvasDragEnd,
            is ShipBuilderIntent.PlaceVertex,
            is ShipBuilderIntent.SelectVertex,
            is ShipBuilderIntent.MoveVertex -> Unit
        }
    }

    // --- Creation ---

    private fun finishCreation() {
        val current = _state.value
        val creating = current.editorMode as? EditorMode.CreatingItem ?: return
        if (creating.vertices.size < 3 || !creating.isConvex) return

        val isEditing = creating.editingItemId != null
        val defId = creating.editingItemId ?: generateId("itemdef")

        // Snap the pivot to the grid centre closest to the average of the vertices
        val avgX = creating.vertices.map { it.x }.average().toFloat()
        val avgY = creating.vertices.map { it.y }.average().toFloat()
        val pivot = snapToGridCentre(Offset(avgX, avgY), GRID_CELL_SIZE)
        val centroidPos = SceneOffset(pivot.x.sceneUnit, pivot.y.sceneUnit)

        // Store vertices relative to the pivot so the definition's origin is the pivot point
        val vertices = creating.vertices.map {
            SceneOffset((it.x - pivot.x).sceneUnit, (it.y - pivot.y).sceneUnit)
        }
        val newDef = ItemDefinition(
            id = defId,
            name = creating.name,
            vertices = vertices,
            attributes = creating.attributes.relativeToPivot(pivot),
        )

        // Persist the new/updated item to the library so it survives across designs/sessions
        persistLibraryItem(newDef)

        _state.update { s ->
            val updatedItemDefinitions =
                if (isEditing && s.itemDefinitions.any { it.id == defId }) {
                    s.itemDefinitions.map { if (it.id == defId) newDef else it }
                } else if (isEditing) {
                    s.itemDefinitions
                } else {
                    s.itemDefinitions + newDef
                }
            val updatedLibrary = if (isEditing) {
                s.libraryItems.map { if (it.id == defId) newDef else it }
            } else {
                s.libraryItems + newDef
            }
            var newState = s.copy(
                itemDefinitions = updatedItemDefinitions,
                libraryItems = updatedLibrary,
                editorMode = EditorMode.EditingShip,
            )
            // When creating a brand-new item, drop an instance on the canvas at the pivot.
            // When editing an existing library item, leave existing placements untouched —
            // they will pick up the new definition automatically via id resolution.
            if (!isEditing) {
                newState = when (creating.itemType) {
                    ItemType.HULL -> newState.copy(
                        placedHulls = newState.placedHulls + PlacedHullPiece(
                            id = generateId("hull"),
                            itemDefinitionId = defId,
                            position = centroidPos,
                            rotation = 0f.rad,
                        )
                    )

                    ItemType.MODULE -> {
                        val attrs = creating.attributes as? ItemAttributes.ModuleAttributes
                            ?: return
                        newState.copy(
                            placedModules = newState.placedModules + PlacedModule(
                                id = generateId("module"),
                                itemDefinitionId = defId,
                                systemType = attrs.systemType,
                                position = centroidPos,
                                rotation = 0f.rad,
                                parentHullId = newState.placedHulls.firstOrNull()?.id ?: "",
                            )
                        )
                    }

                    ItemType.TURRET -> newState.copy(
                        placedTurrets = newState.placedTurrets + PlacedTurret(
                            id = generateId("turret"),
                            itemDefinitionId = defId,
                            turretConfigId = defId,
                            position = centroidPos,
                            rotation = 0f.rad,
                            parentHullId = newState.placedHulls.firstOrNull()?.id ?: "",
                        )
                    )

                    // Keels save to the item library on FinishCreation but are NOT
                    // auto-placed on the canvas — placement happens via the mandatory
                    // PickingKeel picker when the user starts a new design. A newly-
                    // authored Keel becomes available in the picker immediately.
                    ItemType.KEEL -> newState
                }
            }
            recalculate(newState)
        }
        autoSave()
    }

    // --- Item addition ---

    /** Snap the origin to the nearest grid centre for initial placement. */
    private val snappedOrigin: SceneOffset = snapToGridCentre(Offset.Zero, GRID_CELL_SIZE).let {
        SceneOffset(it.x.sceneUnit, it.y.sceneUnit)
    }

    private fun ItemAttributes.relativeToPivot(pivot: Offset): ItemAttributes = when (this) {
        is ItemAttributes.HullAttributes -> copy(slots = slots.map { it.relativeToPivot(pivot) })
        is ItemAttributes.KeelAttributes -> copy(slots = slots.map { it.relativeToPivot(pivot) })
        else -> this
    }

    private fun ItemAttributes.offsetSlotsBy(delta: SceneOffset): ItemAttributes = when (this) {
        is ItemAttributes.HullAttributes -> copy(slots = slots.map { it.offsetBy(delta) })
        is ItemAttributes.KeelAttributes -> copy(slots = slots.map { it.offsetBy(delta) })
        else -> this
    }

    private fun SlotDefinition.relativeToPivot(pivot: Offset): SlotDefinition = copy(
        vertices = vertices.map { point ->
            SceneOffset((point.x.raw - pivot.x).sceneUnit, (point.y.raw - pivot.y).sceneUnit)
        },
        weaponMount = weaponMount?.relativeToPivot(pivot),
    )

    private fun SlotDefinition.offsetBy(delta: SceneOffset): SlotDefinition = copy(
        vertices = vertices.map { point ->
            SceneOffset((point.x.raw + delta.x.raw).sceneUnit, (point.y.raw + delta.y.raw).sceneUnit)
        },
        weaponMount = weaponMount?.offsetBy(delta),
    )

    private fun WeaponMountDefinition.relativeToPivot(pivot: Offset): WeaponMountDefinition = copy(
        mountPoint = SceneOffset(
            (mountPoint.x.raw - pivot.x).sceneUnit,
            (mountPoint.y.raw - pivot.y).sceneUnit,
        ),
    )

    private fun WeaponMountDefinition.offsetBy(delta: SceneOffset): WeaponMountDefinition = copy(
        mountPoint = SceneOffset(
            (mountPoint.x.raw + delta.x.raw).sceneUnit,
            (mountPoint.y.raw + delta.y.raw).sceneUnit,
        ),
    )

    private fun addHullItem(itemDef: ItemDefinition) {
        _state.update { current ->
            recalculate(
                current.copy(
                    itemDefinitions = (current.itemDefinitions + itemDef).distinctBy { it.id },
                    placedHulls = current.placedHulls + PlacedHullPiece(
                        id = generateId("hull"),
                        itemDefinitionId = itemDef.id,
                        position = snappedOrigin,
                        rotation = 0f.rad,
                    ),
                )
            )
        }
    }

    private fun addModuleItem(
        itemDef: ItemDefinition,
        attributes: ItemAttributes.ModuleAttributes
    ) {
        _state.update { current ->
            recalculate(assignToFirstCompatibleSlot(current, itemDef, attributes))
        }
    }

    private fun addTurretItem(itemDef: ItemDefinition) {
        _state.update { current ->
            recalculate(assignToFirstCompatibleWeaponSlot(current, itemDef))
        }
    }

    private fun assignToFirstCompatibleSlot(
        state: ShipBuilderState,
        itemDef: ItemDefinition,
        attributes: ItemAttributes.ModuleAttributes,
    ): ShipBuilderState {
        val target = state.emptySlots().firstOrNull { it.slot.category.acceptsSystemType(attributes.systemType) }
            ?: return state
        return assignModuleToSlot(state, target.parentPlacedItemId, target.slot.id, itemDef)
    }

    private fun assignToFirstCompatibleWeaponSlot(
        state: ShipBuilderState,
        itemDef: ItemDefinition,
    ): ShipBuilderState {
        val target = state.emptySlots().firstOrNull { it.slot.category == SlotCategory.WEAPON }
            ?: return state
        return assignWeaponToSlot(state, target.parentPlacedItemId, target.slot.id, itemDef, itemDef.id)
    }

    private fun assignModuleToSlot(
        state: ShipBuilderState,
        parentPlacedItemId: String,
        slotId: String,
        itemDef: ItemDefinition,
    ): ShipBuilderState {
        val attrs = itemDef.attributes as? ItemAttributes.ModuleAttributes ?: return state
        val slot = state.findResolvedSlot(parentPlacedItemId, slotId)?.slot ?: return state
        if (!slot.category.acceptsSystemType(attrs.systemType)) return state
        return state.copy(
            itemDefinitions = (state.itemDefinitions + itemDef).distinctBy { it.id },
            placedModules = emptyList(),
            slotAssignments = state.slotAssignments
                .filterNot { it.parentPlacedItemId == parentPlacedItemId && it.slotId == slotId } +
                SlotAssignment(
                    id = generateId("assignment"),
                    parentPlacedItemId = parentPlacedItemId,
                    slotId = slotId,
                    mountedItemDefinitionId = itemDef.id,
                    mountedKind = MountedSlotKind.MODULE,
                    systemType = attrs.systemType,
                ),
        )
    }

    private fun SlotCategory.acceptsSystemType(systemType: String): Boolean = when (this) {
        SlotCategory.POWER -> systemType == "REACTOR"
        SlotCategory.PROPULSION -> systemType == "MAIN_ENGINE"
        SlotCategory.COMMAND -> systemType == "BRIDGE"
        SlotCategory.WEAPON -> false
    }

    private fun assignWeaponToSlot(
        state: ShipBuilderState,
        parentPlacedItemId: String,
        slotId: String,
        itemDef: ItemDefinition,
        turretConfigId: String,
    ): ShipBuilderState {
        if (itemDef.attributes !is ItemAttributes.TurretAttributes) return state
        val slot = state.findResolvedSlot(parentPlacedItemId, slotId)?.slot ?: return state
        if (slot.category != SlotCategory.WEAPON) return state
        return state.copy(
            itemDefinitions = (state.itemDefinitions + itemDef).distinctBy { it.id },
            placedTurrets = emptyList(),
            slotAssignments = state.slotAssignments
                .filterNot { it.parentPlacedItemId == parentPlacedItemId && it.slotId == slotId } +
                SlotAssignment(
                    id = generateId("assignment"),
                    parentPlacedItemId = parentPlacedItemId,
                    slotId = slotId,
                    mountedItemDefinitionId = itemDef.id,
                    mountedKind = MountedSlotKind.WEAPON,
                    turretConfigId = turretConfigId,
                ),
        )
    }

    private fun ShipBuilderState.exportValidationError(): String? {
        val keel = placedKeel ?: return "Export blocked: choose a Keel first"
        val powerSlots = resolvedSlots().filter {
            it.parentPlacedItemId == keel.id && it.slot.category == SlotCategory.POWER
        }
        if (powerSlots.isEmpty()) {
            return "Export blocked: Keel must define a POWER slot"
        }
        val reactorAssignments = powerSlots.mapNotNull { it.assignment }
            .filter {
                it.mountedKind == MountedSlotKind.MODULE &&
                    moduleSystemType(it) == "REACTOR"
            }
        return when (reactorAssignments.size) {
            1 -> null
            0 -> "Export blocked: assign a Reactor to the Keel POWER slot"
            else -> "Export blocked: only one Keel POWER slot may have a Reactor"
        }
    }

    private fun ShipBuilderState.moduleSystemType(assignment: SlotAssignment): String? =
        (resolveItemDefinition(assignment.mountedItemDefinitionId)?.attributes as? ItemAttributes.ModuleAttributes)
            ?.systemType

    private fun generateId(prefix: String): String = "${prefix}_${nextId++}"

    // --- Derived state ---

    private fun recalculate(state: ShipBuilderState): ShipBuilderState {
        return state.copy(
            invalidPlacements = computeInvalidPlacements(state),
            stats = calculateStats(state),
        )
    }

    private fun computeInvalidPlacements(state: ShipBuilderState): Set<String> {
        val invalid = mutableSetOf<String>()
        for (m in state.placedModules) {
            if (!isInsideAnyHull(
                    Offset(m.position.x.raw, m.position.y.raw),
                    state
                )
            ) invalid.add(m.id)
        }
        for (t in state.placedTurrets) {
            if (!isInsideAnyHull(
                    Offset(t.position.x.raw, t.position.y.raw),
                    state
                )
            ) invalid.add(t.id)
        }
        return invalid
    }

    private fun isInsideAnyHull(worldPoint: Offset, state: ShipBuilderState): Boolean {
        for (placed in state.placedHulls) {
            val def = state.resolveItemDefinition(placed.itemDefinitionId) ?: continue
            if (pointInPlacedItem(worldPoint, placed, def.vertices)) return true
        }
        return false
    }

    // --- Item transforms ---

    private fun rotateItemBy(state: ShipBuilderState, id: String, delta: Float) = state.copy(
        placedHulls = state.placedHulls.map { if (it.id == id) it.copy(rotation = (it.rotation.normalized + delta).rad) else it },
        placedModules = state.placedModules.map { if (it.id == id) it.copy(rotation = (it.rotation.normalized + delta).rad) else it },
        placedTurrets = state.placedTurrets.map { if (it.id == id) it.copy(rotation = (it.rotation.normalized + delta).rad) else it },
    )

    private fun mirrorItem(
        state: ShipBuilderState,
        id: String,
        mirrorX: Boolean
    ): ShipBuilderState {
        return state.copy(
            placedHulls = state.placedHulls.map {
                if (it.id == id) {
                    if (mirrorX) it.copy(mirrorX = !it.mirrorX) else it.copy(mirrorY = !it.mirrorY)
                } else it
            },
            placedModules = state.placedModules.map {
                if (it.id == id) {
                    if (mirrorX) it.copy(mirrorX = !it.mirrorX) else it.copy(mirrorY = !it.mirrorY)
                } else it
            },
            placedTurrets = state.placedTurrets.map {
                if (it.id == id) {
                    if (mirrorX) it.copy(mirrorX = !it.mirrorX) else it.copy(mirrorY = !it.mirrorY)
                } else it
            },
        )
    }

    // --- Defaults ---

    private fun defaultAttributesFor(itemType: ItemType): ItemAttributes = when (itemType) {
        ItemType.HULL -> ItemAttributes.HullAttributes(
            armour = SerializableArmourStats(5f, 2f),
            sizeCategory = "Medium",
            mass = 50f,
        )

        ItemType.MODULE -> ItemAttributes.ModuleAttributes(
            systemType = "REACTOR",
            maxHp = 100f,
            density = 8f,
            mass = 20f,
        )

        ItemType.TURRET -> ItemAttributes.TurretAttributes(
            sizeCategory = "Medium",
            isFixed = false,
            defaultFacing = 0f,
            isLimitedRotation = false,
            mass = 10f,
        )

        ItemType.KEEL -> ItemAttributes.KeelAttributes(
            armour = SerializableArmourStats(5f, 2f),
            sizeCategory = "Medium",
            mass = 40f,
            maxHp = 150f,
            lift = 200f,
            shipClass = "",
        )
    }

    private fun defaultNameFor(itemType: ItemType) = when (itemType) {
        ItemType.HULL -> "Custom Hull $nextId"
        ItemType.MODULE -> "Custom Module $nextId"
        ItemType.TURRET -> "Custom Turret $nextId"
        ItemType.KEEL -> "Custom Keel $nextId"
    }

    private fun autoSave() {
        viewModelScope.launch {
            try {
                repository.save(_state.value.toShipDesign())
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Persist an item definition to the on-disk library. Fire-and-forget; failures
     * are logged but do not block the in-memory state update.
     */
    private fun persistLibraryItem(item: ItemDefinition) {
        viewModelScope.launch {
            try {
                itemLibrary.save(item)
            } catch (e: Exception) {
                println("Failed to save item to library: $e")
            }
        }
    }

    private fun deleteLibraryItem(item: ItemDefinition) {
        viewModelScope.launch {
            try {
                itemLibrary.delete(item.id)
            } catch (e: Exception) {
                println("Failed to delete item ${item.id}: $e")
            }
        }
    }

    /**
     * Asset export (Item A): drive the [RepoExporter] for either an item or design and
     * map the result to a user-visible side effect. The slug is derived from the raw
     * name + the subject's id (the id seeds the fallback for empty slugs).
     *
     * Toast wording is hardcoded English here rather than routed through `getString`/
     * `LFRes`. The Compose Resources `getString` API is suspending and reads from a
     * runtime-initialised resource bundle that is not available in plain JVM unit
     * tests; threading it through would force every test to spin up a Compose runtime
     * harness for one string lookup. The format strings still live in `strings.xml` +
     * `LFRes.String` for when the project introduces additional locales — at that
     * point the toast layer (or a dedicated format service) takes over the lookup.
     */
    private fun handleExport(
        content: String,
        targetSubdir: String,
        nameForSlug: String,
        subject: ExportSubject,
    ) {
        val slug = toSlug(nameForSlug, fallbackSeed = subject.id)
        val result = repoExporter.export(
            content = content,
            targetSubdir = targetSubdir,
            slug = slug,
            replacing = subject,
        )
        viewModelScope.launch {
            sendSideEffect(result.toSideEffect())
        }
    }

    private fun ExportResult.toSideEffect(): ShipBuilderSideEffect = when (this) {
        is ExportResult.Wrote -> ShipBuilderSideEffect.ShowToast(
            text = if (isOverwrite) {
                "Overwrote $relativeRepoPath"
            } else {
                "Exported to $relativeRepoPath"
            },
        )

        is ExportResult.RequiresClipboard -> ShipBuilderSideEffect.CopyToClipboard(
            text = content,
            toastMessage = "JSON copied — paste into $suggestionRelativePath",
        )

        is ExportResult.Error -> ShipBuilderSideEffect.ShowToast(
            text = "Export failed: $reason",
        )

        is ExportResult.BundleCollision -> ShipBuilderSideEffect.ShowToast(
            text = "Slug \"$bundledAssetName\" matches bundled asset — rename to disambiguate",
        )
    }
}

fun ShipBuilderState.toShipDesign(): ShipDesign = ShipDesign(
    name = designName, itemDefinitions = itemDefinitions,
    placedKeel = placedKeel,
    placedHulls = placedHulls, placedModules = placedModules, placedTurrets = placedTurrets,
    slotAssignments = slotAssignments,
)

private fun ShipBuilderState.emptySlots(): List<ResolvedShipSlot> =
    resolvedSlots().filter { !it.isOccupied }
