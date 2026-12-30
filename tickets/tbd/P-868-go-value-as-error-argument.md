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
- [ ] interop golden with `Errno` and with a pointer type
- [ ] The two `isConnectionErrno` of the showcase use `errors.Is` after the release
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-844 (2026-12-31).
