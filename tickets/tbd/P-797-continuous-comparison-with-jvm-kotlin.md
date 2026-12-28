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
- [ ] The same seed gives the same programs
- [ ] A bug put into the compiler on purpose is found
- [ ] At least 1000 programs in the first report, each difference explained or ticketed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- 0.18 to 0.21: 5, 8, 12 and 26 lines marked "silently wrong". The review waits for a falling count.
- Also the best safety net for the next Kotlin version.

## Completion note
