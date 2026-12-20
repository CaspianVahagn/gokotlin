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
- [x] golden `go_iface_test_caught_error`: `catch (e: Exception)` / `catch (e: Throwable)` / an `Any` holding a caught GoError against `net.Error` (a real dial timeout or a local error type implementing the interface via a Go fixture): `is` true, smart-cast call works, `as` works, `as?` gives the Go value, `when` branch taken
- [x] a Kotlin exception class that implements a Go interface still tests true as itself (no regression of the case that kept the old rule)
- [x] negative: a Go error that does not implement `I` is false / ClassCastException with today's text
- [x] Q841 closed in docs/close_questions.md; dialect *Casts to a Go class* rewritten
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: text proposed to the sentinel, published at the batch end)

## Completion note
- Date: 2026-12-20
- Summary: a test or cast to a Go interface of a binding stub (non-generic) whose operand's static type is `Exception`, `Throwable`, `Any` or `Any?` (nullable target too) is rt's
  `IsGo` / `IsGoV` / `AsGo` / `AsGoOrNil` / `IsGoOrNil` / `AsGoOrNilCast` (rt/iface.go): `x.(I)` first, then, for a GoError, `x.Err().(I)`. The predicate is
  `InterfaceSites.unwrapsGoError` (IR only); IrToGo `goErrorUnwrap` emits `is`, `!is`, `as`, `as?`, `as I?` and the smart cast (`rt.AsGo`, `rt.AsGoOrNilCast` for `I?` of a
  nullable value), and the narrowing `if` binds `rt.IsGoV` (`narrowingAssertion`, shared with the struct / plain assertion forms of `guarded` / `guardedElse`), so the
  smart-cast value is the Go error: `if _t1, _t2 := rt.IsGoV[net.Error](e); _t2 { _t1.Timeout() }`. Such tests are no P-377 site candidates (no hoisting), and WhenLowering
  makes a `when` with such a branch an `if` chain (a Go type switch cannot look into the GoError in branch order). `rt.IsGo` and `rt.AsGoOrNil` are inlined (IsGo cost 80);
  `rt.IsGoV` (cost 82) and `rt.AsGo` are one call, the GoError look-up a second call only where the value is no `I`.
- Unchanged: struct / named-type targets (a Kotlin exception is reported, an `Any` holding a GoError is no Go class), Kotlin interface targets, a `GoError` operand (the
  `e.err` hint), operands of other types (`RuntimeException`, an `FS`, a type parameter: Q1055), `errors.As` chains (`%w` is not looked through).
- Goldens: new `go_iface_test_caught_error` (`.out`, `.escape` pins the inlining of `rt.IsGo` / `rt.AsGoOrNil`): `catch (e: Exception)` / `Throwable` / an `Any` holding a caught
  `context.DeadlineExceeded` and a failed `net.Dial` (`*net.OpError`), `is` / `!is` / `as` / `as?` (`%T` shows the Go value) / `as I?` / `is I?`, the smart cast of `!is I?`, a
  conjunction, a stable property, a lambda of an inlined stdlib function, a `when` with a Kotlin exception, the Go interface and `GoError` branches; a Kotlin exception class
  implementing `net.Error` tests as itself; `errors.New` and a `%w`-wrapped error are false / `ClassCastException: *rt.GoErrorBase cannot be cast to go.net.Error`.
  Updated by design (an `Any` operand): `go_iface_to_go_class_cast` (`kind`: `rt.IsGoV[fs.ReadFileFS]`, `rt.IsGoV[io.Reader]`), `iface_nominal_type_tests`
  (`go_ is Stringer`: `rt.IsGo[fmt.Stringer]`, temporaries renumbered).
- Deviations: docs site not edited in this tree (the sentinel publishes; proposed text in the report). `rt.IsGoV` / `rt.AsGo` are not inlined by Go (cost 82 / 137 for the
  inliner budget 80; the ticket's "inlined by Go" holds for `rt.IsGo` and `rt.AsGoOrNil`).
- Findings: Q1055 (a type parameter operand is not looked into). Q841 closed (docs/close_questions.md).
- Verification: `goldenTest -Pcase=` and `goldenProdTest -Pcase=` for `go_iface_test_caught_error`, `go_iface_to_go_class_cast`, `iface_nominal_type_tests` -> pass;
  `goldenTest -Pcase=` unchanged: `go_iface_to_go_class_cast_unsupported`, `cast_interface_site_unrelated`, `cast_narrowing_conflicting_interfaces`, `cast_inline`,
  `cast_interface_site`, `cast_interface_site_order`, `smart_cast_type_assertion`, `smart_casts_p13`, `go_iface_error`, `go_error_into_any`, `go_error_sentinel_equality`,
  `try_catch`, `exceptions_basic`, `header_consumer_classes`, `when_is_var_subject_assign`, `escape_pins_rt_helpers` -> pass; `:compiler:backend:test` -> pass;
  `(cd rt && go vet ./... && go test ./...)` -> pass (table test `TestIsGo`).
