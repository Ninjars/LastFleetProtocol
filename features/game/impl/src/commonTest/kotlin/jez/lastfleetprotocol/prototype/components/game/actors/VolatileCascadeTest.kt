package jez.lastfleetprotocol.prototype.components.game.actors

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.VolatileDestruction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Phase 3 / U9 (R8): volatile-module cook-off. A destroyed volatile module lights a short fuse and,
 * on expiry, fires an intra-ship [jez.lastfleetprotocol.prototype.components.game.combat.AreaBurst]
 * plus an explosion VFX event — the burst can cascade into neighbouring criticals and tip a ship
 * past its loss threshold. Drives [Ship.serviceVolatileFuses] + [Ship.updateLifecycle] directly (the
 * same order [Ship.update] uses), so no Kubriko harness is needed.
 */
class VolatileCascadeTest {

    private val detonations = mutableListOf<ImpactEvent.VolatileDetonation>()
    private val sink: (ImpactEvent) -> Unit = { e ->
        if (e is ImpactEvent.VolatileDetonation) detonations += e
    }

    @BeforeTest
    fun setup() {
        BattleEvents.reset()
        BattleEvents.subscribe(sink)
        detonations.clear()
    }

    @AfterTest
    fun teardown() = BattleEvents.reset()

    private fun square(cx: Float, cy: Float, h: Float) = listOf(
        SceneOffset((cx - h).sceneUnit, (cy - h).sceneUnit),
        SceneOffset((cx + h).sceneUnit, (cy - h).sceneUnit),
        SceneOffset((cx + h).sceneUnit, (cy + h).sceneUnit),
        SceneOffset((cx - h).sceneUnit, (cy + h).sceneUnit),
    )

    private fun makeSpec() = ShipSpec(
        totalMass = 100f,
        movementConfig = MovementConfig(0f, 0f, 0f, 0f),
        combatStats = CombatStats(evasionModifier = 1f, damageControlTeams = 1),
        hulls = emptyList(),
    )

    private fun makeShip(systems: ShipSystems) = Ship(
        spec = makeSpec(),
        initialPosition = SceneOffset.Zero,
        teamId = Ship.TEAM_ENEMY,
        shipSystems = systems,
    )

    /** Core hard-criticals (all healthy) plus a bridge, so the ship stays Active until a critical dies. */
    private fun coreSystems(vararg extra: InternalSystemSpec) = ShipSystems(
        listOf(
            InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 80f, density = 4f, mass = 5f, id = "eng", bounds = square(-200f, 0f, 3f)),
            InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 60f, density = 3f, mass = 5f, id = "bridge", bounds = square(-220f, 0f, 3f)),
            InternalSystemSpec(InternalSystemType.KEEL, maxHp = 120f, density = 8f, mass = 5f, id = "keel", bounds = square(-240f, 0f, 3f)),
            *extra,
        ),
    )

    @Test
    fun volatileModule_cooksOffAfterFuse_cascadesToDestroyReactor() {
        // A volatile magazine adjacent to the reactor; its blast reaches the reactor (within radius).
        val systems = coreSystems(
            InternalSystemSpec(InternalSystemType.WEAPON, maxHp = 10f, density = 1f, mass = 1f, id = "mag", bounds = square(0f, 0f, 5f), volatile = VolatileDestruction(radius = 50f, strength = 1000f)),
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 5f, mass = 5f, id = "rx", bounds = square(20f, 0f, 5f)),
        )
        val ship = makeShip(systems)

        // Destroy the magazine — a WEAPON, not a hard-critical, so no immediate kill.
        systems.systemById("mag")!!.takeDamage(1_000_000f)

        // Within the fuse window: fuse lit, nothing has exploded yet, ship still Active.
        ship.serviceVolatileFuses(16)
        ship.updateLifecycle(16)
        assertIs<ShipLifecycle.Active>(ship.lifecycle)
        assertFalse(systems.systemById("rx")!!.isDestroyed, "reactor intact before the fuse expires")
        assertTrue(detonations.isEmpty(), "no detonation before the fuse expires")

        // Past the fuse: cook-off destroys the reactor → permanent kill next loss eval.
        ship.serviceVolatileFuses(400)
        ship.updateLifecycle(16)
        assertTrue(systems.systemById("rx")!!.isDestroyed, "cascade destroyed the reactor")
        assertEquals(DestructionCause.HULL, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
        assertTrue(systems.systemById("mag")!!.hasFiredVolatileBurst)
        assertEquals(1, detonations.size, "one cook-off explosion VFX emitted")
        assertEquals(ship.displayName, detonations.first().shipName)
    }

    @Test
    fun volatileModule_cooksOffExactlyOnce_noDoubleFire() {
        // A volatile module whose small blast reaches nothing critical — after it cooks off the ship
        // fights on, so repeated servicing across many frames must not re-detonate it.
        val systems = coreSystems(
            InternalSystemSpec(InternalSystemType.WEAPON, maxHp = 10f, density = 1f, mass = 1f, id = "mag", bounds = square(0f, 0f, 2f), volatile = VolatileDestruction(radius = 1f, strength = 50f)),
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 5f, mass = 5f, id = "rx", bounds = square(500f, 0f, 5f)),
        )
        val ship = makeShip(systems)

        systems.systemById("mag")!!.takeDamage(1_000_000f)
        repeat(20) {
            ship.serviceVolatileFuses(100)
            ship.updateLifecycle(16)
        }

        assertEquals(1, detonations.size, "a volatile module cooks off exactly once, never re-fires")
        assertTrue(systems.systemById("mag")!!.hasFiredVolatileBurst)
        assertIs<ShipLifecycle.Active>(ship.lifecycle) // nothing critical was in blast range
    }

    @Test
    fun destroyedVolatileCritical_boomsAtKillFrame_evenBeforeFuseExpires() {
        // A volatile reactor: destroying it is an immediate hard-critical kill BEFORE its fuse runs.
        // The kill-frame boom (emitVolatileBoomOnDeath) still fires the explosion so the moment reads.
        val systems = coreSystems(
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 5f, mass = 5f, id = "rx", bounds = square(0f, 0f, 5f), volatile = VolatileDestruction(radius = 30f, strength = 500f)),
        )
        val ship = makeShip(systems)

        systems.systemById("rx")!!.takeDamage(1_000_000f)
        ship.serviceVolatileFuses(16) // lights the fuse; nowhere near the 333ms expiry
        assertTrue(detonations.isEmpty(), "fuse not yet expired")

        ship.updateLifecycle(16) // reactor destroyed → Destroyed(HULL) → kill-frame boom
        assertEquals(DestructionCause.HULL, assertIs<ShipLifecycle.Destroyed>(ship.lifecycle).cause)
        assertEquals(1, detonations.size, "kill-frame cook-off still shows the explosion")
        assertTrue(systems.systemById("rx")!!.hasFiredVolatileBurst)
    }

    @Test
    fun nonVolatileModuleDestruction_neverDetonates() {
        val systems = coreSystems(
            InternalSystemSpec(InternalSystemType.WEAPON, maxHp = 10f, density = 1f, mass = 1f, id = "gun", bounds = square(0f, 0f, 3f)),
        )
        val ship = makeShip(systems)

        systems.systemById("gun")!!.takeDamage(1_000_000f)
        repeat(10) {
            ship.serviceVolatileFuses(100)
            ship.updateLifecycle(16)
        }
        assertTrue(detonations.isEmpty(), "an inert module never cooks off")
    }
}
