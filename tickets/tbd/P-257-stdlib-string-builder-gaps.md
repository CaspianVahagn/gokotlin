# P-257 · Stdlib gaps hit by the launcher: `String.startsWith(prefix, startIndex)`, `StringBuilder.isNotEmpty()` / `clear()` / `setLength(0)`

| Field | Value |
|---|---|
| Stage / WP | stdlib (dogfooding findings of the native `gokt`) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (String, StringBuilder); `stdlib/`; Q615, Q620 |

## Goal
The Kotlin stdlib calls that the launcher (P-251, P-252a) could not use compile to Go: `String.startsWith(prefix: String, startIndex: Int)`, `StringBuilder.isNotEmpty()` / `isEmpty()`, `StringBuilder.clear()` and `StringBuilder.setLength(0)` (Q615).

## Scope
- in: the four functions with Kotlin's semantics on the dialect's byte-indexed strings (`startIndex` is a byte index, ADR-0020); goldens; `docs/dialect.md`; the launcher's stand-ins replaced by them (`startsAt` in `launcher/src/main/kotlin/Json.kt`, the index loop of `whiteFields` in `Resolve.kt`, the new `StringBuilder` per flow list of `GoktYaml.kt`), `launcherSync`.
- out: `setLength(n)` with `n > 0` (not needed so far).

## Acceptance criteria
- [ ] golden case with each function (empty builder, after appends, `startsWith` at 0, in the middle, past the end, after a multi-byte character)
- [ ] the launcher uses them; `launcherCheck` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while writing the launcher's JSON reader and go.mod parser (P-252a): the frontend reported `Unresolved reference` for `startsWith(word, i)`, `isNotEmpty` and `clear` on `StringBuilder`. The launcher was written with a substring compare and index loops instead.
