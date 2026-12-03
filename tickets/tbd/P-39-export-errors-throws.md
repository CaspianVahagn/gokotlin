# P-39 · Export 3: `@Throws` and `(T, error)` wrappers

| Field | Value |
|---|---|
| Stage / WP | S6.4 (plan) |
| Depends on | P-37, ADR-0030 decisions #5 #6 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (section 3), plan S6.4, D17, ADR-0006, rt/gocall.go (`Try`, `Try2`, `Try3`, `TryErr`), docs/open-questions.md (Q286) |

## Goal
A Go consumer calls `@Throws` functions as `v, err := F(...)` and gets the Kotlin exception as an `error`; functions without `@Throws` keep panicking and say so in the docs.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 5 | Shape of the wrapper and cross-package Kotlin callers | A exported name = `(T, error)` wrapper, body unexported, Kotlin callers in other packages re-panic via `rt.Rethrow`; B suffix name `FE`; C no wrapper (`rt.Try` documented); D only top-level + final members first | A with D |
| 6 | Cancellation | A `CancellationException` becomes `ctx.Err()` in a `suspend` wrapper; B returned as the exception; C `suspend` needs `@Throws` | A |

## Scope
- in: declare `kotlin.Throws` (`vararg exceptionClasses: KClass<out Throwable>`) in `stdlib/`; for an exported top-level function or a final-class method with `@Throws`: the wrapper over `rt.Try` / `Try2` / `Try3` (`rt.TryErr` for `Unit`); results: `T` -> `(T, error)`, `Unit` -> `error`, `Pair` stays one value; `@Throws` on an interface / open / abstract / override member and on a non-exported function: diagnostic (first version); calls of a `@Throws` function from Kotlin code (same and other package); a nil `error` is a true nil (no typed nil); the caught value is the original `rt.Throwable` (same object, same stack, `errors.As` finds the user's exception class).
- out: `suspend` + cancellation mapping details if the owner picks A for #6 belong to P-42 (this ticket only the non-suspend wrapper); error results of Go-bound functions (S5 `fResult`, done).

## Deliverables
- `stdlib/src/kotlin/Throws.kt` (new); wrapper emission in `compiler/backend/...`; `rt/` helper `Rethrow` (+ table-driven test) if option A.
- `tests/golden/export_errors` (positive: wrapper `.go`, a Kotlin caller in the same package), `tests/golden/export_throws_unsupported` (negative: on an interface member / open member), `tests/interop/export_errors` (Go test: `err != nil`, `errors.As(err, &custom)`, `errors.Is(err, io.EOF)` for a cause chain, `v, err` on success; a panic of a non-`@Throws` function recovered with `rt.Try`).
- `docs/dialect.md` ("Export to Go": errors; unannotated functions may panic), Q286 resolved.

## Acceptance criteria
- [ ] The Go test of `export_errors` asserts `err != nil`, the message, the concrete exception type via `errors.As`, and the original stack head (`rt.StackTraceToString(err.(rt.Throwable))` contains the Kotlin `.kt:line`).
- [ ] A Kotlin caller in another package of the same project works (`interop` case with two packages).
- [ ] `go vet` clean; no typed-nil `error`.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Spike: `@Throws` is unresolved today, `rt.Try*` exist and `rt.Throwable` is an `error`.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->
