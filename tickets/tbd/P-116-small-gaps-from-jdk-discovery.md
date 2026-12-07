# P-116 · Small language / stdlib gaps from the JDK discovery: bound member references, `ArrayList.add(index, e)`, `HashSet`, `computed == nullable`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-102b (Q467) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; Q467 in docs/open-questions.md |

## Goal
The four constructs of Q467 compile to idiomatic Go (the launcher's `// Q467` workarounds are removed in P-118).

## Scope
- in:
  - a callable reference to a member function of the enclosing class (`::noRun` inside the class, `this::f`, `obj::f`): a Go method value
  - `MutableList.add(index, element)` (`ArrayList`) in the stdlib
  - `HashSet` / `hashSetOf` resolve (alias of the existing set implementation, deterministic iteration as today's sets)
  - `computed == nullable` (non-null operand first) is accepted like `nullable == computed`
- out: other gaps (P-110..P-115); removing the `// Q467` workarounds in `launcher/` (P-118)

## Deliverables
- compiler / stdlib changes, a golden case per construct (`tests/golden/<name>`)

## Acceptance criteria
- [ ] goldens for each of the four constructs, `./gradlew goldenTest` green
- [ ] `launcherCheck` green (launcher unchanged)
- [ ] Q467 disposition updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q467 has the exact diagnostics.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
