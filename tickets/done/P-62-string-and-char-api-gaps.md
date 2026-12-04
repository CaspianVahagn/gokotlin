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
- [x] each function has a golden case and a line in the String API table of `docs/dialect.md`; the generated Go is the `strings` call where one exists (`@GoIntrinsic`)
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51: every one of these gave `Unresolved reference` in `launcher/src/main/kotlin` (`removePrefix`, `ifEmpty`, `substringBefore`, `substringAfter`, `String.any`, `Char.isLetterOrDigit`, `ArrayList`). The launcher calls `go.strings` (`trimPrefix`, `cut`, `trim`, `fields`) and `go.unicode` instead, and wrote `anyChar`, `emptyToNull` helpers.

## Completion note
- Date: 2026-12-04
- Summary: `removePrefix`, `removeSuffix`, `substringBefore/After/BeforeLast/AfterLast` (String and Char delimiter, `missingDelimiterValue`), `lastIndexOf` (String, Char), `take`, `drop`, `ifEmpty`, `ifBlank`, `any`, `all`, `count(predicate)`, `trim(vararg chars)`, `startsWith(Char)`, `endsWith(Char)`, `Char.isLetter/isDigit/isLetterOrDigit/isUpperCase/isLowerCase/isWhitespace` in `stdlib/src/kotlin/text/Strings.kt` (`@GoIntrinsic` where a `strings` / `unicode` call exists, otherwise inline Kotlin), and the aliases `ArrayList`, `HashMap`, `LinkedHashMap` (typealiases of `MutableList` / `MutableMap` plus constructor functions) in `CollectionFactories.kt`. `Char.code` already existed. Goldens `string_api_more`, `collection_aliases`. String API table and collections text of `docs/dialect.md` updated.
- Deviations: `LinkedHashMap` has no insertion order (owner decision Q197 / D14: maps are Go maps), documented (Q370). `take` / `drop` count bytes like `substring` (D7), `count()` without predicate, `LinkedHashSet`, `HashSet` are not provided (Q371). "`launcher/` uses the feature" not done (brief: do not touch `launcher/`; P-69, Q373).
- Findings / open questions added to docs/open-questions.md: Q370 to Q373. New ticket: P-69.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest interopTest` green; `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` green; IDE probe on the new goldens shows no `e: file:` line.
