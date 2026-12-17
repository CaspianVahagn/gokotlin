# P-360 · **Silently wrong.** `println` / templates of a nullable Go struct print Go's `<nil>` / `&{...}` (Q840)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-322 |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (Calling Go, printing / string templates) |

## Goal
`println(p)` and `"$p"` of a nullable Go struct pointer (`val p: PathError? = null`) print `null` for null, and for a non-null value the same text as the non-null static type gives today.

## Scope
- in: `argFor` / the print and template paths in IrToGo / `codegen/Templates.kt` for a nullable Go struct (pointer) type: nil → `"null"`; non-null → whatever the non-null `PathError` prints today (check first; if that is Go's `&{...}`, keep it and note it as a Q row).
- out: changing how non-null Go structs print.

## Acceptance criteria
- [x] golden `print_nullable_go_struct`: null prints `null`; non-null prints the same as the non-null static type
- [x] no other golden output changes
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-17)
- Cause: `argFor` (IrToGo.kt) passed a nullable Go struct pointer (`*fs.PathError`, not a box: `TypeMapper.boxedElem` has no struct) to `fmt.Println`; fmt prints a nil pointer as `<nil>`. The non-null value prints its `Error()` text (`open /nonexistent/x.txt: no such file or directory`), which stays.
- Fix: `TypeMapper.isNullableGoStruct` (nullable stub class with a zero constructor, `GoStub.isStruct`); `argFor` emits `rt.StrPtr(p)` for it. New `rt.StrPtr[T any](p *T) string` (rt/null.go): `"null"` for nil, else `fmt.Sprint(p)`, i.e. what the non-null static type prints. Table test `TestStrPtr` in rt/null_test.go.
- Templates: `"$p"` / `p.toString()` of a Go struct are already compile-time diagnostics (no `String()` mapping), so no silent output there; the golden states that and does not use them. `nullableToString` is only reached for boxes, which a struct pointer is not.
- Golden `tests/golden/print_nullable_go_struct/` (`.kt`, `.go`, `.out`). Before the fix the `.out` line 1 was `<nil>`; after it is `null`. Non-null lines unchanged.
- Review round (coordinator): nullable Go interfaces (`FS?`, `io.Reader?`) also printed `<nil>` (Q860). Fixed the same way: `TypeMapper.isNullableGoInterface` and `argFor` pass them to new `rt.StrAny(v any)` (nil → `null`, else `fmt.Sprint`); table test `TestStrAny`. Golden extended to cover them. Q860 resolved in docs/close_questions.md.
- Deviations: none.
- Verification:
  - `./gradlew goldenTest -Pcase=print_nullable_go_struct` -> PASS (after review round too)
  - `./gradlew :compiler:backend:test :compiler:driver:test` -> BUILD SUCCESSFUL
  - `(cd rt && go vet ./... && go test ./...)` -> ok
  - `./gradlew goldenTest` (full, no update) -> 603 passed, 0 failed; no other `.go` or `.out` changed
