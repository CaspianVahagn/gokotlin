# P-390 · Cross-package default that calls a private `inline fun` fails (Q907)

| Field | Value |
|---|---|
| Stage / WP | pre-beta bug fix (found in P-198b) |
| Depends on | — |
| Route | major (P-230 default helpers, inlining) |
| Spec | Q907 in `docs/open-questions.md`; P-230 (`tickets/done/P-230-*.md`, goldens `default_arg_private_cross_package*`), `compiler/backend/.../lower/DefaultArgHelpers.kt` |

## Goal
`fun tagged(s: String, tag: String = wrap(s))` with `private inline fun wrap(s: String) = "<" + s + close()`, called as `tagged("a")` from another package, compiles and prints what Kotlin prints.

## Scope
- in: the P-230 helper of a default whose expression calls a private (or other non-public) `inline` function of the library file; today the helper inlines it wrongly and the compile fails with `unsupported: return from an enclosing function inside a lambda`. Also a chain (`inline` calling another private `inline`), a lambda argument to the inline function, and a default in a member.
- out: library mode / headers (P-198d; the header already keeps such private inline functions).

## Acceptance criteria
- [ ] golden `default_arg_private_inline_cross_package` (two packages, `.packages`, `.kt`, `.go`, `.out`), `go vet` clean, output equal to Kotlin semantics
- [ ] `header_cuts` may then call `tagged("a")` without the explicit argument (update its `App.kt` and expected files)
- [ ] Q907 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
