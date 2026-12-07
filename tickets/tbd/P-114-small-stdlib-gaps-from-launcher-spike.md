# P-114 · Small stdlib gaps: `Array<T>.contains`, `StringBuilder(String)`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q453) |
| Depends on | S2 |
| Route | drone |
| Spec | docs/dialect.md (stdlib) |

## Added 2026-12-07 (P-102c, Q468)
Also in scope: the stdlib gaps of Q468: `split` with several delimiters, `trimEnd(char)`, `toIntOrNull(radix)`, `maxOfOrNull`, `sortedWith`, `StringBuilder(String)`, `indexOf(x, from)`, `HashSet` (shared with P-116). A golden per function; the launcher's `// Q468` workarounds are removed in P-118, not here.

## Goal
The two one-liners the launcher spike tripped over compile.

## Scope
- in: `Array<out T>.contains(x)` / `in` on arrays, `StringBuilder(String)` / `StringBuilder(CharSequence)` constructor; goldens
- out: top-level `typealias` (Q287, own decision)

## Acceptance criteria
- [ ] goldens `array_contains`, `stringbuilder_ctor` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q453; `args.toList().contains(...)` and `StringBuilder().append(s)` are the workarounds.

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
