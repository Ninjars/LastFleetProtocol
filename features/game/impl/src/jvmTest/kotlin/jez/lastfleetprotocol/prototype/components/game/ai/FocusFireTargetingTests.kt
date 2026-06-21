package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.TargetFilter
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.makeSystems
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.game.managers.SquadronBinding
import jez.lastfleetprotocol.prototype.components.game.managers.applySquadronTick
import jez.lastfleetprotocol.prototype.components.game.managers.resolveFocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.asSquadronMember
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Unit 5 — focus-fire target seam (R7) + autonomous fallback (R10).
 *
 * Two layers are exercised:
 * 1. **[BasicAI] honours [Ship.targetFilter]** — globally-nearest is constrained to the admissible
 *    set; default [TargetFilter.All] preserves R10 autonomous nearest.
 * 2. **End-to-end through [applySquadronTick]** — a focus designation on the real Unit 1 [Squadron]
 *    resolves to concrete enemy ships and reaches each member's turret target via `setTarget`,
 *    proving the seam, not just AI state.
 *
 * R7 is **instrumented for the keep/cut judgement (R19)**: the redirect tests below assert that
 * focus-fire picks a target autonomous selection would *not* (a farther enemy over a nearer one),
 * which is exactly the observable the keep/cut bar needs.
 */
class FocusFireTargetingTests {

    /** A player squadron of [members] ships, each carrying its own [BasicAI], targeting [enemies]. */
    private fun playerShip(position: SceneOffset, enemies: () -> List<Ship>): Ship =
        Ship(
            spec = SHIP_SPEC,
            initialPosition = position,
            teamId = Ship.TEAM_PLAYER,
            targetProvider = enemies,
            aiModules = listOf(BasicAI()),
            shipSystems = makeSystems(),
            turretsConfig = listOf(
                jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig(
                    offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = BasicAITestShips.standardGun,
                ),
            ),
        )

    private val SHIP_SPEC = jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec(
        totalMass = 100f,
        movementConfig = jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig(
            forwardThrust = 0f, lateralThrust = 0f, reverseThrust = 0f, angularThrust = 0f,
        ),
        combatStats = jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats(evasionModifier = 1f),
        hulls = emptyList(),
    )

    private fun ai(ship: Ship): BasicAI = ship.aiModules.filterIsInstance<BasicAI>().single()

    // ---- Layer 1: BasicAI honours Ship.targetFilter --------------------------

    @Test
    fun defaultFilterIsAll_picksGloballyNearest_R10() {
        lateinit var near: Ship
        lateinit var far: Ship
        val shooter = armedShip(point(0f, 0f)) { listOf(near, far) }
        near = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        far = armedShip(point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        BasicAI().apply { setCommand(SquadronCommand.HoldAndFire) }.update(shooter, deltaMs = 600)

        assertSame(near, shooter.combatTarget, "default TargetFilter.All ⇒ autonomous globally-nearest (R10)")
    }

    @Test
    fun focusFilterRedirectsTargetPriority_overridesNearest_R7() {
        // Instrumentation for the keep/cut bar (R19): focus-fire picks the FAR enemy that autonomous
        // selection would never choose. This is the measurable redirect.
        lateinit var near: Ship
        lateinit var far: Ship
        val shooter = armedShip(point(0f, 0f)) { listOf(near, far) }
        near = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        far = armedShip(point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        shooter.targetFilter = TargetFilter.OnlyTheseShips(setOf(far))
        BasicAI().apply { setCommand(SquadronCommand.HoldAndFire) }.update(shooter, deltaMs = 600)

        assertSame(far, shooter.combatTarget, "focus-fire redirects to the designated enemy over the nearer one (R7)")
    }

    @Test
    fun emptyFocusSet_meansNoAdmissibleTarget_setTargetNull() {
        // An OnlyTheseShips({}) admits nobody — the tick never builds this (it resets to All), but
        // BasicAI must degrade gracefully: no admissible target ⇒ setTarget(null), no crash.
        lateinit var enemy: Ship
        val shooter = armedShip(point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)

        shooter.targetFilter = TargetFilter.OnlyTheseShips(emptySet())
        BasicAI().apply { setCommand(SquadronCommand.HoldAndFire) }.update(shooter, deltaMs = 600)

        assertNull(shooter.combatTarget, "no admissible target under the filter ⇒ no target")
    }

    // ---- Layer 2: end-to-end through applySquadronTick (the engagement lock seam) -----

    @Test
    fun contactLocksOntoEnemySquadron_andFiltersMembersToItsShips() {
        // The engagement lock reuses the target-filter seam: an in-range enemy makes the player
        // squadron lock onto that enemy SQUADRON, and each member's target is constrained to that
        // squadron's live ships.
        lateinit var enemies: List<Ship>
        val attacker0 = playerShip(point(0f, 0f)) { enemies }
        val attacker1 = playerShip(point(50f, 0f)) { enemies }
        val enemyA = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val enemyB = armedShip(point(700f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(enemyA, enemyB)

        val player = squadronOf("pl", listOf(attacker0, attacker1))
        val enemy = squadronOf("en", listOf(enemyA, enemyB))

        applySquadronTick(player, opposingBindings = listOf(enemy))
        assertTrue(player.squadron.isEngaged, "in-range contact locks the squadron on")
        listOf(attacker0, attacker1).forEach {
            assertTrue(it.targetFilter is TargetFilter.OnlyTheseShips, "members filtered to the locked squadron")
            ai(it).update(it, deltaMs = 600)
        }
        // Each member fires at a member of the locked enemy squadron (nearest among them).
        assertSame(enemyA, attacker0.combatTarget)
        assertSame(enemyA, attacker1.combatTarget)
    }

    @Test
    fun lockRePicksSurvivingMember_whenTheCurrentTargetDies() {
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        val enemyNear = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val enemyFar = armedShip(point(700f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(enemyNear, enemyFar)

        val player = squadronOf("pl", listOf(attacker))
        val enemy = squadronOf("en", listOf(enemyNear, enemyFar))

        applySquadronTick(player, opposingBindings = listOf(enemy))
        ai(attacker).update(attacker, deltaMs = 600)
        assertSame(enemyNear, attacker.combatTarget, "locked squadron ⇒ nearest surviving member")

        // Kill the near member → still locked on the squadron → re-targets the far survivor.
        enemyNear.shipSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 100f)
        enemyNear.updateLifecycle(16)
        applySquadronTick(player, opposingBindings = listOf(enemy))
        ai(attacker).update(attacker, deltaMs = 600)
        assertSame(enemyFar, attacker.combatTarget, "re-picks the next surviving member of the locked squadron")
    }

    @Test
    fun engagedSquadron_disengagesWhenNoEnemyInRange() {
        // Engagement is re-evaluated each tick (closest in-range squadron), so when the only in-range
        // enemy squadron is eliminated, the squadron disengages and resumes its order (filter → All).
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        val enemyShip = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(enemyShip)

        val player = squadronOf("pl", listOf(attacker))
        val enemy = squadronOf("en", listOf(enemyShip))

        applySquadronTick(player, opposingBindings = listOf(enemy))
        assertTrue(player.squadron.isEngaged)

        enemyShip.shipSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 100f)
        enemyShip.updateLifecycle(16)
        applySquadronTick(player, opposingBindings = listOf(enemy))
        assertTrue(!player.squadron.isEngaged, "no enemy in range ⇒ disengage + resume order")
        assertSame(TargetFilter.All, attacker.targetFilter, "disengaged ⇒ filter resets to autonomous (R10)")
    }

    @Test
    fun engagement_switchesToTheCloserSquadron_notLockedToFirstContact() {
        // Engage the CLOSEST in-range enemy squadron each tick, not a hard lock on first contact —
        // so a nearer squadron is picked up instead of orbiting a distant first-contact (degenerate).
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        val enemyA = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val enemyB = armedShip(point(600f, 0f), teamId = Ship.TEAM_ENEMY) // initially farther
        enemies = listOf(enemyA, enemyB)

        val player = squadronOf("pl", listOf(attacker))
        val sqA = squadronOf("A", listOf(enemyA))
        val sqB = squadronOf("B", listOf(enemyB))

        applySquadronTick(player, opposingBindings = listOf(sqA, sqB))
        assertEquals(
            "A",
            (player.squadron.combatState as CombatState.Engaged).targetSquadronId,
            "engages the closer squadron A first",
        )

        // B moves closer than A → engagement switches to B (not locked to first contact).
        enemyB.body.position = point(150f, 0f)
        applySquadronTick(player, opposingBindings = listOf(sqA, sqB))
        assertEquals(
            "B",
            (player.squadron.combatState as CombatState.Engaged).targetSquadronId,
            "switches to the now-closer squadron B",
        )
    }

    @Test
    fun holdSquadronInRange_staysUnengagedAndFires() {
        // Hold never locks on: turrets fire at in-range targets, but combat state stays Unengaged
        // and no cluster move-to is issued.
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        val enemyShip = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(enemyShip)

        val player = squadronOf("pl", listOf(attacker))
        val enemy = squadronOf("en", listOf(enemyShip))
        player.squadron.issue(StandingOrder.Hold)

        applySquadronTick(player, opposingBindings = listOf(enemy))
        assertTrue(!player.squadron.isEngaged, "Hold never engages even with an enemy in range")
        assertEquals(SquadronCommand.HoldAndFire, ai(attacker).command)
        assertSame(TargetFilter.All, attacker.targetFilter, "Hold fires at any in-range target (filter All)")
        ai(attacker).update(attacker, deltaMs = 600)
        assertNull(attacker.destination, "Hold issues no move-to-engage")
        assertSame(enemyShip, attacker.combatTarget, "Hold still fires at the in-range enemy")
    }

    // ---- resolveFocusFire direct unit coverage -------------------------------

    @Test
    fun resolveFocusFire_none_resolvesNull() {
        assertNull(resolveFocusFire(FocusFire.None, emptyList()))
    }

    @Test
    fun resolveFocusFire_deadDesignatedShip_resolvesNull() {
        val deadEnemy = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val enemy = squadronOf("en", listOf(deadEnemy))
        deadEnemy.shipSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 100f)
        deadEnemy.updateLifecycle(16)
        assertNull(
            resolveFocusFire(FocusFire.Ship("en#0"), listOf(enemy)),
            "a designated-but-dead enemy resolves to null ⇒ autonomous fallback",
        )
    }

    @Test
    fun resolveFocusFire_squadron_resolvesAllLiveMembers() {
        val a = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val b = armedShip(point(800f, 0f), teamId = Ship.TEAM_ENEMY)
        val enemy = squadronOf("en", listOf(a, b))
        val resolved = resolveFocusFire(FocusFire.Squadron("en"), listOf(enemy))!!
        assertEquals(2, resolved.size)
        assertTrue(a in resolved && b in resolved)
    }

    // ---- helpers -------------------------------------------------------------

    /** Build a [SquadronBinding] whose member ids are re-keyed `"<sid>#<index>"` (mirrors spawn). */
    private fun squadronOf(sid: String, ships: List<Ship>): SquadronBinding {
        val members = ships.mapIndexed { i, s -> s.asSquadronMember("$sid#$i") }
        return SquadronBinding(Squadron(sid, "frigate", members), ships)
    }
}
