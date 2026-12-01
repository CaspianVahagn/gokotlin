# S2-07 · Strings API

| Field | Value |
|---|---|
| Stage / WP | S2.5 (plan) |
| Depends on | S2-06, S2-03 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2; plan §2 D7 |

## Goal
Provide the common `String` API mapped to Go `strings`/`strconv`, honouring D7 (UTF-8, `length` = bytes).

## Scope
- in: `uppercase`, `lowercase`, `trim`, `trimStart`/`trimEnd`, `split`, `startsWith`, `endsWith`, `contains`, `replace`, `substring`, `indexOf`, `repeat`, `reversed` (rune-aware), `isEmpty`/`isBlank`, `padStart`/`padEnd`, `lines`, `first`/`last`, `toInt`/`toIntOrNull`/`toLong`/`toDouble`/`toDoubleOrNull`, `buildString`/`StringBuilder` (`append`, `appendLine`, `toString`), `runes`, `runeCount`, `bytes`, `length`, `s[i]` (byte, documented)
- in: `StringBuilder` → `strings.Builder`; `buildString { }` inlined
- out: `toIntOrNull` returning `Int?` for primitives needs S3-09; mark pending or return `*int` per D12 once available; `NumberFormatException` on `toInt` → S4-01/S4-02; regex out of POC; string templates → S1-05; `String.format` out of POC

## Deliverables
- `stdlib/src/kotlin/text/Strings.kt` (new) – `@GoIntrinsic` mappings
- `stdlib/src/kotlin/text/StringBuilder.kt` (new)
- `rt/strutil/strutil.go` (new, only if a mapping cannot be a one-liner, e.g. `padStart`)
- `tests/golden/strings.kt` + `.out` + `.go` (new)
- `tests/golden/strings_utf8.kt` + `.out` (new) – length vs `runeCount`
- `tests/golden/string_builder.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [ ] `s.uppercase()` → `strings.ToUpper(s)`; `s.split(",")` → `strings.Split(s, ",")`
- [ ] `s.startsWith("a")` → `strings.HasPrefix(s, "a")`; no wrapper call in `.go`
- [ ] `"héllo".length` prints `6`; `runeCount` prints `5` (D7)
- [ ] `buildString { append("a"); append(1) }` → `strings.Builder` usage inline, no lambda
- [ ] `"42".toInt()` → `strconv.Atoi` with error converted to exception (pending S4: case asserted once available)
- [ ] `substring(a, b)` out-of-range follows documented behaviour (panic with Kotlin exception after S4)
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- evaluate first: nothing reusable in backend.common; stdlib mapping only
- pitfall: Go `strings.Split("", ",")` returns `[""]` as Kotlin; `lines` differs on trailing newline
- pitfall: Go unused imports; intrinsic import dedup from S2-06
- pitfall: `Char` is `rune`; `s[i]` is a byte, not a Char (D7); `first()` returns Char via rune decode
- pitfall: `substring` indices are byte offsets; document
- pitfall: Go has no generic methods; `StringBuilder` is a concrete struct type
- dialect.md: String semantic differences (byte length, indexing), supported API list

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: the String API as `@GoIntrinsic`s in `stdlib/src/kotlin/text/Strings.kt` (`trim`, `trimStart`, `trimEnd`, `split`, `lines`, `startsWith`, `endsWith`, `contains`, `replace`, `substring`, `indexOf`, `repeat`, `isBlank`, `runes`, `runeCount`, `bytes`, `toInt`, `toLong`, `toDouble`, `padStart`, `padEnd`), members `length`, `isEmpty()`, `get` in `kotlin/String.kt` (`length` and `get` are byte based, D7), inline `reversed`, `first`, `last` (rune-aware), `StringBuilder` (`stdlib/src/kotlin/text/StringBuilder.kt`: `append`, `appendLine`, `toString`) and `buildString` (inline). The checked conversions and `padStart` / `padEnd` / `bytes` are `rt/strutil` (`rt/strutil/strutil.go` + `strutil_test.go`). Backend: `TypeMapper` maps `kotlin.text.StringBuilder` to `*strings.Builder`; `GoNames.IMPORT_QUALIFIERS` gets `strutil`. Docs: `docs/dialect.md#string-api-s2-07`, `stdlib/README.md`.
- Deviations from ticket/spec (+ ADR link):
  - `toInt` / `toLong` / `toDouble` call `rt/strutil` (`Atoi`, `ParseInt64`, `ParseFloat`), not `strconv` directly: a parse error must panic, and one Go expression cannot check the error.
  - `toIntOrNull` and `toDoubleOrNull` are S3-09 (Scope line added).
  - `StringBuilder` is a `*strings.Builder` through `TypeMapper` (one entry, a `GoType.Pointer` of a `strings` qualifier); its constructor template is `new(strings.Builder)` (the `&strings.Builder{}` literal does not parse as a template). Import registration for a builder that appears only in a signature is Q79.
  - `s[i]` returns a `Byte` (D7), `substring` / `indexOf` use byte offsets: documented in dialect.md with Q80.
  - `lines()` is `strings.Split(s, "\n")` (Q81): a `\r\n` line keeps `\r`.
  - `StringBuilder.append` results are statements (no chaining; Q82).
  - `substring` out of range and `repeat` with a negative count are Go panics (S4 for the Kotlin exceptions); `first()` / `last()` of an empty string use `panicEmptyCollection` (S4-02).
  - `unicode.IsSpace` for `trim*`, not `isWhitespace` (Q81).
- Findings / open questions added to docs/open-questions.md: Q79 (import of `strings` for a `StringBuilder` type), Q80 (`s[i]` is a Byte), Q81 (`lines`, `trim`, `padStart` details), Q82 (`StringBuilder` chaining is a statement).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=strings`, `-Pcase=strings_utf8`, `-Pcase=string_builder` → PASS (gofmt and vet clean, stdout matches). The `.go` files read: no Kotlin wrapper or inline function call remains, only the `strings` / `unicode` / `utf8` / `strutil` / `strconv` calls of the templates. `(cd rt && go vet ./... && go test ./...)` → pass (new `rt/strutil`).
