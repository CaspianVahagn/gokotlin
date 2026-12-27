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
- [x] Golden with the static types above, compared with `"$e"`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `argFor` (IrToGo.kt) gives `fmt` the value `rt.ToString(e)` where the static type may hold a GoError (`GO_ERROR_STATIC_TYPES`: `GoError`, `Exception`, `Throwable`; nullable ones did already, type parameters go through `textOf`). `RuntimeException` and its subclasses hold no GoError and keep `fmt.Println(e)`, as do classes of the program and constructor calls (`println(Exception("x"))`). Templates, concatenation, `StringBuilder`, `joinToString`, lists, data classes, `error` / `check` / `require`, assertion messages and uncaught reports printed Kotlin's text already (probed).
- Deviations from ticket/spec: the ticket names `RuntimeException`; a GoError is none, so its Go is unchanged.
- Findings / open questions added: none.
- Verification: golden go_error_println; goldens go_error_any_format, go_error_into_any, go_error_value_text.
