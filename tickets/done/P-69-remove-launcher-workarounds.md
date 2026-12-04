# P-69 · Remove the launcher workarounds for the dialect gaps P-61, P-62, P-63, P-67

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-51) |
| Depends on | P-61, P-62, P-63, P-67 |
| Route | drone |
| Spec | docs/adr/0033-native-gokt-launcher.md |

## Goal
`launcher/` uses `fun main(args)`, `removePrefix` / `substringBefore` / `ifEmpty` / `any` / `isLetterOrDigit`, `ArrayList`, `list + list` and `!!` after a smart cast instead of its workarounds.

## Scope
- in: `go.os.args.drop(1)`, the `go.strings` / `go.unicode` calls that the new functions replace, the `anyChar` / `emptyToNull` helpers, `concat()` in `CommandTable.kt`, `e.message ?: ""` in the tests; `./gradlew launcherSync` and regenerate `gokt/`
- out: any change to the compiler or stdlib

## Acceptance criteria
- [ ] the workarounds above are gone, `launcherCheck` and `gokt test` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Left open by P-61, P-62, P-63, P-67 because the change that fixed them did not touch `launcher/` (Q373).

## Completion note
- Date: 2026-12-04
- Summary: `launcher/` no longer has the P-61 / P-62 / P-63 / P-67 workarounds. `fun main(args: Array<String>)` (no `go.os.args`), `Settings` reads the four GOKT_* variables with `takeIf { it.isNotEmpty() }` (`emptyToNull` deleted), `anyChar` deleted (`String.any`), `Char.isLetterOrDigit()` / `isWhitespace()` replace `go.unicode`, `concat` deleted (`+`), `removePrefix` / `removeSuffix` / `substringBefore` / `substringAfter` / `trim('-', '.')` / `endsWith` / `replace(".", "/")` replace the `go.strings` calls where the result is identical. Tests use `e.message!!` (ArchiveTest, ToolchainTest). `gokt/` regenerated.
- Deviations from ticket/spec: `ifEmpty { null }` does not compile (stdlib `ifEmpty` returns String), so `takeIf` is used (Q400). `fields` (Toolchain.kt) and the `cut` calls that need the found flag were not replaced: `fields` has no identical Kotlin form; `cut` was replaced by `substringBefore` / `substringAfter` only where the not-found result is the same (Go `Cut` returns the whole string as "before"); `goMinor` keeps the flag as a `contains` check. `trimSpace` became `trim()` (Kotlin whitespace set, Q81). The ticket's "ArrayList" workaround does not exist in `launcher/` (no `ArrayList` or workaround comment found).
- Findings / open questions added to docs/open-questions.md: Q373 resolved; Q400 (`ifEmpty` typing in the stdlib).
- Verification: `./gradlew launcherSync` pass; `./gradlew launcherCheck` pass (gokt/ up to date, go vet/build/test of gokt/, init, build/run/bind/debug equal to the JVM CLI, signals forwarded, mirror downloads); `./gradlew check` pass (279 goldens, interop, launcher).
