# P-114 · Small stdlib gaps: `Array<T>.contains`, `StringBuilder(String)`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q453) |
| Depends on | S2 |
| Route | drone |
| Spec | docs/dialect.md (stdlib) |

## Added 2026-12-07 (P-102c, Q468)
Also in scope: the stdlib gaps of Q468: `split` with several delimiters, `trimEnd(char)`, `toIntOrNull(radix)`, `maxOfOrNull`, `sortedWith`, `StringBuilder(String)`, `indexOf(x, from)`, `HashSet` (shared with P-116). A golden per function; the launcher's `// Q468` workarounds are removed in P-118, not here.

## Goal
The two one-liners the launcher spike tripped over compile.

## Scope
- in: `Array<out T>.contains(x)` / `in` on arrays, `StringBuilder(String)` / `StringBuilder(CharSequence)` constructor; goldens
- out: top-level `typealias` (Q287, own decision)

## Acceptance criteria
- [x] goldens `array_contains`, `stringbuilder_ctor` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q453; `args.toList().contains(...)` and `StringBuilder().append(s)` are the workarounds.

## Completion note
- Date: 2026-12-07
- Summary: stdlib additions: `Array.contains` / `in`, `StringBuilder(String)` (`strutil.NewBuilder`), `String.split(vararg String / Char)` (`strutil.SplitAny`, `SplitAnyRunes`), `trimEnd` / `trimStart(vararg Char)`, `String.toIntOrNull(radix)`, `Int` / `Long.toString(radix)` (radix 2..36 else `IllegalArgumentException`), `List.maxOfOrNull` (Int, Long, Double), `String.indexOf(x, startIndex)` (`strutil.IndexFrom`), and comparators: `Comparator<T>` (typealias of `(T, T) -> Int` plus the SAM-like function `Comparator { a, b -> }`), `compareBy`, `compareByDescending`, `List.sortedWith` (stable insertion sort like `sortedBy`). `trim(vararg chars)` existed. Go unit tests in `rt/strutil`.
- Deviations from ticket/spec (+ ADR link): grouped goldens `stdlib_string_gaps` and `stdlib_collection_gaps` instead of `array_contains` / `stringbuilder_ctor`. `Comparator` is a function type, not an interface (a stdlib interface has no Go type; a typealias expands in the frontend), so `thenBy`, `reversed()`, `naturalOrder()` are not there. An empty delimiter in `split(vararg)` is ignored (Kotlin splits between characters); `split` has no `limit`. `Int` stays 64 bit (D3), so `toIntOrNull(radix)` accepts what fits a Go `int`. `HashSet` is P-116. `Int.toString(radix)` was added from Q468 although the brief did not list it. `os.stdout` as `File?` needs only the interop note (every Go pointer variable is nullable).
- Findings / open questions added to docs/open-questions.md: none; Q453 and Q468 resolved (HashSet of Q468 stays with P-116).
- Verification: `check` + `e2eTest` BUILD SUCCESSFUL (326 golden, 9 export, 16 e2e passed); `(cd rt && go vet ./... && go test ./...)` ok.
