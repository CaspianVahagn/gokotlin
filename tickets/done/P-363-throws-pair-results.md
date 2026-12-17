# P-363 · `@Throws` functions with a `Pair` / `Triple` result: `(A, B, error)` (ADR-0055 phase 3 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-349 follow-up) |
| Depends on | P-349 |
| Route | major (backend: `@Throws` wrapper, cross-package rethrow) |
| Spec | ADR-0055 §2 (phase 3), ADR-0030 #5 / #6 (`@Throws`), `GoThrows.kt` |

## Goal
`@Throws fun parse(s: String): Pair<String, Int>` is `func Parse(s string) (string, int, error)` (the nullable forms `(A, B, ok bool, error)` / niche), instead of the `(*rt.Pair[String, Int], error)` it keeps after P-349.

## Scope
- in: the exported wrapper `rt.Try2` / `rt.Try3` (new, `(A, B, error)` from a body with two / three results; the `ok` form of a Triple has four), a Kotlin
  caller of another package (`rt.Must2` returns the pair; a nullable form needs a niche / ok aware rethrow), `::parse` in the same package, a member of a
  final class, a generic function (P-139), `suspend` (`rt.TryCtx2`, `rt.MustCtx2`), destructuring at the call (`a, b := ...` plus the check of the error).
- out: anything P-349 already covers.

## Acceptance criteria
- [ ] golden `pair_results_throws` (top-level, member, generic, nullable niche and ok, suspend; same package and another package); the `@Throws`
  `parsePair` of golden `pair_results` gets the Go results.
- [ ] interop: a Go consumer calls the wrapper and gets `(A, B, error)`.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
P-349 keeps the pair for a `@Throws` root (`PairResults.rootShape` returns null for it), so such a function's Go signature is unchanged until this ticket; it changes the exported signature then (breaking, CHANGELOG).

## Completion note (2026-12-17)

Done (started by a first agent, finished after a resume in the same tree copy).

- Summary: `PairResults` no longer excludes `@Throws` roots: the unexported body has the Go results `(A, B)` (nullable: niche or `ok` flag), `GoThrows.wrapper` runs it under `rt.Try2` / `rt.Try3` / `rt.Try4` (`rt.TryCtx2` .. `rt.TryCtx4` for `suspend`, new in rt) and returns `(A, B, error)`. Kotlin code of the same package calls the body (`k, v := parsePair(s)`, `return parsePair(s)`), `::parsePair` there is the adapter that makes the pair (`optAdapter`); Kotlin code of another package calls the wrapper through `GoThrows.rethrow` with the number of the body's results (`ClassHost.throwsResults`): `rt.MustValues2` .. `4` / `rt.MustCtxValues2` .. `4` (new in rt) give the values back, so `a, b := rt.MustValues2(lib.ParsePair(s))`, `return rt.MustValues2(...)`, a branch of a destructured `if` (P-366) and `rt.MakePair(rt.MustValues2(...))` where Kotlin keeps the pair. `GoMultiResultLowering` and `samePairResults` no longer skip `@Throws` callees.
- Golden `pair_results_throws` (two packages: top-level, Triple, nullable niche and `ok`, nullable Triple `ok` = four values, generic, member of a final class, `suspend` plain and `ok`, `return g()`, same-package body calls, `::parsePair`, a bound member reference; the resume added `return g()` of another package's wrapper in plain, `ok` and `suspend` form). `.out` is the stdout of the same two files compiled with kotlinc 2.4.21 (embeddable) with kotlinx-coroutines on the JVM, compared byte for byte. Golden `pair_results`: `ParsePair` is `(string, int, error)` under `rt.Try2`. Interop `export_errors` `TestPairResults` (a Go consumer of `ParseRange`, nullable `Lookup` with its `ok` flag, the method `Grid.Cell`, and another Kotlin package through the wrappers). rt `TestThrowsValuesHelpers` (the resume added `Try4`).
- Deviations: the ticket's scope names `rt.Must2` for the cross-package call; `rt.Must2` already makes the `*rt.Pair` of a Go call (P-113), so the values come from the new `rt.MustValues2` .. `4` and the pair is made around them only where Kotlin keeps one. Breaking for Go callers of such an exported function (CHANGELOG "Changed", first).
- Findings: none new.
- Verification: `goldenTest -Pcase=` `pair_results_throws`, `pair_results`, `export_errors`, `export_suspend`, `export_defaults`, `export_throws_generic`, `export_throws_unsupported`, `kdoc_comments`, `naming_clashes`, `value_class_multi_field_nullable_members` pass; `interopTest -Pcase=export_errors` pass; `(cd rt && go vet ./... && go test ./...)` pass; `:compiler:goast:test :compiler:backend:test` pass; the launcher has no `@Throws` (`launcherSync`: `gokt/` unchanged). Full gate by the sentinel.
