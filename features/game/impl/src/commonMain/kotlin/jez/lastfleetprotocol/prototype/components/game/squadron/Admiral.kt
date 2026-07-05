package jez.lastfleetprotocol.prototype.components.game.squadron

/**
 * A side's admiral: the policy that produces standing orders for its own squadrons each frame.
 *
 * The shipped game only ever gives the **enemy** side an admiral (a [RandomAdmiral]); the player
 * side is commanded by human input and has no admiral — its squadrons keep whatever order they
 * spawned with unless the player re-tasks them. This interface exists so the **headless harness**
 * (harness plan U6) can give the player side an admiral too and measure the *agency delta*: the
 * win-rate difference between a passive player admiral, a random one, and a scripted one, against a
 * fixed opponent on identical scenario/seeds. It is deliberately the same shape [RandomAdmiral]
 * already had — squadrons in, orders out, ticked once per frame — so nothing about order generation
 * needs to change to route it through here.
 *
 * Contract: an admiral **only produces orders on [ownSquadrons]**; it never mutates the opposing
 * side. It must be deterministic given its construction inputs (seeded [kotlin.random.Random] or no
 * randomness at all) and the tick stream — the harness's byte-identical replay guarantee (R2)
 * depends on it.
 */
interface Admiral {

    /**
     * Advance one frame. [ownSquadrons] are this admiral's live squadrons (it issues orders to
     * these); [opposingSquadrons] the enemy's, supplied so the policy can read geometry (anchors)
     * and relative strength. [deltaMs] is the integer sim-time step.
     *
     * (Named `command`, not `tick`, so it doesn't collide on the JVM with [RandomAdmiral]'s existing
     * anchors-based `tick` — the two have the same type-erased signature.)
     */
    fun command(ownSquadrons: List<Squadron>, opposingSquadrons: List<Squadron>, deltaMs: Int)
}

/**
 * The no-op admiral: issues nothing, ever. This is exactly the shipped player-side behaviour
 * ("no orders after spawn" — squadrons hold their initial standing order), made explicit so the
 * harness can name it as the passive baseline of the agency-delta comparison (U6). Because it does
 * nothing, wiring it in as the default player admiral is behaviour-neutral (R7).
 */
object PassiveAdmiral : Admiral {
    override fun command(ownSquadrons: List<Squadron>, opposingSquadrons: List<Squadron>, deltaMs: Int) = Unit
}

/**
 * Which admiral policy drives a side, as a coarse selector the harness/CLI passes to
 * [jez.lastfleetprotocol.prototype.components.game.managers.GameStateManager.startScene]. Kept as an
 * enum (not constructed admirals) so seeding stays centralised in `startScene`, consistent with how
 * the enemy admiral is seeded from the master seed.
 *
 * - [PASSIVE] — [PassiveAdmiral]; the shipped default, the agency-delta floor.
 * - [RANDOM]  — a [RandomAdmiral] (aggression-weighted), seeded from the master seed so a player
 *   admiral is decorrelated from the enemy one; the "any input beats none?" reference.
 * - [SCRIPTED] — a [ScriptedAdmiral]; a deterministic geometry-reading heuristic, the "does
 *   *smart* input beat random?" probe.
 */
enum class AdmiralKind { PASSIVE, RANDOM, SCRIPTED }
