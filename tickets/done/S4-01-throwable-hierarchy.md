# S4-01 · `rt.Throwable` + stdlib exception hierarchy

| Field | Value |
|---|---|
| Stage / WP | S4.1 (plan) |
| Depends on | S3-06 |
| Route | scout |
| Spec | docs/spec/05-exceptions.md#hierarchy-rt--stdlib |

## Goal
Provide `rt.Throwable` (Go struct implementing `error`) and the Kotlin stdlib exception classes on top of the S3-06 inheritance scheme.

## Scope
- in: `rt.Throwable{Message *string, Cause *Throwable, Kind string, Stack []uintptr}` with `Error()`, `Unwrap()`, stack captured at construction via `runtime.Callers`; stdlib Kotlin classes `Throwable`, `Exception`, `Error`, `RuntimeException`, `IllegalArgumentException`, `IllegalStateException`, `NullPointerException`, `IndexOutOfBoundsException`, `ArithmeticException`, `ClassCastException`, `UnsupportedOperationException`, `NoSuchElementException`, `GoError` (wraps Go `error`); `message`, `cause`, `printStackTrace()`, `stackTraceToString()`; user subclasses `class MyEx(msg: String): Exception(msg)`.
- out: throw/try (S4-02); runtime panic conversion (S4-03); `Result` (S4-05); `@Throws` -> error returns (S6, not POC); suppressed exceptions API (added by S4-04 only as needed).

## Deliverables
- `rt/throwable.go` (new) – struct, constructors, `ToThrowable(any) *Throwable` stub extended in S4-03; `rt/throwable_test.go` (`go test ./...` in rt/)
- `stdlib/src/kotlin/Exceptions.kt` (new) – hierarchy declared in Kotlin, bodies delegating to `rt`
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/ThrowableLowering.kt` (new) – maps stdlib `Throwable` to the `rt` type (stdlib class declared `@GoRuntime`/intrinsic per S2-06 mechanism, or generated with S3-06 scheme: decide, note in S3-06 ADR addendum)
- `tests/golden/exceptions_basic.kt` + `.out` (new) – construction, message, cause, subclass, `is` checks on instances (no throwing yet)
- `docs/dialect.md` – "Exceptions"

## Acceptance criteria
- [x] `val e = IllegalStateException("x", RuntimeException("y"))`: `e.message` = `x`, `e.cause?.message` = `y`
- [x] user subclass `class AppEx(m: String) : Exception(m)` is `is Exception`, `is Throwable`, not `is RuntimeException`
- [x] `*rt.Throwable` satisfies `error`; `errors.Unwrap` returns the cause (Go unit test)
- [x] stack captured at construction, not at throw (unit test)
- [x] `println(e)` prints `IllegalStateException: x` (Kind: message)
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Subclass identity: `Kind` string vs Go struct type; `catch (e: X)` must work with S3-06 embedding `is` check. Prefer the `_vt` interface check; `Kind` only for printing.
- `Message *string` is nullable (D11).
- Typed-nil trap: a nil `*Throwable` stored in `error` is non-nil; never return `*Throwable` typed nil as `error`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: the exception hierarchy is hand-written in `rt/throwable.go` in the ADR-0002 open-class shape ([ADR-0006](../../docs/adr/0006-exception-hierarchy.md)): per class `X` the Go interface `X` (the type of a Kotlin value, nil is null, markers `isX()`), the struct `XBase` that subclasses embed, `NewX(message, cause)` and `NewXCause(cause)`; `ThrowableBase` holds message / cause / stack (captured by `InitThrowable` via `runtime.Callers`, at construction), implements `error` (`Kind: message`), `Unwrap` (nil `error` without a cause), `String`; `GoError`, `ToThrowable`, `StackTraceToString`, `PrintStackTrace`. The stdlib declares the classes (`Throwable.kt`, `Exceptions.kt`) with `@GoIntrinsic` constructors and getters; `TypeMapper.EXCEPTIONS` maps them to `rt.X` (nilable interface), `is`/`as`/string templates/`println` know them. `ClassCodegen`: a user class may extend a stdlib exception (embeds `rt.XBase`, delegation is `rt.InitThrowable(&a.ThrowableBase, self, m, c)` / `InitThrowableCause`, `Kind()` method per class, `override val message/cause` is `Message()` / `Cause()`); open user subclasses embed the `rt` interface. Goldens `exceptions_basic`, `exceptions_more`; `rt` unit tests (`throwable_test.go`).
- Deviations from ticket/spec (+ ADR link): `rt.Throwable` is an interface + `ThrowableBase` struct with unexported fields and accessor methods, not the spec struct with exported `Message/Cause/Kind/Stack` fields (fields cannot share a name with the overridable methods); no `lower/ThrowableLowering.kt` (all printing decisions, no IR lowering); [ADR-0006](../../docs/adr/0006-exception-hierarchy.md) records it (an addendum to ADR-0002 for library superclasses).
- Findings / open questions added to docs/open-questions.md: Q116 (user members named like the promoted Go methods).
- S4-02 input (interim panics that need `throw` semantics, NOT converted here; `rt` offers `NewNullPointerException`, `NewClassCastException`, `NewIllegalArgumentException`, `NewThrowable`, all `(message *string, cause Throwable)`, `rt.Ptr(s)` boxes a message):
  - Q90 enum `valueOf`: `panic("No enum constant ...")` in `ClassCodegen.declareEnum` -> panic with `rt.NewIllegalArgumentException`.
  - Q97 `!!`: `rt.NPE()` / `rt.Deref` / `rt.NotNil` in `rt/null.go` (panic string) -> `NewNullPointerException`; `IrToGo.throwStatement` (`throw Throwable("m")` is `panic("m")`, other throws unsupported) -> `panic(<exception value>)` for any exception.
  - Q100 failed `as`: `rt.As` / `rt.CCE` in `rt/cast.go` (string panics `ClassCastException: ...`, `NullPointerException: null cannot be cast ...`) -> `NewClassCastException` / `NewNullPointerException`.
  - `catch (e: X)` is `rt.Is[rt.X](rt.ToThrowable(recovered))` (user class: `rt.Is[*AppEx]` / the open class interface); `rt.ToThrowable` is the stub S4-03 extends with the Go runtime errors.
- Verification: `./gradlew goldenTest -Pcase=exceptions_basic` and `exceptions_more` PASS; `./gradlew check :stdlib:checkStdlib` green (91 golden cases, no existing golden changed); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean and ok.
