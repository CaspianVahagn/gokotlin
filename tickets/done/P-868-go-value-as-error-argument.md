# P-868 · A Go value whose type implements `error` as an argument for `error`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (interop, errors) |

## Goal
`errors.Is(err, syscall.ECONNRESET)` can be written in Kotlin as in Go.

## Scope
- in: the program below is refused: "Argument type mismatch: actual type is 'Errno', but 'GoError?' was expected"
- in: every Go type with a method `Error() string`, by value or by pointer, where a stub takes `error`: argument, assignment, result; `errors.Is` and `errors.Join`

```kotlin
import go.errors.`is`
import go.syscall.ECONNRESET
fun gone(e: GoError): Boolean = `is`(e, ECONNRESET)
```

Way out today: `errors.As` into an `Errno`, then `==` (`isConnectionErrno` in the two brokers of the showcase).

## Acceptance criteria
- [x] interop golden with `Errno` and with a pointer type
- [x] The two `isConnectionErrno` of the showcase use `errors.Is` after the release (done 2027-01-01 with the bump to 0.22.5-alpha)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-844 (2026-12-31).

## Completion note

- Date: 2026-12-31
- **Summary.** A Go type with `Error() string` in the method set of the value that Kotlin holds has the supertype `GoErrorValue` in its stub, and a Go parameter of the type `error`, a vararg too, is `GoErrorValue?`. `` `is`(e, ECONNRESET) `` is `errors.Is(rt.ErrorOf(e), syscall.ECONNRESET)`. A `GoError` is a `GoErrorValue` too and is unwrapped as before; a `GoErrorValue` that may hold either is `rt.ErrorOfValue(x)`. A nil pointer goes in as the nil interface, a struct whose methods take the value goes in as the value (the rule of P-270).
- A method of a Go interface with an `error` parameter keeps `GoError?`, for the Kotlin classes that implement it; an extension beside it takes a `GoErrorValue?`.
- A type that is no struct and whose `Error` has a pointer receiver is no `GoErrorValue`: Kotlin holds the value, and in Go only the pointer is an error. The error message says so.
- **Deviation from the scope:** assignment to a Go field and the result of a lambda take a Go value only with the new `x.asGoError()`, because they stay `GoError` and Kotlin has no implicit conversion; a conversion made by the frontend was rejected in ADR-0066 (the IDE reads the stubs). The error message names `asGoError()`. ADR-0066 has an amendment.
- The showcase: `isConnectionErrno` of the two brokers changed on 2027-01-01, after the release; acceptance of both brokers green (103 and 143 cases).
- Goldens: `go_error_value_argument`, `go_error_value_argument_unsupported`, `go_error_value_implement_unsupported`. Changed goldens: none.
- Findings: none.
- Verification: `:compiler:backend:test` 60, `:compiler:driver:test` 361 (2 skipped), `:compiler:frontend-bridge:test` 104, 0 failed; `checkStdlib`, `checkStdlibExt`, `launcherCheck` ok; one `goldenTest` for P-868, P-860 and P-858 together: 1325 passed, 1 failed (`sorted_of_nothing`, extended during the run, passes on its own since), 0 skipped; `StubGeneratorTest` 109 with the new test; `rt`: `go vet`, `go test` ok (`TestErrorOfValue`); a probe with a local Go module (value and pointer receivers, embedded error, interface methods, varargs, `errors.As`) gives the expected output in normal and `--prod` builds.
