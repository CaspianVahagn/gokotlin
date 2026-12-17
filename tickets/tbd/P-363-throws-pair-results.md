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
