package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import com.pandulapeter.kubriko.types.SceneOffset
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ItemDefinition(
    val id: String,
    val name: String,
    val vertices: List<@Serializable(with = SceneOffsetSerializer::class) SceneOffset>,
    val attributes: ItemAttributes,
) {
    val itemType: ItemType by lazy {
        when (attributes) {
            is ItemAttributes.HullAttributes -> ItemType.HULL
            is ItemAttributes.ModuleAttributes -> ItemType.MODULE
            is ItemAttributes.TurretAttributes -> ItemType.TURRET
            is ItemAttributes.KeelAttributes -> ItemType.KEEL
        }
    }
}

@Serializable
enum class ItemType { HULL, MODULE, TURRET, KEEL }

/**
 * Serialized mirror of the runtime
 * [jez.lastfleetprotocol.prototype.components.gamecore.data.VolatileDestruction] (Phase 3 / U11, R8):
 * the JSON authoring surface for a module's cook-off. Kept as its own serializable DTO (the runtime
 * type is plain data, not `@Serializable`) so the converter maps it explicitly at load time.
 */
@Serializable
data class SerializableVolatile(
    val radius: Float,
    val strength: Float,
)

/**
 * Shared contract for item attributes whose pieces form part of the ship's outer
 * silhouette — i.e., contribute to hull polygon geometry, collision, and per-axis
 * drag aggregation. Implemented by [ItemAttributes.HullAttributes] and
 * [ItemAttributes.KeelAttributes]. Sits orthogonally to the [ItemAttributes] sealed
 * hierarchy so drag aggregation can iterate one combined list without cast-fallthrough.
 * Future exterior part types (wings, stabilisers) can implement this without a
 * cascading refactor of drag consumers.
 */
interface ExternalPartAttributes {
    val armour: SerializableArmourStats
    val forwardDragModifier: Float
    val lateralDragModifier: Float
    val reverseDragModifier: Float
    val slots: List<SlotDefinition>
}

@Serializable
sealed interface ItemAttributes {
    val mass: Float

    @Serializable
    @SerialName("hull")
    data class HullAttributes(
        override val armour: SerializableArmourStats,
        val sizeCategory: String,
        override val mass: Float,
        override val forwardDragModifier: Float = 1.0f,
        override val lateralDragModifier: Float = 1.0f,
        override val reverseDragModifier: Float = 1.0f,
        override val slots: List<SlotDefinition> = emptyList(),
    ) : ItemAttributes, ExternalPartAttributes

    @Serializable
    @SerialName("module")
    data class ModuleAttributes(
        val systemType: String,
        val maxHp: Float,
        val density: Float,
        override val mass: Float,
        val forwardThrust: Float = 0f,
        val lateralThrust: Float = 0f,
        val reverseThrust: Float = 0f,
        val angularThrust: Float = 0f,
        /**
         * Damage-control servicing order (Phase 3 / U8, R10) — copied onto the emitted
         * [InternalSystemSpec.repairPriority]. Higher = repaired sooner; default `0`. Authored
         * higher on loss-critical modules (reactor/bridge/engine) so DC restores capability first.
         */
        val repairPriority: Int = 0,
        /**
         * Optional volatile cook-off payload (Phase 3 / U9 + U11, R8) — copied onto the emitted
         * [jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec.volatile]. When
         * the module is destroyed it detonates after a short fuse, an intra-ship area burst that can
         * cascade into neighbours (the "reactor cascade" / magazine cook-off story). Absent → inert.
         * Authored on reactors and magazine-class weapon modules in the validation fleet (U11).
         */
        val volatile: SerializableVolatile? = null,
    ) : ItemAttributes

    @Serializable
    @SerialName("turret")
    data class TurretAttributes(
        override val mass: Float,
        val sizeCategory: String,
        val isFixed: Boolean = false,
        val defaultFacing: Float = 0f,
        val isLimitedRotation: Boolean = false,
        val minAngle: Float = 0f,
        val maxAngle: Float = 0f,
        /**
         * HP and density of the turret as a damageable [InternalSystemType.WEAPON] module
         * (Phase 3 / U6, R6): the converter emits an `InternalSystemSpec` from these so a turret
         * can be disabled/destroyed (silencing its fire) like any other module. Defaulted so the
         * existing fleet JSON loads unchanged; real per-archetype values are authored in U11.
         * Density (vs the round's armour-piercing) governs absorption, like other modules — kept
         * low because turrets ride exposed on the hull.
         */
        val maxHp: Float = 40f,
        val density: Float = 4f,
        /**
         * Damage-control servicing order for the turret-as-[InternalSystemType.WEAPON] module
         * (Phase 3 / U8, R10). Defaults `0` — weapons sit behind the loss-critical core systems in
         * the repair queue, so DC restores power/helm/guidance before re-arming a silenced turret.
         */
        val repairPriority: Int = 0,
    ) : ItemAttributes

    /**
     * Attributes for a Keel — the mandatory one-per-ship hull piece that defines
     * the ship's class and provides its lift budget. Structurally a hull piece
     * (implements [ExternalPartAttributes]) plus three Keel-specific fields:
     * [lift] (the ship's lift capacity), [shipClass] (fighter/frigate/cruiser/etc.,
     * free-form label in Slice B), and [maxHp] (HP of the KEEL internal system,
     * read by the converter when emitting the KEEL [InternalSystemSpec]).
     */
    @Serializable
    @SerialName("keel")
    data class KeelAttributes(
        override val armour: SerializableArmourStats,
        val sizeCategory: String,
        override val mass: Float,
        override val forwardDragModifier: Float = 1.0f,
        override val lateralDragModifier: Float = 1.0f,
        override val reverseDragModifier: Float = 1.0f,
        val maxHp: Float = 100f,
        val lift: Float = 0f,
        val shipClass: String = "",
        /**
         * Spinal-Weapons U4 (R4, C4): authored combat behaviour — `"line"` (default) or
         * `"attack_run"` (light spinal craft that fights in a REPOSITION→RUN→BREAK loop). Scopes the
         * whole ship, so it lives on the keel alongside [shipClass]. Threads to
         * `ShipConfig.combatBehaviour` → `ShipSpec`. Default `"line"` keeps existing ships unchanged.
         */
        val combatBehaviour: String = "line",
        /**
         * Spinal-Weapons U5 (R5): authored **default engagement posture** — the ship's
         * ammunition-doctrine self-knowledge. `"standoff"` (default) = Orbit + Effective (HE
         * screens stand off); `"close"` = Chase + Close (AP hunters close for penetration margin).
         * Scopes the whole ship, so it lives on the keel alongside [shipClass]/[combatBehaviour].
         * Threads to `ShipConfig.combatPosture` → `ShipSpec.defaultCombatPosture`; consumed only
         * when no admiral posture is in force. Default `"standoff"` keeps existing ships unchanged.
         */
        val combatPosture: String = "standoff",
        /**
         * Per-ship evasion (Phase 3 / U10 + U11, R15) — the focus-fire disperser fed to the resolver's
         * to-hit check via [jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats]. Sits
         * on the keel because it scopes the whole hull. Higher = harder to hit (a fast light fighter),
         * lower = an easy target (a slow cruiser). `null` → the converter's `defaultEvasionModifier`
         * fallback, so un-authored keels are unchanged. Authored per class in the validation fleet (U11).
         */
        val evasionModifier: Float? = null,
        /**
         * Autonomous Combat Foundation / U4 (R10) — the **active-evasion envelope** the ship jinks
         * within under pre-impact threat, carried on the keel because it scopes the whole hull.
         * [evasionJinkMagnitude] is the maximum lateral offset (scene units); [evasionJinkPeriodMs]
         * the weave period (ms). Both `null` (default) ⇒ the converter writes `0` ⇒ **no jink**, so
         * un-authored designs keep byte-identical kinematics (the R7 golden does not re-pin). Only the
         * curated reference roster authors these; a light gets a large magnitude / short period, a
         * heavy near-zero.
         */
        val evasionJinkMagnitude: Float? = null,
        val evasionJinkPeriodMs: Float? = null,
        /**
         * Ship-level damage-control dial (Phase 3 / U8, R10), carried by the keel because it scopes
         * the whole hull. [damageControlTeams] = systems serviceable concurrently each tick;
         * [repairRatePerSecond] = HP restored per team per second. The converter copies these onto
         * [jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats]. Defaults (`1` team,
         * `0` rate) keep an un-authored keel repair-free; U11 tunes per class.
         */
        val damageControlTeams: Int = 1,
        val repairRatePerSecond: Float = 0f,
        override val slots: List<SlotDefinition> = emptyList(),
    ) : ItemAttributes, ExternalPartAttributes
}
