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
- [ ] golden `print_nullable_go_struct`: null prints `null`; non-null prints the same as the non-null static type
- [ ] no other golden output changes
- [ ] Definition of Done (CLAUDE.md) satisfied
