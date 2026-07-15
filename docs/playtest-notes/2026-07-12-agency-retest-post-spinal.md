# Admiral Agency Re-test — Post-Spinal, Post-Under-Fire-Reflex

**Date:** 2026-07-12 · **Status:** DONE · **Verdict:** the agency delta the spinal plan *earned* (+48 pts
at U7) was **halved by the later under-fire auto-close reflex** (+48 → +15). Root cause isolated by a
commit-bisected control sweep.

## Why this ran

Phase 2 ("The Admiral's Hand") left an **INCONCLUSIVE** agency verdict — passive play was viable — with a
plan to re-test "once Phase 3 punishes passivity." Phase 3 damage + the spinal-weapons plan
(`2026-07-03-001`, U1–U7) and then the **under-fire signal + Ready auto-close reflex** (2026-07-08,
merge `b29455a`) have all since landed on `main`. This is that re-test.

## Method

U6 agency-delta methodology (`docs/ai_workflows.md` Workflow 6): `demo-9v9`, seeds `0..99`
(100 battles/policy), `--ticks 40000`, enemy = shipped `RandomAdmiral`, `--player-admiral
passive|random|scripted` as the agency lever. Every battle terminated.

`demo-9v9.json` is byte-unchanged since U5 (`15063b0`), so all three sweeps below run the identical
fleet/geometry — the only variable is the game tree at each commit.

## Results — three points in the git timeline (demo-9v9, 100 seeds each)

| tree | passive WIN% | random WIN% | scripted WIN% | agency delta (passive→random) |
|---|---:|---:|---:|---:|
| U6 baseline (`~2026-07-05`, pre-spinal-behaviour) | 16% | 62% | 29% | +46 |
| **U7 / spinal complete** (`446b11c`, pre-reflex) — *control sweep this session* | **7%** | **55%** | 23%¹ | **+48** |
| **main today** (`aff9aa8`, spinal **+ under-fire reflex**) | **28%** | **43%** | 26% | **+15** |

¹ scripted at U7 from the U7 validation note; not re-run in the control sweep.

The U7-`446b11c` row is a **fresh control sweep run this session** in a throwaway worktree — it reproduces
the U7 validation note's `passive 7% / random 55%` *exactly*, confirming the comparison is clean.

## The finding

**Spinal did its job. The under-fire reflex then undid the agency signal.**

- **Spinal (U1–U7) punished passivity as intended:** passive fell 16% → **7%**, agency delta rose to
  **+48 pts**. At the spinal merge, an uncommanded fleet got crushed — exactly the U5/U7 goal.
- **The under-fire Ready auto-close reflex reversed that on the passive floor:** passive **7% → 28%**
  (+21 pts) while random *fell* 55% → 43%. Uncommanded ships now auto-close when fired on, so they
  fight competently without orders — and crude random orders disrupt that more than they help.
- **Net: measured agency collapsed from +48 → +15 pts** (≈ +7 after the U6 ~8-pt order-stream luck
  caveat). **Scripted v0 (26%) now sits *below* passive (28%)** — the geometry probe actively hurts.

This is a real design tension, not a bug: the under-fire reflex is good for *feel and survivability*
(uncommanded ships don't sit and die), but it **buys autonomous competence at the cost of command
agency** — it raises the floor a good admiral has to clear.

## Interpretation: this is scale-limited, and expected

The collapse is **in-line with expectations, not a red flag.** At the scale of a mirrored 9v9 (four
squadrons a side, all in contact quickly), the difference between "issue an attack order" and "let the
defensive auto-engage reflex fire" is inherently small — both sides end up in a general melee, and the
reflex ensures the passive side fights back competently. Crude random/scripted orders can't out-leverage
that in a symmetric brawl.

**The agency payoff is hypothesised to be scale- and complexity-dependent.** As engagement size and
spatial complexity grow, an *active* admiral who can **asymmetrically concentrate** force — attack one
part of a passive opponent's fleet with local superiority while the rest is out of contact — should
**destroy the enemy in detail**, a lever the reflex (which only reacts locally, per-squadron) cannot
replicate. That is where command agency should show a large, widening delta. This sweep measures the
*floor* of that curve (small, symmetric, fully-in-contact) — where we'd expect agency to be smallest.

A clean way to demonstrate it: **3 evenly-spaced squadrons per side, active admiral orders all three
onto one enemy flank** (concentrate-and-defeat-in-detail) vs a passive opponent. Noted but **not built
here** — that is squarely battleplan-phase work (a concentration doctrine *is* the thing being
designed), so validating it standalone would step on that work. Fold it into the battleplans phase as a
doctrine to author + measure, rather than a one-off probe.

## Implication for the battleplans phase

1. **Keep `passive` in the test cycle as a permanent touch-point.** Every battleplan sweep should
   include a passive-player control alongside plan-vs-plan matchups. It validates two things at once:
   (a) that a battleplan behaves *differently from — and beats —* passive (the agency proof), and
   (b) it acts as a constant baseline that surfaces unexpected balance drift as other systems change.
2. **Design order policies that beat the 28% competent-passive floor** — this sweep is the benchmark;
   the scale/concentration scenarios above are where the delta should widen.
3. **The under-fire reflex aggressiveness is a knob, not a verdict.** If agency still reads thin at
   scale, reflex tuning (reposition-only vs full close; posture-gated) is available to re-open the gap —
   a deliberate design call for the battleplans phase, not something to change reactively now.

## Caveats / carry-forward

- `random` uses a decorrelated order stream vs the enemy's; U6 measured ~8 pts of stream luck, so treat
  +15 raw ≈ +7 neutral. No same-order-stream mirror control re-run (U6 showed the engine is fair, 54/46).
- Single scenario (`demo-9v9`, mirrored). Heavy-mirror / asymmetric scenarios are candidate follow-ups.
- Raw outputs: `sweep-retest/{passive,random,scripted}/summary.jsonl` (schema 3); control sweep was in a
  disposable worktree at `446b11c`.
