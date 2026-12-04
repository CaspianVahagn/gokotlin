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
- [x] The Go test of `export_errors` asserts `err != nil`, the message, the concrete exception type via `errors.As`, and the original stack head (`rt.StackTraceToString(err.(rt.Throwable))` contains the Kotlin `.kt:line`).
- [x] A Kotlin caller in another package of the same project works (`interop` case with two packages).
- [x] `go vet` clean; no typed-nil `error`.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Spike: `@Throws` is unresolved today, `rt.Try*` exist and `rt.Throwable` is an `error`.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-04
- Summary: `stdlib/src/kotlin/Throws.kt` (`kotlin.Throws`, target FUNCTION). `GoNaming` (`GoNames.kt`) checks every `@Throws` function (`checkThrows`) and gives the valid ones (a public top-level function, extension included, or a public method of a final non-generic class) a second entry, the unexported body (`parseUser`, `account.withdraw`); the exported entry is the wrapper. `IrToGo.function` / `ClassCodegen.method` emit the body and, through `GoThrows` (new, `codegen/GoThrows.kt`), the wrapper `func ParseUser(s string) (int, error) { return rt.Try(func() int { return parseUser(s) }) }` (`rt.TryErr` for a function without a result; `Pair` stays one value; a success returns a literal `nil`). Calls: the same Go package calls the body; another package calls `rt.Must(core.ParseUser(s))` / `rt.Check(...)`; `::f` is the body in its package and an error from another one. rt: `Rethrow` (`Check` uses it), `kotlinFrame` (frames of library packages are Kotlin frames: the file of the `//line` is a `.kt` file) and constructor frames matched without the package, so `StackTraceToString` of an exception of a library shows `core.parseUser (Core.kt:11)`.
- Diagnostics (errors at the declaration): interface member, open / abstract class member, override, abstract, not exported (private, internal), object / companion / enum / value class member, generic function or member of a generic class, `suspend`, `inline`, `main`.
- Deviations from ticket/spec: cross-package callers use `rt.Must` / `rt.Check` instead of a literal `rt.Rethrow(err)` call (Q406: one expression where the call stood; `Rethrow` is what they throw with). Generic `@Throws` functions are an error for now (Q407). Decision #6 (`suspend`) stays with P-42, `suspend` is a diagnostic here. No ADR change.
- Findings / open questions added to docs/open-questions.md: Q405 to Q407; Q286 resolved.
- Tests: goldens `export_errors` (positive: function, extension, vararg, `Unit`, method, same-package calls, `::f`, `.out`) and `export_throws_unsupported` (negative, 13 diagnostics); interop `export_errors` (two Kotlin packages `core` / `api`; `err != nil`, message, `errors.As` of the user's class, `errors.Is(err, strconv.ErrSyntax)` through the cause chain, stack contains `Core.kt:11`, no typed nil, `rt.Try` around an unannotated function, a cross-package caller whose `try` catches the exception of `core`); `rt/gocall_test.go` `TestRethrowThrowsTheSameException`, `rt/stack_test.go` `TestKotlinFrame`, `TestIsConstructorOf`.
- Docs: `docs/dialect.md` (Export to Go: Errors).
- Verification (2026-12-04): `./gradlew build`, `./gradlew check ideStubs` BUILD SUCCESSFUL; `./gradlew goldenTest -Pcase=export_errors`, `-Pcase=export_throws_unsupported` PASS; `./gradlew interopTest` PASS (`export_errors`, `export_naming`, `export_defaults`); rt `gofmt -l`, `go vet ./...`, `go test ./...` clean.
