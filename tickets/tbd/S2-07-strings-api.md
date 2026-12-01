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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
