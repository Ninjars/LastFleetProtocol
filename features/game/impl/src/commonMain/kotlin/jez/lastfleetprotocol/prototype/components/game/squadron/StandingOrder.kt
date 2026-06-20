package jez.lastfleetprotocol.prototype.components.game.squadron

/**
 * The player-set, persistent **standing order** for a [Squadron] (fleet-relative command model).
 *
 * Orders are *immediate* (no tapped point); their movement targets are computed from fleet
 * geometry (centres + the inter-fleet axis) by the squadron tick — see
 * `docs/plans/2026-06-20-001-feat-fleet-relative-command-model.md`. The order persists until the
 * player issues a new one; engagement ([CombatState]) is a reactive consequence of contact layered
 * on top of the order, not a separate order.
 *
 * | Order | Movement target | Auto-engages on contact? |
 * |---|---|---|
 * | [Ready] *(default)* | none (halt) | yes |
 * | [Hold] | none (halt) | **no** (never locks on) |
 * | [Assault] | enemy fleet centre | yes |
 * | [AttackFlank] | enemy flank on the squadron's side | yes |
 * | [Withdraw] | away from nearest enemy squadron | **no** (never locks on) |
 *
 * **Ready vs Hold:** both halt in place; Ready auto-engages on contact, Hold never does.
 */
enum class StandingOrder {
    /** Default stance — hold position, but lock on and fight if an enemy reaches firing range. */
    Ready,

    /** Hold station and fire at in-range targets, but never lock on / pursue (passive / safe). */
    Hold,

    /** Press into the enemy fleet centre; auto-engages on contact. */
    Assault,

    /** Move to the enemy flank on the squadron's current side; auto-engages on contact. */
    AttackFlank,

    /** Disengage — fall back away from the nearest enemy squadron; weapons stay live, never locks on. */
    Withdraw,
    ;

    /**
     * Whether this order auto-engages on contact (Ready / Assault / AttackFlank). [Hold] and
     * [Withdraw] force/stay [CombatState.Unengaged] — they fire at in-range targets but never lock on.
     */
    val autoEngages: Boolean get() = this == Ready || this == Assault || this == AttackFlank
}
