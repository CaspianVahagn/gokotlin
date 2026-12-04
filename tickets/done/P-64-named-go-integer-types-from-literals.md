# P-64 · Values of named Go integer types (`os.FileMode`, `time.Duration`) cannot be made from a number

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
`os.FileMode(0o755)`-like values and `Duration` arithmetic are expressible, so that `os.writeFile`, `os.mkdirAll`, `os.chmod` and `Client.timeout` can be called with a chosen value.

## Scope
- in: a way to convert an `Int` / `Long` to a named Go integer type that the stubs show as an external class (`FileMode`, `Duration`, `Signal` of `syscall`) and the reverse; `Duration * Int`, `time.Second * 30`
- out: bit operations on the named type beyond the conversion

## Deliverables
- `compiler/driver` (stubs of named non-struct types), `compiler/backend`, golden case `go_named_int`, `docs/dialect.md` (Calling Go)

## Acceptance criteria
- [ ] `writeFile(path, bytes, FileMode(0b110100100))`-style call (or the form that the ticket decides) writes `0644`; `parseDuration` is no longer needed for a timeout
- [ ] `launcher/`: `gradlew` of `gokt init` is written executable without the umask-dependent `ModePerm`
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: the stub of `io/fs.FileMode` has a zero-value constructor only and `ModePerm` (0777) as the one mask; `gokt init` writes `gradlew` with `ModePerm` (0755 below umask 022, where the JVM CLI writes exactly 0755), the extraction of the JDK takes the mode from the tar header (`fileInfo().mode()`), and a `Client` timeout needs `parseDuration("30s")`.

## Completion note
- Date: 2026-12-04
- Summary: Stub of a named integer type: `constructor(Int|Long)` (Go conversion), `toInt()`/`toLong()`, `+ - * /`; backend `GoCalls` (`recv = "convert"`/`"operator"`). Golden `go_named_int`. ADR-0009 amendment, dialect.md. Q380, P-74.
- Deviations: the criterion "`launcher/` uses the feature" is not done: the brief excluded `launcher/` (follow-up P-73, Q385). Form decided: constructor-like call `FileMode(0b110100100)`. `launcher/` not changed (P-73).
- Findings / open questions added to docs/open-questions.md: Q380 to Q385. New tickets: P-73 to P-76.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest interopTest`, `(cd bind && go vet ./... && go test ./...)`, `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` green; IDE probe on the new goldens shows no `e: file:` line.
