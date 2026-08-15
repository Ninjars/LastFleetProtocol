---
date: 2026-08-02
topic: autonomous-combat-foundation
status: adopted — produced docs/plans/2026-08-02-001-feat-autonomous-combat-foundation-plan.md
---

# Autonomous Combat Foundation — Brainstorm

> **Provenance.** This document is a faithful reconstruction of the `ce-brainstorm` session that
> produced the Foundation A plan. The brainstorm ran entirely in Codex on **2026-08-02, 11:04–16:25 UTC**
> (source transcript: `~/.codex/sessions/2026/08/02/rollout-2026-08-02T12-01-56-019fc223-38d2-70f2-b75a-87246d67135d.jsonl`).
> The artifact it produced is [`docs/plans/2026-08-02-001-feat-autonomous-combat-foundation-plan.md`](../plans/2026-08-02-001-feat-autonomous-combat-foundation-plan.md)
> (committed `b3d77ad`). No brainstorm markdown was written at the time — the requirements were folded
> straight into the plan — so this file is a net-new preservation artifact, reconstructed from the
> session transcript on 2026-08-06 to keep the reasoning in-repo alongside the plan.

---

## 1. Starting problem

The user opened with a felt-quality complaint, not a spec:

> "I am struggling to get the battleplans to feel good."

Their own diagnosis had three strands:

- Formations were authored early and never reconsidered — *"the agents have created formations
  without deep thought, using the same balance of units and weapons that we originated very early in
  the project and which don't necessarily have satisfying balance."*
- The work had degenerated into fiddling — *"we are making small incremental tweaks and changes and
  treating them as significant, when really there's either not the mechanical complexity to allow for
  the results we want, or there's an abundance of confounding factors that aren't being considered."*
- The running example: the **Assault** battleplan losing to **Skirmish**. The glib reading is "moving
  away beats chasing," but watching the sims the Assault behaviour itself looked wrong.

`ce-brainstorm` refused to treat this as a tuning ticket and reframed it as a **vision-and-scope
decision, not yet an implementation problem** — the real question is *not* how to tune "assault," but
**what kind of command experience the battle layer is meant to support**.

## 2. The reframe: foundation, not tuning

The skill grounded the argument in the project's own written vision — *"Fleet Admiral, not helmsman,"*
8–15 decisions in five minutes, intelligent autonomous ships, and a **30–90 second window from
"losing" a fight to being "lost."** It then argued the felt problems are **structural, not balance**,
citing concrete symptoms in the current code:

- **Heavy-ship TTK.** Design target is a 30–90 s losing-to-lost window; **measured heavy survival is
  roughly five seconds** under sustained fire. Strategic movement, reinforcement, and admiral response
  are irrelevant if fights end that fast.
- **Broken authority handoff.** Once a squadron makes contact, the division's movement target is
  discarded and each ship falls back to target-relative `BasicAI` orbit/chase. *"The battleplan cannot
  presently express 'continue along this division manoeuvre while fighting.'"* (B4.1's Concentrate
  command only flips a flank side + focus-fire filter; it does not fix this.)
- **Naive formations.** *"Simple spread and depth multipliers based on slot order, not role, threat,
  armour, weapon range, or mobility."*
- **Per-ship fire control.** Target selection re-optimises independently every ~500 ms, weighing
  expected hit/damage but **not shots already in flight, target saturation, likely overkill, or
  division intent** — structurally capable of producing the salvo waste being observed.
- **Static evasion.** Evasion is a flat probability rather than a physical manoeuvre.
- **Deviation scale-dependence.** Projectile deviation × ship-size was already known to reverse sign
  with scale — carried as an unfinished design-space item that must land *before* doctrine balance is
  meaningful.

The pivotal user endorsement, which became the spine of the whole plan:

> "'A mechanic should enable a specific readable behaviour, and behaviour acceptance should precede
> doctrine win-rate tuning' — this resonates strongly with me. Great point."

**Behaviour-first**: each mechanic is validated against a specific readable behaviour before any
doctrine win rate is considered.

## 3. Options considered and rejected

These map to the "Key Decisions" section of the plan.

**(a) The squadron-commander pivot — REJECTED.** The tempting escape was to push the missing
intelligence *down* to direct squadron-level control (toward traditional RTS micro).

> "Fleet Admiral — this was the original vision that I would love to realise, whilst I think the pivot
> that was tempting me was Squadron commander level. Lets continue to focus fully on fleet admiral."

Missing intelligence belongs in the autonomous layers, not in player micro; richer squadron commands
survive only as *exceptional admiral interventions*.

Three packaging approaches were then weighed for *how* to build Foundation A:

**(b) Approach 1 — Causal scenario ladder — CHOSEN.** Build the curated roster through progressively
richer versions of the two acceptance scenarios, varying range/bearing/formation/seeds so behaviours
can't overfit. Isolates cause and effect; mechanics and behaviour mature together; failures are
diagnosable. Cost: full-fleet spectacle arrives later.

**(c) Approach 2 — Integrated formation-first slice — REJECTED.** Start straight in the symmetrical
mixed battle and grow every mechanic inside it. Reaches the target vibe sooner but moves survivability,
movement, targeting, roles, and weapons all at once → non-diagnosable failures (exactly the confound
the user complained about).

**(d) Approach 3 — Nonlethal manoeuvre laboratory — REJECTED as primary, RETAINED as a diagnostic
aid.** Temporarily reduce/disable damage to validate paths, facing, evasion, station-keeping,
commitment geometry, then restore lethality. Doesn't exercise commitment/evasion under real lethal
pressure, and suits a world where the lower behaviours are already trusted — which they are not.

> "Approach 1, borrowing Approach 3 only for targeted diagnosis."

**(e) Standing coordinator / contingency battleplan — REJECTED.** When defining what a battleplan *is*
during A: opening-order set / standing coordinator (encoded triggers keep issuing goals) / limited
contingencies. Chosen: **a battleplan is an opening order set**, not an autonomous admiral. After
contact, divisions execute; only an admiral can re-coordinate them. (Standing coordination and
mid-battle contingency redistribution → Foundation B.)

**(f) Balancing the full roster — REJECTED.** Curated reference roster / full current roster /
artificial fixtures. Chosen: **curated reference roster** — co-design one light, one medium, one heavy
for the two scenarios; defer broad roster balance; legacy content stays outside the acceptance gate.

**(g) Artificial test fixtures — REJECTED** in favour of a *small real* roster, so ship designs are
co-tuned with the behaviours they demonstrate.

**(h) Commander temperament / faction bias now — DEFERRED.** The division-response model is scoped to
**deterministic and observable** (identical battlefield state + risk posture → identical response);
personality and faction doctrine bias are an explicit future seam, not built in A.

## 4. The A / B / C validation ladder

Explored via a disposable three-option battlefield **sketch rendered in a local browser**
(`http://localhost:60372`), used only to judge *behaviour and command cadence* — not UI styling. From
it the user defined the ladder:

- **A — Autonomous combat foundation.** Formations, survivability, evasion, facing, fire control,
  straightforward doctrine execution. *"A should be able to validate a lot of the mechanical
  interactions in straightforward battleplans."*
- **B — Admiral agency loop.** *"Where we add strategic action/reaction and tune things so that the
  agency is both legible and substantially impactful — and actionable by AI admirals."* Kept as A's
  **downstream contract**: A must expose legible state and meaningful intervention seams, but must NOT
  invent B's commands or UI.
- **C — Sophisticated doctrine choreography / multi-division interaction.** *"Where things would get
  sophisticated, and probably deferred whilst more game mechanics and content get fleshed out."*

**Scope was gated to A only, with B as its downstream contract.** The sketch was discarded once it had
served its purpose.

## 5. The two acceptance vignettes

**(a) Light squadron vs isolated heavy — evasion & soft-counter gate.** The heavy can't outrun the
lights, so it keeps armour and fire-arcs toward the enemy; lights take minimal hits on approach via
active + passive evasion, then attack from the rear arc. Terminal-outcome ruling: the heavy
**over-penetrates light armour** (dangerous but inefficient hits); **forward armour is highly
resistant, side armour holds up well, only the rear arc is vulnerable to sustained light fire.** Lights
must be able to reach the rear blind spot, but whittling rear armour must **take time**.

> "They should be an effective threat, not a guaranteed hard-counter."

Readable behaviour: lights threaten unsupported rear arcs; **formation support, not an arbitrary damage
bonus, is the counter.** Reaffirmed later: *"keep the light vs heavy mis-match as proof of evasion and
soft counter design."*

**(b) Condition-change / staged-flank line engagement.** Rewritten by the user from an originally
symmetric mixed battle into a **condition-change test**:

- Two primary divisions begin **engaged on even terms**, each fielding **one heavy + two medium**
  squadrons.
- One fleet has a **second, light-craft division on the flank**, arriving *after* the two divisions are
  already engaged, seeking the rear arc of the heavies.
- The flank threat forces the defending mediums to respond and clear it, **shifting the balance of the
  battle.**
- Hard prerequisite: *"This does require ships to last longer than they currently do otherwise the
  battle might be resolved before reinforcements arrive!"* — the TTK / reaction-window fix gates this
  vignette.
- Also tests the battleplan system: different opening instructions to the two divisions.

**Sub-gates** (to keep the integrated battle diagnosable): **(1) Line engagement** — two primary
divisions fight, no reinforcements (heavy/medium formation, target priority, persistent intent,
sufficient duration); **(2) Flank execution** — add the light division's opening order; **(3) Threat
response** — defender detects rear-access threat and redirects mediums to screen its heavy;
**(4) Integrated**; **(5) Opening-order contrast** — prove opening instructions change outcomes rather
than being inert metadata. A **screened-heavy acceptance case** was added so lights don't become a
general hard counter: given a heavy with a combat-capable medium+light screen, the division must detect
rear-access threat and commit a screening squadron within the reaction window.

**Division command-decision vocabulary — the four responses**, with defined semantics:

- **Full Commit** — commit all suitable squadrons; end on goal complete / infeasible / hard
  preservation threshold.
- **Regroup and Reattempt** — disengage locally, recover cohesion/formation, retry the same goal.
- **Preserve and Request Reassignment** — abandon the local objective without inventing a new strategic
  one.
- **Take the Initiative** — pursue a locally valuable alternative and report it.

("Request support" exists as a signal while holding.) Each response must emit a **battle-log event +
visible state change** — this is the surface Foundation B consumes. It grew from the user's idea that a
division *"reaches a bounded command decision, signals its reasoning, and creates an admiral-level
problem,"* and could later differentiate factions:

> "A division commander might have a different tolerance for risk, a different balance between saving
> their crews vs inflicting damage on the enemy … where one faction favours fighting to the death
> another might retreat more readily, and another might expect reaction and support from their admiral."

**Authority ceiling.** Admiral owns inter-division coordination and goal-setting. Division chooses
tactical paths, priority targets, squadron commitments, recalls, and preservation responses while
pursuing its goal. With no active goal, a division stays combat-capable and engages/preserves
opportunistically but cannot coordinate a fleet-level scheme; on goal complete/infeasible it emits a
decision event and awaits re-tasking. Deliberately accepted consequence: **negligible admiral impact
*during A* is expected, not a failure** — agency is B's job to prove.

## 6. Information contract

Driven by the user:

> "This allied/enemy filter should apply symmetrically to human and ai admirals, both 'blue' and 'red'
> team; we ideally want to build as much as possible without 'omniscient' hacks to cleave to this being
> a simulation with intelligent behaviours."

Applied contract:

- Human and AI admirals, on either team, get **full information for their own divisions** and only
  **externally observable information about opponents**.
- The **same command-state and event interfaces serve both teams.**
- **Omniscient telemetry exists only for validation/debugging**; simulation behaviours and AI decisions
  must never consume it.
- **Enemy armour class is an observable** for the estimators — this specific ruling was settled in the
  follow-on `ce-plan` / `document-review` session (Claude Code, `b3ce1b9f`, 2026-08-02 16:38–17:13),
  under the team-relative observable/privileged boundary established here.

Related legibility guard: a **masked-reason comprehension gate** — an observer must not pass legibility
merely by reading a detailed explanation while the manoeuvre still looks arbitrary (that would validate
the instrumentation, not the experience).

## 7. Reaction window as an *organic* property

The **reaction window** (the 30–90 s losing-to-lost target) is treated as an **earned consequence of
the combat model**, not a bolted-on timer: it emerges from armour facets, over-penetration, and
time-to-degrade. The rear-attack acceptance case requires the heavy to *"degrade over the reaction
window rather than disappearing immediately, so a nearby medium or light screen would have time to
respond."*

> **Faithfulness note.** The phrase **"4 sanctioned data levers" does not appear in this transcript**,
> and "organic" is not used here either. Those framings live in the user's separate
> *rear-attrition tuning philosophy* note. The *principle* (the reaction window must be earned through
> armour / over-penetration / degradation timing, not a circumstantial combat-model mechanic) is
> strongly present in this brainstorm; the numbered-levers label is not. Cite the philosophy note for
> that framing rather than attributing the phrase to this session.

## 8. Open questions and deferrals

- **Foundation B (admiral agency loop)** — entirely deferred; A only defines the seams B will consume.
  B's commands and UI are explicitly not invented here.
- **Foundation C (sophisticated multi-division choreography)** — deferred until more mechanics/content
  exist.
- **Commander temperament + faction doctrine bias** — deferred behind an explicit extension seam; A's
  response model stays deterministic and observable.
- **Broad roster balance** — deferred; only the small curated light/medium/heavy reference set is in
  scope.
- **Two implementation prerequisites** surfaced by the code-grounded review (planning inputs, not
  existing state): (1) a **new pre-impact threat signal** — today's "under fire" signal only fires
  *after* a round reaches a hull, so active evasion needs an earlier trigger; (2) an **explicit
  in-flight expected-damage reservation** — projectiles don't currently retain enough intended-target
  commitment data for coordinated fire; reserve *probabilistic expected* damage (hit likelihood, range,
  deviation, target size/motion, armour facet, penetration, over-penetration) so overkill isn't merely
  replaced by under-commitment.
- **Validation-integrity guard** — design-authored pass conditions written *before* characterization,
  frozen ablations, **separate tuning and holdout corpora**, and density-sensitive diagnostics, to
  prevent "passing by construction."
- **Roadmap reconciliation** — the prior battleplans brainstorm/plan is **superseded**; completed
  experiments (B3, B4.1) kept as evidence/plumbing, but their unfinished task lists (five-plan roster,
  classifier, detach/re-plan command set, doctrine UI) **retired**. Authoritative order set to
  **A → B → mechanics/content expansion → C** in `game_design.md`.
- **Post-brainstorm review.** Followed by a multi-lens document review (coherence, feasibility,
  product, design, scope, adversarial) plus an independent cross-model pass on Claude Opus 4.8; 8 of 9
  findings applied, no remaining product-level blockers.

## 9. Distinctive user quotes (verbatim)

- "I am struggling to get the battleplans to feel good."
- "we are making small incremental tweaks and changes and treating them as significant, when really
  there's either not the mechanical complexity to allow for the results we want, or there's an
  abundance of confounding factors that aren't being considered."
- "'A mechanic should enable a specific readable behaviour, and behaviour acceptance should precede
  doctrine win-rate tuning' — this resonates strongly with me. Great point."
- "Fleet Admiral … the pivot that was tempting me was Squadron commander level. Lets continue to focus
  fully on fleet admiral and try and make it a satisfying, engaging experience."
- "They should be an effective threat, not a guaranteed hard-counter." *(light vs heavy)*
- "This does require ships to last longer than they currently do otherwise the battle might be resolved
  before reinforcements arrive!"
- "a division commander might have a different tolerance for risk, a different balance between saving
  their crews vs inflicting damage on the enemy … where one faction favours fighting to the death
  another might retreat more readily, and another might expect reaction and support from their admiral."
- "we ideally want to build as much as possible without 'omniscient' hacks to cleave to this being a
  simulation with intelligent behaviours."
- "Approach 1, borrowing Approach 3 only for targeted diagnosis."
- "keep the light vs heavy mis-match as proof of evasion and soft counter design."
