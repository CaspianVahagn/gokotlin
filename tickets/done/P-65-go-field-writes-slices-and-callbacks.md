# P-65 · Writing Go struct fields of slice and function type

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
`cmd.env = list` and `client.checkRedirect = { req, via -> ... }` compile.

## Scope
- in: assignment of a Kotlin list to a field of a Go struct that is a slice (`exec.Cmd.Env`, `Args`), and of a lambda to a field whose function type has a slice parameter or an `error` result (`http.Client.CheckRedirect`)
- out: slice variables at package level (already named in docs/dialect.md as not yet)

## Deliverables
- `compiler/backend` (GoCall conversions), golden cases, `docs/dialect.md` (Calling Go: Not yet)

## Acceptance criteria
- [ ] both forms compile and run in a golden case against `os/exec` and `net/http`
- [ ] `launcher/`: `runInherited` assigns `cmd.env`, `firstRedirect` uses `checkRedirect` (or stays on the transport if that is the better code)
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: `cmd.env = ...` is `error: unsupported: assignment to the Go os/exec.Cmd.Env of a MutableList (a Go slice variable is read as the list &Env, not replaced)`; the launcher uses `cmd.env.addAll(...)`, which works because the slice starts nil. `c.checkRedirect = { _, _ -> errUseLastResponse }` is `error: unsupported: call of the Go CheckRedirect: a parameter type that has no conversion to Kotlin yet`; the launcher calls `defaultTransport.roundTrip(request)` to read a redirect without following it. Related: P-47 (remaining conversions), Q160.

## Completion note
- Date: 2026-12-04
- Summary: `cmd.env = list` stores the slice; lambdas are wrapped for Go function types with `error`/`[]byte` (token `fn:`). Golden `go_field_writes` (os/exec, net/http with redirect). Q383, P-76.
- Deviations: the criterion "`launcher/` uses the feature" is not done: the brief excluded `launcher/` (follow-up P-73, Q385). Reading such a field stays reported. `launcher/` not changed (P-73).
- Findings / open questions added to docs/open-questions.md: Q380 to Q385. New tickets: P-73 to P-76.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest interopTest`, `(cd bind && go vet ./... && go test ./...)`, `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` green; IDE probe on the new goldens shows no `e: file:` line.
