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
- [x] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [x] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [x] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-24. All four cases reproduced. Q584: a dry compile of every selection collects what the files of the others need (`VariantDemand`): default-argument helpers, and, found on the same
shape, the key struct and `AsKey` of a data class and the erased interface of a generic class that only a later variant uses (`undefined: lib.KeyKey` / `lib.BoxAny` before). Q966: an overload
that one variant adds gave Go that does not build; two variants with different default values gave, with no error, the first variant's value in the other. A file that is not constrained
has one Go file, so both are now an error that names the two selections. Q905: a nested class named like a package made the header not analyse; now an error that asks to write the type.
Q202: errors in the standard library are printed as an internal error. Tests: `compiler/driver/.../BuildVariantsTest`, e2e `build_tags`, `library_build_tags`.
Deviations: the cases are driver tests, not goldens (the golden runner has no `@GoBuild` project with a second platform). A project with `@file:GoBuild` files now compiles every selection
twice (once without writing).

Verification (2026-12-24, one run for P-479, P-482 and P-483): goldenTest 764 passed, 0 failed; `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test` green; e2e `build_tags`, `library_build_tags`, `external_tests` PASS; `launcherSync` + `launcherCheck` green; `rt` `go vet` / `go test` ok; `gofmt -l` empty; the five demo projects (copies) build with byte-identical Go before and after (so identical temporaries), `go vet` clean, `gokt test` green.

