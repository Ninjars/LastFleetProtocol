# Tech Debt

Running record of deliberate shortcuts, baked-in assumptions, and known-rough edges. This file
exists so those decisions are *recorded* rather than rediscovered later as surprises.

## How to use this file

Per `docs/game_engine_principles.md`, whenever an implementation bakes in an assumption (a
hardcoded value, a simplifying model choice, a "good enough for now" shortcut), add an entry to
the **Assumptions** section below explaining the trade-off, so a future agent understands *why*
the code is the way it is and what would need revisiting to change it.

Entry format (newest first within each section):

```
### <short title> — <YYYY-MM-DD>, <module/area>
What was assumed/shortcut, and the trade-off. What would trigger revisiting it.
```

## Assumptions

_No entries recorded yet. Backfill notable assumptions from prior phases here when convenient;
add new ones as they are made._

## Known rough edges

_Non-assumption debt (workarounds, deferred cleanups, flaky spots) can be tracked here._
