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

## Completion note
- Date: 2026-12-04
- Summary: `launcher/` no longer has the P-60 / P-64 / P-65 / P-66 / P-68 workarounds. `Archive.kt` drops the binder-only `import go.compress.gzip.Reader` (the qualified `go.compress.gzip.newReader` binds the package). `Init.kt` writes `gradlew` with `FileMode(493)` (0755) and sets the mode again with `chmod` after the write, so the umask cannot take bits off it; `Archive.kt` `writeEntry` applies the tar / zip header mode with `chmod` too. `Doctor.kt` uses `Second * 5` for the probe timeout (`probe` takes a `Duration`), `Http.kt` `Duration(0)` for the no-timeout client. `firstRedirect` uses `client.checkRedirect = { _, _ -> errUseLastResponse }` instead of `defaultTransport.roundTrip`. `Delegate.kt`: `cmd.env = (environ() + extraEnv).toMutableList()`, `notify(signals, interrupt!!, SIGTERM)` and the forwarding loop without the name filter; `sum(null)` for `hasher.sum`. New test `init writes gradlew with mode 0755 whatever the umask` in `InitCleanTest.kt` (stat perm == 0755).
- Deviations from ticket/spec: the Go package variables are bound with lower-case Kotlin names (`interrupt`, `errUseLastResponse`), not `Interrupt` / `ErrUseLastResponse`. The test runs under the process umask (`syscall.Umask` is not portable to windows, where the launcher is also built); the mode is still independent of the umask by construction (chmod). `parseDuration(seconds)` stays in `probe`'s body (it is no longer called with a literal). `e.message ?: ""` of Doctor.kt stays (not in the ticket). `==` on `FileMode` is unsupported, so the test compares `perm().toLong()` with 493L (Q401). The notify set is INT and TERM only (the ticket's list), so HUP and QUIT are no longer forwarded (Q402).
- Findings / open questions added to docs/open-questions.md: Q385 resolved; Q401, Q402.
- Verification: `./gradlew launcherSync` pass; `./gradlew launcherCheck` pass; `./gradlew check` pass (279 goldens, interop, launcher).
