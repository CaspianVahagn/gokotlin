# P-62 · Kotlin `String` / `Char` functions that ordinary programs use are missing

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
The functions that a program written like the launcher needs exist on `String`, `Char` and `Collection`s, or the ones that are left out are documented.

## Scope
- in: `String.removePrefix`, `removeSuffix`, `substringBefore`, `substringAfter`, `substringBeforeLast`, `substringAfterLast`, `lastIndexOf`, `take`, `drop`, `ifEmpty`, `any`, `all`, `count`, `trim(vararg chars)`, `startsWith(Char)`, `Char.isLetterOrDigit`, `isLetter`, `isDigit`, `isWhitespace`, `Char.code` use, and the aliases `ArrayList`, `LinkedHashMap`, `HashMap` (insertion order for the linked one, D9)
- out: regex (`toRegex`), `format`, locale-aware functions (already listed as not provided)

## Deliverables
- `stdlib/src/kotlin/String.kt`, `stdlib/src/kotlin/text/`, `stdlib/src/kotlin/collections/`, golden cases, `docs/dialect.md` (String API)

## Acceptance criteria
- [ ] each function has a golden case and a line in the String API table of `docs/dialect.md`; the generated Go is the `strings` call where one exists (`@GoIntrinsic`)
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: every one of these gave `Unresolved reference` in `launcher/src/main/kotlin` (`removePrefix`, `ifEmpty`, `substringBefore`, `substringAfter`, `String.any`, `Char.isLetterOrDigit`, `ArrayList`). The launcher calls `go.strings` (`trimPrefix`, `cut`, `trim`, `fields`) and `go.unicode` instead, and wrote `anyChar`, `emptyToNull` helpers.
