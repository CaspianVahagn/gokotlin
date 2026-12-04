# P-66 · A named Go type with value-receiver methods is not a subtype of the Go interface it satisfies (`syscall.Signal` is not an `os.Signal`)

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
The stub of a named non-struct type (`syscall.Signal`, `int`-based) is a subtype of the Go interfaces its method set satisfies, so `signal.Notify(c, os.Interrupt, syscall.SIGTERM)` compiles.

## Scope
- in: the subtype relation in the stubs for named non-struct types with value receivers (ADR-0009 rule: a type is a subtype of the Go interfaces it satisfies)
- out: interfaces that Kotlin classes implement (S5-08, P-46)

## Deliverables
- `bind/` (the interface satisfaction data), `compiler/driver`, golden case `go_signal`, `docs/dialect.md`

## Acceptance criteria
- [ ] `notify(ch, interrupt, SIGTERM)` compiles; the Go is `signal.Notify(ch, os.Interrupt, syscall.SIGTERM)`
- [ ] `launcher/`: `runInherited` registers the two signals instead of all of them and filtering by name
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: `notify(signals, interrupt, SIGTERM)` gave `Argument type mismatch: actual type is 'go.syscall.Signal', but 'go.os.Signal?' was expected`. The launcher notifies for every signal and forwards the ones named `interrupt`, `terminated`, `hangup`, `quit` (`Delegate.kt`).
