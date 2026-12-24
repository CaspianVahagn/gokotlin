# P-483 · Go of `@file:GoBuild` variants that does not build on the other platform

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-476 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Every variant of a program or library with `@file:GoBuild` files builds, or the compiler says why not.

## Evidence (from the Q rows; reproduce first)
- Q584: the helper of a default argument (`lib.GreetDefaultGreeting()`) is made for the calls of one selection only; a call in a file of a later selection gives `undefined` on that platform
- Q966: names or header of an unconstrained file that depend on the selection (an overload only one variant adds; a constant default of one variant). Not reproduced yet
- Q905: a library header writes `kotlin.String`, `lib.Data` fully qualified; a declaration named `go`, `kotlin` or `lib` in scope shadows the package. Not reproduced yet
- Q202: an error in a stdlib source makes the build exit 1 without a message: print it as an internal error

## Scope
- in: reproduce each; fix, or an error that names both files when the variants disagree. A case that cannot be reproduced after a real attempt: the attempt goes into the Q row, which is closed

## Acceptance criteria
- [ ] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [ ] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [ ] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
