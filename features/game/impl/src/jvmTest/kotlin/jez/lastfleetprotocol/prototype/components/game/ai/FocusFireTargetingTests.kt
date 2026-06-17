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
import jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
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

    // ---- Layer 2: end-to-end through applySquadronTick -----------------------

    @Test
    fun focusFireOnEnemyShip_redirectsAllMembersSetTarget() {
        // R7 happy path, end-to-end: focus on a single enemy ship → every focusing member's turret
        // target is that ship (when in range), even though a nearer enemy exists.
        lateinit var enemies: List<Ship>
        val attacker0 = playerShip(point(0f, 0f)) { enemies }
        val attacker1 = playerShip(point(50f, 0f)) { enemies }
        val nearEnemy = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val targetEnemy = armedShip(point(700f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(nearEnemy, targetEnemy)

        val player = squadronOf("pl", listOf(attacker0, attacker1))
        val enemy = squadronOf("en", listOf(nearEnemy, targetEnemy))
        // Designate the SECOND enemy member ("en#1") — autonomous would pick nearEnemy ("en#0").
        player.squadron.designateFocusFire(FocusFire.Ship("en#1"))

        // Tick (resolves focus), then run each member's AI so setTarget actually fires.
        applySquadronTick(player, opposingBindings = listOf(enemy))
        listOf(attacker0, attacker1).forEach { ai(it).update(it, deltaMs = 600) }

        assertSame(targetEnemy, attacker0.combatTarget, "member 0 redirected to the focus target")
        assertSame(targetEnemy, attacker1.combatTarget, "member 1 redirected to the focus target")
    }

    @Test
    fun focusFireOnEnemySquadron_picksNearestSurvivingMember_thenRePicksWhenItDies() {
        // R7 squadron focus: filter is the whole enemy squadron's live members; BasicAI picks the
        // nearest among them, and re-picks the next-nearest when that one dies.
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        val enemyNear = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val enemyFar = armedShip(point(800f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(enemyNear, enemyFar)

        val player = squadronOf("pl", listOf(attacker))
        val enemy = squadronOf("en", listOf(enemyNear, enemyFar))
        player.squadron.designateFocusFire(FocusFire.Squadron("en"))

        applySquadronTick(player, opposingBindings = listOf(enemy))
        ai(attacker).update(attacker, deltaMs = 600)
        assertSame(enemyNear, attacker.combatTarget, "squadron focus ⇒ nearest surviving member")

        // Kill the near member → re-tick → re-target should pick the far survivor.
        enemyNear.shipSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 100f)
        enemyNear.updateLifecycle(16)
        applySquadronTick(player, opposingBindings = listOf(enemy))
        ai(attacker).update(attacker, deltaMs = 600)
        assertSame(enemyFar, attacker.combatTarget, "re-picks the next surviving member when the first dies")
    }

    @Test
    fun focusTargetDestroyed_fallsBackToAutonomousNearest_R10() {
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        val nearEnemy = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        val focusEnemy = armedShip(point(700f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(nearEnemy, focusEnemy)

        val player = squadronOf("pl", listOf(attacker))
        val enemy = squadronOf("en", listOf(nearEnemy, focusEnemy))
        player.squadron.designateFocusFire(FocusFire.Ship("en#1"))

        applySquadronTick(player, opposingBindings = listOf(enemy))
        ai(attacker).update(attacker, deltaMs = 600)
        assertSame(focusEnemy, attacker.combatTarget)

        // Designated target destroyed → filter resolves empty → tick resets to All → autonomous nearest.
        focusEnemy.shipSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 100f)
        focusEnemy.updateLifecycle(16)
        applySquadronTick(player, opposingBindings = listOf(enemy))
        assertSame(TargetFilter.All, attacker.targetFilter, "dead focus target ⇒ filter resets to autonomous (R10)")
        ai(attacker).update(attacker, deltaMs = 600)
        assertSame(nearEnemy, attacker.combatTarget, "falls back to the autonomous nearest survivor")
    }

    @Test
    fun heldSquadronFocusTargetOutOfRange_noChase_firesNothingWhenOutOfRange() {
        // R12 / focus-fire termination: a held squadron never gets a cluster move-to, so it cannot
        // chase a focus target out of range. The turret simply does not fire when out of effective
        // range (turret gating); the AI never issues a moveTo. We assert: no move-to-engage at all,
        // and the held command stands.
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        // Place the focus target far beyond turret effective range.
        val farEnemy = armedShip(point(50_000f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(farEnemy)

        val player = squadronOf("pl", listOf(attacker))
        val enemy = squadronOf("en", listOf(farEnemy))
        player.squadron.issue(jez.lastfleetprotocol.prototype.components.game.squadron.SquadronOrder.Hold)
        player.squadron.designateFocusFire(FocusFire.Ship("en#0"))

        applySquadronTick(player, opposingBindings = listOf(enemy))
        assertEquals(SquadronCommand.HoldAndFire, ai(attacker).command, "held ⇒ HoldAndFire, never chases")
        ai(attacker).update(attacker, deltaMs = 600)
        assertNull(attacker.destination, "held squadron never issues a move-to-engage to chase the focus target")
    }

    @Test
    fun focusOnFriendlyOrUnknown_isNoOpResolution_keepsAutonomous() {
        // Error path: focus designation that resolves to no live enemy (friendly id / unknown id /
        // already-dead) ⇒ filter stays All ⇒ autonomous selection intact (no-op, no crash).
        lateinit var enemies: List<Ship>
        val attacker = playerShip(point(0f, 0f)) { enemies }
        val enemyShip = armedShip(point(300f, 0f), teamId = Ship.TEAM_ENEMY)
        enemies = listOf(enemyShip)

        val player = squadronOf("pl", listOf(attacker))
        val enemy = squadronOf("en", listOf(enemyShip))
        // Designate a member id that does NOT exist on the enemy side (e.g. a friendly/own id).
        player.squadron.designateFocusFire(FocusFire.Ship("pl#0"))

        applySquadronTick(player, opposingBindings = listOf(enemy))
        assertSame(TargetFilter.All, attacker.targetFilter, "unresolvable focus ⇒ no constraint (no-op)")
        ai(attacker).update(attacker, deltaMs = 600)
        assertSame(enemyShip, attacker.combatTarget, "autonomous selection still works")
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
