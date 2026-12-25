# P-501 · `StringBuilder` and `Char`: `insert`, `delete`, `reverse`, `sb[i]`, `digitToInt`, `'a' + "b"`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

**Not before the owner has decided** on the ADR questions of the research (`docs/research/2026-12-stdlib-audit/`, owner 2026-12-25): no implementation and no experiment that contradicts an ADR.

## Goal
The usual functions of `StringBuilder` and `Char` exist (closes Q1102).

## Scope
- in: the probes; `Char.plus(String)` (`s = c + s` is a common way to reverse a text); `appendLine` / `insert` for every type; `CharArray` to `String`
- in: the type stays `*strings.Builder`; `insert`, `reverse`, ... rebuild the text in a helper, as `setLength` does (a second Go type fails for parameters, fields and library headers: `adr-strings.md`). Only `sb[i] = c` and `deleteCharAt(i)` inside a character wait for the owner (A3)

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/strings.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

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
