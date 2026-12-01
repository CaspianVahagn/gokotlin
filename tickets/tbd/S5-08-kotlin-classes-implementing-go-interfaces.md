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
- [ ] Golden: class implementing `io.Writer` passed to `fmt.Fprintf`; output matches
- [ ] Golden: exception thrown in `write` appears as non-nil error returned to Go caller, no panic escapes
- [ ] Golden `.go` contains the assertion and exact method signature; `go vet` ok
- [ ] Negative golden (`.err`): class missing a required method yields a diagnostic
- [ ] `./gradlew goldenTest` passes
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: Go structural vs Kotlin nominal (Kotlin side declares the interface explicitly, Go side then verifies); pointer receivers: Kotlin classes are emitted as `*T`, so values passed as interface are pointers; multiple results; variadic methods; recover wrapper must re-panic on non-Kotlin runtime errors? (keep: only `*rt.Throwable` converted).
- Methods inherited from a Kotlin base class must also appear in the Go method set.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
