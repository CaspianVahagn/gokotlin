# P-409 · A Go-interface test on a caught Throwable / Exception also tests the wrapped Go error (Q841)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (*Casts to a Go class*, *Exceptions*); ADR-0006; rt/throwable.go (GoError) |

## Goal
`catch (e: Exception) { if (e is NetError) e.timeout() }` is true for a caught Go error that implements `net.Error`, as the program means (today false: the test runs on the rt wrapper; silently wrong).

## Scope
- in: `is`, `!is`, `as`, `as?` and `when (e) { is I -> }` whose target is a Go interface (binding stub) and whose operand's static type is `Throwable`, `Exception` or a supertype that a `GoError` can be (`Any`, `Any?`); the smart cast after such a test gives the Go value (so `e.timeout()` calls the Go method).
- out: `errors.As` chains through `%w`-wrapped errors (stays `errors.as`, explicit); Kotlin-interface targets (unchanged); an operand typed `GoError` (keeps the existing `e.err` hint).

## Solution (decided with the owner 2026-12-19)
An rt helper per form, generic over the target `I` and inlined by Go: `rt.IsGo[I](x)`: `x.(I)` first (a Kotlin exception class may implement a Go interface), then, if `x` is a `GoError`, `x.Err().(I)`. `rt.AsGo[I](x)` returns the asserted value (the Go error itself where it came from the wrapper) or throws the same ClassCastException text as today; `AsOrNilGo` for `as?`. The smart-cast value is that result (bind it like P-370 / P-378 bind the asserted value), never the wrapper. Site-local type assertions as in P-377 where possible: `if v, ok := rt.IsGoV[net.Error](e); ok { v.Timeout() }`.

## Acceptance criteria
- [ ] golden `go_iface_test_caught_error`: `catch (e: Exception)` / `catch (e: Throwable)` / an `Any` holding a caught GoError against `net.Error` (a real dial timeout or a local error type implementing the interface via a Go fixture): `is` true, smart-cast call works, `as` works, `as?` gives the Go value, `when` branch taken
- [ ] a Kotlin exception class that implements a Go interface still tests true as itself (no regression of the case that kept the old rule)
- [ ] negative: a Go error that does not implement `I` is false / ClassCastException with today's text
- [ ] Q841 closed in docs/close_questions.md; dialect *Casts to a Go class* rewritten
- [ ] Definition of Done (CLAUDE.md) satisfied
