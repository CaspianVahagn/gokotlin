# P-176 · List lookups use data-class equality like `==` (GK-043)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-043"; ADR-0019 (collections), `docs/dialect.md` equality section |

## Goal
`contains`, `in`, `indexOf`, `lastIndexOf`, `remove(element)` and `containsAll` on lists use the same equality as `==`, also for interface element types.

## Scope
- in: route element-equality list operations through the `rt` equality helper that `==`/`distinct`/sets use; `slices.Contains`/`Index` only for primitive, string and other comparable non-class element types
- in: interface element types (sealed interfaces): a helper that calls `Equals` when the dynamic type has it, `==` otherwise; no more `S does not satisfy ~[]E` Go errors
- in: check `MutableList`, `ArrayList`, `Array` and `Sequence`/`Iterable` variants of the same operations

## Acceptance criteria
- [ ] golden per operation with a data class element and a sealed-interface element type; `.out` matches Kotlin/JVM semantics
- [ ] no `go build` failure for `List<Interface>.contains`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-043. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
