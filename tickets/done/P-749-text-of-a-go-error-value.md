# P-749 · `println(e.err)` prints `NumError@<hash>` instead of the text of the Go error

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The text of a Go `error` value held as `Any` is its `Error()`, as Go prints it.

## Evidence
Found by the docs check of 2026-12-27.

Confirmed by the sentinel (also with 0.20.0-alpha): `try { num() } catch (e: GoError) { println(e.message); println(e.err); println("${e.err}") }` prints `strconv.Atoi: parsing "x": invalid syntax` and twice `NumError@a67231af`. A Go value with a `String()` method prints that already (P-433).

## Scope
- in: `rt.ToString` of a value that is a Go `error` and no Kotlin exception: println, templates, lists, `toString()`; a nil pointer inside the interface must not panic
- out: an exception of the program or stdlib (its own text)

## Acceptance criteria
- [x] Golden and `rt` table test; the path of the common types (numbers, strings, classes with `String()`) is not slower (`rt` benchmark or /var/tmp/sentinel/icount)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `rt.ToString` returns `Error()` for a Go error without `String()` whose Go type is a pointer, slice or map (other kinds already did); the check sits after the number, string and `Stringer` cases. Instruction counts per 300k calls (icount): int +0.2 %, string +0.3 %, Stringer +0.9 % (unchanged code, noise), list +0.6 %, class without `String()` +1.6 %, box of `Int?` +2.4 %.
- Deviations from ticket/spec: none; `println(e)` of a static GoError prints the Go text (older than this ticket): P-750
- Findings / open questions added: P-750
- Verification: rt TestToStringOfGoError; golden go_error_value_text; goldens go_error_any_format, go_error_into_any, go_stringer_template: pass
