# P-177 · `as? T` in an inline reified member of a generic class emits broken Go (GK-048)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | P-156, P-157 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-048"; P-156, P-157 completion notes |

## Goal
`val t = m as? T; if (t != null) f(s, t)` and `(m as? T)?.let { f(s, it) }` inside an inline reified member of a generic class compile to valid Go.

## Scope
- in: the Go copy of the member (P-156 `SpecializeGenericReceivers`) plus P-157 reified casts: the safe-cast temporary keeps the substituted type instead of the type parameter `T` (`_t1.Value undefined (type T has no field or method Value)`)
- in: also `as? T` on the `?.let` path and the `as T` form, all in a member of a generic class; check top-level inline reified functions stay as they are

## Acceptance criteria
- [ ] golden `inline_member_generic_reified_safe_cast` covering `as? T` + null check, `(m as? T)?.let {}`, `m as T`, `m is T` in a member of `class B<S>`; it builds and runs
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-048 (genki `GOKOTLIN-0.5.0-alpha.md` L9, section 7 draft). Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
