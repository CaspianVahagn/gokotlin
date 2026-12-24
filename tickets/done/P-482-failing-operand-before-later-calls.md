# P-482 · **Silently wrong.** An integer division by zero fails after the later calls of the argument list

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-476 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
An operand that can fail does so before the later operands run.

## Evidence (reproduced with 0.18.0-alpha)
Q1191: `f(5 / p, e())` with `p == 0` runs `e()` first, then throws; Kotlin throws first. P-476 has the rule (`Effects.mustPrecede`, FAILS before RUNS) but Go moves the division behind the call.

## Scope
- in: `/` and `%` of integers whose divisor is no constant other than 0; every other operand that can fail without a call in Go: an element read `xs[i]`, a map read with `!!`, a nil dereference, a checked cast, `lateinit`
- in: no temporary where the failure cannot be observed (nothing after it runs code), none for constant divisors: count the temporaries in the five projects

## Acceptance criteria
- [x] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [x] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [x] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-24. Of the operands the ticket names only the integer `/` and `%` failed late (casts, `!!`, map `!!`, element reads, `lateinit` and the slicing intrinsics were right, one run
each). `ExpressionToStatementLowering` takes a division whose divisor is no non-zero constant into a local when something behind it in the statement runs code. Golden
`tests/golden/failing_operand_order` (output of Kotlin/JVM). Deviations: none. Q1191 closed.

Verification (2026-12-24, one run for P-479, P-482 and P-483): goldenTest 764 passed, 0 failed; `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test` green; e2e `build_tags`, `library_build_tags`, `external_tests` PASS; `launcherSync` + `launcherCheck` green; `rt` `go vet` / `go test` ok; `gofmt -l` empty; the five demo projects (copies) build with byte-identical Go before and after (so identical temporaries), `go vet` clean, `gokt test` green.

