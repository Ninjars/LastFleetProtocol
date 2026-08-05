package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips
import jez.lastfleetprotocol.prototype.components.game.ai.TargetSuitability
import jez.lastfleetprotocol.prototype.components.game.ai.reservationAwareTarget
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Autonomous Combat Foundation — Unit 12 (R13, AE7). Exercises the [FireReservationLedger], the
 * resolver-faithful reservation estimator ([TargetSuitability.expectedDeposit]), and the
 * reservation-aware / anti-thrash fire-control pick ([reservationAwareTarget]) — plus the leak and
 * reset invariants that keep the ledger honest across a sweep.
 *
 * Drives real [Ship] fixtures (like the sibling `BasicAI` tests) but never a Kubriko harness; the
 * ledger is populated directly (simulating in-flight fire) so each scenario is isolated and exact.
 */
class FireReservationTests {

    @BeforeTest
    fun setUp() = BattleEvents.reset() // also resets ShotLifecycle + the ledger.

    @AfterTest
    fun tearDown() = BattleEvents.reset()

    // ---- fixtures -------------------------------------------------------------------------------

    /** Four hard-critical systems ⇒ nominal (class) durability 360; the finishing threshold is 288. */
    private fun systems(): ShipSystems = ShipSystems(
        listOf(
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 10f, mass = 20f),
            InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 80f, density = 4f, mass = 15f),
            InternalSystemSpec(InternalSystemType.BRIDGE, maxHp = 60f, density = 3f, mass = 10f),
            InternalSystemSpec(InternalSystemType.KEEL, maxHp = 120f, density = 8f, mass = 40f),
        ),
    )

    private fun point(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)

    /** An enemy target with a controllable [evasion] (drives its suitability score) + a stable [name]. */
    private fun target(name: String, pos: SceneOffset = point(120f, 0f), evasion: Float = 0.5f): Ship =
        Ship(
            spec = ShipSpec(
                totalMass = 100f,
                movementConfig = MovementConfig(0f, 0f, 0f, 0f),
                combatStats = CombatStats(evasionModifier = evasion),
                hulls = emptyList(),
            ),
            initialPosition = pos,
            teamId = Ship.TEAM_ENEMY,
            shipSystems = systems(),
            displayName = name,
            turretsConfig = listOf(TurretConfig(offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = BasicAITestShips.standardGun)),
        )

    /** A player shooter with one standard turret, so [TargetSuitability.score] is exercised. */
    private fun shooter(): Ship = BasicAITestShips.armedShip(position = point(0f, 0f), teamId = Ship.TEAM_PLAYER)

    private val threshold get() = 360f * (1f - FireReservationLedger.FINISHING_MARGIN_FRACTION) // 288

    // ---- estimator ------------------------------------------------------------------------------

    @Test
    fun `estimator discounts expected deposit by hit likelihood`() {
        val shooter = shooter()
        val easy = target("enemy easy", evasion = 0.1f)
        val hard = target("enemy hard", evasion = 0.9f)
        val gun = BasicAITestShips.standardGun.projectileStats
        val easyDeposit = TargetSuitability.expectedDeposit(shooter.body.position, easy, gun)
        val hardDeposit = TargetSuitability.expectedDeposit(shooter.body.position, hard, gun)
        assertTrue(easyDeposit > 0f, "a hittable, damageable target must reserve a positive contribution")
        assertTrue(
            easyDeposit > hardDeposit,
            "a low-evasion target must reserve MORE expected damage than a high-evasion one (hit-chance discount): " +
                "$easyDeposit vs $hardDeposit",
        )
    }

    // ---- ledger bookkeeping + leak invariant ----------------------------------------------------

    @Test
    fun `reservedAgainst sums a team's in-flight fire against one target`() {
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "enemy a", 30f)
        FireReservationLedger.reserve(1L, Ship.TEAM_PLAYER, "enemy a", 20f)
        FireReservationLedger.reserve(2L, Ship.TEAM_PLAYER, "enemy b", 40f)
        FireReservationLedger.reserve(3L, Ship.TEAM_ENEMY, "enemy a", 99f) // other team — excluded.
        assertEquals(50f, FireReservationLedger.reservedAgainst(Ship.TEAM_PLAYER, "enemy a"))
        assertEquals(40f, FireReservationLedger.reservedAgainst(Ship.TEAM_PLAYER, "enemy b"))
        assertEquals(4, FireReservationLedger.reservationCount)
    }

    @Test
    fun `null-target or non-positive reservations store nothing`() {
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "enemy a", 0f)
        FireReservationLedger.reserve(1L, Ship.TEAM_PLAYER, "enemy a", -5f)
        // ShotLifecycle skips the ledger entirely when there is no intended target.
        ShotLifecycle.fire(0L, "s", Ship.TEAM_PLAYER, intendedTargetId = null, origin = point(0f, 0f), velocity = point(100f, 0f), reservedDamage = 50f)
        assertEquals(0, FireReservationLedger.reservationCount, "no reservation should be stored")
        assertEquals(0f, FireReservationLedger.totalReserved())
    }

    @Test
    fun `every resolved shot releases its reservation - ledger sums to zero`() {
        val a = ShotLifecycle.fire(0L, "s", Ship.TEAM_PLAYER, "enemy a", point(0f, 0f), point(100f, 0f), reservedDamage = 40f)
        val b = ShotLifecycle.fire(0L, "s", Ship.TEAM_PLAYER, "enemy a", point(0f, 0f), point(100f, 0f), reservedDamage = 60f)
        val c = ShotLifecycle.fire(0L, "s", Ship.TEAM_PLAYER, "enemy b", point(0f, 0f), point(100f, 0f), reservedDamage = 25f)
        assertEquals(3, FireReservationLedger.reservationCount)
        assertEquals(125f, FireReservationLedger.totalReserved())

        // Every terminal disposition releases: hit-intended, hit-other, miss/expiry.
        ShotLifecycle.resolve(a.shotId, ShotOutcome.HitIntended, "enemy a", point(1f, 0f))
        ShotLifecycle.resolve(b.shotId, ShotOutcome.HitOther, "enemy c", point(1f, 0f))
        ShotLifecycle.resolve(c.shotId, ShotOutcome.Miss, null, point(1f, 0f))
        assertEquals(0, FireReservationLedger.reservationCount, "no reservation may leak after all shots resolve")
        assertEquals(0f, FireReservationLedger.totalReserved(), "reservations must sum to exactly zero")
    }

    @Test
    fun `flushExpired releases every still-in-flight reservation`() {
        ShotLifecycle.fire(0L, "s", Ship.TEAM_PLAYER, "enemy a", point(0f, 0f), point(100f, 0f), reservedDamage = 40f)
        ShotLifecycle.fire(0L, "s", Ship.TEAM_PLAYER, "enemy b", point(0f, 0f), point(100f, 0f), reservedDamage = 60f)
        assertEquals(100f, FireReservationLedger.totalReserved())
        ShotLifecycle.flushExpired()
        assertEquals(0f, FireReservationLedger.totalReserved(), "termination flush must clear the ledger")
    }

    @Test
    fun `BattleEvents reset clears the ledger - no cross-battle leak`() {
        FireReservationLedger.reserve(7L, Ship.TEAM_PLAYER, "enemy a", 500f)
        assertTrue(FireReservationLedger.totalReserved() > 0f)
        BattleEvents.reset() // scene teardown / top of the next sweep battle.
        assertEquals(0, FireReservationLedger.reservationCount, "a new battle must begin with an empty ledger")
        assertEquals(0f, FireReservationLedger.totalReserved())
    }

    // ---- finishing margin -----------------------------------------------------------------------

    @Test
    fun `finishing margin - handled only once committed fire covers durability minus margin`() {
        val id = "enemy a"
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, id, threshold - 1f)
        assertTrue(
            !FireReservationLedger.isSufficientlyReserved(Ship.TEAM_PLAYER, id, 360f),
            "just under the threshold ⇒ destruction still materially uncertain",
        )
        FireReservationLedger.reserve(1L, Ship.TEAM_PLAYER, id, 2f) // now over the threshold.
        assertTrue(
            FireReservationLedger.isSufficientlyReserved(Ship.TEAM_PLAYER, id, 360f),
            "reserved + margin now suffices ⇒ handled",
        )
    }

    @Test
    fun `systemless target is never handled`() {
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "fixture", 9999f)
        assertTrue(!FireReservationLedger.isSufficientlyReserved(Ship.TEAM_PLAYER, "fixture", 0f))
    }

    // ---- reservation-aware selection (AE7) ------------------------------------------------------

    @Test
    fun `redirects the next salvo off a handled target to an open one (AE7 branch 1)`() {
        val shooter = shooter()
        val handled = target("enemy handled", pos = point(100f, 0f))
        val open = target("enemy open", pos = point(140f, 0f))
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "enemy handled", threshold + 10f)
        val pick = reservationAwareTarget(shooter, listOf(handled, open), incumbent = handled)
        assertSame(open, pick, "the salvo must redirect off the already-handled target to the still-uncertain one")
    }

    @Test
    fun `keeps firing on a target whose destruction is still uncertain (AE7 branch 2)`() {
        val shooter = shooter()
        val a = target("enemy a", pos = point(100f, 0f))
        val b = target("enemy b", pos = point(140f, 0f))
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "enemy a", threshold - 50f) // insufficient.
        val pick = reservationAwareTarget(shooter, listOf(a, b), incumbent = a)
        assertSame(a, pick, "fire must continue while destruction remains materially uncertain")
    }

    @Test
    fun `sole target is never abandoned even when overkilled`() {
        val shooter = shooter()
        val only = target("enemy only")
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "enemy only", 10_000f) // massively over.
        val pick = reservationAwareTarget(shooter, listOf(only), incumbent = only)
        assertSame(only, pick, "a sole target must never have fire withheld")
    }

    @Test
    fun `all targets handled - never withholds, holds incumbent`() {
        val shooter = shooter()
        val a = target("enemy a", pos = point(100f, 0f))
        val b = target("enemy b", pos = point(140f, 0f))
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "enemy a", threshold + 5f)
        FireReservationLedger.reserve(1L, Ship.TEAM_PLAYER, "enemy b", threshold + 5f)
        val pick = reservationAwareTarget(shooter, listOf(a, b), incumbent = a)
        assertNotNull(pick, "must still fire even when every target is handled")
        assertSame(a, pick, "holds the incumbent to avoid flicker when all are handled")
    }

    @Test
    fun `low hit-chance spam does not starve a target (expected-damage discounting)`() {
        val shooter = shooter()
        val evasive = target("enemy evasive", evasion = 0.9f)
        // 30 in-flight shots, but each only 2 expected damage (a hard-to-hit target) ⇒ 60 << 288.
        repeat(30) { FireReservationLedger.reserve(it.toLong(), Ship.TEAM_PLAYER, "enemy evasive", 2f) }
        assertTrue(
            !FireReservationLedger.isSufficientlyReserved(Ship.TEAM_PLAYER, "enemy evasive", 360f),
            "counting shots would over-count; discounting by expected damage keeps the target open",
        )
        val pick = reservationAwareTarget(shooter, listOf(evasive), incumbent = null)
        assertSame(evasive, pick, "the target keeps drawing fire — it is not starved by shot count alone")
    }

    // ---- anti-thrash / stickiness ---------------------------------------------------------------

    @Test
    fun `sticky incumbent held when an alternative is not materially better`() {
        val shooter = shooter()
        val incumbent = target("enemy incumbent", pos = point(120f, 0f), evasion = 0.5f) // score ~0.65 hit
        val slightlyBetter = target("enemy other", pos = point(120f, 20f), evasion = 0.4f) // ~0.75 hit (< 1.25x)
        val pick = reservationAwareTarget(shooter, listOf(incumbent, slightlyBetter), incumbent = incumbent)
        assertSame(incumbent, pick, "a marginally better open target must NOT trigger a switch (anti-thrash)")
    }

    @Test
    fun `switches to a materially better open target`() {
        val shooter = shooter()
        val incumbent = target("enemy incumbent", pos = point(120f, 0f), evasion = 0.9f) // ~0.25 hit
        val muchBetter = target("enemy better", pos = point(120f, 20f), evasion = 0.1f) // ~0.95 hit (> 1.25x)
        val pick = reservationAwareTarget(shooter, listOf(incumbent, muchBetter), incumbent = incumbent)
        assertSame(muchBetter, pick, "a materially more suitable target must be adopted")
    }

    @Test
    fun `no allocation flicker across a minute of retargets (oscillation bound)`() {
        val shooter = shooter()
        val a = target("enemy a", pos = point(120f, 0f), evasion = 0.5f)
        val b = target("enemy b", pos = point(120f, 30f), evasion = 0.5f) // equal suitability.
        // Both stay open (well below threshold) with equal score across 120 retargets (= 60s @ 500ms).
        FireReservationLedger.reserve(0L, Ship.TEAM_PLAYER, "enemy a", 50f)
        FireReservationLedger.reserve(1L, Ship.TEAM_PLAYER, "enemy b", 50f)
        var incumbent: Ship? = null
        var switches = 0
        repeat(120) {
            val pick = reservationAwareTarget(shooter, listOf(a, b), incumbent)
            if (incumbent != null && pick !== incumbent) switches++
            incumbent = pick
        }
        assertTrue(switches <= 1, "target must not herd between equal open targets — got $switches switches/min")
    }
}
