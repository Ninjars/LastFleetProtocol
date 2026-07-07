package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.actors.TargetFilter
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.makeSystems
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.gamecore.data.AmmoType
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.GunData
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.ProjectileStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import kotlin.test.Test
import kotlin.test.assertSame

/**
 * Spinal-Weapons U6 (R6) — turret target suitability.
 *
 * The core observable: a ship shoots the enemy its weapons can *damage*, not the blindly-nearest one.
 * Each redirect test deliberately places the *preferred* target FARTHER than the un-preferred one, so
 * the old nearest-valid selection would pick the wrong ship — proving suitability, not distance, drove
 * the choice. Focus-fire lock still constrains the candidate set, and flat-suitability ties fall back
 * to nearest (deterministically).
 *
 * Fixtures pit two weapon archetypes against two hull archetypes:
 * - **PDC** — high to-hit, tiny AP, low damage: shreds a soft interceptor, can't scratch a belt.
 * - **Ram** — low to-hit, huge AP, high damage: over-penetrates a nimble interceptor it rarely hits,
 *   punches a slow cruiser it always hits.
 * - **interceptor** — high evasion, negligible armour.  **cruiser** — no evasion, hard belt.
 */
class TargetSuitabilityTests {

    // ---- weapon / hull archetypes -------------------------------------------

    private fun gun(toHit: Float, ap: Float, damage: Float, ammo: AmmoType = AmmoType.AP): GunData = GunData(
        projectileStats = ProjectileStats(
            damage = damage, armourPiercing = ap, toHitModifier = toHit,
            speed = 200f, lifetimeMs = 4000, ammoType = ammo, // no drag ⇒ 800m reach, no AP decay
        ),
        aimTolerance = AngleRadians.TwoPi / 1440f,
        magazineCapacity = 100, reloadMilliseconds = 2000,
        shotsPerBurst = 3, burstCycleMilliseconds = 100, cycleMilliseconds = 700,
    )

    private val pdcGun = gun(toHit = 0.9f, ap = 2f, damage = 5f)
    private val ramGun = gun(toHit = 0.0f, ap = 50f, damage = 100f)

    private fun shooter(position: SceneOffset, weapon: GunData, enemies: () -> List<Ship>): Ship = Ship(
        spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(0f, 0f, 0f, 0f),
            combatStats = CombatStats(evasionModifier = 0f),
            hulls = emptyList(),
        ),
        initialPosition = position,
        teamId = Ship.TEAM_PLAYER,
        targetProvider = enemies,
        shipSystems = makeSystems(),
        turretsConfig = listOf(
            TurretConfig(offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = weapon),
        ),
    )

    /** An enemy hull with [evasion] and a uniform belt of [hardness] (density mirrors it). */
    private fun target(position: SceneOffset, evasion: Float, hardness: Float): Ship = Ship(
        spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(0f, 0f, 0f, 0f),
            combatStats = CombatStats(evasionModifier = evasion),
            hulls = listOf(HullDefinition(vertices = emptyList(), armour = ArmourStats(hardness, hardness), mass = 1f)),
        ),
        initialPosition = position,
        teamId = Ship.TEAM_ENEMY,
        shipSystems = makeSystems(),
    )

    private fun interceptor(position: SceneOffset) = target(position, evasion = 0.85f, hardness = 1f)
    private fun cruiser(position: SceneOffset) = target(position, evasion = 0.0f, hardness = 30f)

    private fun fireAt(shooter: Ship) {
        BasicAI().apply { setCommand(SquadronCommand.HoldAndFire) }.update(shooter, deltaMs = 600)
    }

    // ---- redirect tests: suitability beats nearest --------------------------

    @Test
    fun pdcPicksTheInterceptorOverANearerCruiser() {
        lateinit var farInterceptor: Ship
        lateinit var nearCruiser: Ship
        val pdc = shooter(point(0f, 0f), pdcGun) { listOf(nearCruiser, farInterceptor) }
        nearCruiser = cruiser(point(300f, 0f))
        farInterceptor = interceptor(point(700f, 0f))

        fireAt(pdc)

        assertSame(
            farInterceptor, pdc.combatTarget,
            "PDC can't fuse the cruiser's belt — it shoots the interceptor it shreds, though it's farther",
        )
    }

    @Test
    fun ramPicksTheCruiserOverANearerInterceptor() {
        lateinit var nearInterceptor: Ship
        lateinit var farCruiser: Ship
        val ram = shooter(point(0f, 0f), ramGun) { listOf(nearInterceptor, farCruiser) }
        nearInterceptor = interceptor(point(300f, 0f))
        farCruiser = cruiser(point(700f, 0f))

        fireAt(ram)

        assertSame(
            farCruiser, ram.combatTarget,
            "Ram rarely hits the nimble interceptor — it shoots the cruiser it always hits and pierces, though it's farther",
        )
    }

    // ---- focus-fire lock still constrains -----------------------------------

    @Test
    fun focusFireLockOverridesSuitability() {
        lateinit var soft: Ship
        lateinit var belt: Ship
        val pdc = shooter(point(0f, 0f), pdcGun) { listOf(soft, belt) }
        soft = interceptor(point(300f, 0f)) // PDC's suitability favourite
        belt = cruiser(point(700f, 0f))

        // The squadron designates the cruiser — the lock filters before suitability scoring.
        pdc.targetFilter = TargetFilter.OnlyTheseShips(setOf(belt))
        fireAt(pdc)

        assertSame(belt, pdc.combatTarget, "focus-fire lock constrains the candidate set ahead of suitability (R7)")
    }

    // ---- deterministic tie-break --------------------------------------------

    @Test
    fun flatSuitabilityFallsBackToNearest() {
        // Two identical cruisers vs a Ram: equal suitability ⇒ the nearer one wins (preserves today's
        // behaviour whenever the score can't distinguish targets).
        lateinit var near: Ship
        lateinit var far: Ship
        val ram = shooter(point(0f, 0f), ramGun) { listOf(far, near) } // provider lists far first
        far = cruiser(point(700f, 0f))
        near = cruiser(point(300f, 0f))

        fireAt(ram)

        assertSame(near, ram.combatTarget, "equal-suitability candidates resolve to the nearer, not list order")
    }

    @Test
    fun selectionIsOrderIndependentForDistinctScores() {
        // The Ram's cruiser preference must not depend on candidate ordering.
        val cruiserFirst = run {
            lateinit var i: Ship
            lateinit var c: Ship
            val ram = shooter(point(0f, 0f), ramGun) { listOf(c, i) }
            i = interceptor(point(300f, 0f)); c = cruiser(point(700f, 0f))
            fireAt(ram); ram.combatTarget to c
        }
        val interceptorFirst = run {
            lateinit var i: Ship
            lateinit var c: Ship
            val ram = shooter(point(0f, 0f), ramGun) { listOf(i, c) }
            i = interceptor(point(300f, 0f)); c = cruiser(point(700f, 0f))
            fireAt(ram); ram.combatTarget to c
        }
        assertSame(cruiserFirst.second, cruiserFirst.first, "cruiser wins regardless of order (list A)")
        assertSame(interceptorFirst.second, interceptorFirst.first, "cruiser wins regardless of order (list B)")
    }
}
