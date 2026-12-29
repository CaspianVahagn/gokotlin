# P-797 · Generated programs compared with JVM Kotlin, with a count per release

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | `.claude/skills/gokotlin-compiler-engineer/scripts/compare-jvm.sh`, docs/release.md |

## Goal
New wrong results are found by a machine before a release, and their number is known for every release.

## Scope
- in: a generator of small valid Kotlin programs with a fixed seed (types, collections, generics, `when`, exceptions, evaluation order, nullability, classes)
- in: the output of JVM Kotlin against ours, normal and `--prod`; many programs in one compile and one process, so that a run takes minutes and fits in memory
- in: the documented differences (D1, D7, D14, snapshots) are avoided by the generator or listed as known; every other difference is a finding
- in: a failing program is reduced to a small one; the seed and program are kept and become a golden with the fix
- in: a stage of `scripts/release-rehearsal.sh` with a fixed budget, and the count in the release notes
- out: coroutines and Go interop in the first step

## Deliverables
- `tests/` – generator and runner
- the first report: programs, differences, tickets

## Acceptance criteria
- [x] The same seed gives the same programs
- [x] A bug put into the compiler on purpose is found
- [x] At least 1000 programs in the first report, each difference explained or ticketed
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- 0.18 to 0.21: 5, 8, 12 and 26 lines marked "silently wrong". The review waits for a falling count.
- Also the best safety net for the next Kotlin version.

## Completion note

- Date: 2026-12-29
- Summary: `./gradlew compareJvm` (`tests/runner/.../compare/`). A table of 456 text rules and 29 kinds of declarations (`Rules.kt`) gives programs with a fixed seed; kotlinc 2.5.0 and the compiler of the checkout, normal and `--prod`, translate 250 at once, each a package, and each side runs them in one process. A program that is refused, is invalid Go, crashes or hangs is taken out and the others go on. The compiler runs in a process of its own (`Translator.kt`), so that one that does not end is stopped.
- What is known: `tests/compare/documented.txt` (refusals that the dialect promises), `known.txt` (every other difference, by program with a signature) and `causes.txt`. A run fails only for what they do not have.
- `-PreduceFindings` makes the program of a new finding small. `--files <dir>` compares programs written by hand.
- `scripts/release-rehearsal.sh` has the stage `compare` (seed 1, 1000 programs) and prints the line for the release notes; docs/release.md, "Comparison with JVM Kotlin".
- First report: `docs/research/2026-12-compare-with-jvm.md`. 990 of 1000 programs are valid Kotlin: 911 the same, 6 refused as documented, 39 refused without need, 34 different, from 11 causes. One cause is silently wrong (the kind of an exception), the others are loud.
- Planted bug: the fix of P-814 taken out of a copy of the compiler; the first 250 programs find it twice.
- Deviations: the first report explains the differences; the tickets are made by the sentinel, so `causes.txt` has `-` in the place of the ticket. No small program became a golden, since nothing was fixed. No ADR.
- Findings: the causes of `causes.txt`, and what seed 2 and earlier versions of the rules met (in the report). The most important: a line with two nested `?.let { it.map { } }` in a lambda does not compile in 165 seconds.
- Verification: `:tests:runner:test` 47 run, 0 failed, 0 skipped (6 of them new). `compareJvm` with 1000 programs, twice: the same outcomes; with 500 programs and the written `known.txt`: exit 0, no new difference. Not run: `goldenTest` and the full gate (no code that goldens use changed), the stage `compare` inside the rehearsal (its command was run on its own).
