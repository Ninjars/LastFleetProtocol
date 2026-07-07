package jez.lastfleetprotocol.prototype.components.game.squadron

/**
 * A minimal, **deterministic** scripted admiral for the harness's agency-delta probe (harness plan
 * U6, Open-Q [U6]). Its one idea is *concentration of force on the weaker wing*:
 *
 *  - on a fixed [cadenceMs] beat, find the **weakest** live opposing squadron — fewest surviving
 *    members, ties broken by `squadronId` so the choice is stable across a replay;
 *  - order every live, **non-engaged** own squadron to [StandingOrder.Assault] with an aggressive
 *    Chase/Close posture (press in), and point every own squadron's focus fire at that weak
 *    squadron so damage piles onto one wing instead of spreading evenly.
 *
 * Engaged squadrons are left alone (a fresh standing order would break their lock — the same guard
 * [RandomAdmiral] uses), but their focus-fire designation is still updated, since that is orthogonal
 * to the engagement lock.
 *
 * This is **not** the future AI admiral and makes no claim to be good tactics — it exists only to
 * give the agency-delta ladder a third rung that reads board geometry (relative squadron strength)
 * and acts on it deterministically, so the harness can ask "does *directed* command beat *random*
 * command?" separately from "does any command beat none?". No randomness: same battle, same orders.
 *
 * @param cadenceMs how often the admiral re-evaluates and re-issues (default ~3 s — brisk enough to
 *   chase a collapsing wing, slow enough that a manoeuvre develops before the next order).
 * @param pressPosture whether to impose the aggressive [PRESS_POSTURE] (Spinal-Weapons U5, R5).
 *   `true` (default) presses in with Chase/Close. `false` is the **authored-default variant**:
 *   concentrate force on the weak wing but leave posture *unspecified*, so each ship fights at its
 *   authored range/movement — lets a U7 sweep contrast directed command with and without an imposed
 *   posture.
 */
class ScriptedAdmiral(
    private val cadenceMs: Int = DEFAULT_CADENCE_MS,
    private val pressPosture: Boolean = true,
) : Admiral {

    /** Sim-time accumulated toward the next decision beat. Pre-armed so the first tick decides. */
    private var msSinceDecision: Float = cadenceMs.toFloat()

    override fun command(ownSquadrons: List<Squadron>, opposingSquadrons: List<Squadron>, deltaMs: Int) {
        msSinceDecision += deltaMs
        if (msSinceDecision < cadenceMs) return
        msSinceDecision = 0f

        // Weakest live opposing squadron: fewest surviving members, stable tie-break by id. Null when
        // the enemy has no live squadron this frame (nothing to concentrate on → issue nothing).
        val target = opposingSquadrons
            .filter { !it.isEliminated() }
            .minWithOrNull(compareBy({ it.survivingMemberCount() }, { it.squadronId }))
            ?: return

        val focus = FocusFire.Squadron(target.squadronId)
        for (squadron in ownSquadrons) {
            if (squadron.isEliminated()) continue
            // Focus fire is orthogonal to the engagement lock — safe to (re)designate even while
            // engaged, so a committed squadron still shifts its guns to the weak wing.
            squadron.designateFocusFire(focus)
            // A fresh standing order would break an engaged squadron's lock; leave it committed.
            if (squadron.isEngaged) continue
            // U5: press in explicitly, or (authored-default variant) leave posture unspecified.
            squadron.setPosture(if (pressPosture) PRESS_POSTURE else null)
            squadron.issue(StandingOrder.Assault)
        }
    }

    companion object {
        /** Decision cadence (ms). **Tunable** — v0 placeholder. */
        const val DEFAULT_CADENCE_MS = 3_000

        /** Press-the-attack posture: chase down the weak wing and close to short range. */
        val PRESS_POSTURE = EngagementPosture(MovementBehaviour.Chase, EngagementRange.Close)
    }
}
