# How the development plan is kept

[DEV.md](../../DEV.md) is the entry point: the status, the table of features, what is open and the glossary. Each
feature has its own file here. These rules apply to people and agents alike; [AGENTS.md](../../AGENTS.md) has the way
of working (TDD, quality gates, commit policy).

## Files and names

- One file per feature: `fNN-name.md`, `NN` counting up (`f15-mail-import.md`). It holds the feature's goal, its
  steps with their "Done" notes, and its decisions.
- Name a step or decision with its feature: "f14 step 103", "f10 steps 80 to 82", "f03 D33" (or "decision 33 of
  f03").
- Numbers:
  - f00–f15 come from the single plan of before: their step numbers (0–113) and decision numbers (D1–D151) are
    unique across them, and code comments that say "step 103" or "D137" find the feature in DEV.md's table.
  - A new feature numbers its steps and decisions from 1 ("f16 step 1", "f16 D1"). In code comments, name the
    feature too ("f16 step 2").
- A fix found in use goes into the feature it belongs to (below). Only a fix that belongs to no feature gets a file
  of its own, the next `fNN`.

## A feature's file

```markdown
# f16 — Title (planned 2026-12-10)

*Part of the development plan: … (the same header line as the other files)*

*Requested 2026-12-10:* what was asked, in one or two sentences, and where it comes from.

**What a user sees (the goal):** …
**Scope now:** … Not now: …

### 1. Step title  ☐
- What it does, what it is tested with.

## Decisions

- **D1 — topic:** *Proposed:* the proposal and why. Alternative: …
```

## The life of a feature

1. **Planned:** a new file, a line in DEV.md's table ("planned"), the open decisions as *Proposed*.
2. **Decided:** the user answers ("D1 – D5 yes", or a change). Each becomes **Decided <date> as proposed:**, or
   **Decided <date> by the user:** with what they chose. Keep the proposal's reasons; the alternative stays as
   "Alternative:".
3. **Built:** one step at a time (AGENTS.md). After a step: tick it (☐ → ☑) and add a "*Done <date>:*" note under it.
   Then update DEV.md: the status date, the test counts, the feature's state.
4. **Live check:** the last step of a feature with a UI is the user's own check. It stays ☐ until the user reports
   it; DEV.md lists it under "Open".
5. **Fixed in use:** a problem the user reports (a live check, their issues list, the chat) becomes a note under the
   step it belongs to: "*Reported <date> by the user:*", the cause, the fix, the test, what to check again.

## Writing the notes

- **Done notes are short:** what differs from the plan, the untested branches and why, the tool results in one line
  (crapper, dryer, mutator). The step above already says the rest.
- **A review** (tools, consistency): one note under the feature's last step, "*Review with the tools (<date>):*".
- **Public:** this repository is public. Name a source in general words ("the user's issues list"), never a path or
  content of the user's private notes; no personal data.
- **Words:** the glossary in DEV.md holds the domain terms. Add a term when a feature brings one.

## Versions and releases

- **Plain numbers** from 1.0.1 on (decided 2026-12-24 by the user): `1.0.1`, `1.0.2`, …; a larger change raises the
  second or first number. 1.0.0 was released five times, with names (`1.0.0.alpha` to `1.0.0.echo`).
- **While working:** what a user notices goes into [CHANGELOG.md](../../CHANGELOG.md) under "Unreleased".
- **A release:** the version in `pom.xml`, the jar names in the README and in [mizoine.sh](../mizoine.sh); in the
  changelog "Unreleased" becomes the version with its date, with a sentence on what it brings and "Upgrading from …";
  "Released" in DEV.md. `mvn verify` green, the jar started once.
- **By the user:** the commit, the tag (`v1.0.1`), the GitHub release with both jars.

## DEV.md stays short

Only the status, the table of features, "Open" and the glossary. Anything longer belongs in a feature's file.
