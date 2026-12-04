# P-73 · Remove the launcher workarounds for the Go-interop gaps P-60, P-64, P-65, P-66, P-68

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-60, P-64, P-65, P-66, P-68) |
| Depends on | P-60, P-64, P-65, P-66, P-68 |
| Route | drone |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendment of 2026-12-04) |

## Goal
`launcher/` uses aliased imports, `FileMode(...)`, `Duration`, `cmd.env = ...`, `checkRedirect`, `notify(c, interrupt, SIGTERM)` and `h.sum(null)` instead of its workarounds.

## Scope
- in: `Archive.kt` (`import go.compress.gzip.Reader` kept only for the binder, the qualified calls), `Init.kt` / `Archive.kt` (`ModePerm`, the mode of a tar header), `Http.kt` (`parseDuration("30s")`, `defaultTransport.roundTrip`), `Delegate.kt` (`cmd.env.addAll`, notify for all signals filtered by name), the `listOf()` argument of `sum`; `./gradlew launcherSync` and regenerate `gokt/`
- out: any change to the compiler

## Acceptance criteria
- [ ] the workarounds above are gone, `launcherCheck` and `gokt test` green
- [ ] `gradlew` written by `gokt init` has mode 0755 whatever the umask
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Left open by P-60, P-64, P-65, P-66, P-68 because the change that fixed them did not touch `launcher/` (Q385).
