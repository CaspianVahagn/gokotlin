# P-105 · `is` / `when` on a Go struct that an interface value holds by value (`tea.KeyPressMsg`), and a named empty interface as `Any`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q446, Q447); no longer blocks P-102a (huh path), dependency of P-109 |
| Depends on | S3-08 (casts, `is`), S5-07, S5-08 |
| Route | scout |
| Spec | ADR-0009, `docs/dialect.md` (type switches, calling Go) |

## Goal
`when (msg) { is KeyPressMsg -> ...; is TickMsg -> ... }` on a `tea.Msg` matches the values Bubble Tea sends, not a pointer type that never occurs, and a named empty interface (`type Msg = uv.Event`, `type Event any`) is usable like `Any`.

## Scope
- in: for a stub class that is a Go struct held by value in interfaces (value-receiver methods, `recv = "value"`; bind data tells `T` vs `*T` method sets), the type switch emits `case pkg.T:` and the smart-cast variable is the value (`rt.Ptr` only where a pointer is needed); `is` on such an `Any` / interface value outside `when` (`if (m is KeyPressMsg)`); a named empty interface is bound as `Any` (a Go class is assignable to it, a cast is not needed); a golden with a Go module whose interface holds struct values (`switch m := v.(type) { case Key: ... }`)
- out: a general redesign of pointer vs value for stub classes (ADR-0009)

## Acceptance criteria
- [ ] golden + run: a Go function sends a value struct through an `any` / named empty interface, Kotlin `when` matches it; today it silently matches nothing (Q446)
- [ ] the P-102 spike's `update` (`val any: Any = p0` workaround) is not needed; the model class compiles with `when (msg) { is KeyPressMsg -> }` directly
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q446 is the silent-failure part: until fixed, the DSL's `TuiModel` base (P-109) dispatches through `Any` and the generated Go needs the value case, which P-109 cannot produce without this ticket.

## Re-evaluation on the huh path (P-102 rework, ADR-0040)
The huh path has no message type switch. **Kept as an important standalone ticket**: the silent wrong match (`case *T` where Go holds `T`) is a correctness bug for any Go code that type-switches on interface values, independent of Bubble Tea. Dependency of P-109.

## Completion note
- Date: 2026-12-07
- Summary: (1) Q446: a test of a stub struct class matches the value and the pointer. `when`: `case pkg.T, *pkg.T:` with the smart-cast `_tN := rt.StructPtr[pkg.T](v)`; `if (x is T)`: `rt.StructOf[T]`; `is` / `!is` / `as` / `as?` outside a narrowing: `rt.IsStruct` / `AsStruct` / `AsStructOrNil` (new in `rt/iface.go`, tested in `rt/cast_test.go`). A smart cast of an `Any` that goes on where an `Any` is expected is the original interface value (`spin.update(p0)` gets what Go sent; before this the callee got a `*TickMsg` and ignored it). The decision (both forms, not bind-data driven) is the ADR-0009 amendment. (2) Q447: a named empty interface is `typealias E = @GoNamedType(...) Any?` (stubgen `emptyInterface`, `BindType.isEmptyInterface`, no `?` on references); the backend maps such an annotated `Any` back to the Go type (`uv.Event`) so that `() -> Msg` is `func() uv.Event` (Go does not convert `func() any` to `tea.Cmd`). Tests: e2e `go_value_structs` (module `events`: value structs, a pointer struct, strings and ints through a named empty interface and an alias; `when`, `is`, `!is`, `as`, `as?`, Go classes passed where `Msg` is expected), `rt` unit test, `StubGeneratorTest`. Real-world: the P-102 spike regenerated with no patch (only `StepMsg : Msg` and the `val any` workaround removed from its source): `go vet` clean, on the pty the spinner animates, the bar fills 0 to 80+ percent and the cursor moves, as the hand-patched binary did; `patch-and-build.sh` has nothing left to patch.
- Deviations from ticket/spec (+ ADR link): no golden (a golden cannot import a local module and std has no interface value that Go fills with a struct value); the e2e project is the test. A class cannot name a named empty interface as a supertype any more (`class StepMsg : Msg` becomes `class StepMsg`). ADR-0009 amendment.
- Findings / open questions added to docs/open-questions.md: Q446 and Q447 resolved. Not covered: `Cmd` and similar func types written through `List<Msg>` / `Pair` type arguments stay `any` when the annotation is lost; a Kotlin class given to Go is a pointer (a Go `case Key:` does not match it).
- Verification: `./gradlew :cli:installDist`; `e2eTest -Pcase=go_value_structs`; `./gradlew check` (320 golden/debug cases, `launcherCheck`: `gokt/` unchanged); `./gradlew e2eTest` (14 passed); `(cd rt && go vet ./... && go test ./...)`; `(cd bind && go vet ./... && go test ./...)`; docs republished.
