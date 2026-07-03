package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

import jez.lastfleetprotocol.prototype.components.gamecore.data.AmmoType
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import lastfleetprotocol.components.game_core.api.generated.resources.Res
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Phase 3 / Unit 11 (R14, R16) — the hand-authored validation fleet's data guards.
 *
 * These lock the *authoring* invariants of the bundled fleet (the shipped default-ship JSON
 * plus `turret_guns.json`), distinct from the combat-resolution TTK band which is guarded by the
 * headless skirmish smoke test in `:features:game:impl`. They fail before a fleet edit silently
 * drops the AP/HE contrast (R14), the combined-arms HE-coverage invariant, per-class evasion (R15),
 * directional armour (R4), or the volatile-reactor cascade hook (R8).
 */
class ValidationFleetTest {

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun loadShip(filename: String): ShipDesign =
        json.decodeFromString(Res.readBytes("files/default_ships/$filename.json").decodeToString())

    private suspend fun loadGuns(): Map<String, GunData> =
        json.decodeFromString(Res.readBytes("files/turret_guns.json").decodeToString())

    private fun ShipDesign.keel(): ItemAttributes.KeelAttributes =
        itemDefinitions.map { it.attributes }.filterIsInstance<ItemAttributes.KeelAttributes>().single()

    private fun ShipDesign.reactor(): ItemAttributes.ModuleAttributes =
        itemDefinitions.map { it.attributes }
            .filterIsInstance<ItemAttributes.ModuleAttributes>()
            .single { it.systemType == "REACTOR" }

    /** Ammo archetypes carried by a ship's mounted weapons, via turretConfigId → gun → ammoType. */
    private fun ShipDesign.ammoTypes(guns: Map<String, GunData>): List<AmmoType> =
        slotAssignments
            .filter { it.mountedKind == MountedSlotKind.WEAPON }
            .mapNotNull { it.turretConfigId }
            .map { id ->
                assertNotNull(guns[id], "weapon references unknown turretConfigId '$id'").projectileStats.ammoType
            }

    @Test
    fun validationFleet_convertsWithPerShipEvasionAndDamageControl() = runTest {
        val guns = loadGuns()
        for (filename in DefaultShipDesignLoader.SHIP_FILENAMES) {
            val design = loadShip(filename)
            val config = convertShipDesign(design, guns).getOrThrow()
            // Per-ship evasion (R15) must reach the runtime CombatStats, not the 1.0 uniform fallback.
            assertNotNull(design.keel().evasionModifier, "$filename must author an evasionModifier (R15)")
            assertEquals(
                design.keel().evasionModifier,
                config.combatStats.evasionModifier,
                "$filename evasion must propagate to CombatStats",
            )
            assertTrue(config.combatStats.damageControlTeams >= 1, "$filename needs ≥1 damage-control team (R10)")
            assertTrue(config.combatStats.repairRatePerSecond > 0f, "$filename needs a positive repair rate (R10)")
        }
    }

    @Test
    fun lightShipsAreMoreEvasiveThanHeavies() = runTest {
        val light = loadShip("enemy_light").keel().evasionModifier!!
        val medium = loadShip("enemy_medium").keel().evasionModifier!!
        val heavy = loadShip("enemy_heavy").keel().evasionModifier!!
        // R15: evasion is the focus-fire disperser — a light fighter is costly to hold under fire, a
        // slow cruiser is an easy target. Strictly ordered so the contrast can't be flattened.
        assertTrue(light > medium, "light ($light) must out-evade the frigate ($medium)")
        assertTrue(medium > heavy, "frigate ($medium) must out-evade the cruiser ($heavy)")
    }

    @Test
    fun keelsAuthorDirectionalArmour() = runTest {
        for (filename in DefaultShipDesignLoader.SHIP_FILENAMES) {
            val armour = loadShip(filename).keel().armour
            // R4: front tougher than rear, so "angle armour toward fire" is a real, legible choice.
            assertTrue(
                armour.frontMultiplier > armour.rearMultiplier,
                "$filename front armour (${armour.frontMultiplier}) must exceed rear (${armour.rearMultiplier})",
            )
        }
    }

    @Test
    fun reactorsAreVolatileForCascades() = runTest {
        for (filename in DefaultShipDesignLoader.SHIP_FILENAMES) {
            val volatile = loadShip(filename).reactor().volatile
            // R8: a destroyed reactor cooks off — the "reactor cascade" story needs an authored payload.
            assertNotNull(volatile, "$filename reactor must be volatile (R8 cascade)")
            assertTrue(volatile.radius > 0f && volatile.strength > 0f, "$filename reactor cook-off must have reach + payload")
        }
    }

    @Test
    fun fleetFieldsBothAmmoArchetypes() = runTest {
        val guns = loadGuns()
        val fleetAmmo = DefaultShipDesignLoader.SHIP_FILENAMES.flatMap { loadShip(it).ammoTypes(guns) }.toSet()
        // R14: the model's contrast only exists if both archetypes are actually fielded somewhere.
        assertEquals(setOf(AmmoType.AP, AmmoType.HE), fleetAmmo, "the fleet must field both AP and HE (R14)")
    }

    @Test
    fun heCoverageInvariant_forcesThatBeatThickArmourFieldHe() = runTest {
        val guns = loadGuns()
        // R14 fleet-authoring invariant: with no mid-combat ammo switching, any force expected to
        // defeat thick-armour roles must field HE coverage (combined-arms is a composition property).
        // The player force (the lone player_ship) must beat the whole enemy fleet incl. the cruiser,
        // so it must itself field HE.
        val playerAmmo = loadShip("player_ship").ammoTypes(guns)
        assertTrue(AmmoType.HE in playerAmmo, "the player force must field HE to crack thick armour (R14)")
        assertTrue(AmmoType.AP in playerAmmo, "the player force keeps AP for deep criticals (combined arms)")

        // The enemy force is combined-arms at the fleet level: its HE comes from the light + frigate,
        // not the pure-AP cruiser.
        val enemyForceAmmo = listOf("enemy_light", "enemy_medium", "enemy_heavy")
            .flatMap { loadShip(it).ammoTypes(guns) }
        assertTrue(AmmoType.HE in enemyForceAmmo, "the enemy force must field HE somewhere (R14)")
    }
}
