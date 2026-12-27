# P-750 · **Silently wrong.** `println(e)` of a `GoError` prints the Go text, not `GoError: ...`

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`println(e)` and `print(e)` of a value whose static type is an exception class print what `"$e"` prints, as P-413 decided.

## Evidence
Found while doing P-749 (also before it).

`try { strconv.atoi("x") } catch (e: GoError) { println(e); println("$e"); val t: Throwable = e; println(t) }` prints `strconv.Atoi: parsing "x": invalid syntax`, `GoError: strconv.Atoi: ...`, `strconv.Atoi: ...`. The generated Go is `fmt.Println(e)`, and fmt prefers `Error()` (the Go text since P-413) over `String()`. `println(listOf(e))` and `println(s)` with `val s: Any = e` print `GoError: ...`. P-413's golden `go_error_any_format` prints only `Any`, `toString()` and a plain `Exception`.

## Scope
- in: `println` / `print` of a static type that can hold a GoError (`GoError`, `Exception`, `RuntimeException`, `Throwable`, their nullable forms, type parameters bounded by them)
- out: a Go function that takes the value (`go.fmt.println(e)` prints the Go text by design)

## Acceptance criteria
- [ ] Golden with the static types above, compared with `"$e"`
- [ ] Definition of Done (CLAUDE.md) satisfied
