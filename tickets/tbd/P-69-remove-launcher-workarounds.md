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
