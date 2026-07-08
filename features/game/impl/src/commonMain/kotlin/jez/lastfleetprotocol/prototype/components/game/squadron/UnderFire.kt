package jez.lastfleetprotocol.prototype.components.game.squadron

/**
 * The reactive **"taking fire"** signal of a [Squadron] — a third reactive layer alongside
 * [CombatState] (am I locked on?) and [StandingOrder] (what am I told to do?). It answers a
 * question neither of those could: *is someone shooting at me right now, and from where* — even if
 * that someone is **out of my own weapon range** (the case that used to leave an idle squadron
 * sitting still while it was whittled down; see `findContactSquadron`, which only ever saw threats
 * inside *own* range).
 *
 * Derived from actual rounds arriving at member ships (see
 * [jez.lastfleetprotocol.prototype.components.game.actors.Ship.markIncomingFire]), aggregated per
 * squadron each tick and **decayed** over [UNDER_FIRE_WINDOW_MS] so a lull drops it back to [None]
 * rather than latching forever. Plain, deterministic data (no wall-clock, no RNG) so it replays
 * byte-identically for a fixed battle seed.
 *
 * Two consumers:
 *  - the **squadron reflex** (`movementTargetFor`): a [StandingOrder.Ready] squadron under fire
 *    advances to contact instead of halting — a *default* reaction any explicit order overrides
 *    (doctrine parameterises the reflex, never suppresses it — battleplans P2);
 *  - the **admiral layer** (future): a side's [Admiral] reads `squadron.underFire` to notice a wing
 *    coming under fire (e.g. a flank being engaged) and re-task around it — pull a screen back,
 *    swing a heavier squadron wide. The [threatDirX]/[threatDirY] bearing seeds "who is hitting me".
 */
sealed interface UnderFire {

    /** Not taking fire — no rounds have arrived within the last [UNDER_FIRE_WINDOW_MS]. */
    data object None : UnderFire

    /**
     * Taking fire. [msSinceLastHit] is 0 on a frame a round landed and ages up by the tick delta
     * each subsequent frame; once it reaches [UNDER_FIRE_WINDOW_MS] the state decays back to [None].
     *
     * @property threatDirX/@property threatDirY the mean **bearing toward the shooters** (a unit
     *   vector: from the squadron out toward where the fire is coming from), or `(0, 0)` when
     *   incoming bearings cancelled (fire from all sides). The reflex steers along it toward contact;
     *   the admiral layer reads it to reason about the threat's direction.
     * @property shooterTeamId the side the most recent round came from.
     */
    data class Taking(
        val msSinceLastHit: Int,
        val threatDirX: Float,
        val threatDirY: Float,
        val shooterTeamId: String,
    ) : UnderFire
}

/** `true` iff the squadron is currently taking fire. */
val UnderFire.isTaking: Boolean get() = this is UnderFire.Taking

/**
 * How long (ms of sim time) after the last round lands a squadron still reads [UnderFire.Taking]
 * before decaying to [UnderFire.None]. **Placeholder — tunable.** Long enough that sporadic
 * incoming fire keeps the reflex engaged across the gaps between salvoes, short enough that a
 * squadron that has genuinely broken contact stops closing and reverts to holding.
 */
const val UNDER_FIRE_WINDOW_MS: Int = 1_500
