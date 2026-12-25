# P-501 · `StringBuilder` and `Char`: `insert`, `delete`, `reverse`, `sb[i]`, `digitToInt`, `'a' + "b"`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0061 sections 1 and 6.

## Goal
The usual functions of `StringBuilder` and `Char` exist (closes Q1102).

## Scope
- in: the probes; `Char.plus(String)` (`s = c + s` is a common way to reverse a text); `appendLine` / `insert` for every type; `CharArray` to `String`
- in: the type stays `*strings.Builder`; `insert`, `reverse`, ... rebuild the text in a helper, as `setLength` does (a second Go type fails for parameters, fields and library headers: `adr-strings.md`). `deleteCharAt(i)` inside a character removes that character, `sb[i] = c` / `setCharAt` throws there (ADR-0061)

## Acceptance criteria
- [x] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [x] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [x] `docs/dialect.md` tables list what exists now; `not-supported.md` and the guide pages: text handed to the sentinel (not edited in this lane)
- [ ] Docs site pages: text handed to the sentinel (not edited in this lane)
- [x] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (30)
```kotlin
buildString { append("abc"); insert(1, "X") }
buildString { append("abc"); reverse() }
buildString { append("abc"); deleteCharAt(1) }
buildString { append("abcdef"); delete(1, 3) }
buildString { append("abc"); set(1, 'X') }
buildString { append("abc"); this[1] = 'X' }
buildString { append("abc"); setCharAt(1, 'Y') }
buildString { append("a", "b", 1) }
buildString { append("abc"); replace(0, 1, "XX") }
buildString { append("abcdef", 1, 3) }
buildString { appendLine(42); appendLine(1.5); appendLine('c') }
StringBuilder("abc").indexOf("c")
StringBuilder("abc")[1]
StringBuilder(16).append("x").toString()
StringBuilder("abc").substring(1)
StringBuilder("abc").contains("b")
StringBuilder("abc").lastIndex
StringBuilder("a").apply { appendRange("xyz", 1, 2) }.toString()
"a1b2".mapNotNull { it.digitToIntOrNull() }
'7'.digitToInt()
'x'.digitToInt()
'f'.digitToInt(16)
7.digitToChar()
Char(97)
'a'..'e'
'a'.equals('A', ignoreCase = true)
'a'.isISOControl()
'a'.titlecase()
'a' + "b"
run { val c = 'a'; val s = "b"; c + s }
```

## Completion note
- Date: 2026-12-25
- Summary: `StringBuilder` got `insert`, `delete`, `deleteCharAt`, `replace` / `setRange`, `reverse`, `set` / `setCharAt`, `get`, `indexOf`, `lastIndexOf`, `contains`, `substring`, `lastIndex`, `appendLine` / `insert` for every type, the range and `CharArray` appends, `append(vararg)` and `StringBuilder(capacity)` (`rt/strutil/builder.go`; the type stays `*strings.Builder`, the changes rewrite the text). `Char`: `digitToInt*`, `digitToChar`, `Char(code)` (`rt/strutil/digits.go`), `equals(ignoreCase)`, `isISOControl`, `titlecase`, `c + "s"`; `String.mapNotNull`. Also fixed on the way: a box given to a non-null `T` of a generic member after inlining (`out.add(r)` after `if (r != null)` with `R = Int`, also `contains` / `indexOf` / `containsKey`) was Go that does not compile (same family as P-530).
- Deviations from ticket/spec: `'a'..'e'` as a value stays unsupported: a range is never an object (P-123), for every element type; `for (c in 'a'..'e')` and `('a'..'e').map { }` work. 29 of the 30 probes give the JVM result. `digitToInt` reads the digits of every script as JVM Kotlin (the audit README proposed ASCII). `c.equals(d)` without `ignoreCase` is not supported (before too).
- Findings: none
- Verification: golden `stringbuilder_char` (JVM Kotlin differs only where `sb[i] = c` is inside a character), `go test ./strutil`; full gate at the end of the batch.
