package jez.lastfleetprotocol.prototype.components.game.systems

import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Unit 1 (R7): the per-module damage state machine
 * `healthy -> damaged -> disabled (>=2/3 HP lost) -> destroyed`, derived from HP so there is
 * no second source of truth. These pin the threshold contract the icon strip (Unit 3) and the
 * event seam (Unit 2) narrate against.
 */
class InternalSystemTest {

    private fun makeSpec(
        type: InternalSystemType = InternalSystemType.REACTOR,
        maxHp: Float = 100f,
        density: Float = 10f,
        mass: Float = 5f,
    ) = InternalSystemSpec(type = type, maxHp = maxHp, density = density, mass = mass)

    @Test
    fun system_atMaxHp_reportsHealthy() {
        val system = InternalSystem(makeSpec())

        assertEquals(DamageState.HEALTHY, system.damageState, "Undamaged system is healthy")
    }

    @Test
    fun system_justBelowMaxHp_reportsDamaged() {
        val system = InternalSystem(makeSpec())
        system.takeDamage(1f)

        assertEquals(DamageState.DAMAGED, system.damageState, "Any HP loss above the disable threshold reads damaged")
    }

    @Test
    fun system_atExactlyTwoThirdsLost_reportsDisabled() {
        val system = InternalSystem(makeSpec())
        // disableThreshold = 100 * 2/3 = 66.67; disabled when currentHp <= 100 - 66.67 = 33.33
        system.takeDamage(67f)

        assertEquals(33f, system.currentHp, "Sanity: 33 HP remaining after 67 damage")
        assertEquals(DamageState.DISABLED, system.damageState, "At 2/3 HP lost the system is disabled")
    }

    @Test
    fun system_atZeroHp_reportsDestroyed() {
        val system = InternalSystem(makeSpec())
        system.takeDamage(100f)

        assertEquals(DamageState.DESTROYED, system.damageState, "Zero HP is destroyed")
    }

    @Test
    fun system_justAboveDisableThreshold_isStillDamaged_notDisabled() {
        val system = InternalSystem(makeSpec())
        // currentHp = 34 sits just above the 33.33 disable cutoff -> still merely damaged.
        system.takeDamage(66f)

        assertEquals(34f, system.currentHp, "Sanity: 34 HP remaining")
        assertEquals(DamageState.DAMAGED, system.damageState, "Just above the cutoff is damaged, not disabled")
    }

    @Test
    fun destroyedSystem_ignoresFurtherDamage_noStateRegression() {
        val system = InternalSystem(makeSpec())
        system.takeDamage(100f)
        system.takeDamage(50f)

        assertEquals(DamageState.DESTROYED, system.damageState, "A destroyed system stays destroyed")
    }

    @Test
    fun damageState_severityOrderingMatchesEnumOrdinal() {
        // The icon-strip colour ramp and transition detection rely on the enum being ordered by
        // increasing severity (healthy < damaged < disabled < destroyed).
        assertEquals(
            listOf(DamageState.HEALTHY, DamageState.DAMAGED, DamageState.DISABLED, DamageState.DESTROYED),
            DamageState.entries.toList(),
            "DamageState must be declared in increasing severity order",
        )
    }
}
