# P-356 · `"$x"` of a nullable value does not box: `rt.Str` without `fmt.Sprint`

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-338 finding) |
| Depends on | P-338 (static part) |
| Route | drone |
| Spec | docs/research/2026-12-alloc-leak-smells.md |

## Goal
A string template or `toString()` of a nullable value type (`Int?`, `Long?`, `String?`, `Boolean?`, enum?) allocates nothing beyond the result string.

## Scope
- in: `rt.Str[T](p *T)` (`rt/null.go`) is `fmt.Sprint(*p)`, which converts `*p` to an interface: one allocation per use (two for a `String?`). `StrDouble`, `StrFloat` and `StrChar` exist already. Add the same for the types that have a direct conversion (`strconv.FormatInt` / `Itoa` per width and signedness, `StrBool`, `StrString` = `*p`), or a type switch inside `Str` on `any(p)` that does not make `*p` escape; the lowering picks the specialised helper by the Kotlin type (where `StrDouble` is picked today). Keep `fmt.Sprint` for the rest (enums with `String()`, value classes).
- in: a golden `.escape` pin (P-331 mechanism) that `"$n"` of an `Int?` / `String?` has no `*rt.p escapes to heap` / `~r0 escapes to heap`.
- out: non-nullable templates (already `strconv`).

## Deliverables
- `rt/null.go` (+ test in `rt/null_test.go`, table-driven), the lowering that selects `Str*` (find where `StrDouble` is chosen), golden `str_nullable_no_box` with `.escape`.

## Acceptance criteria
- [ ] output text of every existing golden unchanged (`./gradlew goldenTest`), `(cd rt && go vet ./... && go test ./...)`.
- [ ] `scripts/gen-escape-report.sh --goldens` shows no `rt.Str` row for the new golden; genki / goldens `rt.Str` rows (37 / 1172 sites at the time of P-338) shrink.
- [ ] Definition of Done (CLAUDE.md) satisfied; `docs/dialect.md` needs no change (no user-visible behaviour).

## Notes
Measure only on an idle machine: a `BenchmarkStrInt` in `rt` (`go test -bench Str -benchmem`) before / after, allocs/op 1 -> 0 expected for ints above 255 and strings.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
