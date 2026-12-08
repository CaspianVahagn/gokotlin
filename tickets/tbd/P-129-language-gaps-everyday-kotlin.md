# P-129 · Everyday Kotlin that does not compile yet: typealias, += on val MutableList, Comparator, generic map keys, isType

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q287, Q434, Q216, Q219, Q437, Q435), CLAUDE.md Definition of Done |

## Goal
Ordinary Kotlin found in docs and real programs compiles, or fails with a clear diagnostic that names the supported alternative.

## Scope
- in: top-level `typealias` (non-generic and generic, to Go type alias or plain substitution: decide, ADR if it changes the Go surface) (Q287); `val ms = mutableListOf(1); ms += 2` resolves to `plusAssign` (Q434); a stdlib `Comparator<T>` + `compareBy` / `thenBy`, `companion object : Comparator<X>` (Q216); a type parameter as map key / set element (`fun <T> countDistinct(s: Set<T>)`, Q219); `isType<Int>("x")` on unrelated types folds to `false` with a warning (Q437); `xs.withIndex().map { }` (rest of Q435)
- out: generic constraints beyond what Go generics express (separate if found)

## Acceptance criteria
- [ ] one golden per item (`typealias_basic`, `mutable_list_plus_assign`, `comparator_compare_by`, `generic_set_element`, `is_type_unrelated`, `with_index_map`), output equal to Kotlin JVM
- [ ] `docs/dialect.md` + docs site `guide/` list the new forms
- [ ] each listed Q row set to `resolved (P-129)`, `drop` with the documented reason, or split into a follow-up ticket
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
