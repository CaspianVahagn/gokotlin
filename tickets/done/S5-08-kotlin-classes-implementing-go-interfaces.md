# S5-08 · Kotlin classes implementing Go interfaces

| Field | Value |
|---|---|
| Stage / WP | S5.5 (plan) |
| Depends on | S5-07 |
| Route | scout |
| Spec | docs/spec/06-go-interop.md#kotlin-class-implementing-a-go-interface, #stub-mapping |

## Goal
A Kotlin class that implements an `external` Go interface satisfies it in Go with the exact method set.

## Scope
- in: emit Go methods with exact Go names (exported, e.g. `Write`), parameter and result types of the interface (`(int, error)`); receiver kind chosen so that the type (or `*T`) satisfies the interface; emit a compile-time assertion `var _ io.Writer = (*Upper)(nil)`
- in: returned-values mapping: Kotlin result R -> `(R, nil)`; thrown exception inside -> `recover` wrapper returns `(zero, err)`; Unit-returning error-only -> `error`
- in: Kotlin overload of Go name (`write` -> `Write`) mapping from the stub annotation
- out: exporting arbitrary Kotlin APIs (S6); `@GoImplements` escape hatch

## Deliverables
- backend lowering for interface implementation (new)
- `tests/golden/go_iface_writer.kt`, `go_iface_error.kt` (+ `.out`, `.go`)

## Acceptance criteria
- [x] Golden: class implementing `io.Writer` passed to `fmt.Fprintf`; output matches
- [x] Golden: exception thrown in `write` appears as non-nil error returned to Go caller, no panic escapes
- [x] Golden `.go` contains the assertion and exact method signature; `go vet` ok
- [x] Negative golden (`.err`): class missing a required method yields a diagnostic
- [x] `./gradlew goldenTest` passes
- [x] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: Go structural vs Kotlin nominal (Kotlin side declares the interface explicitly, Go side then verifies); pointer receivers: Kotlin classes are emitted as `*T`, so values passed as interface are pointers; multiple results; variadic methods; recover wrapper must re-panic on non-Kotlin runtime errors? (keep: only `*rt.Throwable` converted).
- Methods inherited from a Kotlin base class must also appear in the Go method set.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: A final Kotlin class that names a Go interface of a stub as a supertype satisfies it in Go. `codegen/GoInterfaces.kt` writes, for a member that overrides a Go interface method, the method that Go calls (exact Go name, `params` / `returns` conversions of the stub, `(R, error)`): `func (u *Upper) Write(p []byte) (int, error) { return rt.Try(func() int { return u.write(rt.Int8s(p)) }) }`; the Kotlin member keeps its Kotlin form as the unexported method `write` (`GoNames.nameMembers`: the wrapper's Go name is taken, the member is lower-case). A member whose signature already is the Go one (no `error`, no conversion, at most one result: `Len() int`) is the Go method itself (`GoImplements.isDirect`). `rt.TryErr` / `Try` / `Try2` / `Try3` (`rt/gocall.go`) recover a Throwable into the returned `error` (zero values) and re-panic anything else. `ClassCodegen` emits `var _ io.Writer = (*Upper)(nil)` per Go interface supertype, accepts the stub interface in `supported`, and reports a missing method (`implementsGoInterfaces`, the frontend does not: members of an `external interface` are not abstract) as `class Half does not implement Write of the Go interface io.Writer`. Goldens: `go_iface_writer` (Upper passed to `fprintf` / `fprintln`), `go_iface_error` (exception -> error -> Result / thrown again, error-only `Close`, two interfaces), `go_iface_missing` (`.err`). Docs: `docs/dialect.md`.
- Deviations from ticket/spec (+ ADR link): The ticket's `.go` check `go vet ok`, assertion and exact signature are in the goldens. The negative golden's diagnostic comes from the codegen, not from the Kotlin frontend (Q165). The ticket's pitfall "variadic methods" is supported when the parameter needs no conversion; "methods inherited from a Kotlin base class" are not (open classes: Q164). Only a `Throwable` is converted by the wrapper, as the ticket's note says (Q166). No ADR.
- Findings / open questions added to docs/open-questions.md: Q164, Q165, Q166.
- Verification: as S5-07 (the same runs cover it): `./gradlew check :stdlib:checkStdlib`, `rt` and `bind` Go checks green; `go_iface_*` goldens pass `gofmt`, `go vet`, run and compare.
